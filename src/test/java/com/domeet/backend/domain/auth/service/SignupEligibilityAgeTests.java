package com.domeet.backend.domain.auth.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignupEligibilityAgeTests {

	@Test
	void usesKoreanNewYearAndIgnoresBirthdayWithinTheBirthYear() {
		Instant before = Instant.parse("2025-12-31T14:59:59Z");
		Instant newYear = Instant.parse("2025-12-31T15:00:00Z");
		assertEquals(ErrorCode.SIGNUP_AGE_NOT_ELIGIBLE, assertThrows(CustomException.class,
				() -> IdentityVerificationService.eligibleBirthYear("2007-12-31", before)).getErrorCode());
		assertEquals((short) 2007, IdentityVerificationService.eligibleBirthYear("2007-12-31", newYear));
	}

	@Test
	void rejectsInvalidOrMissingBirthDate() {
		Instant now = Instant.parse("2026-12-01T00:00:00Z");
		for (String value : new String[] {null, "2000-02-30", "2026-12-02"}) {
			assertEquals(ErrorCode.IDENTITY_BIRTH_DATE_INVALID, assertThrows(CustomException.class,
					() -> IdentityVerificationService.eligibleBirthYear(value, now)).getErrorCode());
		}
	}
}
