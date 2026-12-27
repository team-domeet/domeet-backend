package com.domeet.backend.domain.group.entity;

import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "groups")
public class Group extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(nullable = false, length = 20)
	private String name;
	@Column(length = 200)
	private String description;
	@Column(name = "profile_image_key", length = 500)
	private String profileImageKey;
	@Column(name = "region_code", nullable = false, length = 20)
	private String regionCode;
	@Column(name = "leader_user_id")
	private Long leaderUserId;
	@Column(name = "acting_leader_user_id")
	private Long actingLeaderUserId;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private GroupStatus status;
	@Column(name = "discovery_hidden", nullable = false)
	private boolean discoveryHidden;
	@Column(name = "disbanded_at")
	private Instant disbandedAt;
	@Column(name = "creation_request_id", nullable = false, updatable = false)
	private UUID creationRequestId;
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "creation_request_hash", nullable = false, updatable = false, columnDefinition = "char(64)")
	private String creationRequestHash;
	@ElementCollection
	@CollectionTable(name = "group_interests", joinColumns = @JoinColumn(name = "group_id"))
	@Column(name = "interest_id", nullable = false)
	private Set<Short> interestIds = new HashSet<>();

	protected Group() {
	}

	public Group(String name, String description, String profileImageKey, String regionCode, long leaderUserId,
			Set<Short> interestIds, UUID creationRequestId, String creationRequestHash) {
		this.name = name;
		this.description = description;
		this.profileImageKey = profileImageKey;
		this.regionCode = regionCode;
		this.leaderUserId = leaderUserId;
		this.interestIds.addAll(interestIds);
		this.creationRequestId = creationRequestId;
		this.creationRequestHash = creationRequestHash;
		this.status = GroupStatus.ACTIVE;
	}

	public Long getId() {
		return id;
	}

	public String getProfileImageKey() {
		return profileImageKey;
	}

	public Long getLeaderUserId() { return leaderUserId; }

	public boolean isRegularLeader(long userId) {
		return java.util.Objects.equals(leaderUserId, userId);
	}

	public void vacateLeadership() {
		leaderUserId = null;
		actingLeaderUserId = null;
	}

	public boolean changeDiscoveryHidden(boolean hidden) {
		if (discoveryHidden == hidden) {
			return false;
		}
		discoveryHidden = hidden;
		return true;
	}

	public boolean isActive() {
		return status == GroupStatus.ACTIVE;
	}

	public Long getActingLeaderUserId() {
		return actingLeaderUserId;
	}

	public void assignActingLeader(Long userId) {
		this.actingLeaderUserId = userId;
	}

	public void transferLeadership(long targetUserId) {
		this.leaderUserId = targetUserId;
		this.actingLeaderUserId = null;
	}

	public void disband(Instant disbandedAt) {
		if (this.status != GroupStatus.ACTIVE) {
			throw new IllegalStateException("Group already disbanded");
		}
		this.status = GroupStatus.DISBANDED;
		this.disbandedAt = disbandedAt;
		this.actingLeaderUserId = null;
	}

	public boolean replaceInformation(String name, String description, String profileImageKey, String regionCode, Set<Short> interestIds) {
		boolean changed = !Objects.equals(this.name, name) || !Objects.equals(this.description, description)
				|| !Objects.equals(this.profileImageKey, profileImageKey) || !Objects.equals(this.regionCode, regionCode)
				|| !this.interestIds.equals(interestIds);
		if (!changed) {
			return false;
		}
		this.name = name;
		this.description = description;
		this.profileImageKey = profileImageKey;
		this.regionCode = regionCode;
		this.interestIds.clear();
		this.interestIds.addAll(interestIds);
		return true;
	}
}
