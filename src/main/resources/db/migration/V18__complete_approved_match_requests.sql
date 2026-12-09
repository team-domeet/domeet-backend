LOCK TABLE match_requests IN ACCESS EXCLUSIVE MODE;

WITH transition_time AS MATERIALIZED (
    SELECT statement_timestamp() AS at
), group_counts AS (
    SELECT vote_group.match_request_id,
           vote_group.id AS match_vote_group_id,
           count(eligibility.id)::BIGINT AS eligible_voter_count,
           count(vote.id) FILTER (WHERE vote.choice = 'APPROVE')::BIGINT AS approve_count
    FROM match_requests request
    JOIN match_vote_groups vote_group ON vote_group.match_request_id = request.id
    CROSS JOIN transition_time
    LEFT JOIN match_vote_eligibilities eligibility
        ON eligibility.match_vote_group_id = vote_group.id AND eligibility.is_eligible
    LEFT JOIN match_votes vote
        ON vote.match_vote_group_id = eligibility.match_vote_group_id AND vote.user_id = eligibility.user_id
    WHERE request.status = 'VOTING' AND request.expires_at > transition_time.at
    GROUP BY vote_group.match_request_id, vote_group.id
), qualified_requests AS (
    SELECT match_request_id
    FROM group_counts
    GROUP BY match_request_id
    HAVING count(*) = 2
       AND count(*) FILTER (
           WHERE eligible_voter_count >= 2
             AND approve_count >= (eligible_voter_count + 1) / 2
       ) = 2
), transitioned_requests AS (
    UPDATE match_requests request
    SET status = 'MATCHED', vote_ended_at = transition_time.at
    FROM qualified_requests qualified
    CROSS JOIN transition_time
    WHERE request.id = qualified.match_request_id AND request.status = 'VOTING'
    RETURNING request.id, request.vote_ended_at
)
UPDATE match_vote_groups vote_group
SET status = 'PASSED', passed_at = transitioned_requests.vote_ended_at
FROM transitioned_requests
WHERE vote_group.match_request_id = transitioned_requests.id;
