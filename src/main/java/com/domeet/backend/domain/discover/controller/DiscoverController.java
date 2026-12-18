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
	public ResponseEntity<DiscoverResponse.RecentGroups> listRecentGroups(String authorization) {
		var groups = discover.listRecentGroups(authorization).stream()
				.map(group -> new DiscoverResponse.RecentGroup(group.groupId(), group.name(), group.profileImageKey(),
						new DiscoverResponse.Region(group.region().code(), group.region().name()),
						group.memberCount(), group.viewedAt())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new DiscoverResponse.RecentGroups(groups));
	}

	@Override
	public ResponseEntity<Void> deleteRecentGroup(String authorization, long groupId) {
		discover.deleteRecentGroup(authorization, groupId);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<DiscoverResponse.FavoriteGroups> listFavorites(String authorization, String cursor) {
		var page = discover.listFavorites(authorization, cursor);
		var groups = page.groups().stream().map(group -> new DiscoverResponse.FavoriteGroup(group.groupId(), group.name(),
				group.profileImageKey(), new DiscoverResponse.Region(group.region().code(), group.region().name()),
				group.memberCount(), group.favoritedAt())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new DiscoverResponse.FavoriteGroups(groups, page.nextCursor()));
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
