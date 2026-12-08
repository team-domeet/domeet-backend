package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.service.GroupChatAccessRemover;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaGroupChatAccessRemover implements GroupChatAccessRemover {
	private final GroupChatRoomRepository rooms;
	private final GroupChatMemberRepository members;

	public JpaGroupChatAccessRemover(GroupChatRoomRepository rooms, GroupChatMemberRepository members) {
		this.rooms = rooms;
		this.members = members;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void removeChatAccess(long groupId, long userId, Instant leftAt) {
		rooms.findByGroupId(groupId)
				.flatMap(room -> members.findByChatRoomIdAndUserIdAndLeftAtIsNull(room.getId(), userId))
				.ifPresent(member -> member.leave(leftAt));
	}
}
