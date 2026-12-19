package com.domeet.backend.domain.terms.controller;

import com.domeet.backend.domain.terms.controller.docs.TermsApi;
import com.domeet.backend.domain.terms.dto.TermsResponse;
import com.domeet.backend.domain.terms.service.TermsService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TermsController implements TermsApi {

	private final TermsService terms;

	public TermsController(TermsService terms) {
		this.terms = terms;
	}

	@Override
	public ResponseEntity<TermsResponse.Catalog> getRequiredTerms() {
		var items = terms.getDocuments().stream()
				.map(term -> new TermsResponse.Item(term.term().id(), term.term().version(), true, term.title(), term.body())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new TermsResponse.Catalog(terms.isDraft(), items));
	}
	@Override
	public ResponseEntity<String> getPrivacyPolicy() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.contentType(MediaType.parseMediaType("text/plain;charset=UTF-8"))
				.body(terms.getPrivacyPolicy());
	}
}
