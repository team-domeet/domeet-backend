package com.domeet.backend.domain.admin.controller;

import io.swagger.v3.oas.annotations.Hidden;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
public class OperatorConsoleController {
	private final String googleClientId;

	public OperatorConsoleController(@Value("${DOMEET_GOOGLE_CLIENT_ID:}") String googleClientId) {
		this.googleClientId = googleClientId;
	}

	@GetMapping({"/operator", "/operator/"})
	public ResponseEntity<Void> open() {
		return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/operator/index.html")).build();
	}

	@GetMapping("/operator/config")
	public ResponseEntity<Configuration> config() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Configuration(googleClientId));
	}

	public record Configuration(String googleClientId) {
	}
}
