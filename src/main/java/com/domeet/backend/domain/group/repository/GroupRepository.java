package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.enums.GroupStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GroupRepository extends JpaRepository<Group, Long> {

	long countByLeaderUserIdAndStatus(long userId, GroupStatus status);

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
}
