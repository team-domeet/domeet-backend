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
		var byRoom = rooms.findRoomParticipantsForMember(userId, GroupStatus.ACTIVE, UserStatus.ACTIVE).stream()
				.collect(Collectors.groupingBy(GroupChatRoomRepository.RoomParticipantRow::getRoomId,
						LinkedHashMap::new, Collectors.toList()));
		return byRoom.values().stream().map(this::summarizeRoom).toList();
	}

	private RoomSummary summarizeRoom(List<GroupChatRoomRepository.RoomParticipantRow> rows) {
		var room = rows.getFirst();
		var participants = rows.stream()
				.map(row -> new Participant(row.getParticipantNickname(), row.getParticipantProfileImageKey()))
				.toList();
		return new RoomSummary(room.getRoomId(), room.getGroupId(), room.getGroupName(), room.getProfileImageKey(),
				room.getUnreadCount(), participants, preview(room), room.getLastMessageAt());
	}

	private String preview(GroupChatRoomRepository.RoomParticipantRow room) {
		if (room.getLastMessageAt() == null) {
			return null;
		}
		return room.getLastMessagePreview() == null ? ChatMessage.DELETED_CONTENT : room.getLastMessagePreview();
	}

	public record RoomSummary(long roomId, long groupId, String groupName, String profileImageKey, long unreadCount,
			List<Participant> participants, String lastMessagePreview, Instant lastMessageAt) {
	}

	public record Participant(String nickname, String profileImageKey) {
	}
}
