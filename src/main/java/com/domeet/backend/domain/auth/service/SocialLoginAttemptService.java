package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.entity.SocialLoginAttempt;
import com.domeet.backend.domain.auth.entity.SocialLoginAttempt.Purpose;
import java.util.HexFormat;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SocialLoginAttemptRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SocialLoginAttemptService {
	private static final int EXPIRY_SECONDS = 300;
	private final SecureRandom random = new SecureRandom();
	private final SocialLoginAttemptRepository attempts;
	private final DatabaseClock clock;
	private final boolean enabled;

	public SocialLoginAttemptService(SocialLoginAttemptRepository attempts, DatabaseClock clock,
			@Value("${domeet.auth.social-login-attempts-enabled:false}") boolean enabled) {
		this.attempts = attempts;
		this.clock = clock;
		this.enabled = enabled;
	}

	@Transactional
	public Issued issue(SocialProvider provider) {
		if (provider != SocialProvider.KAKAO && provider != SocialProvider.APPLE) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		return issue(provider, Purpose.LOGIN, null);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public Issued issueLink(SocialProvider provider, Purpose purpose, UUID sessionId) {
		if (purpose == Purpose.LOGIN || sessionId == null || (provider != SocialProvider.GOOGLE && provider != SocialProvider.KAKAO)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		return issue(provider, purpose, sessionId);
	}

	private Issued issue(SocialProvider provider, Purpose purpose, UUID sessionId) {
		if (!enabled) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String nonce = provider == SocialProvider.GOOGLE ? HexFormat.of().formatHex(bytes)
				: Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		UUID id = UUID.randomUUID();
		var now = clock.statementTime();
		attempts.save(new SocialLoginAttempt(id, provider, hash(nonce), now, now.plusSeconds(EXPIRY_SECONDS), purpose, sessionId));
		return new Issued(id, nonce, EXPIRY_SECONDS);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void consume(UUID id, SocialProvider provider, String verifiedNonce) {
		consumeLink(id, provider, verifiedNonce, Purpose.LOGIN, null);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void consumeLink(UUID id, SocialProvider provider, String verifiedNonce, Purpose purpose, UUID sessionId) {
		if (!enabled) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		if (id == null || verifiedNonce == null) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
		}
		var attempt = attempts.lockById(id).orElseThrow(() -> new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN));
		if (!attempt.consume(provider, hash(verifiedNonce), clock.statementTime(), purpose, sessionId)) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
		}
	}

	private byte[] hash(String nonce) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

	public record Issued(UUID attemptId, String nonce, int expiresIn) {
		@Override
		public String toString() {
			return "Issued[expiresIn=" + expiresIn + "]";
		}
	}
}
