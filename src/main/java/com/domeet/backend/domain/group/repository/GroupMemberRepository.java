package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.GroupMember;
import jakarta.persistence.LockModeType;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.util.List;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
	@Query("""
			select m.userId as userId, p.nickname as nickname
			from GroupMember m join User u on u.id=m.userId
			left join UserProfile p on p.userId=m.userId
			where m.groupId=:groupId and m.leftAt is null and u.status=:status
			order by m.joinedAt, m.id
			""")
	List<ManagementMember> findManagementMembers(long groupId, UserStatus status);

	interface ManagementMember {
		long getUserId();
		String getNickname();
	}

	@Query("""
			select count(m) from GroupMember m, Group g
			where m.groupId = g.id and m.userId = :userId and m.leftAt is null
			and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			""")
	long countActiveMemberships(long userId);

	@Query("""
			select m.groupId from GroupMember m, Group g
			where m.groupId = g.id and m.userId = :userId and m.leftAt is null
			and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			order by m.joinedAt desc, m.createdAt desc, m.groupId desc
			""")
	List<Long> findActiveGroupIdsNewestFirst(long userId);

	@Query("""
			select m.groupId as groupId, g.name as name, g.profileImageKey as profileImageKey, m.joinedAt as joinedAt
			from GroupMember m, Group g, User u
			where m.groupId = g.id and m.userId = :userId and m.leftAt is null
				and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
				and u.id = m.userId and u.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
			order by m.joinedAt desc, m.createdAt desc, m.groupId desc
			""")
	List<ActiveGroupContext> findActiveGroupContexts(long userId);

	@Query("select count(m) from GroupMember m, User u where m.groupId = :groupId and m.leftAt is null and u.id = m.userId and u.status = :status")
	long countActiveMembers(long groupId, UserStatus status);

	boolean existsByGroupIdAndUserIdAndLeftAtIsNull(long groupId, long userId);

	@Query("""
			select count(target) > 0 from GroupMember target
			join Group g on g.id = target.groupId
			join User account on account.id = target.userId
			where target.userId = :targetUserId and target.leftAt is null
				and target.groupId in :groupIds and target.joinedAt <= :membershipCutoff
				and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
				and account.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
				and exists (select inviter.id from GroupMember inviter
					where inviter.groupId = target.groupId and inviter.userId = :inviterUserId and inviter.leftAt is null)
			""")
	boolean sharesActiveGroupMembershipSince(long inviterUserId, long targetUserId, List<Long> groupIds, Instant membershipCutoff);

	@Query("select distinct m.userId from GroupMember m, User u, Group g where m.groupId in (:groupIds) and m.leftAt is null and u.id = m.userId and u.status = :status and g.id = m.groupId and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE order by m.userId")
	List<Long> findActiveUserIds(List<Long> groupIds, UserStatus status);

	@Query("select m.userId from GroupMember m where m.groupId = :firstGroupId and m.leftAt is null and exists (select other.id from GroupMember other where other.groupId = :secondGroupId and other.userId = m.userId and other.leftAt is null)")
	List<Long> findSharedActiveUserIds(long firstGroupId, long secondGroupId);

	@Query(value = """
			SELECT m.id AS "groupMemberId", m.user_id AS "userId",
				CASE WHEN u.status <> 'ACTIVE' THEN 'USER_INACTIVE'
					WHEN s.id IS NOT NULL THEN 'USER_RESTRICTED' END AS "invalidReason"
			FROM group_members m JOIN users u ON u.id = m.user_id
			LEFT JOIN user_sanctions s ON s.user_id = u.id AND s.status = 'ACTIVE'
				AND s.starts_at <= :now AND (s.type = 'PERMANENT' OR s.ends_at > :now)
			WHERE m.group_id = :groupId AND m.left_at IS NULL
			ORDER BY m.joined_at, m.id
			""", nativeQuery = true)
	List<VoteEligibilityCandidate> findVoteEligibilityCandidates(long groupId, Instant now);

	@Query(value = """
			SELECT m.user_id FROM group_members m JOIN users u ON u.id = m.user_id
			WHERE m.group_id = :groupId AND m.left_at IS NULL AND u.status = 'ACTIVE'
				AND NOT EXISTS (SELECT 1 FROM user_sanctions s WHERE s.user_id = m.user_id
					AND s.status = 'ACTIVE' AND s.starts_at <= :now AND (s.type = 'PERMANENT' OR s.ends_at > :now))
			ORDER BY m.joined_at, m.id
			""", nativeQuery = true)
	List<Long> findActingLeadershipCandidates(long groupId, Instant now);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from GroupMember m where m.groupId = :groupId and m.userId = :userId and m.leftAt is null")
	java.util.Optional<GroupMember> lockActiveMembership(long groupId, long userId);

	@Query("select max(m.leftAt) from GroupMember m where m.groupId = :groupId and m.userId = :userId")
	Instant findLastLeftAt(long groupId, long userId);

	@Query("""
			select p.nickname as nickname, p.profileImageKey as profileImageKey
			from GroupMember m, User u, UserProfile p
			where m.groupId = :groupId and m.leftAt is null
				and u.id = m.userId and u.status = :status and p.userId = m.userId
			order by m.joinedAt, m.id
			""")
	List<MemberDetailRow> findActiveDetailByGroupId(long groupId, UserStatus status);

	@Query("""
			select m.id as membershipId, p.nickname as nickname, p.profileImageKey as profileImageKey,
				case when p.agePublic = true then u.birthYear else null end as publicBirthYear,
				case when p.genderPublic = true then p.gender else null end as publicGender,
				case when g.leaderUserId = m.userId then true else false end as groupLeader,
				p.bio as bio, i.id as interestId, i.name as interestName
			from GroupMember m
			join Group g on g.id = m.groupId
			join User u on u.id = m.userId
			join UserProfile p on p.userId = m.userId
			left join p.interests interestId
			left join Interest i on i.id = interestId
			where m.groupId = :groupId and m.leftAt is null and u.status = :status
				and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			order by m.joinedAt, m.id, i.displayOrder, i.id
			""")
	List<PublicProfileRow> findPublicProfiles(long groupId, UserStatus status);

	interface PublicProfileRow extends MemberDetailRow {
		Long getMembershipId();
		Short getPublicBirthYear();
		String getPublicGender();
		boolean getGroupLeader();
		String getBio();
		Short getInterestId();
		String getInterestName();
	}

	interface MemberDetailRow {
		String getNickname();
		String getProfileImageKey();
	}

	interface VoteEligibilityCandidate {
		Long getGroupMemberId();
		Long getUserId();
		String getInvalidReason();
	}

	interface ActiveGroupContext {
		Long getGroupId();
		String getName();
		String getProfileImageKey();
		Instant getJoinedAt();
	}
}
