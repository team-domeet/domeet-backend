package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.controller.docs.AuthApi;
import com.domeet.backend.domain.auth.dto.AuthRequest.SocialLogin;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupProgress;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupRequired;
import com.domeet.backend.domain.auth.service.AuthService;
import com.domeet.backend.domain.terms.dto.TermsRequest.Consent;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController implements AuthApi {

	private final AuthService auth;

	public AuthController(AuthService auth) {
		this.auth = auth;
	}

	@Override
	public ResponseEntity<SignupRequired> login(SocialLogin request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.login(request));
	}

	@Override
	public ResponseEntity<SignupProgress> consent(String authorization, Consent request) {
		return ResponseEntity.ok(auth.consent(authorization, request));
	}

	@Override
	public ResponseEntity<IdentityVerificationStart> startIdentityVerification(String authorization) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(auth.startIdentityVerification(authorization));
	}

	@Override
	public ResponseEntity<IdentityVerificationConfirm> confirmIdentityVerification(UUID id, String authorization) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(auth.confirmIdentityVerification(id, authorization));
	}
}
