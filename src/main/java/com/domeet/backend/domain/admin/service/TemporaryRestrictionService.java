package com.domeet.backend.domain.admin.service;

import com.domeet.backend.domain.admin.repository.UserSanctionRepository;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.group.service.GroupActingLeadership;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TemporaryRestrictionService {
	private final UserSanctionRepository sanctions;
	private final LoginSessionService sessions;
	private final ReportRepository reports;
	private final UserRepository users;
	private final GroupMemberRepository members;
	private final GroupRepository groups;
	private final GroupActingLeadership leadership;
	private final MatchRequestService matching;
	private final DatabaseClock clock;

	public TemporaryRestrictionService(UserSanctionRepository sanctions, LoginSessionService sessions,
			ReportRepository reports, UserRepository users, GroupMemberRepository members, GroupRepository groups,
			GroupActingLeadership leadership, MatchRequestService matching, DatabaseClock clock) {
		this.sanctions = sanctions;
		this.sessions = sessions;
		this.reports = reports;
		this.users = users;
		this.members = members;
		this.groups = groups;
		this.leadership = leadership;
		this.matching = matching;
		this.clock = clock;
	}

	@Transactional
	public Restriction start(String authorization, long userId, int days, String reason) {
		long adminId = requireAdmin(authorization);
		lockActiveUser(userId);
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		Instant endsAt = now.plus(days, ChronoUnit.DAYS);
		sanctions.expireForUser(userId, now);
		long id = sanctions.startRestriction(userId, adminId, reason, now, endsAt)
				.orElseThrow(() -> new CustomException(ErrorCode.TEMP_RESTRICTION_ALREADY_ACTIVE));
		lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		matching.restrictVotingEligibility(lockedGroups.stream().map(Group::getId).toList(), userId, now);
		sanctions.audit(adminId, "START_TEMP_RESTRICTION", id, now);
		return new Restriction(id, now, endsAt);
	}

	@Transactional
	public void release(String authorization, long userId, long id, String reason) {
		long adminId = requireAdmin(authorization);
		lockActiveUser(userId);
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		if (sanctions.releaseRestriction(userId, id, adminId, reason, now) == 0) {
			throw new CustomException(ErrorCode.TEMP_RESTRICTION_NOT_FOUND);
		}
		lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		sanctions.audit(adminId, "RELEASE_TEMP_RESTRICTION", id, now);
	}

	@Transactional(readOnly = true)
	public Optional<Restriction> readOwn(String authorization) {
		Instant now = clock.statementTime();
		long userId = sessions.requireMemberSession(authorization, now);
		return sanctions.findActiveRestriction(userId, now)
				.map(row -> new Restriction(row.getId(), row.getStartsAt(), row.getEndsAt()));
	}

	@Transactional
	public void expireForUser(long userId) {
		if (users.lockById(userId).isEmpty()) {
			return;
		}
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		if (sanctions.expireForUser(userId, now) > 0) {
			lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		}
	}

	private List<Group> lockMemberGroups(long userId) {
		// Restriction, membership changes and match snapshots share the group locks.
		return members.findActiveGroupIdsNewestFirst(userId).stream().sorted()
				.flatMap(groupId -> groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE).stream()).toList();
	}

	private long requireAdmin(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return reports.lockActiveAdmin(userId).orElseThrow(() -> new CustomException(ErrorCode.ADMIN_ACCESS_FORBIDDEN));
	}

	private void lockActiveUser(long userId) {
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.TEMP_RESTRICTION_NOT_FOUND));
	}

	public record Restriction(long id, Instant startsAt, Instant endsAt) {
	}
}
