package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.entity.IdentityVerification;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.IdentityVerificationRepository;
import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedGoogleToken;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IdentityVerificationService {

	private final IdentityVerificationRepository verifications;
	private final PortOneClient portOne;
	private final SignupProgressRepository progress;
	private final DatabaseClock clock;
	private final TransactionTemplate transactions;

	public IdentityVerificationService(IdentityVerificationRepository verifications, SignupProgressRepository progress,
			PortOneClient portOne, DatabaseClock clock, PlatformTransactionManager transactionManager) {
		this.verifications = verifications;
		this.portOne = portOne;
		this.progress = progress;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
	}

	@Transactional
	public IdentityVerificationStart start(VerifiedGoogleToken token) {
		var channel = portOne.testChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var progress = this.progress.lockEligibleProgress(SocialProvider.GOOGLE.name(), token.subject())
				.orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
		Instant now = clock.statementTime();
		if (!progress.canVerifyIdentity(now) || !token.expiresAt().isAfter(now)) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		var attempt = verifications.saveAndFlush(IdentityVerification.start(progress.getUserId(), token.expiresAt(), now));
		return new IdentityVerificationStart(attempt.getId(), channel.storeId(), channel.channelKey(), attempt.getExpiresAt());
	}

	// 포트원 호출은 트랜잭션 밖에서 수행하고 저장 시 현재 자격을 다시 검증한다.
	public IdentityVerificationConfirm confirm(VerifiedGoogleToken token, UUID id) {
		IdentityVerification attempt = getActiveAttempt(token, id);
		if (attempt.isConfirmed()) {
			return confirmedResponse(attempt);
		}
		portOne.testChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var fields = portOne.findVerifiedFields(id)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_NOT_COMPLETED));
		return transactions.execute(status -> saveConfirmation(token, id, fields));
	}

	private IdentityVerificationConfirm saveConfirmation(VerifiedGoogleToken token, UUID id, VerifiedFields fields) {
		int updated = verifications.confirmIfActive(id, SocialProvider.GOOGLE.name(), token.subject(), fields.birthDateAvailable(), fields.ciAvailable());
		if (updated == 1) {
			return new IdentityVerificationConfirm("VERIFIED", fields.birthDateAvailable(), fields.ciAvailable());
		}
		IdentityVerification current = getActiveAttempt(token, id);
		if (!current.isConfirmed()) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		return confirmedResponse(current);
	}

	private IdentityVerification getActiveAttempt(VerifiedGoogleToken token, UUID id) {
		Instant now = clock.statementTime();
		IdentityVerification attempt = verifications.findOwnedAttempt(id, SocialProvider.GOOGLE, token.subject(), now)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND));
		if (attempt.isExpired(now)) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED);
		}
		return attempt;
	}

	private IdentityVerificationConfirm confirmedResponse(IdentityVerification attempt) {
		return new IdentityVerificationConfirm("VERIFIED", attempt.isBirthDateAvailable(), attempt.isCiAvailable());
	}
}
