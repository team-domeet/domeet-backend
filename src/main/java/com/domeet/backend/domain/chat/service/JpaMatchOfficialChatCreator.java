package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.matching.entity.MatchSuccessEvent;
import com.domeet.backend.domain.matching.repository.MatchSuccessEventRepository;
import com.domeet.backend.domain.matching.service.MatchOfficialChatCreator;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaMatchOfficialChatCreator implements MatchOfficialChatCreator {
	private final GroupChatRoomRepository rooms;
	private final GroupChatMemberRepository participants;
	private final GroupMemberRepository groupMembers;
	private final MatchSuccessEventRepository events;

	public JpaMatchOfficialChatCreator(GroupChatRoomRepository rooms, GroupChatMemberRepository participants,
			GroupMemberRepository groupMembers, MatchSuccessEventRepository events) {
		this.rooms = rooms;
		this.participants = participants;
		this.groupMembers = groupMembers;
		this.events = events;
	}

	@Override
	@Transactional
	public void create(long matchRequestId, long requesterGroupId, long targetGroupId, Instant matchedAt) {
		var room = rooms.findByMatchRequestId(matchRequestId)
				.orElseGet(() -> rooms.saveAndFlush(GroupChatRoom.official(matchRequestId, matchedAt)));
		for (long userId : groupMembers.findActiveUserIds(
				java.util.List.of(requesterGroupId, targetGroupId), UserStatus.ACTIVE)) {
			if (participants.findByChatRoomIdAndUserIdAndLeftAtIsNull(room.getId(), userId).isEmpty()) {
				participants.save(new GroupChatMember(room.getId(), userId, matchedAt));
			}
		}
		if (!events.existsByMatchRequestIdAndEventType(matchRequestId, "MATCH_SUCCEEDED")) {
			events.saveAndFlush(new MatchSuccessEvent(matchRequestId, matchedAt));
		}
	}
}
