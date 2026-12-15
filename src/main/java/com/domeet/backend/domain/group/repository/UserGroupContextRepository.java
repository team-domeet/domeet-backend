package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.UserGroupContext;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserGroupContextRepository extends JpaRepository<UserGroupContext, Long> {

	@Query(value = "SELECT group_id FROM user_group_contexts WHERE user_id = :userId", nativeQuery = true)
	Optional<Long> findGroupIdByUserId(long userId);

	@Modifying
	@Query(value = """
			INSERT INTO user_group_contexts (user_id, group_id)
			VALUES (:userId, :groupId)
			ON CONFLICT (user_id) DO NOTHING
			""", nativeQuery = true)
	int insertIfAbsent(long userId, long groupId);

	@Modifying
	@Query(value = """
			INSERT INTO user_group_contexts (user_id, group_id)
			VALUES (:userId, :groupId)
			ON CONFLICT (user_id) DO UPDATE
			SET group_id = EXCLUDED.group_id, updated_at = statement_timestamp()
			""", nativeQuery = true)
	int choose(long userId, long groupId);

	@Modifying
	@Query(value = """
			UPDATE user_group_contexts
			SET group_id = :newGroupId, updated_at = statement_timestamp()
			WHERE user_id = :userId AND group_id = :expectedGroupId
			""", nativeQuery = true)
	int replaceIfCurrent(long userId, long expectedGroupId, long newGroupId);

	@Modifying
	@Query(value = "DELETE FROM user_group_contexts WHERE user_id = :userId AND group_id = :expectedGroupId",
			nativeQuery = true)
	int deleteIfCurrent(long userId, long expectedGroupId);
}
