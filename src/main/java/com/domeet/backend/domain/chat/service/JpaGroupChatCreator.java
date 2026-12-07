package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.service.GroupChatCreator;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaGroupChatCreator implements GroupChatCreator {

	private final GroupChatRoomRepository rooms;
	private final GroupChatMemberRepository members;
	private final DatabaseClock clock;

	public JpaGroupChatCreator(GroupChatRoomRepository rooms, GroupChatMemberRepository members, DatabaseClock clock) {
		this.rooms = rooms;
		this.members = members;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void create(long groupId, long leaderUserId) {
		var room = rooms.saveAndFlush(new GroupChatRoom(groupId, clock.statementTime()));
		members.saveAndFlush(new GroupChatMember(room.getId(), leaderUserId, clock.statementTime()));
	}
}
