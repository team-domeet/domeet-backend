package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NicknamePolicyTests {
	private final NicknamePolicy policy = new NicknamePolicy("", "");

	@Test
	void trimsAndCountsUnicodeCharacters() {
		assertEquals("테스터", policy.validate(" 테스터 "));
		assertEquals("😀😀😀😀😀😀😀😀😀😀😀😀", policy.validate("😀😀😀😀😀😀😀😀😀😀😀😀"));
		assertEquals("badminton", policy.validate("badminton"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"a", "1234567890123", "ＡＤＭＩＮ", "운 영 자", "씨-발", "개새끼야"})
	void rejectsInvalidNames(String name) {
		assertThrows(CustomException.class, () -> policy.validate(name));
	}

	@Test
	void configuredWordsShareNormalizationAndPreserveDefaultRules() {
		var configured = new NicknamePolicy("공식 상담원", "차단단어, 금칙어,  ");
		assertThrows(CustomException.class, () -> configured.validate("공식-상담원"));
		assertThrows(CustomException.class, () -> configured.validate("차단 단어님"));
		assertThrows(CustomException.class, () -> configured.validate("운영자"));
		assertEquals("상담원님", configured.validate("상담원님"));
	}
}
