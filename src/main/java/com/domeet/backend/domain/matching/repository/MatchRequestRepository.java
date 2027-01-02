package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchRequest;
import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface MatchRequestRepository extends JpaRepository<MatchRequest, Long> {

	@Query(value = """
			SELECT r.id AS "matchRequestId", requester.id AS "requesterGroupId", requester.name AS "requesterGroupName",
			       target.id AS "targetGroupId", target.name AS "targetGroupName", r.expires_at AS "expiresAt",
			       EXISTS (
			           SELECT 1 FROM match_vote_groups vg
			           JOIN match_vote_eligibilities e ON e.match_vote_group_id = vg.id AND e.is_eligible
			           JOIN match_votes v ON v.match_vote_group_id = vg.id AND v.user_id = e.user_id
			           WHERE vg.match_request_id = r.id AND e.user_id = :userId
			       ) AS "hasVoted"
			FROM match_requests r
			JOIN groups requester ON requester.id = r.requester_group_id AND requester.status = 'ACTIVE'
			JOIN groups target ON target.id = r.target_group_id AND target.status = 'ACTIVE'
			WHERE r.status = 'VOTING' AND r.expires_at > :now
			  AND EXISTS (
			      SELECT 1 FROM group_members m WHERE m.group_id IN (requester.id, target.id)
			        AND m.user_id = :userId AND m.left_at IS NULL
			  )
			ORDER BY "hasVoted", r.expires_at, r.id
			""", nativeQuery = true)
	List<ActiveVoteRow> findActiveVotes(long userId, Instant now);

	interface ActiveVoteRow {
		long getMatchRequestId();
		long getRequesterGroupId();
		String getRequesterGroupName();
		long getTargetGroupId();
		String getTargetGroupName();
		Instant getExpiresAt();
		boolean getHasVoted();
	}

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MatchRequest m where m.id = :id")
	Optional<MatchRequest> lockById(long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select m from MatchRequest m
			where (m.requesterGroupId = :groupId or m.targetGroupId = :groupId)
			  and m.status = 'VOTING' and m.expiresAt > :changedAt
			order by m.id
			""")
	List<MatchRequest> lockVotingByGroupId(long groupId, Instant changedAt);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select m from MatchRequest m
			where (m.requesterGroupId in :groupIds or m.targetGroupId in :groupIds)
			  and m.status = 'VOTING' and m.expiresAt > :changedAt
			order by m.id
			""")
	List<MatchRequest> lockVotingByGroupIds(List<Long> groupIds, Instant changedAt);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from MatchRequest m where (m.requesterGroupId = :groupId or m.targetGroupId = :groupId) and m.status = 'MATCHED' order by m.id")
	List<MatchRequest> lockMatchedByGroupId(long groupId);

	@Query(value = """
			SELECT * FROM match_requests
			WHERE status = 'VOTING' AND expires_at <= :now
			ORDER BY id
			LIMIT :batchSize
			FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<MatchRequest> lockExpiredVotingRequests(Instant now, int batchSize);

	@Query(value = """
			SELECT r.* FROM match_requests r
			WHERE r.status = 'VOTING' AND r.expires_at > :now AND r.expires_at <= :deadline
				AND NOT EXISTS (SELECT 1 FROM notification_events e
					WHERE e.event_key = 'MATCH_VOTING_REMINDER:' || r.id)
			ORDER BY r.expires_at, r.id
			LIMIT :batchSize FOR UPDATE OF r SKIP LOCKED
			""", nativeQuery = true)
	List<MatchRequest> lockDueVoteReminders(Instant now, Instant deadline, int batchSize);

	@Query("""
			select count(m) from MatchRequest m
			where (m.requesterGroupId = :groupId or m.targetGroupId = :groupId)
			and m.status in :statuses
			""")
	long countActiveByGroupId(long groupId, java.util.Collection<MatchRequestStatus> statuses);

	@Query("""
			select case when count(m) > 0 then true else false end from MatchRequest m
			where ((m.requesterGroupId = :firstGroupId and m.targetGroupId = :secondGroupId)
			or (m.requesterGroupId = :secondGroupId and m.targetGroupId = :firstGroupId))
			and m.status in :statuses
			""")
	boolean existsActivePair(long firstGroupId, long secondGroupId, java.util.Collection<MatchRequestStatus> statuses);

	// 같은 그룹 쌍의 진행 요청은 부분 유일 인덱스로 하나만 존재한다.
	@Query("""
			select m from MatchRequest m
			where ((m.requesterGroupId = :firstGroupId and m.targetGroupId = :secondGroupId)
			or (m.requesterGroupId = :secondGroupId and m.targetGroupId = :firstGroupId))
			and m.status in :statuses
			""")
	Optional<MatchRequest> findActivePair(long firstGroupId, long secondGroupId, java.util.Collection<MatchRequestStatus> statuses);

	@Query(value = """
			SELECT max(ended_at) FROM match_requests
			WHERE LEAST(requester_group_id, target_group_id)=LEAST(:firstGroupId, :secondGroupId)
			AND GREATEST(requester_group_id, target_group_id)=GREATEST(:firstGroupId, :secondGroupId)
			AND status='FAILED' AND failure_reason IN ('EXPIRED','INSUFFICIENT_VOTERS')
			""", nativeQuery = true)
	Optional<Instant> findLatestCooldownEnd(long firstGroupId, long secondGroupId);
}
