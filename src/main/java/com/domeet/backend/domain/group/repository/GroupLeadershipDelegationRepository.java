package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.GroupLeadershipDelegation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import com.domeet.backend.domain.group.enums.GroupLeadershipDelegationStatus;

public interface GroupLeadershipDelegationRepository extends JpaRepository<GroupLeadershipDelegation, Long> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from GroupLeadershipDelegation d where d.id = :id and d.groupId = :groupId")
	Optional<GroupLeadershipDelegation> lockByIdAndGroupId(long id, long groupId);

	@Query("select d from GroupLeadershipDelegation d where d.id = :id and d.groupId = :groupId")
	Optional<GroupLeadershipDelegation> findByIdAndGroupId(long id, long groupId);

	@Query("select d from GroupLeadershipDelegation d where d.groupId = :groupId and d.status = com.domeet.backend.domain.group.enums.GroupLeadershipDelegationStatus.PENDING")
	Optional<GroupLeadershipDelegation> findPendingByGroupId(long groupId);

	@Query("""
			select d.id as delegationId, d.requesterUserId as requesterUserId, d.expiresAt as expiresAt
			from GroupLeadershipDelegation d
			where d.groupId = :groupId and d.targetUserId = :targetUserId
				and d.status = com.domeet.backend.domain.group.enums.GroupLeadershipDelegationStatus.PENDING
				and d.expiresAt > CURRENT_TIMESTAMP
			order by d.createdAt desc
			""")
	List<PendingDelegationRow> findPendingForTarget(long groupId, long targetUserId);

	interface PendingDelegationRow {
		Long getDelegationId();
		Long getRequesterUserId();
		java.time.Instant getExpiresAt();
	}
}
