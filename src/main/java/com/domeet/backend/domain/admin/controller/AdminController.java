package com.domeet.backend.domain.admin.controller;

import com.domeet.backend.domain.admin.controller.docs.AdminApi;
import com.domeet.backend.domain.admin.dto.AdminRequest;
import com.domeet.backend.domain.admin.dto.AdminResponse;
import com.domeet.backend.domain.admin.service.TemporaryRestrictionService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminController implements AdminApi {
	private final TemporaryRestrictionService restrictions;

	public AdminController(TemporaryRestrictionService restrictions) {
		this.restrictions = restrictions;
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
