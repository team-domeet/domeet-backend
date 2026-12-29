package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.user.entity.UserBlock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserBlockRepository extends JpaRepository<UserBlock, UserBlock.Key> {

	// 동시 차단 요청을 PK 충돌 없이 한 행으로 수렴시키기 위해 네이티브 upsert를 사용한다.
	@Modifying
	@Query(value = """
			INSERT INTO user_blocks (blocker_user_id, blocked_user_id) VALUES (:blockerUserId, :blockedUserId)
			ON CONFLICT (blocker_user_id, blocked_user_id) DO NOTHING
			""", nativeQuery = true)
	int insertIgnoringDuplicate(@Param("blockerUserId") long blockerUserId, @Param("blockedUserId") long blockedUserId);

	long deleteByBlockerUserIdAndBlockedUserId(long blockerUserId, long blockedUserId);

	@Query(value = """
			SELECT b.blocked_user_id AS userId, p.nickname AS nickname, b.created_at AS blockedAt
			FROM user_blocks b
			LEFT JOIN users u ON u.id = b.blocked_user_id AND u.status = 'ACTIVE'
			LEFT JOIN user_profiles p ON p.user_id = u.id
			WHERE b.blocker_user_id = :blockerUserId
			ORDER BY b.created_at DESC, b.blocked_user_id DESC
			""", nativeQuery = true)
	List<BlockedUserRow> findBlockedUsers(@Param("blockerUserId") long blockerUserId);

	@Query(value = "SELECT blocked_user_id FROM user_blocks WHERE blocker_user_id = :blockerUserId", nativeQuery = true)
	List<Long> findBlockedUserIds(@Param("blockerUserId") long blockerUserId);

	@Query(value = """
			SELECT blocker_user_id FROM user_blocks
			WHERE blocked_user_id = :blockedUserId AND blocker_user_id IN (:candidateUserIds)
			""", nativeQuery = true)
	List<Long> findBlockersAmong(@Param("blockedUserId") long blockedUserId,
			@Param("candidateUserIds") Collection<Long> candidateUserIds);

	// 두 그룹의 현재 멤버 사이에 어느 방향이든 차단 관계가 있는지 확인한다.
	@Query(value = """
			SELECT EXISTS (
				SELECT 1 FROM group_members a
				JOIN group_members b ON b.group_id = :secondGroupId AND b.left_at IS NULL
				JOIN user_blocks ub ON (ub.blocker_user_id = a.user_id AND ub.blocked_user_id = b.user_id)
					OR (ub.blocker_user_id = b.user_id AND ub.blocked_user_id = a.user_id)
				WHERE a.group_id = :firstGroupId AND a.left_at IS NULL
			)
			""", nativeQuery = true)
	boolean existsBetweenGroups(@Param("firstGroupId") long firstGroupId, @Param("secondGroupId") long secondGroupId);

	@Query(value = """
			SELECT EXISTS (
				SELECT 1 FROM chat_messages m
				JOIN group_chat_members sender ON sender.id = m.sender_participant_id
				JOIN user_blocks ub ON ub.blocker_user_id = :blockerUserId AND ub.blocked_user_id = sender.user_id
				WHERE m.id = :messageId
			)
			""", nativeQuery = true)
	boolean blocksMessageSender(@Param("blockerUserId") long blockerUserId, @Param("messageId") long messageId);

	interface BlockedUserRow {
		Long getUserId();

		String getNickname();

		Instant getBlockedAt();
	}
}
