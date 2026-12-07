package com.domeet.backend.domain.group.service;

import java.util.List;

public interface RegionAdjacencyProvider {
	List<String> adjacentRegionCodes(String regionCode);
}
