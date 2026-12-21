package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class NicknamePolicy {
	private static final Set<String> RESERVED = Set.of("admin", "administrator", "운영자", "관리자", "두밋운영자", "두밋관리자", "domeetadmin");
	private static final Set<String> BLOCKED = Set.of("씨발", "개새끼", "좆같", "병신");

	private final Set<String> reserved;
	private final Set<String> blocked;

	public NicknamePolicy(@Value("${DOMEET_NICKNAME_RESERVED_NAMES:}") String reservedNames,
			@Value("${DOMEET_NICKNAME_BLOCKED_WORDS:}") String blockedWords) {
		reserved = extend(RESERVED, reservedNames);
		blocked = extend(BLOCKED, blockedWords);
	}

	public String validate(String nickname) {
		if (nickname == null) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String name = nickname.strip();
		int length = name.codePointCount(0, name.length());
		if (length < 2 || length > 12) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String comparison = canonical(name);
		if (comparison.isEmpty() || reserved.contains(comparison) || blocked.stream().anyMatch(comparison::contains)) {
			throw new CustomException(ErrorCode.NICKNAME_NOT_ALLOWED);
		}
		return name;
	}

	private static Set<String> extend(Set<String> defaults, String configured) {
		var result = new HashSet<>(defaults);
		for (String entry : configured.split(",")) {
			String word = canonical(entry);
			if (!word.isEmpty()) {
				result.add(word);
			}
		}
		return Set.copyOf(result);
	}

	private static String canonical(String value) {
		return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
				.replaceAll("[\\p{Z}\\p{P}\\p{Cf}\\s]", "");
	}
}
