package com.domeet.backend.domain.discover.controller.docs;

import com.domeet.backend.domain.discover.controller.DiscoverResponse;
import com.domeet.backend.domain.discover.controller.DiscoverRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.domeet.backend.global.exception.ErrorResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Tag(name = "탐색")
@RequestMapping("/api/v1/users/me")
public interface DiscoverApi {

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getDiscoverFilter", summary = "내 탐색 필터 조회")
	@ApiResponse(responseCode = "200", description = "마지막 적용값 또는 전체 기본값",
			content = @Content(schema = @Schema(implementation = DiscoverResponse.Filter.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/discover-filter")
	ResponseEntity<DiscoverResponse.Filter> getFilter(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "applyDiscoverFilter", summary = "내 탐색 필터 저장")
	@ApiResponse(responseCode = "200", description = "중복 지역을 통합한 저장값", content = @Content(schema = @Schema(implementation = DiscoverResponse.Filter.class)))
	@ApiResponse(responseCode = "400", description = "유효하지 않은 필터", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping("/discover-filter")
	ResponseEntity<DiscoverResponse.Filter> applyFilter(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody DiscoverRequest.Filter request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getDiscoverFilterOptions", summary = "탐색 필터 지역 및 관심사 선택 목록")
	@ApiResponse(responseCode = "200", description = "활성 선택 목록", content = @Content(schema = @Schema(implementation = DiscoverResponse.FilterOptions.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/discover-filter-options")
	ResponseEntity<DiscoverResponse.FilterOptions> getFilterOptions(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getRecentGroups", summary = "최근 본 그룹 조회")
	@ApiResponse(responseCode = "200", description = "본인의 최근 본 그룹 최대 30개",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = DiscoverResponse.RecentGroups.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 인증", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/recent-groups")
	ResponseEntity<DiscoverResponse.RecentGroups> listRecentGroups(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "deleteRecentGroup", summary = "최근 본 그룹 기록 삭제")
	@ApiResponse(responseCode = "204", description = "삭제 완료 또는 본인 기록 없음",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")))
	@ApiResponse(responseCode = "400", description = "잘못된 그룹 ID", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 인증", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/recent-groups/{groupId}")
	ResponseEntity<Void> deleteRecentGroup(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getFavoriteGroups", summary = "관심 그룹 목록 조회", description = "현재 로그인 사용자의 활성 관심 그룹을 최근 등록 순으로 20개씩 반환합니다.")
	@ApiResponse(responseCode = "200", description = "관심 그룹 목록과 다음 페이지 cursor",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = DiscoverResponse.FavoriteGroups.class)))
	@ApiResponse(responseCode = "400", description = "cursor 형식 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/favorite-groups")
	ResponseEntity<DiscoverResponse.FavoriteGroups> listFavorites(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "직전 응답의 nextCursor. 첫 페이지는 생략") @RequestParam(value = "cursor", required = false) String cursor);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "favoriteGroup", summary = "그룹 관심 등록", description = "현재 로그인 사용자의 관심 그룹으로 등록합니다. 이미 등록했거나 100개 한도인 경우 외에는 204로 응답합니다.")
	@ApiResponse(responseCode = "204", description = "등록 완료 또는 이미 등록된 상태",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")))
	@ApiResponse(responseCode = "400", description = "그룹 ID 경로 값이 올바르지 않음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "존재하지 않거나 해체된 그룹", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "관심 그룹 100개 한도 초과", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping("/favorite-groups/{groupId}")
	ResponseEntity<Void> favorite(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "관심 등록할 그룹 ID", required = true) @PathVariable("groupId") long groupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "unfavoriteGroup", summary = "그룹 관심 해제", description = "현재 로그인 사용자의 관심 관계만 해제합니다. 이미 해제된 경우에도 204로 응답합니다.")
	@ApiResponse(responseCode = "204", description = "해제 완료 또는 이미 해제된 상태",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")))
	@ApiResponse(responseCode = "400", description = "그룹 ID 경로 값이 올바르지 않음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/favorite-groups/{groupId}")
	ResponseEntity<Void> unfavorite(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "관심 해제할 그룹 ID", required = true) @PathVariable("groupId") long groupId);
}
