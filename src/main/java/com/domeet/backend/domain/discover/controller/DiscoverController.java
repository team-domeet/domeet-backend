package com.domeet.backend.domain.discover.controller;

import com.domeet.backend.domain.discover.controller.docs.DiscoverApi;
import com.domeet.backend.domain.discover.service.DiscoverService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DiscoverController implements DiscoverApi {

	private final DiscoverService discover;

	public DiscoverController(DiscoverService discover) {
		this.discover = discover;
	}

	@Override
	public ResponseEntity<Void> favorite(String authorization, long groupId) {
		discover.favorite(authorization, groupId);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<Void> unfavorite(String authorization, long groupId) {
		discover.unfavorite(authorization, groupId);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}
}
