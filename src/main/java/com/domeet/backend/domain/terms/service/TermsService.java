package com.domeet.backend.domain.terms.service;

import com.domeet.backend.domain.terms.dto.TermsRequest.Item;
import com.domeet.backend.domain.terms.dto.TermsResponse.ValidatedConsent;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class TermsService {

	private static final String DRAFT_VERSION = "draft-1";
	private static final Set<Item> REQUIRED_CONSENTS =
			Set.of(new Item("service", DRAFT_VERSION), new Item("privacy", DRAFT_VERSION));

	public Optional<ValidatedConsent> validateConsents(List<Item> consents) {
		if (consents == null || consents.size() != REQUIRED_CONSENTS.size()
				|| !REQUIRED_CONSENTS.equals(new HashSet<>(consents))) {
			return Optional.empty();
		}
		return Optional.of(new ValidatedConsent(DRAFT_VERSION, DRAFT_VERSION));
	}
}
