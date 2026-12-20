package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class GoogleOAuthClient implements OAuthClient {

	private static final String JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";
	private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

	private final String clientId;
	private final NimbusJwtDecoder decoder;

	@Autowired
	public GoogleOAuthClient(@Value("${DOMEET_GOOGLE_CLIENT_ID:}") String clientId) {
		this(clientId, NimbusJwtDecoder.withJwkSetUri(JWK_SET_URI).build());
	}

	GoogleOAuthClient(String clientId, NimbusJwtDecoder decoder) {
		this.clientId = clientId;
		this.decoder = decoder;

		JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
		timestamps.setAllowEmptyExpiryClaim(false);
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(timestamps, this::validateClaims)));
	}

	@Override
	public SocialProvider getProvider() {
		return SocialProvider.GOOGLE;
	}

	@Override
	public boolean isConfigured() {
		return StringUtils.hasText(clientId);
	}

	@Override
	public OAuthUserInfo authenticate(String idToken) {
		if (!isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		try {
			Jwt token = decoder.decode(idToken);
			return new OAuthUserInfo(getProvider(), token.getSubject(), token.getClaimAsString("nonce"));
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN, exception);
		} catch (JwtException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
	}

	private OAuth2TokenValidatorResult validateClaims(Jwt jwt) {
		String issuer = jwt.getClaimAsString("iss");
		List<String> audience = jwt.getAudience();
		if (issuer != null && ISSUERS.contains(issuer) && isConfigured()
				&& audience != null && audience.contains(clientId) && StringUtils.hasText(jwt.getSubject())) {
			return OAuth2TokenValidatorResult.success();
		}
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
	}
}
