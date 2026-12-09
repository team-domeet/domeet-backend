package com.domeet.backend.domain.matching.entity;

import com.domeet.backend.domain.matching.enums.MatchVoteGroupStatus;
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
@Table(name = "match_vote_groups")
public class MatchVoteGroup {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "match_request_id", nullable = false)
	private Long matchRequestId;
	@Column(name = "group_id", nullable = false)
	private Long groupId;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MatchVoteGroupStatus status;
	@Column(name = "passed_at")
	private Instant passedAt;
	@Column(name = "created_at", nullable = false, updatable = false, insertable = false)
	private Instant createdAt;

	protected MatchVoteGroup() {
	}

	public MatchVoteGroup(long matchRequestId, long groupId) {
		this.matchRequestId = matchRequestId;
		this.groupId = groupId;
		this.status = MatchVoteGroupStatus.VOTING;
	}

	public Long getId() {
		return id;
	}

	public long getGroupId() {
		return groupId;
	}

	public MatchVoteGroupStatus getStatus() {
		return status;
	}

	public void fail() {
		this.status = MatchVoteGroupStatus.FAILED;
	}

	public void pass(Instant passedAt) {
		this.status = MatchVoteGroupStatus.PASSED;
		this.passedAt = passedAt;
	}
}
