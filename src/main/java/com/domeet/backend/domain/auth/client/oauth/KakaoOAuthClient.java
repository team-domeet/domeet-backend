package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.util.StringUtils;

@Component
public class KakaoOAuthClient implements OAuthClient {
	private static final String ISSUER = "https://kauth.kakao.com";
	private final String clientId;
	private final NimbusJwtDecoder decoder;

	@Autowired
	public KakaoOAuthClient(@Value("${DOMEET_KAKAO_CLIENT_ID:}") String clientId) {
		this(clientId, NimbusJwtDecoder.withJwkSetUri(ISSUER + "/.well-known/jwks.json")
				.jwsAlgorithm(SignatureAlgorithm.RS256).build());
	}

	KakaoOAuthClient(String clientId, NimbusJwtDecoder decoder) {
		this.clientId = clientId;
		this.decoder = decoder;
		var timestamps = new JwtTimestampValidator(Duration.ZERO);
		timestamps.setAllowEmptyExpiryClaim(false);
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
				List.of(new JwtIssuerValidator(ISSUER), timestamps, this::validateClaims)));
	}

	@Override
	public SocialProvider getProvider() {
		return SocialProvider.KAKAO;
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

	private OAuth2TokenValidatorResult validateClaims(Jwt token) {
		String subject = token.getSubject();
		String nonce = token.getClaimAsString("nonce");
		if (token.getAudience() != null && token.getAudience().contains(clientId)
				&& StringUtils.hasText(subject) && subject.length() <= 255
				&& nonce != null && nonce.matches("[A-Za-z0-9_-]{43}")) {
			return OAuth2TokenValidatorResult.success();
		}
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
	}
}
