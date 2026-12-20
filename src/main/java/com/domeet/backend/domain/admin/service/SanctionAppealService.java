package com.domeet.backend.domain.admin.service;

import com.domeet.backend.domain.admin.repository.SanctionAppealRepository;
import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.notification.service.NotificationService;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.image.JpegNormalizer;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class SanctionAppealService {
	private final SanctionAppealRepository appeals;
	private final ReportRepository operators;
	private final LoginSessionService sessions;
	private final IdentityVerificationService identity;
	private final UserRepository users;
	private final PortOneClient portOne;
	private final DatabaseClock clock;
	private final TransactionTemplate transactions;
	private final TemporaryRestrictionService sanctions;
	private final NotificationService notifications;

	public SanctionAppealService(SanctionAppealRepository appeals, ReportRepository operators, LoginSessionService sessions,
			IdentityVerificationService identity, UserRepository users, PortOneClient portOne, DatabaseClock clock,
			PlatformTransactionManager transactionManager, TemporaryRestrictionService sanctions, NotificationService notifications) {
		this.appeals = appeals;
		this.operators = operators;
		this.sessions = sessions;
		this.identity = identity;
		this.users = users;
		this.portOne = portOne;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
		this.sanctions = sanctions;
		this.notifications = notifications;
	}

	@Transactional
	public Attempt startIdentity(String authorization, long sanctionId) {
		long userId = sessions.lockMemberSession(authorization).userId();
		var now = clock.statementTime();
		requireEligible(userId, sanctionId);
		var channel = portOne.verificationChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var id = UUID.randomUUID();
		var expiresAt = now.plus(15, ChronoUnit.MINUTES);
		appeals.createAttempt(id, sanctionId, userId, expiresAt);
		return new Attempt(id, channel.storeId(), channel.channelKey(), expiresAt);
	}

	public long submit(String authorization, long sanctionId, UUID attempt, String reason, MultipartFile photo) {
		long userId = sessions.requireMemberSession(authorization, clock.statementTime());
		requireEligible(userId, sanctionId);
		if (!appeals.ownsLiveAttempt(attempt, sanctionId, userId)) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND);
		}
		byte[] data = null;
		if (photo != null) {
			if (photo.isEmpty() || photo.getSize() > 10L * 1024 * 1024) {
				throw new CustomException(ErrorCode.INVALID_REQUEST);
			}
			data = JpegNormalizer.normalize(photo, true).data();
		}
		byte[] evidence = data;
		String proofKey = identity.verifiedIdentityKey(attempt);
		return transactions.execute(transaction -> {
			sessions.requireMemberSession(authorization, clock.statementTime());
			var user = users.lockById(userId)
					.orElseThrow(() -> new CustomException(ErrorCode.SANCTION_APPEAL_IDENTITY_MISMATCH));
			if (!proofKey.equals(user.getVerifiedIdentityKey())) {
				throw new CustomException(ErrorCode.SANCTION_APPEAL_IDENTITY_MISMATCH);
			}
			requireEligible(userId, sanctionId);
			if (appeals.consumeAttempt(attempt, sanctionId, userId) != 1) {
				throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND);
			}
			long appealId = appeals.submitAppeal(sanctionId, userId, reason)
					.orElseThrow(() -> new CustomException(ErrorCode.SANCTION_APPEAL_ALREADY_SUBMITTED));
			if (evidence != null) {
				appeals.attachPhoto(appealId, evidence);
			}
			return appealId;
		});
	}

	@Transactional
	public byte[] readPhoto(String authorization, long appealId) {
		long adminId = requireOperator(authorization);
		byte[] photo = appeals.readPhoto(appealId)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_EVIDENCE_NOT_FOUND));
		appeals.audit(adminId, "VIEW_APPEAL_ATTACHMENT", appealId);
		return photo;
	}

	@Transactional
	public void extendPhoto(String authorization, long appealId, Instant until, String reason) {
		long adminId = requireOperator(authorization);
		if (appeals.extendPhoto(appealId, until, reason) != 1) {
			throw new CustomException(ErrorCode.REPORT_RETENTION_NOT_EXTENDED);
		}
		appeals.audit(adminId, "EXTEND_APPEAL_ATTACHMENT", appealId);
	}

	private void requireEligible(long userId, long sanctionId) {
		if (!appeals.canAppeal(sanctionId, userId)) {
			throw new CustomException(ErrorCode.SANCTION_APPEAL_NOT_ELIGIBLE);
		}
		if (appeals.findOwnAppeal(sanctionId, userId).isPresent()) {
			throw new CustomException(ErrorCode.SANCTION_APPEAL_ALREADY_SUBMITTED);
		}
	}

	@Transactional(readOnly = true)
	public SanctionAppealRepository.AppealRow readOwn(String authorization, long sanctionId) {
		long userId = sessions.requireMemberSession(authorization, clock.statementTime());
		return appeals.findOwnAppeal(sanctionId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.SANCTION_APPEAL_NOT_FOUND));
	}

	@Transactional
	public Page list(String authorization, Long beforeId) {
		requireOperator(authorization);
		var rows = appeals.listAppeals(beforeId == null ? Long.MAX_VALUE : beforeId);
		if (rows.size() <= 20) {
			return new Page(rows, null);
		}
		return new Page(rows.subList(0, 20), rows.get(19).getId());
	}

	@Transactional
	public SanctionAppealRepository.AppealRow readAdminAppeal(String authorization, long appealId) {
		long adminId = requireOperator(authorization);
		var appeal = appeals.findAdminAppeal(appealId)
				.orElseThrow(() -> new CustomException(ErrorCode.SANCTION_APPEAL_NOT_FOUND));
		appeals.audit(adminId, "VIEW_SANCTION_APPEAL", appealId);
		return appeal;
	}

	@Transactional
	public void extend(String authorization, long appealId, int days, String reason) {
		long adminId = requireOperator(authorization);
		lockForReview(appealId, adminId);
		if (appeals.extend(appealId, adminId, days * 24, reason) != 1) {
			throw new CustomException(ErrorCode.SANCTION_APPEAL_REVIEW_CONFLICT);
		}
		appeals.audit(adminId, "EXTEND_SANCTION_APPEAL", appealId);
	}

	@Transactional
	public void complete(String authorization, long appealId, Outcome outcome, String reason) {
		long adminId = requireOperator(authorization);
		var appeal = lockForReview(appealId, adminId);
		if (outcome != Outcome.UPHELD) {
			sanctions.applyAppealOutcome(appeal.getUserId(), appeal.getSanctionId(), adminId,
					outcome == Outcome.REDUCED, reason);
		}
		appeals.complete(appealId, adminId, outcome.name(), reason);
		notifications.recordAppealNotice(appealId, appeal.getSanctionId(), appeal.getUserId(),
				outcome.label + "\n결정 사유: " + reason, clock.statementTime());
		appeals.audit(adminId, "COMPLETE_SANCTION_APPEAL", appealId);
	}

	private SanctionAppealRepository.AppealRow lockForReview(long appealId, long adminId) {
		var appeal = appeals.lockAppeal(appealId)
				.orElseThrow(() -> new CustomException(ErrorCode.SANCTION_APPEAL_NOT_FOUND));
		if (adminId == appeal.getOriginalAdminId() || (appeal.getReviewerId() != null && appeal.getReviewerId() != adminId)) {
			throw new CustomException(ErrorCode.SANCTION_APPEAL_REVIEW_FORBIDDEN);
		}
		if ("COMPLETED".equals(appeal.getStatus())) {
			throw new CustomException(ErrorCode.SANCTION_APPEAL_REVIEW_CONFLICT);
		}
		return appeal;
	}

	private long requireOperator(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return operators.lockActiveAdmin(userId)
				.orElseThrow(() -> new CustomException(ErrorCode.ADMIN_ACCESS_FORBIDDEN));
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public void deleteExpiredAppealData() {
		appeals.deleteExpiredAttempts();
		appeals.deleteExpiredPhotos();
	}

	public enum Outcome {
		UPHELD("제재 유지"), REDUCED("제재 감경"), RELEASED("제재 해제");

		private final String label;

		Outcome(String label) {
			this.label = label;
		}
	}

	public record Attempt(UUID id, String storeId, String channelKey, Instant expiresAt) {
	}

	public record Page(List<SanctionAppealRepository.AppealRow> items, Long nextBeforeId) {
	}
}
