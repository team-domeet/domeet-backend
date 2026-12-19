package com.domeet.backend.domain.auth.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AppleCredentialCipher {
	private static final int IV_SIZE = 12;
	private final SecureRandom random = new SecureRandom();
	private final SecretKeySpec key;

	public AppleCredentialCipher(@Value("${DOMEET_APPLE_TOKEN_ENCRYPTION_KEY:}") String configuredKey) {
		if (configuredKey.isBlank()) {
			key = null;
			return;
		}
		byte[] decoded = Base64.getDecoder().decode(configuredKey);
		if (decoded.length != 32) throw new IllegalArgumentException("Apple token encryption key must contain 32 bytes");
		key = new SecretKeySpec(decoded, "AES");
	}

	public boolean isConfigured() {
		return key != null;
	}

	public String subjectKey(String subject) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(subject.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	public byte[] encrypt(String subjectKey, String token) {
		byte[] iv = new byte[IV_SIZE];
		random.nextBytes(iv);
		try {
			byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, iv, subjectKey).doFinal(token.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
		} catch (GeneralSecurityException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
	}

	public String decrypt(String subjectKey, byte[] stored) throws GeneralSecurityException {
		if (stored.length <= IV_SIZE + 16) throw new GeneralSecurityException("Invalid encrypted Apple credential");
		var data = ByteBuffer.wrap(stored);
		byte[] iv = new byte[IV_SIZE];
		data.get(iv);
		byte[] encrypted = new byte[data.remaining()];
		data.get(encrypted);
		return new String(cipher(Cipher.DECRYPT_MODE, iv, subjectKey).doFinal(encrypted), StandardCharsets.UTF_8);
	}

	private Cipher cipher(int mode, byte[] iv, String subjectKey) throws GeneralSecurityException {
		if (key == null) throw new GeneralSecurityException("Apple credential key is unavailable");
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(mode, key, new GCMParameterSpec(128, iv));
		cipher.updateAAD(subjectKey.getBytes(StandardCharsets.UTF_8));
		return cipher;
	}
}
