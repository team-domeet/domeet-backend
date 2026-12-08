package com.domeet.backend.domain.matching.controller;

import com.domeet.backend.domain.matching.controller.docs.MatchingApi;
import com.domeet.backend.domain.matching.dto.MatchingRequest;
import com.domeet.backend.domain.matching.dto.MatchingResponse;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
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
				.map(group -> new MatchingResponse.VoteGroupStatus(group.groupId(), group.eligibleVoterCount(),
						group.approveCount(), group.rejectCount(), group.pendingCount()))
				.toList();
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(new MatchingResponse.VoteStatus(status.matchRequestId(), status.status(), status.myChoice(), groups));
	}
}
