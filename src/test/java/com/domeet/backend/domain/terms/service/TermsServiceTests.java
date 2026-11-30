package com.domeet.backend.domain.terms.service;

import com.domeet.backend.domain.terms.service.TermsService.Term;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermsServiceTests {

	private final TermsService service = new TermsService(true);
	private static final Term SERVICE = new Term("service", "draft-1");
	private static final Term PRIVACY = new Term("privacy", "draft-1");

	@ParameterizedTest
	@MethodSource("validConsents")
	void acceptsEachRequiredVersionOnceRegardlessOfOrder(List<Term> consents) {
		assertEquals(Map.of("service", "draft-1", "privacy", "draft-1"), service.validateConsents(consents).orElseThrow());
	}

	static Stream<Arguments> validConsents() {
		return Stream.of(Arguments.of(List.of(SERVICE, PRIVACY)), Arguments.of(List.of(PRIVACY, SERVICE)));
	}

	@ParameterizedTest
	@MethodSource("invalidConsents")
	void rejectsMissingDuplicateUnknownAndIncorrectVersions(List<Term> consents) {
		assertTrue(service.validateConsents(consents).isEmpty());
	}

	static Stream<Arguments> invalidConsents() {
		return Stream.of(
				Arguments.of((Object) null),
				Arguments.of(List.of()),
				Arguments.of(List.of(SERVICE)),
				Arguments.of(List.of(SERVICE, SERVICE)),
				Arguments.of(List.of(SERVICE, new Term("privacy", "stale"))),
				Arguments.of(List.of(SERVICE, new Term("unknown", "draft-1"))),
				Arguments.of(Arrays.asList(SERVICE, null)),
				Arguments.of(List.of(SERVICE, PRIVACY, new Term("extra", "draft-1"))));
	}
}
