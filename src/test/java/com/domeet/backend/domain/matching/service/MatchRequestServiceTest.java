package com.domeet.backend.domain.matching.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MatchRequestServiceTest {
	@ParameterizedTest
	@CsvSource({"2,1", "3,2", "4,2", "5,3", "6,3"})
	void requiredApprovalsUsesCeilingForEachGroupSize(long eligibleVoters, long requiredApprovals) {
		assertEquals(requiredApprovals, MatchRequestService.requiredApprovals(eligibleVoters));
	}

	@Test
	void rejectsWhenNoCurrentGroupIsSelectedEvenIfUserHasMultipleGroups() {
		CustomException exception = assertThrows(CustomException.class,
				() -> MatchRequestService.resolveRequesterGroupId(OptionalLong.empty(), List.of(10L, 20L)));
		assertEquals(ErrorCode.MATCH_REQUEST_GROUP_NOT_AVAILABLE, exception.getErrorCode());
	}

	@Test
	void rejectsSelectionThatIsNotAnActiveMembership() {
		CustomException exception = assertThrows(CustomException.class,
				() -> MatchRequestService.resolveRequesterGroupId(OptionalLong.of(30), List.of(10L, 20L)));
		assertEquals(ErrorCode.MATCH_REQUEST_GROUP_NOT_AVAILABLE, exception.getErrorCode());
	}

	@Test
	void roundsPositiveRemainingTimeUpToWholeSeconds() {
		Instant now = Instant.parse("2026-12-09T00:00:00Z");

		assertEquals(2, MatchRequestService.remainingSeconds(now, now.plusMillis(1_200)));
		assertEquals(1, MatchRequestService.remainingSeconds(now, now.plusSeconds(1)));
		assertEquals(0, MatchRequestService.remainingSeconds(now, now));
		assertEquals(0, MatchRequestService.remainingSeconds(now, now.minusMillis(1)));
	}
}
