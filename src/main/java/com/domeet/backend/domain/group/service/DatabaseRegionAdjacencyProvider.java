package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.group.repository.GroupDiscoveryRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class DatabaseRegionAdjacencyProvider implements RegionAdjacencyProvider {

	private final GroupDiscoveryRepository discovery;

	public DatabaseRegionAdjacencyProvider(GroupDiscoveryRepository discovery) {
		this.discovery = discovery;
	}

	@Override
	public List<String> adjacentRegionCodes(String regionCode) {
		var adjacent = discovery.findAdjacentRegionCodes(regionCode);
		if (adjacent.isEmpty() && !discovery.hasBoundary(regionCode)) {
			throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
		}
		return adjacent;
	}
}
