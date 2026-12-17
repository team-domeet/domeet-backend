package com.domeet.backend.domain.notification.client;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FcmPushClientTests {
	private final RestClient.Builder builder = RestClient.builder().baseUrl("https://fcm.example.test");
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final FcmPushClient client = new FcmPushClient("test-project", builder.build(), () -> "fake-access-token");
	private static final String PATH = "https://fcm.example.test/v1/projects/test-project/messages:send";

	@Test
	void sendsOnlyTheDeviceMessageAndUsesAStableAndroidTag() {
		server.expect(requestTo(PATH)).andExpect(header("Authorization", "Bearer fake-access-token"))
				.andExpect(jsonPath("$.message.token").value("test-device"))
				.andExpect(jsonPath("$.message.data.destination").value("notification_inbox"))
				.andExpect(jsonPath("$.message.android.ttl").value("300s"))
				.andExpect(jsonPath("$.message.android.notification.channel_id").value("chat-messages"))
				.andExpect(jsonPath("$.message.android.notification.tag").value("domeet-notification-42"))
				.andRespond(withSuccess());

		assertEquals(FcmPushClient.Outcome.SENT, client.send("test-device", 42, "title", "notice", 900).outcome());
		server.verify();
	}

	@Test
	void limitsOfflineStorageToTheRemainingLifetime() {
		server.expect(requestTo(PATH)).andExpect(jsonPath("$.message.android.ttl").value("12s"))
				.andRespond(withSuccess());
		server.expect(requestTo(PATH)).andExpect(jsonPath("$.message.android.ttl").value("0s"))
				.andRespond(withSuccess());

		assertEquals(FcmPushClient.Outcome.SENT, client.send("test-device", 42, "title", "notice", 12).outcome());
		assertEquals(FcmPushClient.Outcome.SENT, client.send("test-device", 42, "title", "notice", 0).outcome());
		server.verify();
	}

	@Test
	void returnsTheRetryAfterDelayForRateLimits() {
		server.expect(requestTo(PATH)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, "120"));
		var result = client.send("test-device", 42, "title", "notice", 900);
		assertEquals(FcmPushClient.Outcome.RETRY, result.outcome());
		assertEquals(Duration.ofMinutes(2), result.retryAfter());
		server.verify();
	}

	@Test
	void onlyExplicitFcmUnregisteredErrorsInvalidateTheDevice() {
		server.expect(requestTo(PATH)).andRespond(withStatus(HttpStatus.NOT_FOUND)
				.contentType(MediaType.APPLICATION_JSON).body("""
					{"error":{"details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"UNREGISTERED"}]}}
					"""));
		server.expect(requestTo(PATH)).andRespond(withStatus(HttpStatus.NOT_FOUND));

		assertEquals(FcmPushClient.Outcome.UNREGISTERED, client.send("test-device", 42, "title", "notice", 900).outcome());
		assertEquals(FcmPushClient.Outcome.REJECTED, client.send("test-device", 42, "title", "notice", 900).outcome());
		server.verify();
	}
}
