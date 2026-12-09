package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.chat.entity.ChatMessage;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.user.enums.UserStatus;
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
		return rooms.findRoomsForMember(userId, GroupStatus.ACTIVE, UserStatus.ACTIVE).stream()
				.map(room -> new RoomSummary(room.getRoomId(), room.getGroupId(), room.getGroupName(),
						room.getProfileImageKey(), room.getUnreadCount(), room.getParticipantCount(),
						preview(room), room.getLastMessageAt()))
				.toList();
	}

	private String preview(GroupChatRoomRepository.RoomSummary room) {
		if (room.getLastMessageAt() == null) {
			return null;
		}
		return room.getLastMessagePreview() == null ? ChatMessage.DELETED_CONTENT : room.getLastMessagePreview();
	}

	public record RoomSummary(long roomId, long groupId, String groupName, String profileImageKey, long unreadCount,
			long participantCount, String lastMessagePreview, Instant lastMessageAt) {
	}
}
