package com.domeet.backend.domain.matching.entity;

import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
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
@Table(name = "match_requests")
public class MatchRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "requester_group_id", nullable = false)
	private Long requesterGroupId;
	@Column(name = "target_group_id", nullable = false)
	private Long targetGroupId;
	@Column(name = "requested_by", nullable = false)
	private Long requestedBy;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MatchRequestStatus status;
	@Column(name = "failure_reason", length = 30)
	private String failureReason;
	@Column(name = "started_at", nullable = false)
	private Instant startedAt;
	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;
	@Column(name = "vote_ended_at")
	private Instant voteEndedAt;
	@Column(name = "ended_at")
	private Instant endedAt;
	@Column(name = "created_at", nullable = false, updatable = false, insertable = false)
	private Instant createdAt;

	protected MatchRequest() {
	}

	public MatchRequest(long requesterGroupId, long targetGroupId, long requestedBy, Instant startedAt, Instant expiresAt) {
		this.requesterGroupId = requesterGroupId;
		this.targetGroupId = targetGroupId;
		this.requestedBy = requestedBy;
		this.status = MatchRequestStatus.VOTING;
		this.startedAt = startedAt;
		this.expiresAt = expiresAt;
	}

	public Long getId() {
		return id;
	}

	public long getRequesterGroupId() {
		return requesterGroupId;
	}

	public long getTargetGroupId() {
		return targetGroupId;
	}

	public MatchRequestStatus getStatus() {
		return status;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public void failInsufficientVoters(Instant endedAt) {
		this.status = MatchRequestStatus.FAILED;
		this.failureReason = "INSUFFICIENT_VOTERS";
		this.voteEndedAt = endedAt;
		this.endedAt = endedAt;
	}

	public void failExpired(Instant endedAt) {
		if (this.status != MatchRequestStatus.VOTING || this.expiresAt.isAfter(endedAt)) {
			return;
		}
		this.status = MatchRequestStatus.FAILED;
		this.failureReason = "EXPIRED";
		this.voteEndedAt = endedAt;
		this.endedAt = endedAt;
	}

	public void markMatched(Instant voteEndedAt) {
		this.status = MatchRequestStatus.MATCHED;
		this.voteEndedAt = voteEndedAt;
	}

	public void end(Instant endedAt) {
		if (this.status == MatchRequestStatus.MATCHED) {
			this.status = MatchRequestStatus.ENDED;
			this.endedAt = endedAt;
		}
	}
}
