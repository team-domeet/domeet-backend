package com.domeet.backend.domain.terms.dto;

public final class TermsResponse {

	private TermsResponse() {
	}

	public record ValidatedConsent(String serviceVersion, String privacyVersion) {
	}
}
