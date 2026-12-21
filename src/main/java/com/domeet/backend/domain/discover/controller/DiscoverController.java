package com.domeet.backend.domain.discover.controller;

import com.domeet.backend.domain.discover.controller.docs.DiscoverApi;
import com.domeet.backend.domain.discover.service.DiscoverService;
import com.domeet.backend.domain.discover.service.DiscoverFilterService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DiscoverController implements DiscoverApi {

	private final DiscoverService discover;
	private final DiscoverFilterService filters;

	public DiscoverController(DiscoverService discover, DiscoverFilterService filters) {
		this.discover = discover;
		this.filters = filters;
	}

	@Override
	public ResponseEntity<DiscoverResponse.Filter> getFilter(String authorization) {
		return filterResponse(filters.get(authorization));
	}

	@Override
	public ResponseEntity<DiscoverResponse.Filter> applyFilter(String authorization, DiscoverRequest.Filter request) {
		return filterResponse(filters.apply(authorization, new DiscoverFilterService.Selection(request.gender(),
				request.minAge(), request.maxAge(), request.regionCodes(), request.interestIds())));
	}

	@Override
	public ResponseEntity<DiscoverResponse.FilterOptions> getFilterOptions(String authorization) {
		var options = filters.options(authorization);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new DiscoverResponse.FilterOptions(
				options.regions().stream().map(row -> new DiscoverResponse.FilterRegion(row.code(), row.name(), row.parentCode(), row.level())).toList(),
				options.interests().stream().map(row -> new DiscoverResponse.FilterInterest(row.id(), row.name())).toList()));
	}

	private ResponseEntity<DiscoverResponse.Filter> filterResponse(DiscoverFilterService.Selection filter) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new DiscoverResponse.Filter(filter.gender(),
				filter.minAge(), filter.maxAge(), filter.regionCodes(), filter.interestIds()));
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
