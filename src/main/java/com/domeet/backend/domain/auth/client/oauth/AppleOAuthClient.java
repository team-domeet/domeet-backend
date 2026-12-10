package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;

@Component
public class AppleOAuthClient implements OAuthClient {
	private static final String ISSUER = "https://appleid.apple.com";
	private final String clientId;
	private final String clientSecret;
	private final NimbusJwtDecoder decoder;
	private final RestClient client;

	@Autowired
	public AppleOAuthClient(@Value("${DOMEET_APPLE_CLIENT_ID:}") String clientId,
			@Value("${DOMEET_APPLE_CLIENT_SECRET:}") String clientSecret) {
		this(clientId, clientSecret, NimbusJwtDecoder.withJwkSetUri(ISSUER + "/auth/keys")
				.jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(new org.springframework.web.client.RestTemplate(requestFactory()))
				.build(), RestClient.builder().requestFactory(requestFactory()).baseUrl(ISSUER));
	}

	AppleOAuthClient(String clientId, String clientSecret, NimbusJwtDecoder decoder, RestClient.Builder builder) {
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.decoder = decoder;
		this.client = builder.build();
		var timestamps = new JwtTimestampValidator(Duration.ZERO);
		timestamps.setAllowEmptyExpiryClaim(false);
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
				List.of(new JwtIssuerValidator(ISSUER), timestamps, this::validateClaims)));
	}

	private static JdkClientHttpRequestFactory requestFactory() {
		var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build());
		factory.setReadTimeout(Duration.ofSeconds(6));
		return factory;
	}

	@Override
	public SocialProvider getProvider() {
		return SocialProvider.APPLE;
	}

	@Override
	public boolean isConfigured() {
		return StringUtils.hasText(clientId) && StringUtils.hasText(clientSecret);
	}

	@Override
	public OAuthUserInfo authenticate(String idToken) {
		throw new CustomException(ErrorCode.INVALID_REQUEST);
	}

	@Override
	public OAuthUserInfo authenticate(String idToken, String authorizationCode) {
		if (!isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		if (!StringUtils.hasText(authorizationCode)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		try {
			Jwt incoming = decoder.decode(idToken);
			String nonce = incoming.getClaimAsString("nonce");
			if (nonce == null || !nonce.matches("[A-Za-z0-9_-]{43}")) {
				throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
			}
			Jwt exchanged = decoder.decode(exchange(authorizationCode));
			String exchangedNonce = exchanged.getClaimAsString("nonce");
			if (!incoming.getSubject().equals(exchanged.getSubject())
					|| (exchangedNonce != null && !nonce.equals(exchangedNonce))) {
				throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
			}
			return new OAuthUserInfo(getProvider(), incoming.getSubject(), nonce);
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
		} catch (JwtException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
	}

	private String exchange(String code) {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("grant_type", "authorization_code");
		form.add("client_id", clientId);
		form.add("client_secret", clientSecret);
		form.add("code", code);
		try {
			JsonNode result = client.post().uri("/auth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
					.body(form).retrieve().body(JsonNode.class);
			String token = result == null ? null : result.path("id_token").asString(null);
			if (!StringUtils.hasText(token)) {
				throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
			}
			return token;
		} catch (RestClientResponseException exception) {
			throw new CustomException(isInvalidGrant(exception)
					? ErrorCode.INVALID_SOCIAL_TOKEN : ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		} catch (RestClientException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
	}

	private boolean isInvalidGrant(RestClientResponseException exception) {
		if (exception.getStatusCode().value() != 400) {
			return false;
		}
		try {
			return "invalid_grant".equals(JsonMapper.shared().readTree(exception.getResponseBodyAsString()).path("error").asString());
		} catch (JacksonException invalidResponse) {
			return false;
		}
	}

	private OAuth2TokenValidatorResult validateClaims(Jwt token) {
		String subject = token.getSubject();
		if (token.getAudience() != null && token.getAudience().contains(clientId)
				&& StringUtils.hasText(subject) && subject.length() <= 255) {
			return OAuth2TokenValidatorResult.success();
		}
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
	}
}
