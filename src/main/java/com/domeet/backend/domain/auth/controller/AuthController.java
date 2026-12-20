package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.controller.docs.AuthApi;
import com.domeet.backend.domain.auth.dto.AuthRequest;
import com.domeet.backend.domain.auth.dto.AuthResponse;
import com.domeet.backend.domain.auth.dto.AuthRequest.Consent;
import com.domeet.backend.domain.auth.dto.AuthRequest.SocialLogin;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupProgress;
import com.domeet.backend.domain.auth.dto.AuthResponse.LoginResult;
import com.domeet.backend.domain.auth.service.AuthService;
import com.domeet.backend.domain.auth.service.SocialLoginAttemptService;
import com.domeet.backend.domain.auth.service.SocialAccountLinkService;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AuthController implements AuthApi {

	private final AuthService auth;
	private final SocialLoginAttemptService loginAttempts;
	private final SocialAccountLinkService links;

	public AuthController(AuthService auth, SocialLoginAttemptService loginAttempts, SocialAccountLinkService links) {
		this.auth = auth;
		this.loginAttempts = loginAttempts;
		this.links = links;
	}

	@Override
	public ResponseEntity<AuthResponse.LinkedSocialAccounts> listLinkedSocialAccounts(String authorization) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new AuthResponse.LinkedSocialAccounts(links.list(authorization)));
	}

	@Override
	public ResponseEntity<AuthResponse.LoginAttempt> createSocialAccountLinkAttempt(String authorization, AuthRequest.LinkAttempt request) {
		return linkAttempt(links.start(authorization, request.provider()));
	}

	@Override
	public ResponseEntity<AuthResponse.LoginAttempt> reauthenticateSocialAccount(String authorization, AuthRequest.LinkReauthentication request) {
		var existing = request.existing();
		return linkAttempt(links.reauthenticate(authorization, existing.provider(), existing.attemptId(), existing.idToken(), request.targetProvider()));
	}

	@Override
	public ResponseEntity<AuthResponse.LinkedSocialAccounts> linkSocialAccount(String authorization, AuthRequest.LinkProof request) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AuthResponse.LinkedSocialAccounts(links.link(authorization, request.provider(), request.attemptId(), request.idToken())));
	}

	private ResponseEntity<AuthResponse.LoginAttempt> linkAttempt(SocialLoginAttemptService.Issued attempt) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AuthResponse.LoginAttempt(attempt.attemptId(), attempt.nonce(), attempt.expiresIn()));
	}

	@Override
	public ResponseEntity<AuthResponse.LoginAttempt> createLoginAttempt(AuthRequest.LoginAttempt request) {
		var attempt = loginAttempts.issue(request.provider());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AuthResponse.LoginAttempt(attempt.attemptId(), attempt.nonce(), attempt.expiresIn()));
	}

	@Override
	public ResponseEntity<AuthResponse.SignupPhoto> uploadPhoto(String authorization, MultipartFile photo) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(auth.uploadPhoto(authorization, photo));
	}

	@Override
	public ResponseEntity<AuthResponse.ProfileSaved> saveProfile(String authorization, AuthRequest.ProfileDraft draft) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.saveProfile(authorization, draft));
	}

	@Override
	public ResponseEntity<AuthResponse.SignupCompleted> completeSignup(String authorization, AuthRequest.CompleteSignup request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.completeSignup(authorization, request));
	}

	@Override
	public ResponseEntity<Void> logoutAll(String authorization) {
		auth.logoutAll(authorization);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<Void> logout(String authorization) {
		auth.logout(authorization);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<AuthResponse.RefreshedTokens> refresh(AuthRequest.Refresh request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.refresh(request));
	}

	@Override
	public ResponseEntity<LoginResult> login(SocialLogin request) {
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
