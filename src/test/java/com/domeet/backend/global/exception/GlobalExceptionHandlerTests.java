package com.domeet.backend.global.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTests {

	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController())
			.setControllerAdvice(new GlobalExceptionHandler()).build();

	@Test
	void handlesBusinessErrorsWithTheirCentralCodeAndMessage() throws Exception {
		mvc.perform(get("/test/business")).andExpect(status().isNotFound())
				.andExpect(content().string("{\"code\":\"IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND\",\"message\":\"본인인증 시도를 찾을 수 없습니다.\"}"));
	}

	@Test
	void hidesUnexpectedExceptionDetails() throws Exception {
		mvc.perform(get("/test/unexpected")).andExpect(status().isInternalServerError())
				.andExpect(content().string("{\"code\":\"INTERNAL_SERVER_ERROR\",\"message\":\"서버 내부 오류입니다.\"}"));
	}

	@Test
	void hidesMvcServerExceptionDetails() throws Exception {
		mvc.perform(get("/test/mvc-server-error")).andExpect(status().isInternalServerError())
				.andExpect(content().string("{\"code\":\"HTTP_500\",\"message\":\"서버 내부 오류입니다.\"}"));
	}

	@Test
	void preservesSpringResponseStatusExceptions() throws Exception {
		mvc.perform(get("/test/status")).andExpect(status().isTooManyRequests())
				.andExpect(content().string("{\"code\":\"HTTP_429\",\"message\":\"요청을 처리할 수 없습니다.\"}"));
	}

	@Test
	void preservesAnnotatedExceptionStatus() throws Exception {
		mvc.perform(get("/test/annotated")).andExpect(status().is(428))
				.andExpect(content().string("{\"code\":\"HTTP_428\",\"message\":\"요청을 처리할 수 없습니다.\"}"));
	}

	@RestController
	static class TestController {

		@GetMapping("/test/business")
		void businessFailure() {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND,
					new IllegalStateException("private SQL, token and personal data"));
		}

		@GetMapping("/test/unexpected")
		void unexpectedFailure() {
			throw new IllegalStateException("private SQL, token and personal data");
		}

		@GetMapping("/test/status")
		void statusFailure() {
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
		}

		@GetMapping("/test/mvc-server-error")
		void mvcServerFailure() {
			throw new HttpMessageNotWritableException("private SQL, token and personal data");
		}

		@GetMapping("/test/annotated")
		void annotatedFailure() {
			throw new PreconditionRequiredException();
		}
	}

	@ResponseStatus(HttpStatus.PRECONDITION_REQUIRED)
	static class PreconditionRequiredException extends RuntimeException {
	}

}
