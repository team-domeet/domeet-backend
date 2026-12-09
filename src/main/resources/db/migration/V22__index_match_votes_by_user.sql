CREATE INDEX idx_match_votes_user_id_vote_group_id
    ON match_votes (user_id, match_vote_group_id);
