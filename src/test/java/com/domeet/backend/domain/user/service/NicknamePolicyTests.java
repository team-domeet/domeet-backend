package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NicknamePolicyTests {

	@Test
	void trimsAndCountsUnicodeCharacters() {
		assertEquals("테스터", NicknamePolicy.validate(" 테스터 "));
		assertEquals("😀😀😀😀😀😀😀😀😀😀😀😀", NicknamePolicy.validate("😀😀😀😀😀😀😀😀😀😀😀😀"));
		assertEquals("badminton", NicknamePolicy.validate("badminton"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"a", "1234567890123", "ＡＤＭＩＮ", "운 영 자", "씨-발", "개새끼야"})
	void rejectsInvalidNames(String name) {
		assertThrows(CustomException.class, () -> NicknamePolicy.validate(name));
	}
}
