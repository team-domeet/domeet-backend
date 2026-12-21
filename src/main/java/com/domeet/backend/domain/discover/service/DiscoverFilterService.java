package com.domeet.backend.domain.discover.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.discover.entity.UserDiscoverFilter;
import com.domeet.backend.domain.discover.repository.UserDiscoverFilterRepository;
import com.domeet.backend.domain.group.enums.GroupGenderFilter;
import com.domeet.backend.domain.interest.repository.InterestRepository;
import com.domeet.backend.domain.region.repository.RegionRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiscoverFilterService {
	private final LoginSessionService sessions;
	private final UserRepository users;
	private final UserDiscoverFilterRepository filters;
	private final RegionRepository regions;
	private final InterestRepository interests;
	private final DatabaseClock clock;

	public DiscoverFilterService(LoginSessionService sessions, UserRepository users, UserDiscoverFilterRepository filters,
			RegionRepository regions, InterestRepository interests, DatabaseClock clock) {
		this.sessions = sessions;
		this.users = users;
		this.filters = filters;
		this.regions = regions;
		this.interests = interests;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Options options(String authorization) {
		sessions.requireActiveMember(authorization);
		return new Options(regions.findActiveHierarchy().stream()
				.map(row -> new Region(row.getCode(), row.getName(), row.getParentCode(), row.getLevel())).toList(),
				interests.findActiveInterests().stream().map(row -> new Interest(row.getId(), row.getName())).toList());
	}

	@Transactional(readOnly = true)
	public Selection get(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return filters.findById(userId).map(this::selection)
				.orElse(new Selection(GroupGenderFilter.ALL, null, null, List.of(), List.of()));
	}

	@Transactional
	public Selection apply(String authorization, Selection input) {
		long userId = sessions.requireActiveMember(authorization);
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		validateAge(input.minAge(), input.maxAge());
		if (input.gender() == null || input.regionCodes() == null || input.interestIds() == null
				|| input.regionCodes().stream().anyMatch(code -> code == null || code.isBlank() || code.length() > 20)
				|| input.interestIds().stream().anyMatch(id -> id == null || id <= 0)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var hierarchy = regions.findActiveHierarchy().stream()
				.collect(Collectors.toMap(RegionRepository.HierarchyRow::getCode, row -> row));
		var selected = new HashSet<>(input.regionCodes());
		var selectedInterests = new HashSet<>(input.interestIds());
		if (!hierarchy.keySet().containsAll(selected)
				|| (!selectedInterests.isEmpty() && interests.countActiveInterests(selectedInterests) != selectedInterests.size())) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var normalized = selected.stream().filter(code -> !hasSelectedAncestor(code, selected, hierarchy))
				.collect(Collectors.toSet());
		var filter = filters.findById(userId).orElseGet(() -> new UserDiscoverFilter(userId));
		boolean allAges = input.minAge() != null && input.minAge() == 19 && input.maxAge() == 60;
		filter.apply(input.gender(), allAges ? null : input.minAge(), allAges ? null : input.maxAge(),
				normalized, selectedInterests, clock.statementTime());
		return selection(filters.save(filter));
	}

	private boolean hasSelectedAncestor(String code, Set<String> selected,
			Map<String, RegionRepository.HierarchyRow> hierarchy) {
		var visited = new HashSet<String>();
		var row = hierarchy.get(code);
		while (row != null && row.getParentCode() != null && visited.add(row.getCode())) {
			if (selected.contains(row.getParentCode())) return true;
			row = hierarchy.get(row.getParentCode());
		}
		return false;
	}

	private Selection selection(UserDiscoverFilter filter) {
		return new Selection(filter.getGender(), filter.getMinAge(), filter.getMaxAge(),
				filter.getRegionCodes().stream().sorted().toList(), filter.getInterestIds().stream().sorted().toList());
	}

	public static void validateAge(Short minAge, Short maxAge) {
		if (minAge == null && maxAge == null) return;
		if (minAge == null || maxAge == null || minAge < 19 || maxAge > 60 || minAge > maxAge) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	public record Selection(GroupGenderFilter gender, Short minAge, Short maxAge, List<String> regionCodes, List<Short> interestIds) {}
	public record Region(String code, String name, String parentCode, String level) {}
	public record Interest(Short id, String name) {}
	public record Options(List<Region> regions, List<Interest> interests) {}
}
