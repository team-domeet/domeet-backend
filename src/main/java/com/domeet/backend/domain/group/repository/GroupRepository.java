package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.enums.GroupStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface GroupRepository extends JpaRepository<Group, Long> {

	@Query(value = """
			SELECT g.id AS "groupId", g.name, g.profile_image_key AS "profileImageKey",
			       r.code AS "regionCode", r.name AS "regionName", recent.viewed_at AS "viewedAt",
			       CAST((SELECT COUNT(*) FROM group_members m JOIN users u ON u.id = m.user_id
			             WHERE m.group_id = g.id AND m.left_at IS NULL AND u.status = 'ACTIVE') AS integer) AS "memberCount"
			FROM recent_group_views recent
			JOIN groups g ON g.id = recent.group_id AND g.status = 'ACTIVE'
			JOIN regions r ON r.code = g.region_code
			WHERE recent.user_id = :userId AND recent.viewed_at > :cutoff
			ORDER BY recent.viewed_at DESC, recent.group_id DESC LIMIT 30
			""", nativeQuery = true)
	List<RecentGroupRow> findRecentGroups(long userId, Instant cutoff);

	@Modifying
	@Query(value = "DELETE FROM recent_group_views WHERE user_id = :userId AND group_id = :groupId", nativeQuery = true)
	void deleteRecentGroup(long userId, long groupId);

	interface RecentGroupRow {
		long getGroupId();
		String getName();
		String getProfileImageKey();
		String getRegionCode();
		String getRegionName();
		int getMemberCount();
		Instant getViewedAt();
	}

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs(admin_id, action, target_type, target_id, created_at)
			VALUES (:adminId, :action, 'GROUP', :groupId, statement_timestamp())
			""", nativeQuery = true)
	void auditDiscoveryChange(long adminId, long groupId, String action);

	long countByLeaderUserIdAndStatus(long userId, GroupStatus status);

	boolean existsByIdAndStatus(long id, GroupStatus status);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select g from Group g where g.id = :groupId and g.status = :status")
	Optional<Group> lockByIdAndStatus(long groupId, GroupStatus status);

	@Query(value = """
			select i.id as id, i.group_id as groupId, i.expires_at as expiresAt, i.used_by as usedBy,
				i.used_at as usedAt, g.name as groupName, g.profile_image_key as profileImageKey,
				count(u.id) as memberCount, g.status as groupStatus
			from group_invitations i
			join groups g on g.id = i.group_id
			left join group_members m on m.group_id = g.id and m.left_at is null
			left join users u on u.id = m.user_id and u.status = 'ACTIVE'
			where i.token_hash = :tokenHash
			group by i.id, g.id
			""", nativeQuery = true)
	Optional<GroupInvitationRow> findInvitationByTokenHash(String tokenHash);

	@Query("""
			select g.id as id, g.name as name, g.profileImageKey as profileImageKey, g.description as description,
				r.code as regionCode, r.name as regionName
			from Group g, Region r
			where r.code = g.regionCode and g.id = :groupId and g.status = :status
			""")
	Optional<GroupDetailRow> findDetailByIdAndStatus(long groupId, GroupStatus status);

	@Query("""
			select g.id as id, g.createdAt as createdAt, g.creationRequestHash as requestHash
			from Group g where g.creationRequestId = :requestId
			""")
	Optional<CreationReceipt> findReceiptByRequestId(UUID requestId);

	interface CreationReceipt {
		Long getId();
		Instant getCreatedAt();
		String getRequestHash();
	}

	interface GroupDetailRow {
		Long getId();
		String getName();
		String getProfileImageKey();
		String getDescription();
		String getRegionCode();
		String getRegionName();
	}

	interface GroupInvitationRow {
		Long getId();
		Long getGroupId();
		Long getUsedBy();
		Instant getUsedAt();
		Instant getExpiresAt();
		String getGroupName();
		String getProfileImageKey();
		Long getMemberCount();
		String getGroupStatus();
	}
}
