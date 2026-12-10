package com.domeet.backend.domain.admin.controller;

import com.domeet.backend.domain.admin.controller.docs.AdminApi;
import com.domeet.backend.domain.admin.dto.AdminRequest;
import com.domeet.backend.domain.admin.dto.AdminResponse;
import com.domeet.backend.domain.admin.repository.SanctionAppealRepository;
import com.domeet.backend.domain.admin.service.SanctionAppealService;
import com.domeet.backend.domain.admin.service.TemporaryRestrictionService;
import com.domeet.backend.domain.report.dto.ReportRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AdminController implements AdminApi {
	private final TemporaryRestrictionService restrictions;
	private final SanctionAppealService appeals;

	public AdminController(TemporaryRestrictionService restrictions, SanctionAppealService appeals) {
		this.restrictions = restrictions;
		this.appeals = appeals;
	}

	@Override
	public ResponseEntity<AdminResponse.IdentityAttempt> startAppealIdentity(String authorization, long sanctionId) {
		var attempt = appeals.startIdentity(authorization, sanctionId);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AdminResponse.IdentityAttempt(attempt.id(), attempt.storeId(), attempt.channelKey(), attempt.expiresAt()));
	}

	@Override
	public ResponseEntity<AdminResponse.AppealReceipt> submitAppeal(String authorization, long sanctionId,
			AdminRequest.SubmitAppeal request) {
		return submitAppeal(authorization, sanctionId, request, null);
	}

	@Override
	public ResponseEntity<AdminResponse.AppealReceipt> submitAppealWithPhoto(String authorization, long sanctionId,
			AdminRequest.SubmitAppeal request, MultipartFile photo) {
		return submitAppeal(authorization, sanctionId, request, photo);
	}

	private ResponseEntity<AdminResponse.AppealReceipt> submitAppeal(String authorization, long sanctionId,
			AdminRequest.SubmitAppeal request, MultipartFile photo) {
		long id = appeals.submit(authorization, sanctionId, request.verificationId(), request.reason().strip(), photo);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AdminResponse.AppealReceipt(id, "RECEIVED"));
	}

	@Override
	public ResponseEntity<byte[]> readAppealPhoto(String authorization, long appealId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
				.body(appeals.readPhoto(authorization, appealId));
	}

	@Override
	public ResponseEntity<Void> extendAppealPhoto(String authorization, long appealId,
			ReportRequest.RetentionExtension request) {
		appeals.extendPhoto(authorization, appealId, request.expiresAt(), request.basis().name() + ": " + request.reason().strip());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<AdminResponse.OwnAppeal> readOwnAppeal(String authorization, long sanctionId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ownAppeal(appeals.readOwn(authorization, sanctionId)));
	}

	@Override
	public ResponseEntity<AdminResponse.AppealPage> listAppeals(String authorization, Long beforeId) {
		var results = appeals.list(authorization, beforeId);
		var items = results.items().stream()
				.map(row -> new AdminResponse.AppealReview(ownAppeal(row), row.getReason(), row.getReviewerId(),
						row.getHasAttachment())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new AdminResponse.AppealPage(items, results.nextBeforeId()));
	}

	@Override
	public ResponseEntity<Void> extendAppeal(String authorization, long appealId, AdminRequest.ExtendAppeal request) {
		appeals.extend(authorization, appealId, request.days(), request.reason().strip());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> resolveAppeal(String authorization, long appealId, AdminRequest.ResolveAppeal request) {
		appeals.complete(authorization, appealId, SanctionAppealService.Outcome.valueOf(request.outcome().name()),
				request.reason().strip());
		return ResponseEntity.noContent().build();
	}

	private AdminResponse.OwnAppeal ownAppeal(SanctionAppealRepository.AppealRow row) {
		return new AdminResponse.OwnAppeal(row.getId(), row.getSanctionId(), row.getStatus(), row.getDueAt(),
				row.getResult(), row.getDecisionReason(), row.getCreatedAt());
	}

	@Override
	public ResponseEntity<AdminResponse.Sanction> issueFormal(String authorization, long userId,
			AdminRequest.IssueSanction request) {
		var type = TemporaryRestrictionService.FormalType.valueOf(request.type().name());
		var row = restrictions.issueFormal(authorization, userId, type, request.reason().strip());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(sanction(row));
	}

	@Override
	public ResponseEntity<AdminResponse.Sanction> issueFromReport(String authorization, long reportId,
			AdminRequest.IssueSanction request) {
		var type = TemporaryRestrictionService.FormalType.valueOf(request.type().name());
		var row = restrictions.issueFromReport(authorization, reportId, type, request.reason().strip());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(sanction(row));
	}

	@Override
	public ResponseEntity<Void> releaseFormal(String authorization, long userId, long sanctionId,
			AdminRequest.ReleaseSuspension request) {
		restrictions.releaseFormal(authorization, userId, sanctionId, request.reason().strip());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<AdminResponse.Sanction> readOwnSuspension(String authorization) {
		return restrictions.readOwnSuspension(authorization)
				.map(row -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(sanction(row)))
				.orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
	}

	private AdminResponse.Sanction sanction(TemporaryRestrictionService.FormalSanction row) {
		return new AdminResponse.Sanction(row.id(), row.type().name(), row.reason(), row.startsAt(), row.endsAt());
	}

	@Override
	public ResponseEntity<AdminResponse.Restriction> start(String authorization, long userId,
			AdminRequest.StartRestriction request) {
		var row = restrictions.start(authorization, userId, request.days(), request.reason().strip());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new AdminResponse.Restriction(row.id(), row.startsAt(), row.endsAt()));
	}

	@Override
	public ResponseEntity<Void> release(String authorization, long userId, long restrictionId,
			AdminRequest.ReleaseRestriction request) {
		restrictions.release(authorization, userId, restrictionId, request.reason().strip());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<AdminResponse.RestrictionStatus> readOwn(String authorization) {
		var status = restrictions.readOwn(authorization)
				.map(row -> new AdminResponse.RestrictionStatus(true, row.startsAt(), row.endsAt()))
				.orElseGet(() -> new AdminResponse.RestrictionStatus(false, null, null));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(status);
	}
}
