package com.domeet.backend.domain.auth.client.portone;

public final class PortOneResponse {

	private PortOneResponse() {
	}

	public record VerificationChannel(String storeId, String channelKey) {
	}

	public record VerifiedFields(String birthDate, String ci) {
		@Override
		public String toString() {
			return "VerifiedFields[redacted]";
		}

	}
}
