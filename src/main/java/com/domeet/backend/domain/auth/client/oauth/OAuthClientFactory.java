package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class OAuthClientFactory {

	private final Map<SocialProvider, OAuthClient> clients = new EnumMap<>(SocialProvider.class);

	public OAuthClientFactory(List<OAuthClient> clients) {
		for (OAuthClient client : clients) {
			if (this.clients.putIfAbsent(client.getProvider(), client) != null) {
				throw new IllegalStateException("Duplicate OAuth provider: " + client.getProvider());
			}
		}
	}

	public OAuthClient getClient(SocialProvider provider) {
		OAuthClient client = clients.get(provider);
		if (client == null) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
		}
		return client;
	}
}
