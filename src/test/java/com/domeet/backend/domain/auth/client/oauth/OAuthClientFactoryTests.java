package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OAuthClientFactoryTests {

	@Test
	void selectsRegisteredProvider() {
		OAuthClient client = google();
		assertSame(client, new OAuthClientFactory(List.of(client)).getClient(SocialProvider.GOOGLE));
	}

	@ParameterizedTest
	@EnumSource(value = SocialProvider.class, names = {"KAKAO", "APPLE"})
	void unsupportedProvidersKeepNotImplementedError(SocialProvider provider) {
		var factory = new OAuthClientFactory(List.of(google()));
		assertEquals(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED,
				assertThrows(CustomException.class, () -> factory.getClient(provider)).getErrorCode());
	}

	@Test
	void rejectsDuplicateProviderRegistration() {
		assertThrows(IllegalStateException.class, () -> new OAuthClientFactory(List.of(google(), google())));
	}

	private OAuthClient google() {
		OAuthClient client = mock(OAuthClient.class);
		when(client.getProvider()).thenReturn(SocialProvider.GOOGLE);
		return client;
	}
}
