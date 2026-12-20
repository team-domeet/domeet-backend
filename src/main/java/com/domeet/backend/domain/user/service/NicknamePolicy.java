package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

public final class NicknamePolicy {
	private static final Set<String> RESERVED = Set.of("admin", "administrator", "운영자", "관리자", "두밋운영자", "두밋관리자", "domeetadmin");
	private static final Set<String> BLOCKED = Set.of("씨발", "개새끼", "좆같", "병신");

	private NicknamePolicy() {
	}

	public static String validate(String nickname) {
		if (nickname == null) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String name = nickname.strip();
		int length = name.codePointCount(0, name.length());
		if (length < 2 || length > 12) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String comparison = Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
				.replaceAll("[\\p{Z}\\p{P}\\p{Cf}\\s]", "");
		if (comparison.isEmpty() || RESERVED.contains(comparison) || BLOCKED.stream().anyMatch(comparison::contains)) {
			throw new CustomException(ErrorCode.NICKNAME_NOT_ALLOWED);
		}
		return name;
	}
}
