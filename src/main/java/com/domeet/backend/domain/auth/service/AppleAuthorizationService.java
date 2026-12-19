package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.repository.AppleAuthorizationRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppleAuthorizationService {
	private final AppleAuthorizationRepository authorizations;
	private final AppleCredentialCipher cipher;
	private final DatabaseClock clock;

	public AppleAuthorizationService(AppleAuthorizationRepository authorizations, AppleCredentialCipher cipher, DatabaseClock clock) {
		this.authorizations = authorizations;
		this.cipher = cipher;
		this.clock = clock;
	}

	public Instant beginLogin() {
		if (!cipher.isConfigured()) throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		return clock.statementTime();
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void store(String subject, String refreshToken, Instant loginStartedAt) {
		if (refreshToken == null || refreshToken.isBlank()) throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		String subjectKey = cipher.subjectKey(subject);
		if (authorizations.saveVerified(subjectKey, cipher.encrypt(subjectKey, refreshToken), clock.statementTime(), loginStartedAt) != 1) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void requireUsable(String subject) {
		authorizations.lockUsable(cipher.subjectKey(subject))
				.orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void requestRevocation(long userId, Instant now) {
		authorizations.requestForUser(userId, now);
	}
}
