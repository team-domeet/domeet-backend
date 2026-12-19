package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AppleOAuthClientTests {
	private static final String ISSUER = "https://appleid.apple.com";
	private static final String CLIENT_ID = "app.domeet.fixture";
	private static final String NONCE = "x".repeat(43);
	private static KeyPair keys;
	private MockRestServiceServer server;
	private AppleOAuthClient client;

	@BeforeAll
	static void generateKeys() throws Exception {
		keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
	}

	@BeforeEach
	void configureClient() {
		var builder = RestClient.builder().baseUrl(ISSUER);
		server = MockRestServiceServer.bindTo(builder).build();
		client = new AppleOAuthClient(CLIENT_ID, "fixture-client-secret",
				NimbusJwtDecoder.withPublicKey((RSAPublicKey) keys.getPublic()).build(), builder);
	}

	@Test
	void verifiesTokensAndExchangesTheNativeAuthorizationCode() throws Exception {
		server.expect(requestTo(ISSUER + "/auth/token")).andExpect(method(HttpMethod.POST))
				.andExpect(content().string("grant_type=authorization_code&client_id=app.domeet.fixture"
						+ "&client_secret=fixture-client-secret&code=fixture-code"))
				.andRespond(withSuccess("{\"id_token\":\"" + token("member", CLIENT_ID, null) + "\",\"refresh_token\":\"fixture-refresh\"}", MediaType.APPLICATION_JSON));

		var verified = client.authenticate(token("member", CLIENT_ID, NONCE), "fixture-code");
		assertEquals(new OAuthUserInfo(SocialProvider.APPLE, "member", NONCE, "fixture-refresh"), verified);
		server.verify();
	}

	@Test
	void rejectsAnotherSubjectFromTheExchange() throws Exception {
		server.expect(requestTo(ISSUER + "/auth/token"))
				.andRespond(withSuccess("{\"id_token\":\"" + token("other-member", CLIENT_ID, NONCE) + "\",\"refresh_token\":\"fixture-refresh\"}", MediaType.APPLICATION_JSON));
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, token("member", CLIENT_ID, NONCE));
		server.verify();
	}

	@Test
	void rejectsAnotherNonceFromTheExchangeForTheSameSubject() throws Exception {
		server.expect(requestTo(ISSUER + "/auth/token"))
				.andRespond(withSuccess("{\"id_token\":\"" + token("member", CLIENT_ID, "y".repeat(43)) + "\",\"refresh_token\":\"fixture-refresh\"}",
						MediaType.APPLICATION_JSON));
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, token("member", CLIENT_ID, NONCE));
		server.verify();
	}

	@Test
	void rejectsAnInvalidGrantAndDistinguishesMisconfiguredCredentials() throws Exception {
		server.expect(requestTo(ISSUER + "/auth/token"))
				.andRespond(withBadRequest().body("{\"error\":\"invalid_grant\"}"));
		server.expect(requestTo(ISSUER + "/auth/token"))
				.andRespond(withBadRequest().body("{\"error\":\"invalid_client\"}"));
		String idToken = token("member", CLIENT_ID, NONCE);
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, idToken);
		assertError(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, idToken);
		server.verify();
	}

	@Test
	void rejectsAnIdTokenWithoutTheExpectedAudienceOrNonceBeforeExchange() throws Exception {
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, token("member", "other-app", NONCE));
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, token("member", CLIENT_ID, null));
		server.verify();
	}

	@Test
	void rejectsAnIdTokenSignedWithAnUntrustedKeyBeforeExchange() throws Exception {
		var untrustedKeys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
		assertError(ErrorCode.INVALID_SOCIAL_TOKEN, token("member", CLIENT_ID, NONCE, untrustedKeys));
		server.verify();
	}

	@Test
	void revokesRefreshTokenAndRejectsProviderFailureWithoutExposingCredentials() {
		server.expect(requestTo(ISSUER + "/auth/revoke")).andExpect(method(HttpMethod.POST))
				.andExpect(content().string("client_id=app.domeet.fixture&client_secret=fixture-client-secret&token=fixture-refresh&token_type_hint=refresh_token"))
				.andRespond(withSuccess());
		server.expect(requestTo(ISSUER + "/auth/revoke")).andRespond(withBadRequest());
		client.revoke("fixture-refresh");
		assertEquals(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE,
				assertThrows(CustomException.class, () -> client.revoke("fixture-refresh")).getErrorCode());
		server.verify();
	}

	private void assertError(ErrorCode code, String token) {
		assertEquals(code, assertThrows(CustomException.class, () -> client.authenticate(token, "fixture-code")).getErrorCode());
	}

	private String token(String subject, String audience, String nonce) throws Exception {
		return token(subject, audience, nonce, keys);
	}

	private String token(String subject, String audience, String nonce, KeyPair signingKeys) throws Exception {
		var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(audience).subject(subject)
				.expirationTime(Date.from(Instant.now().plusSeconds(60))).claim("nonce", nonce).build();
		var token = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
		token.sign(new RSASSASigner((RSAPrivateKey) signingKeys.getPrivate()));
		return token.serialize();
	}
}
