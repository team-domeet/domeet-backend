package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentRegionAdjacencyProvider implements RegionAdjacencyProvider {

	private final Map<String, List<String>> fixtures;

	public DevelopmentRegionAdjacencyProvider(@Value("${domeet.group.mock.adjacency-fixtures:}") String configuration) {
		var parsed = new HashMap<String, List<String>>();
		if (!configuration.isBlank()) {
			for (String fixture : configuration.split(";")) {
				String[] fields = fixture.split("=", -1);
				if (fields.length != 2 || fields[0].isBlank() || parsed.containsKey(fields[0])) {
					throw new IllegalArgumentException("Invalid region adjacency fixture");
				}
				List<String> adjacentCodes = fields[1].isBlank() ? List.of()
						: Arrays.stream(fields[1].split(",", -1)).map(String::trim).toList();
				if (adjacentCodes.stream().anyMatch(String::isBlank)
						|| adjacentCodes.stream().distinct().count() != adjacentCodes.size()) {
					throw new IllegalArgumentException("Invalid region adjacency fixture");
				}
				parsed.put(fields[0].trim(), adjacentCodes);
			}
		}
		this.fixtures = Map.copyOf(parsed);
	}

	@Override
	public List<String> adjacentRegionCodes(String regionCode) {
		List<String> codes = fixtures.get(regionCode);
		if (codes == null) {
			throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
		}
		return codes;
	}
}
