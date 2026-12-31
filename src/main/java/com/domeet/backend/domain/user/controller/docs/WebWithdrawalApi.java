package com.domeet.backend.domain.user.controller.docs;

import com.domeet.backend.domain.user.dto.WebWithdrawalResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/api/v1/account-deletion")
public interface WebWithdrawalApi {
	@PostMapping("/start")
	@ApiResponse(responseCode = "200", description = "같은 브라우저 세션에서 사용할 포트원 요청 정보")
	@ApiResponse(responseCode = "400", description = "시작 헤더 누락 또는 오류")
	@ApiResponse(responseCode = "503", description = "운영 인증 채널 미설정")
	@Operation(summary = "웹 탈퇴 전용 포트원 인증 시작", description = "X-Withdrawal-Step: start. 같은 브라우저에서 15분 이내 완료. LIVE 채널 전용.")
	ResponseEntity<WebWithdrawalResponse.Start> start(@RequestHeader("X-Withdrawal-Step") String step,
			HttpServletRequest request);

	@PostMapping("/verify")
	@ApiResponse(responseCode = "200", description = "인증 완료. 계정 유지")
	@ApiResponse(responseCode = "400", description = "단계 불일치 또는 잘못된 확인 값")
	@ApiResponse(responseCode = "409", description = "인증 미완료, 시도 만료 또는 활성 계정 확인 실패")
	@ApiResponse(responseCode = "422", description = "CI 미제공")
	@ApiResponse(responseCode = "503", description = "인증 조회 실패")
	@Operation(summary = "웹 탈퇴 본인확인", description = "시작 단계의 token을 한 번 사용. 서버에서 CI를 대조하고 최종 확인용 token 발급.")
	ResponseEntity<WebWithdrawalResponse.Verified> verify(@RequestHeader("X-Withdrawal-Step") String token,
			HttpServletRequest request);

	@PostMapping("/confirm")
	@Operation(summary = "웹 탈퇴 최종 확정", description = "같은 브라우저의 본인확인 단계에서 받은 일회용 token 필요. 취소 시 호출하지 않음.")
	@ApiResponse(responseCode = "204", description = "탈퇴 완료")
	@ApiResponse(responseCode = "400", description = "최종 확인 값 오류 또는 재사용")
	@ApiResponse(responseCode = "409", description = "인증 만료 또는 계정 변경")
	@ApiResponse(responseCode = "503", description = "소셜 연결 해제 실패")
	ResponseEntity<Void> confirm(@RequestHeader("X-Withdrawal-Step") String token, HttpServletRequest request);
}
