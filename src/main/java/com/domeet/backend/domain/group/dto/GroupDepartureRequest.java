package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class GroupDepartureRequest {
	private GroupDepartureRequest() {}

	@Schema(name = "CreateGroupLeadershipDelegationRequest")
	public record CreateDelegation(
			@JsonDeserialize(using = StrictLong.class)
			@NotNull @Positive @Schema(description = "위임을 수락할 동일 그룹의 활성 회원 ID", example = "42") Long targetUserId) {
	}

	public static final class StrictLong extends ValueDeserializer<Long> {
		@Override
		public Long deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
				return context.reportInputMismatch(Long.class, "Expected a JSON integer");
			}
			return parser.getLongValue();
		}
	}
}
