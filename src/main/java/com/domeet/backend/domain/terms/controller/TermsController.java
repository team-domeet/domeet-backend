package com.domeet.backend.domain.terms.controller;

import com.domeet.backend.domain.terms.controller.docs.TermsApi;
import com.domeet.backend.domain.terms.dto.TermsResponse;
import com.domeet.backend.domain.terms.service.TermsService;
import org.springframework.http.CacheControl;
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
		var items = terms.getRequiredTerms().stream()
				.map(term -> new TermsResponse.Item(term.id(), term.version(), true)).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(TermsResponse.Catalog.from(items));
	}
}
