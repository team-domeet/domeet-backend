package com.domeet.backend.domain.notification.client;

import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class FcmPushClient {
	private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
	private static final long MAX_ANDROID_TTL_SECONDS = 300;
	private final String projectId;
	private final RestClient client;
	private final TokenSource tokenSource;

	@Autowired
	public FcmPushClient(@Value("${domeet.notification.fcm-project-id:}") String projectId,
			@Value("${domeet.notification.fcm-enabled:false}") boolean enabled) {
		this(projectId, defaultClient(), new ApplicationDefaultTokenSource());
		if (enabled && !projectId.matches("[a-z0-9-]+")) {
			throw new IllegalArgumentException("FCM project ID is required when FCM is enabled");
		}
	}

	FcmPushClient(String projectId, RestClient client, TokenSource tokenSource) {
		this.projectId = projectId;
		this.client = client;
		this.tokenSource = tokenSource;
	}

	public Result send(String token, long notificationId, String title, String body, long remainingSeconds) {
		var notice = Map.of("title", title, "body", body);
		var android = Map.of("ttl", Math.min(remainingSeconds, MAX_ANDROID_TTL_SECONDS) + "s", "notification",
				Map.of("channel_id", "chat-messages", "tag", "domeet-notification-" + notificationId));
		var message = Map.of("token", token, "notification", notice, "android", android,
				"data", Map.of("destination", "notification_inbox"));
		try {
			client.post().uri("/v1/projects/{project}/messages:send", projectId)
					.contentType(MediaType.APPLICATION_JSON)
					.headers(headers -> headers.setBearerAuth(tokenSource.get()))
					.body(Map.of("message", message)).retrieve().toBodilessEntity();
			return new Result(Outcome.SENT, Duration.ZERO);
		} catch (RestClientResponseException exception) {
			int status = exception.getStatusCode().value();
			if (status == 404 && isUnregistered(exception.getResponseBodyAsString())) {
				return new Result(Outcome.UNREGISTERED, Duration.ZERO);
			}
			if (status == 429 || status >= 500) {
				return new Result(Outcome.RETRY, retryAfter(exception.getResponseHeaders()));
			}
			return new Result(Outcome.REJECTED, Duration.ZERO);
		} catch (RestClientException | java.io.UncheckedIOException exception) {
			return new Result(Outcome.RETRY, Duration.ZERO);
		}
	}

	private static boolean isUnregistered(String body) {
		if (body.isBlank()) return false;
		try {
			for (var detail : JsonMapper.shared().readTree(body).path("error").path("details")) {
				if ("type.googleapis.com/google.firebase.fcm.v1.FcmError".equals(detail.path("@type").asString())
						&& "UNREGISTERED".equals(detail.path("errorCode").asString())) {
					return true;
				}
			}
		} catch (JacksonException exception) {
			return false;
		}
		return false;
	}

	private static Duration retryAfter(HttpHeaders headers) {
		String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
		if (value == null) return Duration.ZERO;
		try {
			return Duration.ofSeconds(Math.max(0, Long.parseLong(value)));
		} catch (NumberFormatException exception) {
			try {
				return Duration.between(java.time.Instant.now(),
						ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
			} catch (DateTimeParseException invalidDate) {
				return Duration.ZERO;
			}
		}
	}

	private static RestClient defaultClient() {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(10));
		return RestClient.builder().baseUrl("https://fcm.googleapis.com").requestFactory(factory).build();
	}

	public enum Outcome { SENT, UNREGISTERED, RETRY, REJECTED }

	public record Result(Outcome outcome, Duration retryAfter) {
	}

	@FunctionalInterface
	interface TokenSource {
		String get();
	}

	private static class ApplicationDefaultTokenSource implements TokenSource {
		private GoogleCredentials credentials;

		@Override
		public synchronized String get() {
			try {
				if (credentials == null) {
					credentials = GoogleCredentials.getApplicationDefault().createScoped(SCOPE);
				}
				credentials.refreshIfExpired();
				return credentials.getAccessToken().getTokenValue();
			} catch (IOException exception) {
				throw new java.io.UncheckedIOException(exception);
			}
		}
	}
}
