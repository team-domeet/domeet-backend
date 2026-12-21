package com.domeet.backend.domain.discover.entity;

import com.domeet.backend.domain.group.enums.GroupGenderFilter;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "user_discover_filters")
public class UserDiscoverFilter {
	@Id
	@Column(name = "user_id")
	private Long userId;
	@Enumerated(EnumType.STRING)
	@Column(name = "gender_filter", nullable = false)
	private GroupGenderFilter gender = GroupGenderFilter.ALL;
	private Short minAge;
	private Short maxAge;
	@Column(name = "age_60_plus", nullable = false)
	private boolean age60Plus;
	private Instant updatedAt;

	@ElementCollection
	@CollectionTable(name = "user_filter_regions", joinColumns = @JoinColumn(name = "user_id"))
	@Column(name = "region_code")
	private Set<String> regionCodes = new HashSet<>();

	@ElementCollection
	@CollectionTable(name = "user_filter_interests", joinColumns = @JoinColumn(name = "user_id"))
	@Column(name = "interest_id")
	private Set<Short> interestIds = new HashSet<>();

	protected UserDiscoverFilter() {
	}

	public UserDiscoverFilter(long userId) {
		this.userId = userId;
	}

	public void apply(GroupGenderFilter gender, Short minAge, Short maxAge, Set<String> regions,
			Set<Short> interests, Instant now) {
		this.gender = gender;
		this.minAge = minAge;
		this.age60Plus = maxAge != null && maxAge == 60;
		this.maxAge = age60Plus ? null : maxAge;
		regionCodes.clear();
		regionCodes.addAll(regions);
		interestIds.clear();
		interestIds.addAll(interests);
		updatedAt = now;
	}

	public GroupGenderFilter getGender() {
		return gender;
	}

	public Short getMinAge() {
		return minAge;
	}

	public Short getMaxAge() {
		return age60Plus ? Short.valueOf((short) 60) : maxAge;
	}

	public Set<String> getRegionCodes() {
		return Set.copyOf(regionCodes);
	}

	public Set<Short> getInterestIds() {
		return Set.copyOf(interestIds);
	}
}
