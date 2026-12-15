package com.domeet.backend.domain.admin.service;

import com.domeet.backend.domain.admin.repository.UserSanctionRepository;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.group.service.GroupActingLeadership;
import com.domeet.backend.domain.group.service.GroupDepartureService;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import com.domeet.backend.domain.notification.service.NotificationService;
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
	private final NotificationService notifications;
	private final GroupDepartureService departures;

	public TemporaryRestrictionService(UserSanctionRepository sanctions, LoginSessionService sessions,
			ReportRepository reports, UserRepository users, GroupMemberRepository members, GroupRepository groups,
			GroupActingLeadership leadership, MatchRequestService matching, DatabaseClock clock,
			NotificationService notifications, GroupDepartureService departures) {
		this.sanctions = sanctions;
		this.sessions = sessions;
		this.reports = reports;
		this.users = users;
		this.members = members;
		this.groups = groups;
		this.leadership = leadership;
		this.matching = matching;
		this.clock = clock;
		this.notifications = notifications;
		this.departures = departures;
	}

	@Transactional
	public Restriction start(String authorization, long userId, int days, String reason) {
		long adminId = requireAdmin(authorization);
		lockActiveUser(userId);
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		Instant endsAt = now.plus(days, ChronoUnit.DAYS);
		recordExpiry(userId, now);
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
		if (sanctions.releaseRestriction(userId, id, adminId, reason, now, true) == 0) {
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
				.filter(row -> "TEMP_RESTRICTION".equals(row.getType()))
				.map(row -> new Restriction(row.getId(), row.getStartsAt(), row.getEndsAt()));
	}

	@Transactional
	public FormalSanction issueFormal(String authorization, long userId, FormalType type, String reason) {
		return issueForUser(requireAdmin(authorization), null, userId, type, reason);
	}

	@Transactional
	public FormalSanction issueFromReport(String authorization, long reportId, FormalType type, String reason) {
		long adminId = requireAdmin(authorization);
		String status = reports.lockAvailableReport(reportId)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_NOT_FOUND));
		if (!"REVIEWING".equals(status)) {
			throw new CustomException(ErrorCode.REPORT_REVIEW_STATE_CONFLICT);
		}
		long userId = reports.findSanctionUserId(reportId)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_SANCTION_TARGET_UNAVAILABLE));
		var decision = issueForUser(adminId, reportId, userId, type, reason);
		reports.completeWithSanction(reportId, type.name());
		reports.auditReviewAction(adminId, "COMPLETE_REPORT_WITH_SANCTION", reportId);
		return decision;
	}

	private FormalSanction issueForUser(long adminId, Long reportId, long userId, FormalType type, String reason) {
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(reportId == null ? ErrorCode.SUSPENSION_NOT_FOUND
						: ErrorCode.REPORT_SANCTION_TARGET_UNAVAILABLE));
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		recordExpiry(userId, now);
		var active = sanctions.findActiveRestriction(userId, now);
		Instant startsAt = now;
		Instant endsAt = null;
		if (type != FormalType.WARNING) {
			if (active.isPresent()) {
				var previous = active.get();
				if (!"TEMP_RESTRICTION".equals(previous.getType())) {
					throw new CustomException(ErrorCode.SUSPENSION_ALREADY_ACTIVE);
				}
				if (type != FormalType.PERMANENT) {
					startsAt = previous.getStartsAt();
				}
				sanctions.releaseRestriction(userId, previous.getId(), adminId, "정식 정지로 전환", now, true);
				sanctions.audit(adminId, "CONVERT_TEMP_RESTRICTION", previous.getId(), now);
			}
			if (type != FormalType.PERMANENT) {
				endsAt = startsAt.plus(type.days, ChronoUnit.DAYS);
			}
		}
		long id = sanctions.issueFormalSanction(userId, adminId, reportId, type.name(), reason, startsAt, endsAt, now);
		if (type == FormalType.PERMANENT) {
			lockedGroups.forEach(group -> departures.removePermanentlySuspendedMember(group, userId, now));
		} else {
			lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		}
		if (type != FormalType.WARNING) {
			matching.restrictVotingEligibility(lockedGroups.stream()
					.filter(Group::isActive).map(Group::getId).toList(), userId, now);
		}
		String notice = type.label + " 사유: " + reason + (endsAt == null ? "" : "\n종료 예정: " + endsAt)
				+ "\n이의제기: 조치 안내 화면에서 대상과 기한을 확인할 수 있어요.";
		notifications.recordSanctionNotice(id, userId, false, notice, now);
		sanctions.audit(adminId, "ISSUE_FORMAL_SANCTION", id, now);
		return new FormalSanction(id, type, reason, startsAt, endsAt);
	}

	@Transactional
	public void releaseFormal(String authorization, long userId, long id, String reason) {
		long adminId = requireAdmin(authorization);
		lockActiveUser(userId);
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		if (sanctions.releaseRestriction(userId, id, adminId, reason, now, false) == 0) {
			throw new CustomException(ErrorCode.SUSPENSION_NOT_FOUND);
		}
		lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		notifications.recordSanctionNotice(id, userId, true, "해제 사유: " + reason, now);
		sanctions.audit(adminId, "RELEASE_FORMAL_SANCTION", id, now);
	}

	@Transactional(readOnly = true)
	public Optional<FormalSanction> readOwnSuspension(String authorization) {
		Instant now = clock.statementTime();
		long userId = sessions.requireMemberSession(authorization, now);
		return sanctions.findActiveRestriction(userId, now).filter(row -> !"TEMP_RESTRICTION".equals(row.getType()))
				.map(row -> new FormalSanction(row.getId(), FormalType.valueOf(row.getType()), row.getReason(),
						row.getStartsAt(), row.getEndsAt()));
	}

	@Transactional
	public void expireForUser(long userId) {
		if (users.lockById(userId).isEmpty()) {
			return;
		}
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		if (recordExpiry(userId, now)) {
			lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		}
	}

	private boolean recordExpiry(long userId, Instant now) {
		var record = sanctions.findUnreleasedRestriction(userId);
		if (record.isEmpty() || record.get().getEndsAt() == null || record.get().getEndsAt().isAfter(now)
				|| sanctions.expireForUser(userId, now) == 0) {
			return false;
		}
		var expired = record.get();
		if (!"TEMP_RESTRICTION".equals(expired.getType())) {
			notifications.recordSanctionNotice(expired.getId(), userId, true, "정지 기간이 종료됐어요.", now);
		}
		return true;
	}

	@Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
	public void applyAppealOutcome(long userId, long sanctionId, long adminId, boolean reduced, String reason) {
		users.lockById(userId).orElseThrow(() -> new CustomException(ErrorCode.SUSPENSION_NOT_FOUND));
		var lockedGroups = lockMemberGroups(userId);
		Instant now = clock.statementTime();
		if (reduced) {
			var sanction = sanctions.findById(sanctionId)
					.orElseThrow(() -> new CustomException(ErrorCode.SUSPENSION_NOT_FOUND));
			if (!"SUSPEND_30D".equals(sanction.getType())) {
				throw new CustomException(ErrorCode.SANCTION_APPEAL_REVIEW_CONFLICT);
			}
			sanctions.reduceOnAppeal(userId, sanctionId, adminId, reason, now);
		} else {
			sanctions.releaseOnAppeal(userId, sanctionId, adminId, reason, now);
		}
		lockedGroups.forEach(group -> leadership.reconcileLockedGroup(group, now));
		sanctions.audit(adminId, reduced ? "REDUCE_SANCTION_ON_APPEAL" : "RELEASE_SANCTION_ON_APPEAL", sanctionId, now);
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

	public enum FormalType {
		WARNING(0, "경고"), SUSPEND_7D(7, "7일 정지"), SUSPEND_30D(30, "30일 정지"), PERMANENT(0, "영구 정지");

		private final int days;
		private final String label;

		FormalType(int days, String label) {
			this.days = days;
			this.label = label;
		}
	}

	public record FormalSanction(long id, FormalType type, String reason, Instant startsAt, Instant endsAt) {
	}
}
