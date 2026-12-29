package com.domeet.backend.domain.chat.controller;

import com.domeet.backend.domain.chat.controller.docs.ChatApi;
import com.domeet.backend.domain.chat.dto.ChatResponse;
import com.domeet.backend.domain.chat.dto.ChatRequest;
import com.domeet.backend.domain.chat.service.ChatMessageService;
import com.domeet.backend.domain.chat.service.ChatService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ChatController implements ChatApi {
	private final ChatService chats;
	private final ChatMessageService messages;

	public ChatController(ChatService chats, ChatMessageService messages) {
		this.chats = chats;
		this.messages = messages;
	}

	@Override
	public ResponseEntity<ChatResponse.PushSettings> getPushSettings(String authorization, long roomId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.PushSettings(messages.isPushMuted(authorization, roomId)));
	}

	@Override
	public ResponseEntity<Void> updatePushSettings(String authorization, long roomId, ChatRequest.PushSettings request) {
		messages.changePushMuted(authorization, roomId, request.pushMuted());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> refreshView(String authorization, long roomId, UUID viewId) {
		messages.refreshView(authorization, roomId, viewId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> clearView(String authorization, UUID viewId) {
		messages.clearView(authorization, viewId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<ChatResponse.ReportReceipt> reportMessage(String authorization, long roomId, long messageId,
			ChatRequest.MessageReport request) {
		long id = messages.reportMessage(authorization, roomId, messageId, request.reason().name(), request.description());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new ChatResponse.ReportReceipt(id, "RECEIVED"));
	}

	@Override
	public ResponseEntity<ChatResponse.LeavePreview> previewOfficialRoomLeave(String authorization, long roomId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.LeavePreview(messages.wouldCloseOnLeave(authorization, roomId)));
	}

	@Override
	public ResponseEntity<Void> leaveOfficialRoom(String authorization, long roomId, Boolean expectedClosure) {
		messages.leaveOfficialRoom(authorization, roomId, expectedClosure);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> reinviteOfficialRoomMember(String authorization, long roomId, long userId) {
		messages.reinviteOfficialRoomMember(authorization, roomId, userId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<List<ChatResponse.ReinviteCandidate>> listReinviteCandidates(String authorization, long roomId) {
		var candidates = messages.listReinviteCandidates(authorization, roomId).stream()
				.map(item -> new ChatResponse.ReinviteCandidate(item.userId(), item.nickname(), item.profileImageKey()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(candidates);
	}

	@Override
	public ResponseEntity<Void> deleteMessage(String authorization, long roomId, long messageId) {
		messages.deleteForEveryone(authorization, roomId, messageId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> markRead(String authorization, long roomId, ChatRequest.ReadPosition request) {
		messages.markRead(authorization, roomId, request.messageId());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<ChatResponse.MessageHistory> listMessages(String authorization, long roomId, String cursor) {
		var history = messages.listHistory(authorization, roomId, cursor);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.MessageHistory(historyItems(history.messages()), history.nextCursor(),
						history.firstUnreadMessageId()));
	}

	@Override
	public ResponseEntity<ChatResponse.MessageSync> syncMessages(String authorization, long roomId, long afterMessageId,
			List<Long> knownMessageIds) {
		var sync = messages.syncAfter(authorization, roomId, afterMessageId, knownMessageIds);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.MessageSync(historyItems(sync.messages()), sync.nextAfterMessageId(), sync.deletedMessageIds()));
	}

	private List<ChatResponse.HistoryMessage> historyItems(List<ChatMessageService.HistoryMessage> items) {
		return items.stream().map(this::historyItem).toList();
	}

	@Override
	public ResponseEntity<ChatResponse.MessageHistory> searchMessages(String authorization, long roomId, String keyword, String cursor) {
		var page = messages.search(authorization, roomId, keyword, cursor);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.MessageHistory(historyItems(page.messages()), page.nextCursor(), null));
	}

	@Override
	public ResponseEntity<ChatResponse.HistoryMessage> getSearchSource(String authorization, long roomId, long messageId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(historyItem(messages.searchSource(authorization, roomId, messageId)));
	}

	private ChatResponse.HistoryMessage historyItem(ChatMessageService.HistoryMessage message) {
		return new ChatResponse.HistoryMessage(message.id(), message.senderUserId(), message.content(),
				message.createdAt(), message.unreadParticipantCount(), message.imageCount(),
				message.deleted(), message.isMine(), message.canDelete(), message.senderBlocked());
	}

	@Override
	public ResponseEntity<ChatResponse.SentPhoto> sendPhotos(String authorization, long roomId, UUID clientMessageId,
			List<MultipartFile> photos) {
		var sent = messages.sendPhotos(authorization, roomId, clientMessageId, photos);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(
				new ChatResponse.SentPhoto(sent.id(), sent.roomId(), sent.clientMessageId(), sent.imageCount(), sent.createdAt()));
	}

	@Override
	public ResponseEntity<byte[]> readPhoto(String authorization, long roomId, long messageId, short position) {
		return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
				.body(messages.readPhoto(authorization, roomId, messageId, position));
	}

	@Override
	public ResponseEntity<ChatResponse.SentMessage> sendMessage(String authorization, long roomId, ChatRequest.TextMessage request) {
		var message = messages.send(authorization, roomId, request.clientMessageId(), request.content());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new ChatResponse.SentMessage(message.id(), message.roomId(), message.clientMessageId(),
						message.content(), message.createdAt()));
	}

	@Override
	public ResponseEntity<List<ChatResponse.RoomSummary>> listRooms(String authorization) {
		var rooms = chats.listRooms(authorization).stream()
				.map(this::roomSummary)
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rooms);
	}

	private ChatResponse.RoomSummary roomSummary(ChatService.RoomSummary room) {
		var participants = room.participants().stream()
				.map(participant -> new ChatResponse.RoomParticipant(participant.nickname(), participant.profileImageKey()))
				.toList();
		return new ChatResponse.RoomSummary(room.roomId(), room.roomType(), room.groupId(), room.matchRequestId(),
				room.groupName(), room.profileImageKey(), room.unreadCount(), participants.size(), participants,
				room.lastMessagePreview(), room.lastMessageAt());
	}
}
