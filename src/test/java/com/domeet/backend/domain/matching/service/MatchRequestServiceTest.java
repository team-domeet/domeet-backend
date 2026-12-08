package com.domeet.backend.domain.matching.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MatchRequestServiceTest {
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
}
