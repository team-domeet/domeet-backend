package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class KakaoUnlinkClient {
	private final String adminKey;
	private final RestClient client;

	@Autowired
	public KakaoUnlinkClient(@Value("${DOMEET_KAKAO_UNLINK_ADMIN_KEY:}") String adminKey) {
		this(adminKey, clientBuilder());
	}

	KakaoUnlinkClient(String adminKey, RestClient.Builder builder) {
		this.adminKey = adminKey.strip();
		this.client = builder.baseUrl("https://kapi.kakao.com").build();
	}

	private static RestClient.Builder clientBuilder() {
		var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(4)).build());
		factory.setReadTimeout(Duration.ofSeconds(6));
		return RestClient.builder().requestFactory(factory);
	}

	public void unlink(String subject) {
		if (adminKey.isEmpty() || !subject.matches("[1-9][0-9]{0,18}")) {
			throw new CustomException(ErrorCode.SOCIAL_UNLINK_UNAVAILABLE);
		}
		var form = new LinkedMultiValueMap<String, String>();
		form.add("target_id_type", "user_id");
		form.add("target_id", subject);
		try {
			JsonNode result = client.post().uri("/v1/user/unlink")
					.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + adminKey)
					.contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
					.retrieve().body(JsonNode.class);
			if (result == null || !subject.equals(result.path("id").asString())) {
				throw new CustomException(ErrorCode.SOCIAL_UNLINK_UNAVAILABLE);
			}
		} catch (RestClientResponseException exception) {
			if (exception.getStatusCode().value() == 400 && alreadyUnlinked(exception)) {
				return;
			}
			throw new CustomException(ErrorCode.SOCIAL_UNLINK_UNAVAILABLE);
		} catch (RestClientException exception) {
			throw new CustomException(ErrorCode.SOCIAL_UNLINK_UNAVAILABLE);
		}
	}

	private boolean alreadyUnlinked(RestClientResponseException exception) {
		try {
			return JsonMapper.shared().readTree(exception.getResponseBodyAsString()).path("code").asInt() == -101;
		} catch (RuntimeException ignored) {
			return false;
		}
	}
}
