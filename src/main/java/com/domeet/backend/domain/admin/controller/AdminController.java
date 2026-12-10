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
