package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.service.GroupChatMemberAdder;
import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaGroupChatMemberAdder implements GroupChatMemberAdder {
	private final GroupChatRoomRepository rooms;
	private final GroupChatMemberRepository members;
	private final MatchRequestRepository matches;

	public JpaGroupChatMemberAdder(GroupChatRoomRepository rooms, GroupChatMemberRepository members,
			MatchRequestRepository matches) {
		this.rooms = rooms;
		this.members = members;
		this.matches = matches;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void addMember(long groupId, long userId, Instant joinedAt) {
		var room = rooms.findByGroupId(groupId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE));
		members.saveAndFlush(new GroupChatMember(room.getId(), userId, joinedAt));
		for (var match : matches.lockMatchedByGroupId(groupId)) {
			rooms.findByMatchRequestId(match.getId()).ifPresent(officialRoom -> {
				if (!officialRoom.isClosed()
						&& members.findByChatRoomIdAndUserIdAndLeftAtIsNull(officialRoom.getId(), userId).isEmpty()) {
					members.saveAndFlush(new GroupChatMember(officialRoom.getId(), userId, joinedAt));
				}
			});
		}
	}
}
