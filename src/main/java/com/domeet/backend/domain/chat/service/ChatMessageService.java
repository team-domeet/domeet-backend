package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.chat.entity.ChatMessage;
import com.domeet.backend.domain.chat.repository.ChatMessageRepository;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatMessageService {
	private final LoginSessionService sessions;
	private final GroupChatRoomRepository rooms;
	private final GroupRepository groups;
	private final GroupMemberRepository groupMembers;
	private final GroupChatMemberRepository participants;
	private final ChatMessageRepository messages;
	private final DatabaseClock clock;

	public ChatMessageService(LoginSessionService sessions, GroupChatRoomRepository rooms, GroupRepository groups,
			GroupMemberRepository groupMembers, GroupChatMemberRepository participants, ChatMessageRepository messages,
			DatabaseClock clock) {
		this.sessions = sessions;
		this.rooms = rooms;
		this.groups = groups;
		this.groupMembers = groupMembers;
		this.participants = participants;
		this.messages = messages;
		this.clock = clock;
	}

	@Transactional
	public SentMessage send(String authorization, long roomId, UUID clientMessageId, String content) {
		long userId = sessions.requireActiveMember(authorization);
		long groupId = rooms.findById(roomId).orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND)).getGroupId();
		// Group departure and disbandment hold the same lock while changing participation.
		groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND));
		Instant now = clock.statementTime();
		sessions.requireActiveMember(authorization, now);
		if (!groupMembers.existsByGroupIdAndUserIdAndLeftAtIsNull(groupId, userId)) {
			throw new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND);
		}
		long participantId = participants.findByChatRoomIdAndUserIdAndLeftAtIsNull(roomId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.CHAT_ROOM_NOT_FOUND)).getId();
		var message = messages.findByChatRoomIdAndSenderParticipantIdAndClientMessageId(roomId, participantId, clientMessageId)
				.orElseGet(() -> messages.save(new ChatMessage(roomId, participantId, clientMessageId, content, now)));
		if (!message.getContent().equals(content)) {
			throw new CustomException(ErrorCode.CHAT_MESSAGE_ID_CONFLICT);
		}
		return new SentMessage(message.getId(), roomId, clientMessageId, message.getContent(), message.getCreatedAt());
	}

	public record SentMessage(long id, long roomId, UUID clientMessageId, String content, Instant createdAt) {
	}
}
