package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;

public interface OAuthClient {

	SocialProvider getProvider();

	boolean isConfigured();

	OAuthUserInfo authenticate(String idToken);

	default OAuthUserInfo authenticate(String idToken, String authorizationCode) {
		return authenticate(idToken);
	}
}
