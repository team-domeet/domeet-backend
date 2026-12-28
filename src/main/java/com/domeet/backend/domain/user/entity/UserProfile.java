package com.domeet.backend.domain.user.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "user_profiles")
public class UserProfile {

	@Id
	@Column(name = "user_id")
	private Long userId;

	private String nickname;
	private String profileImageKey;
	private String gender;
	private boolean agePublic;
	private boolean genderPublic;
	private String regionCode;
	private String bio;
	private Instant updatedAt;

	@ElementCollection
	@CollectionTable(name = "user_interests", joinColumns = @JoinColumn(name = "user_id"))
	@Column(name = "interest_id", nullable = false)
	private Set<Short> interests = new HashSet<>();

	protected UserProfile() {
	}

	public UserProfile(long userId, String nickname, String imageKey, String gender, String regionCode,
			String bio, Set<Short> interests, Instant now) {
		this.userId = userId;
		this.nickname = nickname;
		this.profileImageKey = imageKey;
		this.gender = gender;
		this.regionCode = regionCode;
		this.bio = bio;
		this.interests.addAll(interests);
		this.updatedAt = now;
	}

	public boolean hasInterests(Set<Short> submitted) {
		return interests.equals(submitted);
	}

	public boolean isAgePublic() {
		return agePublic;
	}

	public boolean isGenderPublic() {
		return genderPublic;
	}

	public void changeVisibility(boolean agePublic, boolean genderPublic, Instant now) {
		this.agePublic = agePublic;
		this.genderPublic = genderPublic;
		this.updatedAt = now;
	}

	public void replacePhoto(String imageKey) {
		this.profileImageKey = imageKey;
	}

	public void updateDetails(String nickname, String gender, String regionCode, String bio, Set<Short> interestIds, Instant now) {
		this.nickname = nickname;
		this.gender = gender;
		this.regionCode = regionCode;
		this.bio = bio;
		if (!interests.equals(interestIds)) {
			interests.clear();
			interests.addAll(interestIds);
		}
		this.updatedAt = now;
	}
}
