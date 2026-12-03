package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.entity.UserSession;
import com.domeet.backend.domain.auth.repository.UserSessionRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginSessionService {

	private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(30);
	private static final Duration SESSION_LIFETIME = Duration.ofDays(30);
	private static final JWSHeader ACCESS_HEADER = new JWSHeader.Builder(JWSAlgorithm.HS256)
			.type(new JOSEObjectType("at+jwt"))
			.build();

	private final SecureRandom random = new SecureRandom();
	private final UserRepository users;
	private final UserSessionRepository sessions;
	private final DatabaseClock clock;
	private final byte[] signingKey;

	public LoginSessionService(UserRepository users, UserSessionRepository sessions, DatabaseClock clock,
			@Value("${DOMEET_ACCESS_TOKEN_SECRET:}") String encodedKey) {
		this.users = users;
		this.sessions = sessions;
		this.clock = clock;
		try {
			signingKey = Base64.getDecoder().decode(encodedKey);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("DOMEET_ACCESS_TOKEN_SECRET must be Base64 encoded");
		}
		if (signingKey.length > 0 && signingKey.length < 32) {
			throw new IllegalArgumentException("DOMEET_ACCESS_TOKEN_SECRET must contain at least 32 decoded bytes");
		}
	}

	@Transactional
	public IssuedSession issue(long userId) {
		if (signingKey.length == 0) {
			throw new JwtEncodingException("Access token signing key is not configured");
		}
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED));
		Instant now = clock.statementTime();
		UUID sessionId = UUID.randomUUID();

		byte[] secret = new byte[32];
		random.nextBytes(secret);
		String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
		String accessToken = signAccessToken(userId, sessionId, now.truncatedTo(ChronoUnit.SECONDS));
		sessions.save(new UserSession(sessionId, userId, hashRefreshToken(refreshToken), now, now.plus(SESSION_LIFETIME)));
		return new IssuedSession(accessToken, refreshToken, ACCESS_LIFETIME.toSeconds());
	}

	private String signAccessToken(long userId, UUID sessionId, Instant now) {
		var claims = new JWTClaimsSet.Builder()
				.issuer("domeet")
				.audience("domeet-api")
				.subject(Long.toString(userId))
				.claim("sid", sessionId.toString())
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plus(ACCESS_LIFETIME)))
				.build();
		var token = new SignedJWT(ACCESS_HEADER, claims);
		try {
			token.sign(new MACSigner(signingKey));
			return token.serialize();
		} catch (JOSEException exception) {
			throw new JwtEncodingException("Could not sign access token", exception);
		}
	}

	private String hashRefreshToken(String token) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
			return HexFormat.of().formatHex(hash);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	public record IssuedSession(String accessToken, String refreshToken, long accessTokenExpiresIn) {
		@Override
		public String toString() {
			return "IssuedSession[accessTokenExpiresIn=" + accessTokenExpiresIn + "]";
		}
	}
}
