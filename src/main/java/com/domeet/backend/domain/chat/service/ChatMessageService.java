package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.chat.entity.ChatMessage;
import com.domeet.backend.domain.chat.entity.ChatMessageImage;
import com.domeet.backend.domain.chat.entity.ChatLeaveReason;
import com.domeet.backend.domain.chat.entity.ChatReadPosition;
import com.domeet.backend.domain.chat.entity.GroupChatMember;
import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import com.domeet.backend.domain.chat.entity.ChatRoomType;
import com.domeet.backend.domain.chat.repository.ChatMessageRepository;
import com.domeet.backend.domain.chat.repository.ChatMessageImageRepository;
import com.domeet.backend.domain.chat.repository.ChatReadPositionRepository;
import com.domeet.backend.domain.chat.repository.ChatViewPresenceRepository;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import com.domeet.backend.domain.matching.entity.MatchRequest;
import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.notification.service.NotificationService;
import com.domeet.backend.domain.report.service.ReportService;
import com.domeet.backend.domain.user.repository.UserBlockRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import com.domeet.backend.global.image.JpegNormalizer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ChatMessageService {
	private static final int HISTORY_PAGE_SIZE = 30;
	private static final Duration DELETION_WINDOW = Duration.ofHours(24);
	private static final Instant CURSOR_LIMIT = Instant.parse("+10000-01-01T00:00:00Z");
	private final LoginSessionService sessions;
	private final GroupChatRoomRepository rooms;
	private final GroupRepository groups;
	private final GroupMemberRepository groupMembers;
	private final GroupChatMemberRepository participants;
	private final ChatMessageRepository messages;
	private final ChatReadPositionRepository readPositions;
	private final DatabaseClock clock;
	private final MatchRequestRepository matchRequests;
	private final NotificationService notifications;
	private final OfficialChatClosureService closure;
	private final ChatMessageImageRepository images;
	private final ReportService reports;
	private final ChatViewPresenceRepository presence;
	private final UserBlockRepository blocks;

	public ChatMessageService(LoginSessionService sessions, GroupChatRoomRepository rooms, GroupRepository groups,
			GroupMemberRepository groupMembers, GroupChatMemberRepository participants, ChatMessageRepository messages,
			ChatReadPositionRepository readPositions, DatabaseClock clock, MatchRequestRepository matchRequests,
			NotificationService notifications, OfficialChatClosureService closure, ChatMessageImageRepository images,
			ReportService reports, ChatViewPresenceRepository presence, UserBlockRepository blocks) {
		this.sessions = sessions;
		this.rooms = rooms;
		this.groups = groups;
		this.groupMembers = groupMembers;
		this.participants = participants;
		this.messages = messages;
		this.readPositions = readPositions;
		this.clock = clock;
		this.matchRequests = matchRequests;
		this.notifications = notifications;
		this.closure = closure;
		this.images = images;
		this.reports = reports;
		this.presence = presence;
		this.blocks = blocks;
	}

	@Transactional
	public void refreshView(String authorization, long roomId, UUID viewId) {
		var access = lockActiveParticipation(authorization, roomId);
		var session = sessions.requireDeviceSession(authorization, access.now());
		presence.refresh(session.sessionId(), access.participant().getId(), viewId, access.now().plusSeconds(30));
	}

	@Transactional
	public void clearView(String authorization, UUID viewId) {
		var session = sessions.requireDeviceSession(authorization, clock.statementTime());
		presence.clear(session.sessionId(), viewId);
	}

	@Transactional
	public boolean isPushMuted(String authorization, long roomId) {
		var access = lockActiveParticipation(authorization, roomId);
		return notifications.isChatMuted(access.participant().getUserId(), roomId);
	}

	@Transactional
	public void changePushMuted(String authorization, long roomId, boolean muted) {
		// Account withdrawal locks the account before changing group membership.
		sessions.lockMemberSession(authorization);
		var access = lockActiveParticipation(authorization, roomId);
		notifications.changeChatMuted(access.participant().getUserId(), roomId, muted, access.now());
	}

	@Transactional
	public long reportMessage(String authorization, long roomId, long messageId, String reason, String description) {
		var access = lockActiveParticipation(authorization, roomId);
		var message = messages.findByIdAndChatRoomIdAndCreatedAtGreaterThanEqual(messageId, roomId,
						access.participant().getJoinedAt()).filter(candidate -> !candidate.isDeleted())
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND));
		return reports.submitMessageReport(access.participant().getUserId(), roomId, messageId,
				access.participant().getJoinedAt(), message.getCreatedAt(), reason, description, access.now());
	}

	@Transactional
	public SentMessage send(String authorization, long roomId, UUID clientMessageId, String content) {
		var access = lockActiveParticipation(authorization, roomId);
		long participantId = access.participant().getId();
		var message = messages.findByChatRoomIdAndSenderParticipantIdAndClientMessageId(roomId, participantId, clientMessageId)
				.orElseGet(() -> {
					var created = messages.save(new ChatMessage(roomId, participantId, clientMessageId, content, access.now()));
					notifyNewMessage(access, created);
					return created;
				});
		if (message.isDeleted()) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_DELETED);
		}
		if (message.getImageCount() != 0 || !message.getContent().equals(content)) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_ID_CONFLICT);
		}
		return new SentMessage(message.getId(), roomId, clientMessageId, message.getContent(), message.getCreatedAt());
	}

	@Transactional
	public SentPhoto sendPhotos(String authorization, long roomId, UUID clientMessageId, List<MultipartFile> photos) {
		sessions.requireActiveMember(authorization);
		if (photos.isEmpty() || photos.size() > 10 || photos.stream().anyMatch(
				photo -> photo.isEmpty() || photo.getSize() > 10L * 1024 * 1024)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var normalized = photos.stream().map(photo -> JpegNormalizer.normalize(photo, true)).toList();
		String digest = imageDigest(normalized);
		var access = lockActiveParticipation(authorization, roomId);
		long senderId = access.participant().getId();
		var existing = messages.findByChatRoomIdAndSenderParticipantIdAndClientMessageId(roomId, senderId, clientMessageId);
		ChatMessage message;
		if (existing.isPresent()) {
			message = existing.get();
			if (message.isDeleted()) {
				throw new CustomException(ErrorCode.CHAT_MESSAGE_DELETED);
			}
			if (!message.matchesImages(digest)) {
				throw new CustomException(ErrorCode.CHAT_MESSAGE_ID_CONFLICT);
			}
		} else {
			message = messages.save(ChatMessage.photo(roomId, senderId, clientMessageId, (short) normalized.size(), digest, access.now()));
			for (short position = 1; position <= normalized.size(); position++) {
				images.save(new ChatMessageImage(message.getId(), position, normalized.get(position - 1), access.now()));
			}
			notifyNewMessage(access, message);
		}
		return new SentPhoto(message.getId(), roomId, clientMessageId, message.getImageCount(), message.getCreatedAt());
	}

	private void notifyNewMessage(WriteAccess access, ChatMessage message) {
		long roomId = access.room().getId();
		var viewing = new java.util.HashSet<>(presence.findViewingUserIds(roomId, access.now()));
		var recipients = participants.findMessageNotificationRecipients(roomId, access.participant().getUserId(), access.now())
				.stream().filter(userId -> !viewing.contains(userId)).toList();
		if (!recipients.isEmpty()) {
			var blockers = new java.util.HashSet<>(blocks.findBlockersAmong(access.participant().getUserId(), recipients));
			recipients = recipients.stream().filter(userId -> !blockers.contains(userId)).toList();
		}
		notifications.recordNewMessage(message.getId(), roomId, recipients, access.now());
	}

	@Transactional(readOnly = true)
	public byte[] readPhoto(String authorization, long roomId, long messageId, short position) {
		long userId = sessions.requireActiveMember(authorization);
		var photo = messages.findVisibleImage(roomId, userId, GroupStatus.ACTIVE, messageId, position)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND));
		if (blocks.blocksMessageSender(userId, messageId)) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND);
		}
		return photo;
	}

	private String imageDigest(List<JpegNormalizer.Image> normalized) {
		try {
			var combined = MessageDigest.getInstance("SHA-256");
			var perImage = MessageDigest.getInstance("SHA-256");
			normalized.forEach(image -> combined.update(perImage.digest(image.data())));
			return HexFormat.of().formatHex(combined.digest());
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	@Transactional
	public void deleteForEveryone(String authorization, long roomId, long messageId) {
		var access = lockActiveParticipation(authorization, roomId);
		var participant = access.participant();
		var message = messages.findByIdAndChatRoomIdAndCreatedAtGreaterThanEqual(messageId, roomId, participant.getJoinedAt())
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND));
		if (!message.wasSentBy(participant.getId())) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_DELETE_FORBIDDEN);
		}
		if (message.isDeleted()) {
			return;
		}
		if (access.now().isAfter(message.getCreatedAt().plus(DELETION_WINDOW))) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_DELETE_EXPIRED);
		}
		if (message.getImageCount() > 0) {
			images.deleteForMessage(messageId);
		}
		message.deleteForEveryone(access.now());
	}

	@Transactional
	public void markRead(String authorization, long roomId, long messageId) {
		var access = lockActiveParticipation(authorization, roomId);
		var participant = access.participant();
		var message = messages.findByIdAndChatRoomIdAndCreatedAtGreaterThanEqual(messageId, roomId, participant.getJoinedAt())
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND));
		readPositions.findById(participant.getId()).ifPresentOrElse(
				position -> position.advanceTo(message, access.now()),
				() -> readPositions.save(new ChatReadPosition(participant.getId(), roomId, message, access.now())));
	}

	@Transactional
	public boolean wouldCloseOnLeave(String authorization, long roomId) {
		return wouldCloseOnLeave(lockActiveParticipation(authorization, roomId));
	}

	@Transactional
	public void leaveOfficialRoom(String authorization, long roomId, Boolean expectedClosure) {
		var access = lockActiveParticipation(authorization, roomId);
		boolean closesRoom = wouldCloseOnLeave(access);
		if (expectedClosure != null && expectedClosure != closesRoom) {
			throw new CustomException(ErrorCode.CHAT_ROOM_LEAVE_STATE_CHANGED);
		}
		if (closesRoom) {
			closure.close(access.room(), access.match(), access.now());
		}
		access.participant().leave(access.now(), ChatLeaveReason.VOLUNTARY);
	}

	private boolean wouldCloseOnLeave(WriteAccess access) {
		var match = access.match();
		if (match == null) {
			throw new CustomException(ErrorCode.CHAT_ROOM_LEAVE_UNSUPPORTED);
		}
		long userId = access.participant().getUserId();
		long roomId = access.room().getId();
		return participants.countActiveParticipantsFromGroupExcluding(roomId, match.getRequesterGroupId(), userId) == 0
				|| participants.countActiveParticipantsFromGroupExcluding(roomId, match.getTargetGroupId(), userId) == 0;
	}

	@Transactional
	public void reinviteOfficialRoomMember(String authorization, long roomId, long targetUserId) {
		var access = lockActiveParticipation(authorization, roomId);
		var match = access.match();
		if (match == null) {
			throw new CustomException(ErrorCode.CHAT_REINVITE_FORBIDDEN);
		}
		var latest = participants.findFirstByChatRoomIdAndUserIdOrderByJoinedAtDescIdDesc(roomId, targetUserId)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_REINVITE_FORBIDDEN));
		boolean alreadyActive = latest.getLeftAt() == null;
		if (alreadyActive) {
			if (!groupMembers.sharesActiveGroupMembershipSince(access.participant().getUserId(), targetUserId,
					List.of(match.getRequesterGroupId(), match.getTargetGroupId()), access.now())) {
				throw new CustomException(ErrorCode.CHAT_REINVITE_FORBIDDEN);
			}
			return;
		}
		if (reinviteCandidates(access).stream().noneMatch(candidate -> candidate.getUserId() == targetUserId)) {
			throw new CustomException(ErrorCode.CHAT_REINVITE_FORBIDDEN);
		}
		var participation = participants.save(new GroupChatMember(roomId, targetUserId, access.now()));
		notifications.recordChatReinvite(participation.getId(), roomId, targetUserId, access.now());
	}

	@Transactional
	public List<ReinviteCandidate> listReinviteCandidates(String authorization, long roomId) {
		return reinviteCandidates(lockActiveParticipation(authorization, roomId)).stream()
				.map(row -> new ReinviteCandidate(row.getUserId(), row.getNickname(), row.getProfileImageKey()))
				.toList();
	}

	private List<GroupChatMemberRepository.ReinviteCandidateRow> reinviteCandidates(WriteAccess access) {
		var match = access.match();
		if (match == null) {
			throw new CustomException(ErrorCode.CHAT_REINVITE_FORBIDDEN);
		}
		return participants.findReinviteCandidates(access.room().getId(), access.participant().getUserId(),
				List.of(match.getRequesterGroupId(), match.getTargetGroupId()));
	}

	public record ReinviteCandidate(long userId, String nickname, String profileImageKey) {
	}

	private WriteAccess lockActiveParticipation(String authorization, long roomId) {
		long userId = sessions.requireActiveMember(authorization);
		var room = rooms.findById(roomId).orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
		if (room.isClosed()) {
			throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
		}
		MatchRequest match = null;
		if (room.getRoomType() == ChatRoomType.GROUP) {
			long groupId = room.getGroupId();
			groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
					.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
			if (!groupMembers.existsByGroupIdAndUserIdAndLeftAtIsNull(groupId, userId)) {
				throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
			}
		} else {
			match = matchRequests.lockById(room.getMatchRequestId())
					.filter(request -> request.getStatus() == MatchRequestStatus.MATCHED)
					.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
			if (!groupMembers.existsByGroupIdAndUserIdAndLeftAtIsNull(match.getRequesterGroupId(), userId)
					&& !groupMembers.existsByGroupIdAndUserIdAndLeftAtIsNull(match.getTargetGroupId(), userId)) {
				throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
			}
		}
		Instant now = clock.statementTime();
		sessions.requireActiveMember(authorization, now);
		var participant = participants.findByChatRoomIdAndUserIdAndLeftAtIsNull(roomId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
		return new WriteAccess(room, match, participant, now);
	}

	private record WriteAccess(GroupChatRoom room, MatchRequest match, GroupChatMember participant, Instant now) {
	}

	public record SentMessage(long id, long roomId, UUID clientMessageId, String content, Instant createdAt) {
	}

	public record SentPhoto(long id, long roomId, UUID clientMessageId, int imageCount, Instant createdAt) {
	}

	@Transactional(readOnly = true)
	public History listHistory(String authorization, long roomId, String cursor) {
		Instant now = clock.statementTime();
		long userId = sessions.requireActiveMember(authorization, now);
		var before = cursor == null ? new HistoryCursor(Instant.EPOCH, 0) : decodeCursor(roomId, cursor);
		var rows = messages.findVisibleHistory(roomId, userId, GroupStatus.ACTIVE, cursor == null,
				before.createdAt(), before.id(), PageRequest.of(0, HISTORY_PAGE_SIZE + 1));
		Long firstUnreadMessageId = rows.isEmpty() ? null : rows.getFirst().getFirstUnreadMessageId();
		return historyPage(roomId, rows, now, firstUnreadMessageId, blockedUserIds(userId));
	}

	@Transactional(readOnly = true)
	public History search(String authorization, long roomId, String keyword, String cursor) {
		Instant now = clock.statementTime();
		long userId = sessions.requireActiveMember(authorization, now);
		String query = keyword.strip();
		if (query.isEmpty() || query.codePointCount(0, query.length()) > 100 || query.indexOf(0) >= 0) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var before = cursor == null ? new HistoryCursor(Instant.EPOCH, 0) : decodeCursor(roomId, cursor);
		var rows = messages.findSearchResults(roomId, userId, GroupStatus.ACTIVE, query, cursor == null,
				before.createdAt(), before.id(), PageRequest.of(0, HISTORY_PAGE_SIZE + 1));
		return historyPage(roomId, rows, now, null, blockedUserIds(userId));
	}

	@Transactional(readOnly = true)
	public HistoryMessage searchSource(String authorization, long roomId, long messageId) {
		Instant now = clock.statementTime();
		long userId = sessions.requireActiveMember(authorization, now);
		var row = messages.findSearchSource(roomId, userId, GroupStatus.ACTIVE, messageId)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
		if (row.getId() == null) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND);
		}
		return historyMessage(row, now, blockedUserIds(userId));
	}

	private History historyPage(long roomId, List<? extends ChatMessageRepository.HistoryRow> rows, Instant now,
			Long firstUnreadMessageId, java.util.Set<Long> blockedUserIds) {
		if (rows.isEmpty()) {
			throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
		}
		if (rows.getFirst().getId() == null) {
			return new History(List.of(), null, null);
		}
		var items = rows.stream().limit(HISTORY_PAGE_SIZE)
				.map(row -> historyMessage(row, now, blockedUserIds))
				.toList();
		var last = items.getLast();
		String nextCursor = rows.size() > HISTORY_PAGE_SIZE ? encodeCursor(roomId, last.createdAt(), last.id()) : null;
		return new History(items, nextCursor, firstUnreadMessageId);
	}

	@Transactional(readOnly = true)
	public MessageSync syncAfter(String authorization, long roomId, long afterMessageId, List<Long> knownMessageIds) {
		Instant now = clock.statementTime();
		long userId = sessions.requireActiveMember(authorization, now);
		if (afterMessageId <= 0 || (knownMessageIds != null && (knownMessageIds.size() > 50
				|| knownMessageIds.stream().anyMatch(id -> id == null || id <= 0)))) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var rows = messages.findMessagesAfter(roomId, userId, GroupStatus.ACTIVE, afterMessageId,
				PageRequest.of(0, HISTORY_PAGE_SIZE + 1));
		if (rows.isEmpty()) {
			throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
		}
		if (rows.getFirst().getAnchorId() == null) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_NOT_FOUND);
		}
		List<Long> deletedIds = knownMessageIds == null || knownMessageIds.isEmpty() ? List.of()
				: messages.findVisibleDeletedIds(roomId, userId, GroupStatus.ACTIVE, knownMessageIds);
		if (rows.getFirst().getId() == null) {
			return new MessageSync(List.of(), null, deletedIds);
		}
		var blockedUserIds = blockedUserIds(userId);
		var items = rows.stream().limit(HISTORY_PAGE_SIZE).map(row -> historyMessage(row, now, blockedUserIds)).toList();
		Long nextAfterMessageId = rows.size() > HISTORY_PAGE_SIZE ? items.getLast().id() : null;
		return new MessageSync(items, nextAfterMessageId, deletedIds);
	}

	private java.util.Set<Long> blockedUserIds(long userId) {
		return new java.util.HashSet<>(blocks.findBlockedUserIds(userId));
	}

	// 차단한 발신자의 메시지는 자리만 남기고 본문과 사진을 내려주지 않는다.
	private HistoryMessage historyMessage(ChatMessageRepository.HistoryRow row, Instant now, java.util.Set<Long> blockedUserIds) {
		boolean canDelete = row.getOwnMessage() && !row.getDeleted()
				&& !now.isAfter(row.getCreatedAt().plus(DELETION_WINDOW));
		boolean senderBlocked = row.getSenderUserId() != null && blockedUserIds.contains(row.getSenderUserId());
		String content = row.getContent() == null ? ChatMessage.DELETED_CONTENT : row.getContent();
		return new HistoryMessage(row.getId(), row.getSenderUserId(), senderBlocked ? "" : content, row.getCreatedAt(),
				row.getUnreadParticipantCount(), senderBlocked ? 0 : row.getImageCount(), row.getDeleted(), row.getMine(), canDelete,
				senderBlocked);
	}

	private HistoryCursor decodeCursor(long roomId, String cursor) {
		try {
			if (cursor.length() > 100) {
				throw new IllegalArgumentException();
			}
			String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
			String[] fields = value.split(",", -1);
			if (fields.length != 3 || Long.parseLong(fields[0]) != roomId) {
				throw new IllegalArgumentException();
			}
			Instant time = Instant.parse(fields[1]);
			long id = Long.parseLong(fields[2]);
			if (id <= 0 || time.isBefore(Instant.EPOCH) || !time.isBefore(CURSOR_LIMIT)
					|| !encodeCursor(roomId, time, id).equals(cursor)) {
				throw new IllegalArgumentException();
			}
			return new HistoryCursor(time, id);
		} catch (IllegalArgumentException | DateTimeException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST, exception);
		}
	}

	private String encodeCursor(long roomId, Instant time, long id) {
		String value = roomId + "," + time + "," + id;
		return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private record HistoryCursor(Instant createdAt, long id) {
	}

	public record History(List<HistoryMessage> messages, String nextCursor, Long firstUnreadMessageId) {
	}

	public record MessageSync(List<HistoryMessage> messages, Long nextAfterMessageId, List<Long> deletedMessageIds) {
	}

	public record HistoryMessage(long id, Long senderUserId, String content, Instant createdAt, long unreadParticipantCount,
			int imageCount, boolean deleted, boolean isMine, boolean canDelete, boolean senderBlocked) {
	}
}
