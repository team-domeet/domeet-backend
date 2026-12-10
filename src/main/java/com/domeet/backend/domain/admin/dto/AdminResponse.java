package com.domeet.backend.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class AdminResponse {
	private AdminResponse() {
	}

	@Schema(name = "TemporaryRestriction")
	public record Restriction(long id, Instant startsAt, Instant endsAt) {
	}

	@Schema(name = "MyTemporaryRestrictionStatus")
	public record RestrictionStatus(boolean restricted, Instant startsAt, Instant endsAt) {
	}
}
