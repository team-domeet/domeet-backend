package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.terms.dto.TermsResponse.ValidatedConsent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SignupProgressRepository {

	private final JdbcClient jdbc;

	public SignupProgressRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	// 사용자 생성 전 중복 요청을 PostgreSQL 트랜잭션 잠금으로 직렬화한다.
	public void lockGoogleSignup(String subject) {
		jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:account, 0))")
				.param("account", "signup:GOOGLE:" + subject)
				.query((row, rowNumber) -> true)
				.single();
	}

	public boolean hasRecordedConsent(long userId, ValidatedConsent consent) {
		return jdbc.sql("""
				SELECT EXISTS (
				    SELECT 1 FROM signup_progress
				    WHERE user_id = :userId AND step = 'IDENTITY_VERIFICATION'
				      AND expires_at > CURRENT_TIMESTAMP
				      AND draft_data -> 'terms' ->> 'service' = :service
				      AND draft_data -> 'terms' ->> 'privacy' = :privacy
				)
				""")
				.param("userId", userId)
				.param("service", consent.serviceVersion())
				.param("privacy", consent.privacyVersion())
				.query(Boolean.class).single();
	}

	// 정식 동의 이력 테이블이 생기기 전까지 기존 가입 진행 JSON 형식을 유지한다.
	public void createForIdentityVerification(long userId, ValidatedConsent consent) {
		jdbc.sql("""
				INSERT INTO signup_progress (user_id, step, draft_data, updated_at, expires_at)
				VALUES (:userId, 'IDENTITY_VERIFICATION',
				    jsonb_build_object('terms', jsonb_build_object('service', :service, 'privacy', :privacy),
				                       'termsAcceptedAt', CURRENT_TIMESTAMP),
				    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days')
				""")
				.param("userId", userId)
				.param("service", consent.serviceVersion())
				.param("privacy", consent.privacyVersion())
				.update();
	}
}
