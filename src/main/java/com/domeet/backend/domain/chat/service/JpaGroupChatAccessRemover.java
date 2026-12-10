package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.entity.ChatLeaveReason;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.ChatMessageImageRepository;
import com.domeet.backend.domain.chat.repository.GroupChatRoomRepository;
import com.domeet.backend.domain.group.service.GroupChatAccessRemover;
import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaGroupChatAccessRemover implements GroupChatAccessRemover {
	private final GroupChatRoomRepository rooms;
	private final GroupChatMemberRepository members;
	private final MatchRequestRepository matches;
	private final GroupMemberRepository groupMembers;
	private final OfficialChatClosureService closure;
	private final ChatMessageImageRepository images;

	public JpaGroupChatAccessRemover(GroupChatRoomRepository rooms, GroupChatMemberRepository members,
			MatchRequestRepository matches, GroupMemberRepository groupMembers, OfficialChatClosureService closure,
			ChatMessageImageRepository images) {
		this.rooms = rooms;
		this.members = members;
		this.matches = matches;
		this.groupMembers = groupMembers;
		this.closure = closure;
		this.images = images;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void closeGroupRoom(long groupId, Instant closedAt) {
		rooms.findByGroupId(groupId).ifPresent(room -> {
			room.close(closedAt);
			images.deleteForRoom(room.getId());
		});
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void removeChatAccess(long groupId, long userId, Instant leftAt) {
		rooms.findByGroupId(groupId)
				.flatMap(room -> members.findByChatRoomIdAndUserIdAndLeftAtIsNull(room.getId(), userId))
				.ifPresent(member -> member.leave(leftAt, ChatLeaveReason.GROUP_MEMBERSHIP_ENDED));
		for (var match : matches.lockMatchedByGroupId(groupId)) {
			var room = rooms.findByMatchRequestId(match.getId()).orElse(null);
			if (room == null || room.isClosed()) {
				continue;
			}
			long otherGroupId = match.getRequesterGroupId() == groupId
					? match.getTargetGroupId() : match.getRequesterGroupId();
			boolean remainsInOtherGroup = groupMembers.existsByGroupIdAndUserIdAndLeftAtIsNull(otherGroupId, userId);
			if (members.countActiveParticipantsFromGroupExcluding(room.getId(), groupId, userId) == 0) {
				closure.close(room, match, leftAt);
			}
			if (!remainsInOtherGroup) {
				members.findByChatRoomIdAndUserIdAndLeftAtIsNull(room.getId(), userId)
						.ifPresent(member -> member.leave(leftAt, ChatLeaveReason.GROUP_MEMBERSHIP_ENDED));
			}
		}
	}
}
