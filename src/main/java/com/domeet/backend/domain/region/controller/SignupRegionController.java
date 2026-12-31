package com.domeet.backend.domain.region.controller;

import com.domeet.backend.domain.region.controller.docs.SignupRegionApi;
import com.domeet.backend.domain.region.service.RegionService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SignupRegionController implements SignupRegionApi {
	private final RegionService regions;

	public SignupRegionController(RegionService regions) {
		this.regions = regions;
	}

	@Override
	public ResponseEntity<RegionResponse.Item> resolve(String authorization, RegionRequest.Point point) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(regions.resolveForSignup(authorization, point.longitude(), point.latitude()));
	}
}
