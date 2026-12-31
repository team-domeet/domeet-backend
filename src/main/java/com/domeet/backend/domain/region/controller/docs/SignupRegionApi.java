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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@Tag(name = "인증·가입")
@RequestMapping("/api/v1/auth/signup")
@SecurityRequirement(name = "signupBearer")
public interface SignupRegionApi {
	@PostMapping("/region-resolutions")
	@Operation(operationId = "resolveSignupRegion", summary = "가입 프로필의 현재 위치에서 행정 읍면동 조회",
			description = "가입 토큰으로 확인하며 위치를 저장하지 않는다. 결과는 회원용 지역 조회와 같다.")
	@ApiResponse(responseCode = "200", description = "좌표가 포함된 행정 읍면동")
	@ApiResponse(responseCode = "400", description = "위경도 범위 오류")
	@ApiResponse(responseCode = "401", description = "INVALID_SIGNUP_TOKEN")
	@ApiResponse(responseCode = "404", description = "영역 밖")
	ResponseEntity<RegionResponse.Item> resolve(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody RegionRequest.Point point);
}
