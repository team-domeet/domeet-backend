package com.domeet.backend.domain.terms.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class TermsService {

	private static final String DRAFT_VERSION = "draft-1";
	private static final List<Term> REQUIRED_TERMS = List.of(
			new Term("service", DRAFT_VERSION), new Term("privacy", DRAFT_VERSION));
	private static final Set<Term> REQUIRED_CONSENTS = Set.copyOf(REQUIRED_TERMS);

	private final boolean draftTermsEnabled;

	public TermsService(@Value("${DOMEET_DRAFT_TERMS_ENABLED:false}") boolean draftTermsEnabled) {
		this.draftTermsEnabled = draftTermsEnabled;
	}

	public boolean isAvailable() {
		return draftTermsEnabled;
	}

	public List<Term> getRequiredTerms() {
		if (!isAvailable()) {
			throw new CustomException(ErrorCode.TERMS_UNAVAILABLE);
		}
		return REQUIRED_TERMS;
	}

	public Optional<Map<String, String>> validateConsents(List<Term> consents) {
		if (consents == null || consents.size() != REQUIRED_CONSENTS.size()
				|| !REQUIRED_CONSENTS.equals(new HashSet<>(consents))) {
			return Optional.empty();
		}
		return Optional.of(consents.stream().collect(Collectors.toUnmodifiableMap(Term::id, Term::version)));
	}

	public record Term(String id, String version) {
	}
}
