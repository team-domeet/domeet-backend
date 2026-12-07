package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class GroupRequest {

	private GroupRequest() {
	}

	@Schema(name = "CreateGroupRequest")
	public record Create(
			@JsonDeserialize(using = StrictString.class)
			@NotNull @Schema(description = "앞뒤 공백 제거 후 2~20 코드 포인트인 그룹명", example = "우리 그룹") String name,
			@JsonDeserialize(using = StrictString.class)
			@Schema(description = "200 코드 포인트 이내 소개") String description,
			@JsonDeserialize(using = StrictString.class)
			@Schema(description = "현재 회원이 사용할 수 있는 사진 키. 사진 없음은 null") String profileImageKey,
			@JsonDeserialize(using = StrictString.class)
			@NotNull @Schema(description = "활성 동 단위 지역 코드") String regionCode,
			@JsonDeserialize(contentUsing = StrictInterestId.class)
			@NotNull @Schema(description = "서로 다른 활성 관심사 ID 1~5개") List<Short> interestIds) {
	}

	@Schema(name = "UpdateGroupRequest")
	public record Update(
			@JsonDeserialize(using = StrictString.class)
			@NotNull @Schema(description = "앞뒤 공백 제거 후 2~20 코드 포인트인 그룹명") String name,
			@JsonDeserialize(using = StrictString.class)
			@JsonProperty(required = true)
			@Schema(description = "200 코드 포인트 이내 소개. null은 기존 소개를 지움") String description,
			@JsonDeserialize(using = StrictString.class)
			@JsonProperty(required = true)
			@Schema(description = "사용 가능한 사진 키. null은 기존 사진을 지움") String profileImageKey,
			@JsonDeserialize(using = StrictString.class)
			@NotNull @Schema(description = "활성 동 단위 지역 코드") String regionCode,
			@JsonDeserialize(contentUsing = StrictInterestId.class)
			@NotNull @Schema(description = "서로 다른 활성 관심사 ID 1~5개") List<Short> interestIds) {
	}

	public static final class StrictString extends ValueDeserializer<String> {
		@Override
		public String deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() != JsonToken.VALUE_STRING) {
				return context.reportInputMismatch(String.class, "Expected a JSON string");
			}
			return parser.getString();
		}
	}

	public static final class StrictInterestId extends ValueDeserializer<Short> {
		@Override
		public Short deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
				return context.reportInputMismatch(Short.class, "Expected a JSON integer");
			}
			return parser.getShortValue();
		}
	}

}
