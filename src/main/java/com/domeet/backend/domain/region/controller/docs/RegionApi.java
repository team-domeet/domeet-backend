package com.domeet.backend.domain.region.controller.docs;

import com.domeet.backend.domain.region.controller.RegionRequest;
import com.domeet.backend.domain.region.controller.RegionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "지역")
@RequestMapping("/api/v1/regions")
@SecurityRequirement(name = "accessBearer")
public interface RegionApi {
	@GetMapping
	@Operation(operationId = "listRegions", summary = "시도·직속 하위 목록 또는 지역명 검색",
			description = "기본 시도 목록. q 단독은 전국 검색, parentCode와 함께 검색하면 직속 하위만 반환.")
	@ApiResponse(responseCode = "200", description = "활성 행정구역과 대표 좌표")
	@ApiResponse(responseCode = "400", description = "잘못된 검색 조건")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "404", description = "상위 코드 없음")
	ResponseEntity<RegionResponse.Options> list(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "시도 또는 시군구 코드") @RequestParam(required = false) String parentCode,
			@Parameter(description = "공백을 포함한 전체 지역명 부분 검색") @RequestParam(required = false) String q);

	@GetMapping("/{code}/boundary")
	@Operation(operationId = "getRegionBoundary", summary = "선택한 한 지역의 GeoJSON 경계 조회")
	@ApiResponse(responseCode = "200", description = "WGS84 Feature")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "404", description = "활성 경계 없음")
	ResponseEntity<RegionResponse.Feature> boundary(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable String code);

	@PostMapping("/resolve")
	@Operation(operationId = "resolveRegion", summary = "지도 탭 또는 선택적 현재 위치에서 행정 읍면동 조회",
			description = "위치를 저장하거나 회원의 필터를 변경하지 않는다. 경계 중첩 시 코드 오름차순으로 선택한다.")
	@ApiResponse(responseCode = "200", description = "좌표가 포함된 행정 읍면동")
	@ApiResponse(responseCode = "400", description = "위경도 범위 오류")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "404", description = "영역 밖")
	ResponseEntity<RegionResponse.Item> resolve(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody RegionRequest.Point point);
}
