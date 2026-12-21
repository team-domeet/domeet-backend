package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.entity.IdentityVerification;
import com.domeet.backend.domain.auth.entity.SignupProgress;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.domain.auth.repository.IdentityVerificationRepository;
import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedSignupToken;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import com.domeet.backend.domain.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IdentityVerificationService {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	private final UserRepository users;
	private final SocialAccountRepository socialAccounts;
	private final TermsService terms;
	private final String hmacSecret;
	private final IdentityVerificationRepository verifications;
	private final PortOneClient portOne;
	private final SignupProgressRepository progress;
	private final DatabaseClock clock;
	private final TransactionTemplate transactions;

	public IdentityVerificationService(IdentityVerificationRepository verifications, SignupProgressRepository progress,
			PortOneClient portOne, DatabaseClock clock, PlatformTransactionManager transactionManager,
			UserRepository users, SocialAccountRepository socialAccounts, TermsService terms,
			@Value("${DOMEET_IDENTITY_HMAC_SECRET:}") String hmacSecret) {
		this.users = users;
		this.socialAccounts = socialAccounts;
		this.terms = terms;
		this.hmacSecret = hmacSecret;
		this.verifications = verifications;
		this.portOne = portOne;
		this.progress = progress;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
	}

	@Transactional
	public IdentityVerificationStart start(VerifiedSignupToken token) {
		var channel = portOne.verificationChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var progress = this.progress.lockEligibleProgress(token.provider().name(), token.subject())
				.orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
		Instant now = clock.statementTime();
		requireCurrentConsent(progress, now);
		if (!progress.canVerifyIdentity(now) || !token.expiresAt().isAfter(now)) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		var attempt = verifications.saveAndFlush(IdentityVerification.start(progress.getUserId(), token.expiresAt(), now));
		return new IdentityVerificationStart(attempt.getId(), channel.storeId(), channel.channelKey(), attempt.getExpiresAt());
	}

	// 포트원 호출은 트랜잭션 밖에서 수행하고 저장 시 현재 자격을 다시 검증한다.
	public IdentityVerificationConfirm confirm(VerifiedSignupToken token, UUID id) {
		IdentityVerification attempt = getActiveAttempt(token, id);
		if (attempt.isConfirmed() && isEligibilityRecorded(attempt)) {
			return confirmedResponse(attempt);
		}
		portOne.verificationChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var fields = portOne.findVerifiedFields(id)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_NOT_COMPLETED));
		return transactions.execute(status -> saveConfirmation(token, id, fields));
	}

	private IdentityVerificationConfirm saveConfirmation(VerifiedSignupToken token, UUID id, VerifiedFields fields) {
		Instant now = clock.statementTime();
		short year = eligibleBirthYear(fields.birthDate(), now);
		String key = identityKey(fields.ci());
		progress.lockAccount("identity:" + key);
		var signup = progress.lockEligibleProgress(token.provider().name(), token.subject()).orElse(null);
		if (signup == null) {
			var attempt = getActiveAttempt(token, id);
			if (attempt.isConfirmed() && isEligibilityRecorded(attempt)) {
				return confirmedResponse(attempt);
			}
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		getActiveAttempt(token, id);
		requireCurrentConsent(signup, now);
		long userId = signup.getUserId();
		users.releaseExpiredSignupIdentity(key);
		users.findByVerifiedIdentityKeyAndIdNot(key, userId).ifPresent(existing -> {
			var providers = socialAccounts.findProviders(existing.getId());
			if (providers.isEmpty()) {
				throw new CustomException(ErrorCode.SIGNUP_IDENTITY_DUPLICATE);
			}
			String names = String.join("·", providers.stream().map(provider -> switch (provider) {
				case GOOGLE -> "Google";
				case KAKAO -> "카카오";
				case APPLE -> "Apple";
			}).toList());
			throw new CustomException(ErrorCode.SIGNUP_IDENTITY_DUPLICATE,
					"이미 가입한 계정이 있습니다. " + names + " 계정으로 로그인해 주세요.", null);
		});
		if (!token.expiresAt().isAfter(clock.statementTime())
				|| verifications.confirmIfActive(id, token.provider().name(), token.subject(), true, true) != 1) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		Instant confirmedAt = verifications.confirmedAt(id);
		users.findById(userId).orElseThrow().recordSignupIdentity(year, key, confirmedAt);
		progress.findById(userId).orElseThrow().advanceToProfile(confirmedAt);
		return new IdentityVerificationConfirm("VERIFIED", true, true, "PROFILE");
	}

	private void requireCurrentConsent(SignupProgress signup, Instant now) {
		if (!terms.isDraft() && !signup.hasRecordedConsent(terms.validateConsents(terms.getRequiredTerms()).orElseThrow(), now)) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
	}

	private boolean isEligibilityRecorded(IdentityVerification attempt) {
		return users.existsByIdAndVerifiedAt(attempt.getUserId(), attempt.getConfirmedAt());
	}

	static short eligibleBirthYear(String value, Instant now) {
		LocalDate today = now.atZone(KOREA).toLocalDate();
		LocalDate birthDate;
		try {
			birthDate = LocalDate.parse(value == null ? "" : value);
		} catch (DateTimeParseException exception) {
			throw new CustomException(ErrorCode.IDENTITY_BIRTH_DATE_INVALID);
		}
		if (birthDate.getYear() < 1 || birthDate.isAfter(today)) {
			throw new CustomException(ErrorCode.IDENTITY_BIRTH_DATE_INVALID);
		}
		if (today.getYear() - birthDate.getYear() < 19) {
			throw new CustomException(ErrorCode.SIGNUP_AGE_NOT_ELIGIBLE);
		}
		return (short) birthDate.getYear();
	}

	private String identityKey(String ci) {
		if (ci == null || ci.isBlank()) {
			throw new CustomException(ErrorCode.IDENTITY_CI_MISSING);
		}
		try {
			byte[] secret = Base64.getDecoder().decode(hmacSecret);
			if (secret.length < 32) {
				throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE);
			}
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return Base64.getEncoder().encodeToString(mac.doFinal(ci.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException | IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE);
		}
	}

	// Called outside a transaction after an appeal-specific attempt has been checked.
	public String verifiedIdentityKey(UUID attemptId) {
		portOne.verificationChannel().orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		var fields = portOne.findVerifiedFields(attemptId)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_NOT_COMPLETED));
		return identityKey(fields.ci());
	}

	private IdentityVerification getActiveAttempt(VerifiedSignupToken token, UUID id) {
		Instant now = clock.statementTime();
		IdentityVerification attempt = verifications.findOwnedAttempt(id, token.provider(), token.subject(), now)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND));
		if (attempt.isExpired(now)) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED);
		}
		return attempt;
	}

	private IdentityVerificationConfirm confirmedResponse(IdentityVerification attempt) {
		return new IdentityVerificationConfirm("VERIFIED", attempt.isBirthDateAvailable(), attempt.isCiAvailable(), "PROFILE");
	}
}
