package com.domeet.backend.domain.region.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.JsonNode;

public final class RegionResponse {
	private RegionResponse() {
	}

	@Schema(name = "MapRegion")
	public record Item(
			@Schema(description = "행정구역 코드") String code,
			@Schema(description = "지역명") String name,
			@Schema(description = "상위 지역을 포함한 지역명") String fullName,
			@Schema(description = "상위 코드", nullable = true) String parentCode,
			@Schema(description = "행정 단계", allowableValues = {"SIDO", "SIGUNGU", "EUPMYEONDONG"}) String level,
			@Schema(description = "영역 내부 대표 경도") double longitude,
			@Schema(description = "영역 내부 대표 위도") double latitude,
			@Schema(description = "행정경계 자료 기준일") LocalDate version) {
	}

	@Schema(name = "RegionList")
	public record Options(@Schema(description = "코드순 지역 목록") List<Item> regions) {
	}

	@Schema(name = "RegionBoundaryProperties")
	public record Properties(@Schema(description = "행정구역 코드") String code,
			@Schema(description = "경계 기준일") LocalDate version,
			@Schema(description = "데이터 출처") String attribution) {
	}

	@Schema(name = "RegionBoundaryFeature")
	public record Feature(@Schema(description = "GeoJSON Feature", allowableValues = "Feature") String type,
			@Schema(description = "행정구역 코드") String id,
			@Schema(description = "코드와 출처") Properties properties,
			@Schema(description = "WGS84 Polygon 또는 MultiPolygon, 경도·위도 순서", type = "object") JsonNode geometry) {
	}
}
