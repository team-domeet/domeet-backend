package com.domeet.backend.domain.terms.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class TermsService {

	private static final String DRAFT_VERSION = "draft-1";
	private static final int MAX_DOCUMENT_BYTES = 512 * 1024;
	private final boolean draft;
	private final List<Document> documents;
	private final String privacyPolicy;
	private final Set<Term> requiredConsents;

	public TermsService(boolean draftTermsEnabled) {
		this(draftTermsEnabled, "");
	}

	@Autowired
	public TermsService(@Value("${DOMEET_DRAFT_TERMS_ENABLED:false}") boolean draftTermsEnabled,
			@Value("${DOMEET_TERMS_DIRECTORY:}") String directory) {
		draft = directory.isBlank();
		if (draft) {
			documents = draftTermsEnabled ? List.of(
					new Document(new Term("service", DRAFT_VERSION), "이용약관", "개발 검증용 초안입니다. 정식 이용약관은 추후 제공됩니다."),
					new Document(new Term("privacy", DRAFT_VERSION), "개인정보 수집·이용 동의", "개발 검증용 초안입니다. 정식 동의 문서는 추후 제공됩니다.")) : List.of();
			privacyPolicy = null;
		} else {
			Path root = Path.of(directory);
			documents = List.of(load(root, "service", "이용약관", "service.txt"),
					load(root, "privacy", "개인정보 수집·이용 동의", "privacy-consent.txt"));
			privacyPolicy = read(root.resolve("privacy-policy.txt"));
		}
		requiredConsents = documents.stream().map(Document::term).collect(Collectors.toUnmodifiableSet());
	}

	private static Document load(Path root, String id, String title, String filename) {
		String body = read(root.resolve(filename));
		try {
			String version = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(body.getBytes(StandardCharsets.UTF_8)));
			return new Document(new Term(id, version), title, body);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 unavailable", exception);
		}
	}

	private static String read(Path path) {
		try {
			if (Files.size(path) > MAX_DOCUMENT_BYTES) {
				throw new IllegalStateException("Terms document exceeds size limit: " + path.getFileName());
			}
			String body = Files.readString(path, StandardCharsets.UTF_8);
			if (body.isBlank()) {
				throw new IllegalStateException("Empty terms document: " + path.getFileName());
			}
			return body;
		} catch (IOException exception) {
			throw new IllegalStateException("Cannot read terms document: " + path.getFileName(), exception);
		}
	}

	public boolean isAvailable() {
		return !documents.isEmpty();
	}

	public boolean isDraft() {
		return draft;
	}

	public List<Document> getDocuments() {
		if (!isAvailable()) {
			throw new CustomException(ErrorCode.TERMS_UNAVAILABLE);
		}
		return documents;
	}

	public List<Term> getRequiredTerms() {
		return getDocuments().stream().map(Document::term).toList();
	}

	public String getPrivacyPolicy() {
		if (privacyPolicy == null) {
			throw new CustomException(ErrorCode.TERMS_UNAVAILABLE);
		}
		return privacyPolicy;
	}

	public Optional<Map<String, String>> validateConsents(List<Term> consents) {
		if (!isAvailable() || consents == null || consents.size() != requiredConsents.size()
				|| !requiredConsents.equals(new HashSet<>(consents))) {
			return Optional.empty();
		}
		return Optional.of(consents.stream().collect(Collectors.toUnmodifiableMap(Term::id, Term::version)));
	}

	public record Term(String id, String version) {
	}

	public record Document(Term term, String title, String body) {
	}
}
