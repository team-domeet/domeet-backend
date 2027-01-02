package com.domeet.backend.domain.matching.controller.docs;

import com.domeet.backend.domain.matching.dto.MatchingResponse;
import com.domeet.backend.domain.matching.dto.MatchingRequest;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.Valid;

@Tag(name = "매칭")
public interface MatchingApi {

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getMyActiveMatchVotes", summary = "본인의 진행 중 매칭 투표 목록")
	@ApiResponse(responseCode = "200", description = "접근 가능한 진행 중 투표",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = MatchingResponse.ActiveVotes.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 인증", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "이용 제한 계정", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/users/me/active-match-votes")
	ResponseEntity<MatchingResponse.ActiveVotes> myActiveVotes(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getMyMatchVotes", summary = "지난 매칭 투표 조회",
			description = "현재 사용자가 제출한 MATCHED·ENDED·FAILED 요청의 최종 선택과 결과를 반환합니다. 타인의 개별 선택은 포함하지 않는 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "본인의 최근 종료 투표 20개와 nextCursor",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.VoteHistory.class)))
	@ApiResponse(responseCode = "400", description = "cursor 형식 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/users/me/match-votes")
	ResponseEntity<MatchingResponse.VoteHistory> myVoteHistory(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "직전 응답의 nextCursor. 첫 페이지는 생략") @RequestParam(value = "cursor", required = false) String cursor);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getMatchPairStatus", summary = "선택 그룹과 대상 그룹의 매칭 상태",
			description = "현재 선택 그룹과 대상 그룹 사이의 진행 투표·성사·재신청 대기 상태를 반환합니다. 그룹 상세의 신청 버튼 상태를 정하기 위한 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "매칭 상태",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.PairStatus.class)))
	@ApiResponse(responseCode = "400", description = "그룹 ID 경로 값이 올바르지 않음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "이용 제한 계정", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "대상 그룹 없음 또는 해체됨", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/groups/{targetGroupId}/match-status")
	ResponseEntity<MatchingResponse.PairStatus> pairStatus(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "대상 그룹 ID", required = true) @PathVariable("targetGroupId") long targetGroupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "createMatchRequest", summary = "그룹 간 참여 신청",
			description = "현재 선택 그룹과 상대 그룹의 자격을 검증하고 양쪽 투표를 즉시 시작합니다. 상세 API 경로·응답은 기능 명세에 정의되어 있지 않아 제안 계약입니다.")
	@ApiResponse(responseCode = "201", description = "매칭 요청과 양쪽 투표 진행 생성",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.Created.class)))
	@ApiResponse(responseCode = "400", description = "그룹 ID 경로 값이 올바르지 않음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "신청 그룹의 활성 회원이 아님", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "대상 그룹 없음 또는 해체됨", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "신청 불가 조건·한도·중복·재신청 대기", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/api/v1/groups/{targetGroupId}/match-requests")
	ResponseEntity<MatchingResponse.Created> create(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "신청 대상 그룹 ID", required = true) @PathVariable("targetGroupId") long targetGroupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "recordMatchVote", summary = "그룹 간 매칭 찬반 투표 제출·변경",
			description = "고정 투표 대상자가 진행 중인 매칭 요청에 찬반을 제출합니다. 다시 제출하면 마지막 선택으로 변경합니다. 양쪽 그룹이 각각 유효 투표자 ceil(n / 2)명 이상 찬성하면 매칭이 성공하고 이후 투표를 잠급니다. 자격 변경 후에도 기준을 재판정합니다. 개인 선택은 응답에 포함하지 않습니다.")
	@ApiResponse(responseCode = "201", description = "투표 기록 생성 또는 선택 변경. 양측 기준 충족 시 매칭 성공으로 전이",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.VoteRecorded.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 요청 본문", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "현재 유효 투표 대상자가 아님", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "매칭 요청 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "투표가 종료되었거나 마감됨", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/api/v1/match-requests/{matchRequestId}/votes")
	ResponseEntity<MatchingResponse.VoteRecorded> recordVote(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "매칭 요청 ID", required = true) @PathVariable("matchRequestId") long matchRequestId,
			@Valid @RequestBody MatchingRequest.Vote vote);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getMatchVoteStatus", summary = "그룹별 매칭 투표 현황 조회",
			description = "매칭 요청에 참여한 그룹의 현재 활성 회원에게 양쪽 그룹별 유효 투표자·찬성·반대·미투표 합계, 본인의 유효 선택, DB 기준 투표 잔여 초를 제공합니다. 타인의 개별 선택은 공개하지 않는 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "타인의 개별 선택 없이 그룹별 합계, 본인 선택, DB 기준 잔여 초 반환",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.VoteStatus.class)))
	@ApiResponse(responseCode = "400", description = "매칭 요청 ID가 올바르지 않음",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = {@Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
				@Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store"))},
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "매칭 요청의 그룹에 속한 활성 회원이 아님",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "매칭 요청 없음",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/match-requests/{matchRequestId}/vote-status")
	ResponseEntity<MatchingResponse.VoteStatus> voteStatus(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "매칭 요청 ID", required = true) @PathVariable("matchRequestId") long matchRequestId);
}
