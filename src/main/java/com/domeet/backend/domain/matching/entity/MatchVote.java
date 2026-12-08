package com.domeet.backend.domain.matching.entity;

import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_votes")
public class MatchVote {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "match_vote_group_id", nullable = false)
	private Long matchVoteGroupId;
	@Column(name = "user_id", nullable = false)
	private Long userId;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private MatchVoteChoice choice;
	@Column(name = "created_at", nullable = false, updatable = false, insertable = false)
	private Instant createdAt;

	protected MatchVote() {
	}

	public MatchVote(long matchVoteGroupId, long userId, MatchVoteChoice choice) {
		this.matchVoteGroupId = matchVoteGroupId;
		this.userId = userId;
		this.choice = choice;
	}

	public void changeChoice(MatchVoteChoice choice) {
		this.choice = choice;
	}
}
