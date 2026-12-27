package com.domeet.backend.domain.admin.controller;

import com.domeet.backend.domain.admin.controller.docs.AdminApi;
import com.domeet.backend.domain.admin.dto.AdminRequest;
import com.domeet.backend.domain.admin.dto.AdminResponse;
import com.domeet.backend.domain.admin.repository.SanctionAppealRepository;
import com.domeet.backend.domain.admin.service.SanctionAppealService;
import com.domeet.backend.domain.admin.service.TemporaryRestrictionService;
import com.domeet.backend.domain.admin.service.OperatorConsoleService;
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
	private final OperatorConsoleService operators;

	public AdminController(TemporaryRestrictionService restrictions, SanctionAppealService appeals, OperatorConsoleService operators) {
		this.restrictions = restrictions;
		this.appeals = appeals;
		this.operators = operators;
	}

	@Override
	public ResponseEntity<Void> setDiscoveryVisibility(String authorization, long groupId, AdminRequest.DiscoveryVisibility request) {
		operators.setDiscoveryHidden(authorization, groupId, request.hidden());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<AdminResponse.OperatorSession> readOperatorSession(String authorization) {
		var session = operators.session(authorization);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new AdminResponse.OperatorSession(session.id(), session.role()));
	}

	@Override
	public ResponseEntity<AdminResponse.UserSanctions> readUserSanctions(String authorization, long userId) {
		var result = operators.readSanctions(authorization, userId);
		var active = result.activeRestriction();
		var restriction = active == null ? null : new AdminResponse.Sanction(active.id(), active.type(), active.reason(), active.startsAt(), active.endsAt());
		var history = result.history().stream().map(row -> new AdminResponse.SanctionHistoryItem(row.id(), row.type(), row.reason(),
				row.status(), row.startsAt(), row.endsAt(), row.reportId())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new AdminResponse.UserSanctions(result.userId(), result.accountStatus(), restriction, history));
	}

	@Override
	public ResponseEntity<AdminResponse.AppealDetail> readAdminAppeal(String authorization, long appealId) {
		var row = appeals.readAdminAppeal(authorization, appealId);
		var review = new AdminResponse.AppealReview(ownAppeal(row), row.getReason(), row.getReviewerId(), row.getHasAttachment());
		var sanction = new AdminResponse.Sanction(row.getSanctionId(), row.getSanctionType(), row.getSanctionReason(),
				row.getSanctionStartsAt(), row.getSanctionEndsAt());
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new AdminResponse.AppealDetail(review, row.getUserId(),
				row.getOriginalAdminId(), sanction, row.getSanctionStatus(), row.getReportId(), row.getExtended()));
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
