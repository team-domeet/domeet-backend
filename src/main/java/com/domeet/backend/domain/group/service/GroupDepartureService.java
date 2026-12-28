package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.entity.GroupLeadershipDelegation;
import com.domeet.backend.domain.group.enums.GroupLeadershipDelegationStatus;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupLeadershipDelegationRepository;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupDepartureService {
	private static final Duration DELEGATION_LIFETIME = Duration.ofHours(24);
	private static final String VOLUNTARY = "VOLUNTARY";
	private final LoginSessionService sessions;
	private final UserRepository users;
	private final GroupRepository groups;
	private final GroupMemberRepository members;
	private final GroupLeadershipDelegationRepository delegations;
	private final DatabaseClock clock;
	private final GroupDepartureEffects effects;
	private final GroupChatAccessRemover chats;
	private final GroupDisbandmentEffects disbandments;
	private final GroupActingLeadership leadership;

	public GroupDepartureService(LoginSessionService sessions, UserRepository users, GroupRepository groups,
			GroupMemberRepository members, GroupLeadershipDelegationRepository delegations, DatabaseClock clock,
			GroupDepartureEffects effects, GroupDisbandmentEffects disbandments, GroupChatAccessRemover chats,
			GroupActingLeadership leadership) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.members = members;
		this.delegations = delegations;
		this.clock = clock;
		this.effects = effects;
		this.chats = chats;
		this.disbandments = disbandments;
		this.leadership = leadership;
	}

	public record Management(boolean canManage, boolean isLeader, long memberCount, List<Candidate> candidates) {}
	public record Candidate(long userId, String nickname) {}

	@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
	public Management management(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		var group = groups.findById(groupId).filter(Group::isActive)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		var roster = members.findManagementMembers(groupId, UserStatus.ACTIVE);
		if (roster.stream().noneMatch(row -> row.getUserId() == userId)) {
			throw new CustomException(ErrorCode.GROUP_NOT_FOUND);
		}
		boolean leader = group.isRegularLeader(userId);
		boolean canManage = leader || java.util.Objects.equals(
				leadership.effectiveActingLeader(group, clock.statementTime()), userId);
		var candidates = roster.stream().filter(row -> leader && row.getUserId() != userId)
				.map(row -> new Candidate(row.getUserId(), row.getNickname())).toList();
		return new Management(canManage, leader, roster.size(), candidates);
	}

	@Transactional
	public void leave(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		lockActiveUser(userId);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		sessions.requireActiveMember(authorization);
		var membership = members.lockActiveMembership(groupId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		long activeMemberCount = members.countActiveMembers(groupId, UserStatus.ACTIVE);
		if (group.isRegularLeader(userId) && activeMemberCount > 1) {
			throw new CustomException(ErrorCode.GROUP_LEADER_DELEGATION_REQUIRED);
		}
		Instant leftAt = clock.statementTime();
		if (activeMemberCount == 1) {
			disband(group, userId, leftAt);
		} else {
			chats.removeChatAccess(groupId, userId, leftAt);
			effects.removeVotingEligibility(groupId, userId, leftAt);
		}
		membership.leave(leftAt, VOLUNTARY);
		if (java.util.Objects.equals(group.getActingLeaderUserId(), userId)) {
			members.flush();
			leadership.reconcileLockedGroup(group, leftAt);
		}
	}

	// The sanction transaction holds the user and group locks before removing memberships.
	public void removePermanentlySuspendedMember(Group group, long userId, Instant now) {
		removeInvoluntaryMember(group, userId, now, "PERMANENT_SANCTION");
	}

	// The withdrawal service holds the account lock before taking group locks in ID order.
	public List<Long> removeWithdrawnMember(long userId, Instant now) {
		var lockedGroups = members.findActiveGroupIdsNewestFirst(userId).stream().sorted()
				.flatMap(id -> groups.lockByIdAndStatus(id, GroupStatus.ACTIVE).stream())
				.toList();
		lockedGroups.forEach(group -> removeInvoluntaryMember(group, userId, now, "ACCOUNT_WITHDRAWAL"));
		return lockedGroups.stream()
				.filter(Group::isActive)
				.map(Group::getId).toList();
	}

	private void removeInvoluntaryMember(Group group, long userId, Instant now, String reason) {
		long groupId = group.getId();
		var membership = members.lockActiveMembership(groupId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.PERMANENT_SANCTION_GROUP_CONFLICT));
		if (members.countActiveMembers(groupId, UserStatus.ACTIVE) == 1) {
			disband(group, userId, now);
			membership.leave(now, reason);
			return;
		}
		if (group.isRegularLeader(userId)) {
			group.vacateLeadership();
		}
		delegations.findPendingByGroupId(groupId)
				.filter(row -> row.getRequesterUserId() == userId || row.getTargetUserId() == userId)
				.ifPresent(row -> row.resolve(GroupLeadershipDelegationStatus.CANCELLED, now));
		chats.removeChatAccess(groupId, userId, now);
		membership.leave(now, reason);
		members.flush();
		leadership.reconcileLockedGroup(group, now);
	}

	@Transactional
	public DelegationCreated delegate(String authorization, long groupId, long targetUserId) {
		long requesterId = sessions.requireActiveMember(authorization);
		lockUsers(requesterId, targetUserId);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		sessions.requireActiveMember(authorization);
		if (!group.isRegularLeader(requesterId)) throw new CustomException(ErrorCode.GROUP_INVITATION_ISSUE_FORBIDDEN);
		members.lockActiveMembership(groupId, requesterId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT));
		if (targetUserId == requesterId || !members.existsByGroupIdAndUserIdAndLeftAtIsNull(groupId, targetUserId)) {
			throw new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT);
		}
		Instant now = clock.statementTime();
		if (groups.countByLeaderUserIdAndStatus(targetUserId, GroupStatus.ACTIVE) >= 3) {
			throw new CustomException(ErrorCode.GROUP_LEADERSHIP_LIMIT_EXCEEDED);
		}
		delegations.findPendingByGroupId(groupId).ifPresent(pending -> pending.resolve(
				pending.getExpiresAt().isAfter(now) ? GroupLeadershipDelegationStatus.CANCELLED : GroupLeadershipDelegationStatus.EXPIRED, now));
		delegations.flush();
		var created = delegations.saveAndFlush(new GroupLeadershipDelegation(groupId, requesterId, targetUserId,
				now, now.plus(DELEGATION_LIFETIME)));
		return new DelegationCreated(created.getId(), created.getExpiresAt());
	}

	@Transactional
	public boolean accept(String authorization, long groupId, long delegationId) {
		long userId = sessions.requireActiveMember(authorization);
		long requesterId = delegations.findByIdAndGroupId(delegationId, groupId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_NOT_FOUND)).getRequesterUserId();
		lockUsers(userId, requesterId);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		sessions.requireActiveMember(authorization);
		var delegation = delegations.lockByIdAndGroupId(delegationId, groupId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_NOT_FOUND));
		requireTarget(delegation, userId);
		Instant now = clock.statementTime();
		if (delegation.getStatus() != GroupLeadershipDelegationStatus.PENDING || !group.isRegularLeader(requesterId)
				|| !leadership.canActAsRegularLeader(group, now)) {
			throw new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT);
		}
		if (!delegation.getExpiresAt().isAfter(now)) {
			delegation.resolve(GroupLeadershipDelegationStatus.EXPIRED, now);
			return false;
		}
		if (groups.countByLeaderUserIdAndStatus(userId, GroupStatus.ACTIVE) >= 3) {
			throw new CustomException(ErrorCode.GROUP_LEADERSHIP_LIMIT_EXCEEDED);
		}
		var requesterMembership = members.lockActiveMembership(groupId, requesterId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT));
		members.lockActiveMembership(groupId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT));
		chats.removeChatAccess(groupId, requesterId, now);
		effects.removeVotingEligibility(groupId, requesterId, now);
		group.transferLeadership(userId);
		requesterMembership.leave(now, VOLUNTARY);
		delegation.resolve(GroupLeadershipDelegationStatus.ACCEPTED, now);
		return true;
	}

	@Transactional
	public boolean reject(String authorization, long groupId, long delegationId) {
		long userId = sessions.requireActiveMember(authorization);
		long requesterId = delegations.findByIdAndGroupId(delegationId, groupId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_NOT_FOUND)).getRequesterUserId();
		lockUsers(userId, requesterId);
		groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		sessions.requireActiveMember(authorization);
		var delegation = delegations.lockByIdAndGroupId(delegationId, groupId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_DELEGATION_NOT_FOUND));
		requireTarget(delegation, userId);
		Instant now = clock.statementTime();
		if (delegation.getStatus() != GroupLeadershipDelegationStatus.PENDING) throw new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT);
		if (!delegation.getExpiresAt().isAfter(now)) {
			delegation.resolve(GroupLeadershipDelegationStatus.EXPIRED, now);
			return false;
		}
		delegation.resolve(GroupLeadershipDelegationStatus.REJECTED, now);
		return true;
	}

	@Transactional(readOnly = true)
	public java.util.List<PendingDelegation> pendingFor(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		if (!groups.existsByIdAndStatus(groupId, GroupStatus.ACTIVE)) {
			throw new CustomException(ErrorCode.GROUP_NOT_FOUND);
		}
		sessions.requireActiveMember(authorization);
		if (!members.existsByGroupIdAndUserIdAndLeftAtIsNull(groupId, userId)) {
			throw new CustomException(ErrorCode.GROUP_NOT_FOUND);
		}
		return delegations.findPendingForTarget(groupId, userId).stream()
				.map(row -> new PendingDelegation(row.getDelegationId(), row.getRequesterUserId(), row.getExpiresAt()))
				.toList();
	}

	private void disband(Group group, long lastMemberId, Instant disbandedAt) {
		long groupId = group.getId();
		disbandments.endActiveVotes(groupId, disbandedAt);
		chats.removeChatAccess(groupId, lastMemberId, disbandedAt);
		chats.closeGroupRoom(groupId, disbandedAt);
		disbandments.removeFromDiscovery(groupId);
		group.disband(disbandedAt);
	}

	private void lockActiveUser(long userId) {
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
	}

	private void lockUsers(long first, long second) {
		List.of(first, second).stream().distinct().sorted().forEach(id -> {
			var user = users.lockById(id).filter(candidate -> candidate.getStatus() == UserStatus.ACTIVE);
			if (user.isEmpty()) {
				throw new CustomException(id == first ? ErrorCode.INVALID_ACCESS_TOKEN : ErrorCode.GROUP_DELEGATION_CONFLICT);
			}
		});
	}

	private void requireTarget(GroupLeadershipDelegation delegation, long userId) {
		if (delegation.getTargetUserId() != userId) throw new CustomException(ErrorCode.GROUP_DELEGATION_TARGET_ONLY);
	}

	public record DelegationCreated(long delegationId, Instant expiresAt) {}
	public record PendingDelegation(long delegationId, long requesterUserId, Instant expiresAt) {}
}
