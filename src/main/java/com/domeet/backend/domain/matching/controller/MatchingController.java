package com.domeet.backend.domain.matching.controller;

import com.domeet.backend.domain.matching.controller.docs.MatchingApi;
import com.domeet.backend.domain.matching.dto.MatchingRequest;
import com.domeet.backend.domain.matching.dto.MatchingResponse;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MatchingController implements MatchingApi {
	private final MatchRequestService matchRequests;

	public MatchingController(MatchRequestService matchRequests) {
		this.matchRequests = matchRequests;
	}

	@Override
	public ResponseEntity<MatchingResponse.ActiveVotes> myActiveVotes(String authorization) {
		var votes = matchRequests.findMyActiveVotes(authorization).stream()
				.map(vote -> new MatchingResponse.ActiveVote(vote.matchRequestId(), vote.requesterGroupId(),
						vote.requesterGroupName(), vote.targetGroupId(), vote.targetGroupName(),
						com.domeet.backend.domain.matching.enums.MatchRequestStatus.VOTING, vote.hasVoted(),
						vote.expiresAt(), vote.remainingSeconds())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new MatchingResponse.ActiveVotes(votes));
	}

	@Override
	public ResponseEntity<MatchingResponse.VoteHistory> myVoteHistory(String authorization, String cursor) {
		var page = matchRequests.findMyVoteHistory(authorization, cursor);
		var votes = page.votes().stream().map(vote -> new MatchingResponse.VoteHistoryItem(vote.matchRequestId(),
				vote.myGroupId(), vote.myGroupName(), vote.targetGroupId(), vote.targetGroupName(), vote.myChoice(),
				vote.status(), vote.failureReason(), vote.voteEndedAt())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new MatchingResponse.VoteHistory(votes, page.nextCursor()));
	}

	@Override
	public ResponseEntity<MatchingResponse.PairStatus> pairStatus(String authorization, long targetGroupId) {
		var status = matchRequests.findPairStatus(authorization, targetGroupId);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new MatchingResponse.PairStatus(
				status.selectedGroupId(), status.status(), status.matchRequestId(), status.reapplyAvailableAt()));
	}

	@Override
	public ResponseEntity<MatchingResponse.Created> create(String authorization, long targetGroupId) {
		var created = matchRequests.create(authorization, targetGroupId);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new MatchingResponse.Created(created.matchRequestId(), created.status(), created.startedAt(), created.expiresAt()));
	}

	@Override
	public ResponseEntity<MatchingResponse.VoteRecorded> recordVote(String authorization, long matchRequestId,
			MatchingRequest.Vote vote) {
		matchRequests.recordVote(authorization, matchRequestId, vote.choice());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new MatchingResponse.VoteRecorded(true));
	}

	@Override
	public ResponseEntity<MatchingResponse.VoteStatus> voteStatus(String authorization, long matchRequestId) {
		var status = matchRequests.findVoteStatus(authorization, matchRequestId);
		var groups = status.groups().stream()
				.map(group -> new MatchingResponse.VoteGroupStatus(group.groupId(), group.groupName(), group.groupDescription(),
						group.eligibleVoterCount(),
						group.approveCount(), group.rejectCount(), group.pendingCount()))
				.toList();
		return ResponseEntity.ok()
				.body(new MatchingResponse.VoteStatus(status.matchRequestId(), status.status(), status.myChoice(),
						status.canVote(), status.remainingSeconds(), groups));
	}
}
