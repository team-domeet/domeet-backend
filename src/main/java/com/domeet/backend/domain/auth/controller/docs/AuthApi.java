package com.domeet.backend.domain.auth.controller.docs;

import com.domeet.backend.domain.auth.dto.AuthRequest;
import com.domeet.backend.domain.auth.dto.AuthResponse;
import com.domeet.backend.domain.auth.dto.AuthRequest.Consent;
import com.domeet.backend.domain.auth.dto.AuthRequest.SocialLogin;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupProgress;
import com.domeet.backend.domain.auth.dto.AuthResponse.LoginResult;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "인증·가입")
@RequestMapping("/api/v1/auth")
@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류. 내부 원인은 응답에 포함하지 않음",
		content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
				schema = @Schema(implementation = ErrorResponse.class),
				examples = @ExampleObject(value = "{\"code\":\"INTERNAL_SERVER_ERROR\",\"message\":\"서버 내부 오류입니다.\"}")))
public interface AuthApi {
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "listLinkedSocialAccounts", summary = "현재 회원 소셜 연결 목록")
	@ApiResponse(responseCode = "200", description = "연결된 제공자 목록")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/social-accounts")
	ResponseEntity<AuthResponse.LinkedSocialAccounts> listLinkedSocialAccounts(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "createSocialAccountLinkAttempt", summary = "기존 소셜 계정 재인증 시도 발급")
	@ApiResponse(responseCode = "201", description = "현재 세션의 기존 계정 인증 시도")
	@ApiResponse(responseCode = "403", description = "기존 제공자 미연결", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/social-account-link-attempts", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.LoginAttempt> createSocialAccountLinkAttempt(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody AuthRequest.LinkAttempt request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "reauthenticateSocialAccount", summary = "기존 소셜 재인증 및 새 제공자 인증 시도 발급")
	@ApiResponse(responseCode = "201", description = "동일 세션의 새 제공자 인증 시도")
	@ApiResponse(responseCode = "403", description = "현재 회원의 기존 계정 불일치", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "이미 연결된 제공자", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/social-account-link-reauthentications", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.LoginAttempt> reauthenticateSocialAccount(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody AuthRequest.LinkReauthentication request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "linkSocialAccount", summary = "재인증한 회원의 새 소셜 계정 연결")
	@ApiResponse(responseCode = "201", description = "연결 완료 및 현재 제공자 목록")
	@ApiResponse(responseCode = "401", description = "인증 결과 또는 세션 불일치", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "제공자 또는 소셜 계정 연결 충돌", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/social-account-links", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.LinkedSocialAccounts> linkSocialAccount(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody AuthRequest.LinkProof request);

	@Operation(operationId = "createSocialLoginAttempt", summary = "카카오·Apple 로그인 시도 발급")
	@ApiResponse(responseCode = "201", description = "로그인 시도 발급",
			content = @Content(schema = @Schema(implementation = AuthResponse.LoginAttempt.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 제공자",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "SOCIAL_LOGIN_UNAVAILABLE",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/social-login-attempts", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.LoginAttempt> createLoginAttempt(@Valid @RequestBody AuthRequest.LoginAttempt request);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "uploadSignupPhoto", summary = "가입 프로필 사진 업로드")
	@ApiResponse(responseCode = "201", description = "사진 업로드 완료")
	@PostMapping(path = "/signup/profile-photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<AuthResponse.SignupPhoto> uploadPhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@RequestPart("photo") MultipartFile photo);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "saveSignupProfile", summary = "가입 프로필 초안 저장")
	@PutMapping(path = "/signup/profile", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.ProfileSaved> saveProfile(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody AuthRequest.ProfileDraft draft);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "completeSignup", summary = "관심사 제출 및 회원가입 완료",
			description = "issueSession=true인 최초 완료 요청은 로그인 세션을 함께 발급한다. 완료된 가입의 재제출에는 가입 완료 결과만 반환한다.")
	@PostMapping(path = "/signup/completions", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.SignupCompleted> completeSignup(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody AuthRequest.CompleteSignup request);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "logoutCurrentSession", summary = "현재 기기 로그아웃")
	@ApiResponse(responseCode = "204", description = "요청에 사용된 세션 폐기 완료",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content)
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰 또는 세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "로그아웃 서비스 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/logouts")
	ResponseEntity<Void> logout(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "logoutAllSessions", summary = "모든 기기 로그아웃")
	@ApiResponse(responseCode = "204", description = "현재 기기를 포함한 회원의 세션 폐기 완료",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content)
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "LOGOUT_UNAVAILABLE",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/all-device-logouts")
	ResponseEntity<Void> logoutAll(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "refreshTokens", summary = "로그인 세션 토큰 갱신")
	@ApiResponse(responseCode = "200", description = "같은 세션에 대해 토큰 한 쌍 갱신",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = AuthResponse.RefreshedTokens.class)))
	@ApiResponse(responseCode = "400", description = "요청 본문 또는 토큰 형식 오류",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효한 토큰 또는 이용 가능한 세션이 없음",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "토큰 갱신 서비스 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/token-refreshes", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<AuthResponse.RefreshedTokens> refresh(@Valid @RequestBody AuthRequest.Refresh request);

	@Operation(operationId = "socialLogin", summary = "소셜 로그인 및 가입 진입",
			description = "Google·카카오 활성 회원에게 로그인 세션을 발급하고 신규·가입 중 계정에는 가입 토큰을 발급합니다. 카카오는 로그인 시도 ID가 필요합니다.")
	@ApiResponse(responseCode = "200", description = "기존 활성 회원 로그인 또는 가입 진행",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(oneOf = {AuthResponse.LoggedIn.class, AuthResponse.SignupRequired.class},
							discriminatorProperty = "result", discriminatorMapping = {
								@DiscriminatorMapping(value = "LOGGED_IN", schema = AuthResponse.LoggedIn.class),
								@DiscriminatorMapping(value = "SIGNUP_REQUIRED", schema = AuthResponse.SignupRequired.class)
							})))
	@ApiResponse(responseCode = "400", description = "요청 형식 또는 필수 입력값 오류",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 Google ID 토큰",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SOCIAL_TOKEN\",\"message\":\"소셜 인증 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "501", description = "미지원 제공자 또는 로그인할 수 없는 기존 회원",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SOCIAL_LOGIN_NOT_IMPLEMENTED\",\"message\":\"아직 지원하지 않는 로그인 경로입니다.\"}")))
	@ApiResponse(responseCode = "503", description = "인증 설정·토큰 검증·저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SOCIAL_LOGIN_UNAVAILABLE\",\"message\":\"소셜 로그인을 사용할 수 없습니다.\"}")))
	@PostMapping(path = "/social-logins", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<LoginResult> login(@Valid @RequestBody SocialLogin request);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "consentToSignupTerms", summary = "필수 약관 동의",
			description = "개발용 초안입니다. DOMEET_DRAFT_TERMS_ENABLED=true에서 service·privacy의 draft-1에 동의합니다.")
	@ApiResponse(responseCode = "200", description = "약관 동의 완료",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = SignupProgress.class),
					examples = @ExampleObject(value = "{\"nextStep\":\"IDENTITY_VERIFICATION\"}")))
	@ApiResponse(responseCode = "400", description = "요청 형식 오류 또는 필수 약관 목록·버전 불일치",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = {
						@ExampleObject(name = "약관 불일치", value = "{\"code\":\"INVALID_TERMS_CONSENTS\",\"message\":\"필수 약관 목록 또는 버전이 일치하지 않습니다.\"}"),
						@ExampleObject(name = "입력 형식 오류", value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")
					}))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "회원 상태 또는 가입 단계 충돌",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "503", description = "초안 동의 비활성화 또는 저장소·토큰 검증 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_TERMS_UNAVAILABLE\",\"message\":\"약관 동의를 처리할 수 없습니다.\"}")))
	@PostMapping(path = "/signup/terms-consents", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<SignupProgress> consent(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody Consent request);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "startSignupIdentityVerification", summary = "본인인증 테스트 시도 발급",
			description = "약관 동의를 마친 가입 중 회원에게 포트원 SDK 요청 정보를 발급합니다. 취소·실패 후 새 시도를 발급받습니다.")
	@ApiResponse(responseCode = "201", description = "본인인증 시도 발급",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = IdentityVerificationStart.class)))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "회원 상태 또는 가입 단계 충돌",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "503", description = "포트원 본인인증 채널·조회 또는 저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_UNAVAILABLE\",\"message\":\"본인인증을 처리할 수 없습니다.\"}")))
	@PostMapping("/signup/identity-verifications")
	ResponseEntity<IdentityVerificationStart> startIdentityVerification(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "signupBearer")
	@Operation(operationId = "confirmSignupIdentityVerification", summary = "본인인증 결과와 가입 자격 확인",
			description = "서버가 본인인증 결과를 조회하고 가입 연령과 중복 여부를 검사합니다. 통과 시 프로필 단계로 이동합니다.")
	@ApiResponse(responseCode = "200", description = "본인인증 결과 확인",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = IdentityVerificationConfirm.class)))
	@ApiResponse(responseCode = "400", description = "시도 ID가 UUID 형식이 아님",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "404", description = "현재 회원에게 유효한 시도가 없음",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND\",\"message\":\"본인인증 시도를 찾을 수 없습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "시도 만료·가입 상태 충돌·포트원 인증 미완료·중복 가입. 본인확인 후 연결된 제공자 이름을 안내한다.",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = {
						@ExampleObject(name = "만료", value = "{\"code\":\"IDENTITY_VERIFICATION_ATTEMPT_EXPIRED\",\"message\":\"본인인증 시도가 만료되었습니다.\"}"),
						@ExampleObject(name = "가입 상태 충돌", value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}"),
						@ExampleObject(name = "인증 미완료", value = "{\"code\":\"IDENTITY_VERIFICATION_NOT_COMPLETED\",\"message\":\"본인인증이 완료되지 않았습니다.\"}"),
						@ExampleObject(name = "중복 가입", value = "{\"code\":\"SIGNUP_IDENTITY_DUPLICATE\",\"message\":\"이미 가입한 계정이 있습니다. Google·카카오 계정으로 로그인해 주세요.\"}")
					}))
	@ApiResponse(responseCode = "503", description = "포트원 본인인증 채널·조회 또는 저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_UNAVAILABLE\",\"message\":\"본인인증을 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "422", description = "출생일 오류·가입 연령 미달·CI 누락",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/signup/identity-verifications/{id}/confirm")
	ResponseEntity<IdentityVerificationConfirm> confirmIdentityVerification(
			@Parameter(description = "본인인증 시도 ID") @PathVariable("id") UUID id,
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);
}
