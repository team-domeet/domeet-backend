package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.admin.repository.UserSanctionRepository;
import com.domeet.backend.domain.auth.entity.UserSession;
import com.domeet.backend.domain.auth.repository.UserSessionRepository;
import com.domeet.backend.domain.notification.repository.UserPushTokenRepository;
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
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginSessionService {

	private static final String ACCESS_ISSUER = "domeet";
	private static final String ACCESS_AUDIENCE = "domeet-api";
	private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(30);
	private static final Duration SESSION_LIFETIME = Duration.ofDays(30);
	private static final JWSHeader ACCESS_HEADER = new JWSHeader.Builder(JWSAlgorithm.HS256)
			.type(new JOSEObjectType("at+jwt"))
			.build();

	private final SecureRandom random = new SecureRandom();
	private final UserRepository users;
	private final UserSessionRepository sessions;
	private final UserSanctionRepository sanctions;
	private final UserPushTokenRepository pushTokens;
	private final DatabaseClock clock;
	private final byte[] signingKey;

	public LoginSessionService(UserRepository users, UserSessionRepository sessions, DatabaseClock clock,
			UserSanctionRepository sanctions, UserPushTokenRepository pushTokens,
			@Value("${DOMEET_ACCESS_TOKEN_SECRET:}") String encodedKey) {
		this.users = users;
		this.sessions = sessions;
		this.sanctions = sanctions;
		this.pushTokens = pushTokens;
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
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED));
		Instant now = clock.statementTime();
		UUID sessionId = UUID.randomUUID();

		var issued = issueTokens(userId, sessionId, now);
		sessions.save(new UserSession(sessionId, userId, hashRefreshToken(issued.refreshToken()), now, now.plus(SESSION_LIFETIME)));
		return issued;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public IssuedSession refresh(String refreshToken) {
		String hash = hashRefreshToken(refreshToken);
		long userId = sessions.findOwnerByRefreshTokenHash(hash)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_REFRESH_TOKEN));
		// Acquire the account lock first, then recheck the hash under the session lock.
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_REFRESH_TOKEN));
		var session = sessions.lockByRefreshTokenHash(hash)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_REFRESH_TOKEN));
		Instant now = clock.statementTime();
		if (!session.isActive(now)) {
			throw new CustomException(ErrorCode.INVALID_REFRESH_TOKEN);
		}

		var issued = issueTokens(userId, session.getId(), now);
		session.rotateRefreshToken(hashRefreshToken(issued.refreshToken()), now, now.plus(SESSION_LIFETIME));
		return issued;
	}

	@Transactional(readOnly = true)
	public long requireActiveMember(String authorization) {
		return requireActiveMember(authorization, clock.statementTime());
	}

	@Transactional(readOnly = true)
	public long requireActiveMember(String authorization, Instant now) {
		long userId = requireMemberSession(authorization, now);
		sanctions.findActiveRestrictionType(userId, now).ifPresent(type -> {
			throw new CustomException("TEMP_RESTRICTION".equals(type) ? ErrorCode.ACCOUNT_TEMPORARILY_RESTRICTED
					: ErrorCode.ACCOUNT_SUSPENDED);
		});
		return userId;
	}

	@Transactional(readOnly = true)
	public long requireMemberSession(String authorization, Instant now) {
		return requireDeviceSession(authorization, now).userId();
	}

	@Transactional(readOnly = true)
	public MemberSession requireDeviceSession(String authorization, Instant now) {
		var access = verifyAccessToken(authorization, now);
		if (!sessions.existsActiveSession(access.sessionId(), access.userId(), now)) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
		}
		return new MemberSession(access.userId(), access.sessionId());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public MemberSession lockMemberSession(String authorization) {
		var access = verifyAccessToken(authorization, clock.statementTime());
		// Serialize device registration with token rotation, logout and account withdrawal.
		users.lockById(access.userId()).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		Instant now = clock.statementTime();
		if (!access.expiresAt().isAfter(now) || !sessions.existsActiveSession(access.sessionId(), access.userId(), now)) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
		}
		return new MemberSession(access.userId(), access.sessionId());
	}

	public record MemberSession(long userId, UUID sessionId) {
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void logout(String authorization) {
		var access = verifyAccessToken(authorization, clock.statementTime());
		// Match the refresh lock order so both operations serialize for this account.
		users.lockById(access.userId()).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		var session = sessions.findByIdAndUserId(access.sessionId(), access.userId())
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		Instant now = clock.statementTime();
		if (!access.expiresAt().isAfter(now) || session.isExpired(now)) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
		}
		session.revoke(now);
		pushTokens.deactivateSession(access.sessionId());
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void logoutAll(String authorization) {
		var access = verifyAccessToken(authorization, clock.statementTime());
		// Issue, refresh and logout serialize on the same member row.
		users.lockById(access.userId()).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		Instant now = clock.statementTime();
		if (!access.expiresAt().isAfter(now) || !sessions.existsActiveSession(access.sessionId(), access.userId(), now)) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
		}
		// The existence check does not load session entities into this transaction.
		sessions.revokeAllForUser(access.userId(), now);
		pushTokens.deactivateUser(access.userId());
	}

	private VerifiedAccess verifyAccessToken(String authorization, Instant now) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
		}
		if (signingKey.length == 0) {
			throw new JwtEncodingException("Access token signing key is not configured");
		}
		try {
			var token = SignedJWT.parse(authorization.substring(7));
			if (!ACCESS_HEADER.getAlgorithm().equals(token.getHeader().getAlgorithm())
					|| !ACCESS_HEADER.getType().equals(token.getHeader().getType())
					|| !token.verify(new MACVerifier(signingKey))) {
				throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
			}
			var claims = token.getJWTClaimsSet();
			Date expiration = claims.getExpirationTime();
			Date issuedAt = claims.getIssueTime();
			Date notBefore = claims.getNotBeforeTime();
			if (!ACCESS_ISSUER.equals(claims.getIssuer()) || !List.of(ACCESS_AUDIENCE).equals(claims.getAudience())
					|| expiration == null || !expiration.toInstant().isAfter(now)
					|| issuedAt == null || issuedAt.toInstant().isAfter(now)
					|| !issuedAt.toInstant().plus(ACCESS_LIFETIME).equals(expiration.toInstant())
					|| (notBefore != null && notBefore.toInstant().isAfter(now))
					|| claims.getSubject() == null || claims.getStringClaim("sid") == null) {
				throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
			}
			long userId = Long.parseLong(claims.getSubject());
			UUID sessionId = UUID.fromString(claims.getStringClaim("sid"));
			if (userId <= 0 || !sessionId.toString().equals(claims.getStringClaim("sid"))) {
				throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN);
			}
			return new VerifiedAccess(userId, sessionId, expiration.toInstant());
		} catch (ParseException | JOSEException | IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.INVALID_ACCESS_TOKEN, exception);
		}
	}

	private record VerifiedAccess(long userId, UUID sessionId, Instant expiresAt) {
	}

	private IssuedSession issueTokens(long userId, UUID sessionId, Instant now) {
		if (signingKey.length == 0) {
			throw new JwtEncodingException("Access token signing key is not configured");
		}
		byte[] secret = new byte[32];
		random.nextBytes(secret);
		String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
		String accessToken = signAccessToken(userId, sessionId, now.truncatedTo(ChronoUnit.SECONDS));
		return new IssuedSession(accessToken, refreshToken, ACCESS_LIFETIME.toSeconds());
	}

	private String signAccessToken(long userId, UUID sessionId, Instant now) {
		var claims = new JWTClaimsSet.Builder()
				.issuer(ACCESS_ISSUER)
				.audience(ACCESS_AUDIENCE)
				.subject(Long.toString(userId))
				.claim("sid", sessionId.toString())
				.jwtID(UUID.randomUUID().toString())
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
