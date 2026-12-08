package com.domeet.backend.domain.matching.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_vote_eligibilities")
public class MatchVoteEligibility {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "match_vote_group_id", nullable = false)
	private Long matchVoteGroupId;
	@Column(name = "group_member_id", nullable = false)
	private Long groupMemberId;
	@Column(name = "user_id", nullable = false)
	private Long userId;
	@Column(name = "is_eligible", nullable = false)
	private boolean eligible;
	@Column(name = "invalid_reason", length = 30)
	private String invalidReason;
	@Column(name = "invalidated_at")
	private Instant invalidatedAt;
	@Column(name = "created_at", nullable = false, updatable = false, insertable = false)
	private Instant createdAt;

	protected MatchVoteEligibility() {
	}

	public MatchVoteEligibility(long matchVoteGroupId, long groupMemberId, long userId, boolean eligible,
			Instant snapshotAt) {
		this.matchVoteGroupId = matchVoteGroupId;
		this.groupMemberId = groupMemberId;
		this.userId = userId;
		this.eligible = eligible;
		this.invalidReason = eligible ? null : "USER_INACTIVE";
		this.invalidatedAt = eligible ? null : snapshotAt;
	}

	public long getMatchVoteGroupId() {
		return matchVoteGroupId;
	}

	public boolean isEligible() {
		return eligible;
	}
}
