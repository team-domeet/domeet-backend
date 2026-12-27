package com.domeet.backend.domain.region.controller;

import com.domeet.backend.domain.region.controller.docs.RegionApi;
import com.domeet.backend.domain.region.service.RegionService;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RegionController implements RegionApi {
	private final RegionService regions;

	public RegionController(RegionService regions) {
		this.regions = regions;
	}

	@Override
	public ResponseEntity<RegionResponse.Options> list(String authorization, String parentCode, String q) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(regions.list(authorization, parentCode, q));
	}

	@Override
	public ResponseEntity<RegionResponse.Feature> boundary(String authorization, String code) {
		return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
				.body(regions.boundary(authorization, code));
	}

	@Override
	public ResponseEntity<RegionResponse.Item> resolve(String authorization, RegionRequest.Point point) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(regions.resolve(authorization, point.longitude(), point.latitude()));
	}
}
