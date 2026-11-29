package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.portone.PortOneIdentityVerificationClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedGoogleToken;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class SignupIdentityVerificationService {

	private static final String ELIGIBLE_USER = """
			SELECT p.user_id
			FROM signup_progress p
			JOIN users u ON u.id = p.user_id
			JOIN social_accounts a ON a.user_id = u.id
			WHERE a.provider = 'GOOGLE' AND a.provider_user_id = :subject
			  AND u.status = 'PENDING' AND p.step = 'IDENTITY_VERIFICATION'
			  AND p.expires_at > statement_timestamp()
			""";

	private final JdbcClient jdbc;
	private final PortOneIdentityVerificationClient portOne;

	public SignupIdentityVerificationService(JdbcClient jdbc, PortOneIdentityVerificationClient portOne) {
		this.jdbc = jdbc;
		this.portOne = portOne;
	}

	public IdentityVerificationStart start(VerifiedGoogleToken token) {
		var channel = portOne.testChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		UUID id = UUID.randomUUID();
		return jdbc.sql("""
				INSERT INTO signup_identity_verification_attempts (id, user_id, created_at, expires_at)
				SELECT :id, eligible.user_id, statement_timestamp(),
				    LEAST(:tokenExpiry, statement_timestamp() + INTERVAL '15 minutes')
				FROM (%s) eligible
				WHERE :tokenExpiry > statement_timestamp()
				RETURNING expires_at
				""".formatted(ELIGIBLE_USER))
				.param("id", id)
				.param("subject", token.subject())
				.param("tokenExpiry", token.expiresAt().atOffset(ZoneOffset.UTC))
				.query((row, number) -> new IdentityVerificationStart(id, channel.storeId(), channel.channelKey(),
						row.getObject("expires_at", OffsetDateTime.class).toInstant()))
				.optional()
				.orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
	}

	public IdentityVerificationConfirm confirm(VerifiedGoogleToken token, UUID id) {
		Attempt attempt = getActiveAttempt(token, id);
		if (attempt.confirmed()) {
			return new IdentityVerificationConfirm("VERIFIED", attempt.birthDateAvailable(), attempt.ciAvailable());
		}

		portOne.testChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
		VerifiedFields fields = portOne.findVerifiedFields(id)
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_NOT_COMPLETED));
		int updated = jdbc.sql("""
				UPDATE signup_identity_verification_attempts
				SET confirmed_at = statement_timestamp(), birth_date_available = :birthDate, ci_available = :ci
				WHERE id = :id AND user_id IN (%s)
				  AND confirmed_at IS NULL AND expires_at > statement_timestamp()
				""".formatted(ELIGIBLE_USER))
				.param("id", id)
				.param("subject", token.subject())
				.param("birthDate", fields.birthDateAvailable())
				.param("ci", fields.ciAvailable())
				.update();
		if (updated == 1) {
			return new IdentityVerificationConfirm("VERIFIED", fields.birthDateAvailable(), fields.ciAvailable());
		}
		// A concurrent confirmation may have saved the result while PortOne was queried.
		Attempt current = getActiveAttempt(token, id);
		if (!current.confirmed()) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		return new IdentityVerificationConfirm("VERIFIED", current.birthDateAvailable(), current.ciAvailable());
	}

	private Attempt getActiveAttempt(VerifiedGoogleToken token, UUID id) {
		Optional<Attempt> attempt = jdbc.sql("""
				SELECT expires_at <= statement_timestamp() AS expired, confirmed_at IS NOT NULL AS confirmed,
				    birth_date_available, ci_available
				FROM signup_identity_verification_attempts
				WHERE id = :id AND user_id IN (%s)
				""".formatted(ELIGIBLE_USER))
				.param("id", id)
				.param("subject", token.subject())
				.query((row, number) -> new Attempt(row.getBoolean("expired"), row.getBoolean("confirmed"),
						row.getBoolean("birth_date_available"), row.getBoolean("ci_available")))
				.optional();
		Attempt result = attempt
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND));
		if (result.expired()) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED);
		}
		return result;
	}

	private record Attempt(boolean expired, boolean confirmed, boolean birthDateAvailable, boolean ciAvailable) {
	}
}
