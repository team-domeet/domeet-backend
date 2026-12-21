package com.domeet.backend.domain.auth.client.oauth;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class KakaoUnlinkClientTests {
	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final KakaoUnlinkClient client = new KakaoUnlinkClient("test-admin-key", builder);

	@Test
	void unlinksExactAccount() {
		server.expect(requestTo("https://kapi.kakao.com/v1/user/unlink"))
				.andExpect(method(HttpMethod.POST)).andExpect(header("Authorization", "KakaoAK test-admin-key"))
				.andExpect(content().string("target_id_type=user_id&target_id=12345"))
				.andRespond(withSuccess("{\"id\":12345}", MediaType.APPLICATION_JSON));
		client.unlink("12345");
		server.verify();
	}

	@Test
	void acceptsAlreadyDisconnectedAccount() {
		server.expect(requestTo("https://kapi.kakao.com/v1/user/unlink"))
				.andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"code\":-101}").contentType(MediaType.APPLICATION_JSON));
		client.unlink("12345");
		server.verify();
	}

	@Test
	void keepsOtherFailuresRetryable() {
		server.expect(requestTo("https://kapi.kakao.com/v1/user/unlink"))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
		assertEquals(ErrorCode.SOCIAL_UNLINK_UNAVAILABLE,
				assertThrows(CustomException.class, () -> client.unlink("12345")).getErrorCode());
		server.verify();
	}
}
