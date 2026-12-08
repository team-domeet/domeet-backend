package com.domeet.backend.domain.matching.dto;

import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class MatchingRequest {
	private MatchingRequest() {
	}

	@Schema(name = "MatchVoteRequest")
	public record Vote(
			@JsonDeserialize(using = VoteChoiceDeserializer.class)
			@NotNull @Schema(description = "투표 선택", requiredMode = Schema.RequiredMode.REQUIRED) MatchVoteChoice choice) {
	}

	public static final class VoteChoiceDeserializer extends ValueDeserializer<MatchVoteChoice> {
		@Override
		public MatchVoteChoice deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() == JsonToken.VALUE_STRING) {
				for (MatchVoteChoice choice : MatchVoteChoice.values()) {
					if (choice.name().equals(parser.getString())) {
						return choice;
					}
				}
			}
			return context.reportInputMismatch(MatchVoteChoice.class, "Expected APPROVE or REJECT");
		}
	}
}
