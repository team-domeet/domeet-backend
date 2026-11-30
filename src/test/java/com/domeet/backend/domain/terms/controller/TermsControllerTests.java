package com.domeet.backend.domain.terms.controller;

import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TermsControllerTests {

	@Test
	void servesRequiredDraftVersionsWithoutSignupAuthentication() throws Exception {
		mvc(true).perform(get("/api/v1/terms"))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
				.andExpect(content().json("""
						{"draft":true,"terms":[
						    {"id":"service","version":"draft-1","required":true},
						    {"id":"privacy","version":"draft-1","required":true}
						]}
						"""));
	}

	@Test
	void disabledDraftDoesNotExposeAnActiveCatalog() throws Exception {
		mvc(false).perform(get("/api/v1/terms"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("TERMS_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").value("약관 정보를 사용할 수 없습니다."))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	@Test
	void catalogDoesNotAcceptSignupWrites() throws Exception {
		mvc(true).perform(post("/api/v1/terms"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("HTTP_405"));
	}

	private MockMvc mvc(boolean enabled) {
		return MockMvcBuilders.standaloneSetup(new TermsController(new TermsService(enabled)))
				.setControllerAdvice(new GlobalExceptionHandler()).build();
	}
}
