package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;

public record OAuthUserInfo(SocialProvider provider, String providerUserId, String nonce, String refreshToken) {
	public OAuthUserInfo(SocialProvider provider, String providerUserId, String nonce) {
		this(provider, providerUserId, nonce, null);
	}
	public OAuthUserInfo(SocialProvider provider, String providerUserId) {
		this(provider, providerUserId, null);
	}

	@Override
	public String toString() {
		return "OAuthUserInfo[provider=" + provider + "]";
	}
}
