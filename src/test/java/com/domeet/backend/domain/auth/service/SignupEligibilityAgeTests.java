package com.domeet.backend.domain.auth.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignupEligibilityAgeTests {

	@Test
	void acceptsFromMidnightInKoreaOnNineteenthBirthday() {
		assertAgeBoundary("2007-12-31", "2026-12-30T15:00:00Z", (short) 2007);
	}

	@Test
	void acceptsLeapDayBirthOnMarchFirstInNonLeapYear() {
		assertAgeBoundary("2008-02-29", "2027-02-28T15:00:00Z", (short) 2008);
	}

	private void assertAgeBoundary(String birthDate, String cutoff, short expectedYear) {
		Instant eligibleAt = Instant.parse(cutoff);
		assertEquals(ErrorCode.SIGNUP_AGE_NOT_ELIGIBLE, assertThrows(CustomException.class,
				() -> IdentityVerificationService.eligibleBirthYear(birthDate, eligibleAt.minusNanos(1))).getErrorCode());
		assertEquals(expectedYear, IdentityVerificationService.eligibleBirthYear(birthDate, eligibleAt));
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
