package com.domeet.backend.domain.admin.service;

import com.domeet.backend.domain.admin.repository.UserSanctionRepository;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperatorConsoleService {
	private final LoginSessionService sessions;
	private final ReportRepository operators;
	private final UserRepository users;
	private final UserSanctionRepository sanctions;
	private final DatabaseClock clock;

	public OperatorConsoleService(LoginSessionService sessions, ReportRepository operators, UserRepository users,
			UserSanctionRepository sanctions, DatabaseClock clock) {
		this.sessions = sessions;
		this.operators = operators;
		this.users = users;
		this.sanctions = sanctions;
		this.clock = clock;
	}

	@Transactional
	public Operator session(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		var account = operators.lockOperatorAccount(userId)
				.orElseThrow(() -> new CustomException(ErrorCode.ADMIN_ACCESS_FORBIDDEN));
		return new Operator(account.getId(), account.getRole());
	}

	@Transactional
	public UserSanctions readSanctions(String authorization, long userId) {
		var operator = session(authorization);
		var user = users.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.SUSPENSION_NOT_FOUND));
		var now = clock.statementTime();
		var restriction = sanctions.findActiveRestriction(userId, now).map(row ->
				new ActiveRestriction(row.getId(), row.getType(), row.getReason(), row.getStartsAt(), row.getEndsAt())).orElse(null);
		var history = sanctions.findRecentHistory(userId, now).stream().map(row -> new HistoryItem(row.getId(), row.getType(),
				row.getReason(), row.getStatus(), row.getStartsAt(), row.getEndsAt(), row.getReportId())).toList();
		sanctions.auditHistoryRead(operator.id(), userId, now);
		return new UserSanctions(userId, user.getStatus().name(), restriction, history);
	}

	public record Operator(long id, String role) {
	}
	public record ActiveRestriction(long id, String type, String reason, Instant startsAt, Instant endsAt) {
	}
	public record HistoryItem(long id, String type, String reason, String status, Instant startsAt, Instant endsAt, Long reportId) {
	}
	public record UserSanctions(long userId, String accountStatus, ActiveRestriction activeRestriction, List<HistoryItem> history) {
	}
}
