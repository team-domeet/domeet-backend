package com.domeet.backend.domain.terms.service;

import com.domeet.backend.domain.terms.dto.TermsRequest.Item;
import com.domeet.backend.domain.terms.dto.TermsResponse.ValidatedConsent;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermsServiceTests {

	private final TermsService service = new TermsService();
	private static final Item SERVICE = new Item("service", "draft-1");
	private static final Item PRIVACY = new Item("privacy", "draft-1");

	@ParameterizedTest
	@MethodSource("validConsents")
	void acceptsEachRequiredVersionOnceRegardlessOfOrder(List<Item> consents) {
		assertEquals(new ValidatedConsent("draft-1", "draft-1"), service.validateConsents(consents).orElseThrow());
	}

	static Stream<Arguments> validConsents() {
		return Stream.of(Arguments.of(List.of(SERVICE, PRIVACY)), Arguments.of(List.of(PRIVACY, SERVICE)));
	}

	@ParameterizedTest
	@MethodSource("invalidConsents")
	void rejectsMissingDuplicateUnknownAndIncorrectVersions(List<Item> consents) {
		assertTrue(service.validateConsents(consents).isEmpty());
	}

	static Stream<Arguments> invalidConsents() {
		return Stream.of(
				Arguments.of((Object) null),
				Arguments.of(List.of()),
				Arguments.of(List.of(SERVICE)),
				Arguments.of(List.of(SERVICE, SERVICE)),
				Arguments.of(List.of(SERVICE, new Item("privacy", "stale"))),
				Arguments.of(List.of(SERVICE, new Item("unknown", "draft-1"))),
				Arguments.of(Arrays.asList(SERVICE, null)),
				Arguments.of(List.of(SERVICE, PRIVACY, new Item("extra", "draft-1"))));
	}
}
