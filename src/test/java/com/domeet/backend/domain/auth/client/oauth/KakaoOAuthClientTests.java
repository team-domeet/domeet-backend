package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KakaoOAuthClientTests {
	@Test
	void requiresTrustedSignatureIssuerAudienceExpiryAndNonce() throws Exception {
		var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
		var wrongKeys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
		var verifier = new KakaoOAuthClient("app-key",
				NimbusJwtDecoder.withPublicKey((RSAPublicKey) keys.getPublic()).build());
		var key = (RSAPrivateKey) keys.getPrivate();
		String issuer = "https://kauth.kakao.com";
		String nonce = "a".repeat(43);
		Instant validExpiry = Instant.now().plusSeconds(60);
		assertEquals(nonce, verifier.authenticate(token(key, issuer, "app-key", validExpiry, nonce)).nonce());
		var invalid = java.util.List.of(
				token((RSAPrivateKey) wrongKeys.getPrivate(), issuer, "app-key", validExpiry, nonce),
				token(key, "https://example.com", "app-key", validExpiry, nonce),
				token(key, issuer, "wrong-key", validExpiry, nonce),
				token(key, issuer, "app-key", Instant.now().minusSeconds(1), nonce),
				token(key, issuer, "app-key", validExpiry, null));
		for (String value : invalid) {
			assertEquals(ErrorCode.INVALID_SOCIAL_TOKEN,
					assertThrows(CustomException.class, () -> verifier.authenticate(value)).getErrorCode());
		}
	}

	private String token(RSAPrivateKey keys, String issuer, String audience, Instant expiresAt, String nonce) throws Exception {
		var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("kakao-user")
				.expirationTime(Date.from(expiresAt)).claim("nonce", nonce).build();
		var token = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
		token.sign(new RSASSASigner(keys));
		return token.serialize();
	}
}
