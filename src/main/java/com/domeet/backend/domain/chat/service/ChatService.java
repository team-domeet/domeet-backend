package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import java.time.Instant;
import java.util.List;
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
		return rooms.findRoomsForMember(userId, GroupStatus.ACTIVE).stream()
				.map(room -> new RoomSummary(room.getRoomId(), room.getGroupId(), room.getGroupName(),
						room.getProfileImageKey(), room.getUnreadCount(), room.getLastMessagePreview(), room.getLastMessageAt()))
				.toList();
	}

	public record RoomSummary(long roomId, long groupId, String groupName, String profileImageKey, long unreadCount,
			String lastMessagePreview, Instant lastMessageAt) {
	}
}
