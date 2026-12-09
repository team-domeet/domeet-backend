package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.chat.entity.ChatMessage;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatService {
	private final LoginSessionService sessions;
	private final GroupChatRoomRepository rooms;

	public ChatService(LoginSessionService sessions, GroupChatRoomRepository rooms) {
		this.sessions = sessions;
		this.rooms = rooms;
	}

	@Transactional(readOnly = true)
	public List<RoomSummary> listRooms(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		var rows = new java.util.ArrayList<>(rooms.findRoomParticipantsForMember(userId, GroupStatus.ACTIVE, UserStatus.ACTIVE));
		rows.addAll(rooms.findOfficialRoomParticipantsForMember(userId, UserStatus.ACTIVE.name()));
		var byRoom = rows.stream().collect(Collectors.groupingBy(
				GroupChatRoomRepository.RoomParticipantRow::getRoomId, LinkedHashMap::new, Collectors.toList()));
		return byRoom.values().stream().map(this::summarizeRoom)
				.sorted(java.util.Comparator.comparing(RoomSummary::lastMessageAt,
						java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
						.thenComparing(RoomSummary::roomCreatedAt, java.util.Comparator.reverseOrder())
						.thenComparing(RoomSummary::roomId, java.util.Comparator.reverseOrder()))
				.toList();
	}

	private RoomSummary summarizeRoom(List<GroupChatRoomRepository.RoomParticipantRow> rows) {
		var room = rows.getFirst();
		var participants = rows.stream()
				.map(row -> new Participant(row.getParticipantNickname(), row.getParticipantProfileImageKey()))
				.toList();
		return new RoomSummary(room.getRoomId(), room.getRoomType(), room.getGroupId(), room.getMatchRequestId(),
				room.getGroupName(), room.getProfileImageKey(), room.getUnreadCount(), participants,
				preview(room), room.getLastMessageAt(), room.getRoomCreatedAt());
	}

	private String preview(GroupChatRoomRepository.RoomParticipantRow room) {
		if (room.getLastMessageAt() == null) {
			return null;
		}
		return room.getLastMessagePreview() == null ? ChatMessage.DELETED_CONTENT : room.getLastMessagePreview();
	}

	public record RoomSummary(long roomId, String roomType, Long groupId, Long matchRequestId, String groupName,
			String profileImageKey, long unreadCount, List<Participant> participants,
			String lastMessagePreview, Instant lastMessageAt, Instant roomCreatedAt) {
	}

	public record Participant(String nickname, String profileImageKey) {
	}
}
