package com.domeet.backend.domain.auth.client.portone;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class PortOneClientTests {

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final PortOneClient client =
			new PortOneClient("test-store", "test-channel", "fixture-secret", builder);
	private final UUID id = UUID.randomUUID();

	@Test
	void extractsBirthDateAndTreatsBlankCiAsMissing() {
		expectLookup().andRespond(withSuccess("""
				{"id":"%s","status":"VERIFIED","channel":{"type":"TEST","key":"test-channel"},
				 "verifiedCustomer":{"birthDate":"2000-01-01","ci":" "}}
				""".formatted(id), MediaType.APPLICATION_JSON));
		assertEquals(new PortOneResponse.VerifiedFields("2000-01-01", null),
				client.findVerifiedFields(id).orElseThrow());
		server.verify();
	}

	@Test
	void rejectsLiveChannelEvenForVerifiedResult() {
		expectLookup().andRespond(withSuccess("""
				{"id":"%s","status":"VERIFIED","channel":{"type":"LIVE","key":"test-channel"}}
				""".formatted(id), MediaType.APPLICATION_JSON));
		assertTrue(client.findVerifiedFields(id).isEmpty());
		server.verify();
	}

	@Test
	void rejectsDifferentTestChannel() {
		expectLookup().andRespond(withSuccess("""
				{"id":"%s","status":"VERIFIED","channel":{"type":"TEST","key":"another-channel"}}
				""".formatted(id), MediaType.APPLICATION_JSON));
		assertTrue(client.findVerifiedFields(id).isEmpty());
		server.verify();
	}

	@Test
	void treatsMissingResultAsIncomplete() {
		expectLookup().andRespond(withResourceNotFound());
		assertTrue(client.findVerifiedFields(id).isEmpty());
		server.verify();
	}

	@Test
	void sanitizesUpstreamFailure() {
		expectLookup().andRespond(withServerError().body("private provider details"));
		var error = assertThrows(CustomException.class,
				() -> client.findVerifiedFields(id));
		assertEquals(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, error.getErrorCode());
		assertEquals(null, error.getCause());
		server.verify();
	}

	@ParameterizedTest
	@CsvSource({"LIVE,test-channel,true", "TEST,test-channel,false", "LIVE,other-channel,false"})
	void liveConfigurationAcceptsOnlyMatchingVerifiedLiveChannel(String type, String key, boolean accepted) {
		var liveBuilder = RestClient.builder();
		var liveServer = MockRestServiceServer.bindTo(liveBuilder).build();
		var liveClient = new PortOneClient("test-store", "test-channel", "fixture-secret", PortOneClient.ChannelType.LIVE, liveBuilder);
		liveServer.expect(requestTo("https://api.portone.io/identity-verifications/" + id + "?storeId=test-store"))
				.andRespond(withSuccess("""
						{"id":"%s","status":"VERIFIED","channel":{"type":"%s","key":"%s"},
						 "verifiedCustomer":{"birthDate":"2000-01-01","ci":"fixture-ci"}}
						""".formatted(id, type, key), MediaType.APPLICATION_JSON));
		assertEquals(accepted, liveClient.findVerifiedFields(id).isPresent());
		liveServer.verify();
	}

	private org.springframework.test.web.client.ResponseActions expectLookup() {
		return server.expect(requestTo("https://api.portone.io/identity-verifications/" + id + "?storeId=test-store"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "PortOne fixture-secret"));
	}
}
