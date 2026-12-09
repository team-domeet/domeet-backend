package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MatchVoteHistoryQueryRepository {

	private final JdbcClient jdbc;

	public MatchVoteHistoryQueryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<MatchVoteHistoryRow> findCompletedVotes(long userId, Cursor cursor, int limit) {
		String sql = """
				SELECT request.id AS match_request_id, mine.group_id AS my_group_id, my_group.name AS my_group_name,
					other_group.id AS target_group_id, other_group.name AS target_group_name, vote.choice AS my_choice,
					request.status, request.failure_reason, request.vote_ended_at
				FROM match_votes vote
				JOIN match_vote_groups mine ON mine.id=vote.match_vote_group_id
				JOIN match_requests request ON request.id=mine.match_request_id
				JOIN groups my_group ON my_group.id=mine.group_id
				JOIN groups other_group ON other_group.id=CASE
					WHEN mine.group_id=request.requester_group_id THEN request.target_group_id
					ELSE request.requester_group_id END
				WHERE vote.user_id=:userId
					AND request.status IN ('MATCHED','ENDED','FAILED')
					AND request.vote_ended_at IS NOT NULL
				""" + (cursor == null ? "" : " AND (request.vote_ended_at, request.id) < (:voteEndedAt, :matchRequestId) ") + """
				ORDER BY request.vote_ended_at DESC, request.id DESC
				LIMIT :limit
				""";
		var query = jdbc.sql(sql).param("userId", userId).param("limit", limit);
		if (cursor != null) {
			query = query.param("voteEndedAt", Timestamp.from(cursor.voteEndedAt()))
					.param("matchRequestId", cursor.matchRequestId());
		}
		return query.query((rs, rowNum) -> new MatchVoteHistoryRow(rs.getLong("match_request_id"),
				rs.getLong("my_group_id"), rs.getString("my_group_name"), rs.getLong("target_group_id"),
				rs.getString("target_group_name"), MatchVoteChoice.valueOf(rs.getString("my_choice")),
				MatchRequestStatus.valueOf(rs.getString("status")), rs.getString("failure_reason"),
				rs.getTimestamp("vote_ended_at").toInstant())).list();
	}

	public record Cursor(Instant voteEndedAt, long matchRequestId) {
	}

	public record MatchVoteHistoryRow(long matchRequestId, long myGroupId, String myGroupName, long targetGroupId,
			String targetGroupName, MatchVoteChoice myChoice, MatchRequestStatus status, String failureReason,
			Instant voteEndedAt) {
	}
}
