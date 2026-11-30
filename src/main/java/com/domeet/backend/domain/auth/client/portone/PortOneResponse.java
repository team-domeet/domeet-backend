package com.domeet.backend.domain.auth.client.portone;

public final class PortOneResponse {

	private PortOneResponse() {
	}

	public record TestChannel(String storeId, String channelKey) {
	}

	public record VerifiedFields(boolean birthDateAvailable, boolean ciAvailable) {
	}
}
