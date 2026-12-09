package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository.LinkedUser;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.Result;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.State;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialLoginUserLookupTests {

	private final SocialAccountRepository repository = mock(SocialAccountRepository.class);
	private final SocialLoginUserLookup lookup = new SocialLoginUserLookup(repository);

	@ParameterizedTest
	@CsvSource({
			"ACTIVE, EXISTING_USER",
			"PENDING, SIGNUP_INCOMPLETE",
			"WITHDRAWN, WITHDRAWN_USER"
	})
	void classifiesLinkedUser(UserStatus status, State expectedState) {
		when(repository.findLinkedUser(SocialProvider.GOOGLE, "google-subject"))
				.thenReturn(Optional.of(new LinkedUser(42L, status)));

		assertEquals(new Result(expectedState, 42L), lookup.findUser(SocialProvider.GOOGLE, "google-subject"));
	}

	@Test
	void identifiesUnlinkedSocialAccount() {
		when(repository.findLinkedUser(SocialProvider.GOOGLE, "google-subject")).thenReturn(Optional.empty());

		assertEquals(new Result(State.NO_LINKED_USER, null), lookup.findUser(SocialProvider.GOOGLE, "google-subject"));
	}
}
