package com.domeet.backend.domain.group.controller.docs;

import com.domeet.backend.domain.group.dto.GroupRequest;
import com.domeet.backend.domain.group.dto.GroupResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "그룹")
public interface GroupApi {
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "uploadGroupPhoto", summary = "그룹 사진 업로드")
	@ApiResponse(responseCode = "201", description = "본인 소유 그룹 사진 키", content = @Content(schema = @Schema(implementation = GroupResponse.UploadedPhoto.class)))
	@ApiResponse(responseCode = "400", description = "규격에 맞지 않는 사진", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "그룹 생성 자격 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "사진 저장소 사용 불가", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(value = "/api/v1/groups/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<GroupResponse.UploadedPhoto> uploadPhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@RequestPart("photo") MultipartFile photo);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroupPhoto", summary = "현재 활성 그룹 사진 조회")
	@ApiResponse(responseCode = "200", description = "현재 그룹 JPEG 사진",
			content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE, schema = @Schema(type = "string", format = "binary")))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "계정 이용 제한", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "활성 그룹 또는 사진 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "사진 저장소 사용 불가", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(value = "/api/v1/groups/{groupId}/photo", produces = MediaType.IMAGE_JPEG_VALUE)
	ResponseEntity<byte[]> getGroupPhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroupMemberPublicPhoto", summary = "그룹 구성원 현재 공개 프로필 사진 조회")
	@ApiResponse(responseCode = "200", description = "현재 공개 프로필 JPEG 사진",
			content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE, schema = @Schema(type = "string", format = "binary")))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "그룹 또는 현재 공개 사진 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "PROFILE_PHOTO_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/api/v1/groups/{groupId}/member-profile-photos", produces = MediaType.IMAGE_JPEG_VALUE)
	ResponseEntity<byte[]> getPublicMemberPhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId,
			@RequestParam("key") String key);


	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroupMemberPublicProfiles", summary = "그룹 구성원 공개 프로필 조회",
			description = "가입을 완료한 활성 회원은 소속 그룹과 관계없이 활성 그룹 구성원의 사진·닉네임·관심사·자기소개와 정식 그룹장 여부를 조회한다. 연 나이·성별은 본인이 공개한 항목만 키를 포함한다.")
	@ApiResponse(responseCode = "200", description = "구성원 공개 프로필",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = GroupResponse.PublicProfiles.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 그룹 ID", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/groups/{groupId}/member-profiles")
	ResponseEntity<GroupResponse.PublicProfiles> getPublicMemberProfiles(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "그룹 ID", required = true) @PathVariable("groupId") long groupId);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroups", summary = "홈 그룹 목록 및 필터 조회",
			description = "활성 그룹 카드를 이름·지역·그룹 성별 구성·관심사 조건으로 조회합니다. 상위 지역은 하위 활성 지역으로 확장하고 단일 동 그룹을 우선 정렬합니다. API 명세가 확정되지 않은 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "그룹 카드 페이지", content = @Content(schema = @Schema(implementation = GroupResponse.Page.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 검색 조건 또는 커서", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "그룹 제한 상태 또는 단일 동 인접 경계 연동 미연결", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/groups")
	ResponseEntity<GroupResponse.Page> list(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "전국 그룹명·활성 관심사명 검색. 그룹명 완전 일치, 부분 일치, 관심사 일치 순으로 정렬") @RequestParam(value = "name", required = false) String name,
			@Parameter(description = "행정구역 코드. 여러 코드 반복 입력") @RequestParam(value = "regionCode", required = false) java.util.List<String> regionCodes,
			@Parameter(description = "그룹 실제 멤버 성별 구성") @RequestParam(value = "gender", required = false) String gender,
			@Parameter(description = "하나 이상 일치할 관심사 ID. 여러 ID는 반복 입력") @RequestParam(value = "interestId", required = false) java.util.List<Short> interestIds,
			@RequestParam(value = "minAge", required = false) Short minAge,
			@RequestParam(value = "maxAge", required = false) Short maxAge,
			@Parameter(description = "다음 페이지 커서") @RequestParam(value = "cursor", required = false) String cursor);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "createGroup", summary = "그룹 생성",
			description = "같은 회원·생성 키·본문 재시도는 최초 ID와 시각을 반환합니다. 그룹 채팅방과 그룹장 최초 참여 기록은 그룹과 같은 DB 트랜잭션에서 저장합니다. 활성 회원의 프로필 및 사진 소유권을 검증합니다.")
	@ApiResponse(responseCode = "201", description = "최초 생성 또는 동일 요청 재시도",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = GroupResponse.Created.class)))
	@ApiResponse(responseCode = "400", description = "입력·생성 키·지역·관심사·사진 오류",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "그룹 생성 자격 없음",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "소속·그룹장 한도 또는 생성 키 재사용 충돌",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류. 내부 원인은 응답에 포함하지 않음",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "필수 연동 미연결",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(value = "/api/v1/groups", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<GroupResponse.Created> create(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "한 생성 동작에서 재사용할 UUID", required = true, schema = @Schema(type = "string", format = "uuid"))
			@RequestHeader(value = "Idempotency-Key", required = false) String requestKey,
			@Valid @RequestBody GroupRequest.Create request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "updateGroup", summary = "그룹 정보 수정",
			description = "정식 또는 임시 그룹장이 활성 그룹의 이름·사진·소개·지역·관심사를 전체 교체합니다. 진행 중 투표의 대상·표·마감은 유지하고 변경 안내를 요청합니다.")
	@ApiResponse(responseCode = "200", description = "수정한 그룹 상세", content = @Content(schema = @Schema(implementation = GroupResponse.Detail.class)))
	@ApiResponse(responseCode = "400", description = "요청·지역·관심사·사진 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "GROUP_UPDATE_FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "존재하지 않거나 해체된 그룹", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "GROUP_INTEGRATION_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping(value = "/api/v1/groups/{groupId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<GroupResponse.Detail> update(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "그룹 ID", required = true) @PathVariable("groupId") long groupId,
			@Valid @RequestBody GroupRequest.Update request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroupDetail", summary = "그룹 상세 조회",
			description = "활성 세션 회원은 그룹 소속과 관계없이 활성 그룹 상세를 조회합니다. 해체된 그룹은 찾을 수 없음으로 응답합니다.")
	@ApiResponse(responseCode = "200", description = "그룹 상세",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = GroupResponse.Detail.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 그룹 ID", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "존재하지 않거나 해체된 그룹", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/groups/{groupId}")
	ResponseEntity<GroupResponse.Detail> getDetail(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "그룹 ID", required = true) @PathVariable("groupId") long groupId);
}
