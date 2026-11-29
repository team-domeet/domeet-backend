package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;

public record OAuthUserInfo(SocialProvider provider, String providerUserId) {
}
