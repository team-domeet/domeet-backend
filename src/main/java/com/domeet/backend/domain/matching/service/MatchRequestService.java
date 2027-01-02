package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.notification.service.NotificationService;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.matching.entity.MatchRequest;
import com.domeet.backend.domain.matching.entity.MatchVoteEligibility;
import com.domeet.backend.domain.matching.entity.MatchVoteGroup;
import com.domeet.backend.domain.matching.enums.MatchPairStatus;
import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteEligibilityRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteGroupRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteHistoryQueryRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteRepository;
import com.domeet.backend.domain.matching.entity.MatchVote;
import com.domeet.backend.domain.user.repository.UserBlockRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchRequestService {
	private static final List<MatchRequestStatus> ACTIVE_STATUSES = List.of(MatchRequestStatus.VOTING,
			MatchRequestStatus.MATCHED);
	private static final int MAX_ACTIVE_REQUESTS_PER_GROUP = 5;
	private static final int MIN_ELIGIBLE_VOTERS = 2;
	private static final Duration VOTING_DURATION = Duration.ofHours(24);
	private static final Duration FAILED_REAPPLICATION_DELAY = Duration.ofDays(7);

	private final LoginSessionService sessions;
	private final CurrentGroupSelection currentGroupSelection;
	private final GroupRepository groups;
	private final GroupMemberRepository members;
	private final MatchRequestRepository requests;
	private final MatchVoteGroupRepository voteGroups;
	private final MatchVoteEligibilityRepository eligibilities;
	private final MatchVoteRepository votes;
	private final DatabaseClock clock;
	private final MatchOfficialChatCreator officialChats;
	private final MatchVoteHistoryQueryRepository voteHistory;
	private final NotificationService notifications;
	private final UserBlockRepository blocks;

	public MatchRequestService(LoginSessionService sessions, CurrentGroupSelection currentGroupSelection,
			GroupRepository groups, GroupMemberRepository members,
			MatchRequestRepository requests, MatchVoteGroupRepository voteGroups,
			MatchVoteEligibilityRepository eligibilities, MatchVoteRepository votes, DatabaseClock clock,
			MatchOfficialChatCreator officialChats, MatchVoteHistoryQueryRepository voteHistory,
			NotificationService notifications, UserBlockRepository blocks) {
		this.sessions = sessions;
		this.currentGroupSelection = currentGroupSelection;
		this.groups = groups;
		this.members = members;
		this.requests = requests;
		this.voteGroups = voteGroups;
		this.eligibilities = eligibilities;
		this.votes = votes;
		this.clock = clock;
		this.officialChats = officialChats;
		this.voteHistory = voteHistory;
		this.notifications = notifications;
		this.blocks = blocks;
	}

	@Transactional
	public void recordVote(String authorization, long matchRequestId, MatchVoteChoice choice) {
		if (matchRequestId <= 0 || choice == null) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		long userId = sessions.requireActiveMember(authorization);
		var request = requests.lockById(matchRequestId)
				.orElseThrow(() -> new CustomException(ErrorCode.MATCH_REQUEST_NOT_FOUND));
		var now = clock.statementTime();
		if (request.getStatus() != MatchRequestStatus.VOTING || !request.getExpiresAt().isAfter(now)) {
			throw new CustomException(ErrorCode.MATCH_VOTE_CLOSED);
		}
		sessions.requireActiveMember(authorization);
		var voteGroup = findVotingGroup(eligibilities.lockByMatchRequestIdAndUserId(matchRequestId, userId), userId)
				.orElseThrow(() -> new CustomException(ErrorCode.MATCH_VOTE_FORBIDDEN));
		var existingVote = votes.findByMatchVoteGroupIdAndUserId(voteGroup.getId(), userId);
		if (existingVote.isPresent()) {
			existingVote.get().changeChoice(choice);
			votes.flush();
		} else {
			votes.saveAndFlush(new MatchVote(voteGroup.getId(), userId, choice));
		}
		completeMatchIfApproved(request, now);
	}

	private Optional<MatchVoteGroup> findVotingGroup(List<MatchVoteEligibility> snapshots, long userId) {
		var eligible = snapshots.stream().filter(MatchVoteEligibility::isEligible).toList();
		if (eligible.size() != 1) return Optional.empty();
		return voteGroups.findById(eligible.getFirst().getMatchVoteGroupId())
				.filter(group -> group.getStatus() == com.domeet.backend.domain.matching.enums.MatchVoteGroupStatus.VOTING)
				.filter(group -> members.existsByGroupIdAndUserIdAndLeftAtIsNull(group.getGroupId(), userId));
	}

	@Transactional(readOnly = true)
	public List<ActiveVoteItem> findMyActiveVotes(String authorization) {
		var now = clock.statementTime();
		long userId = sessions.requireActiveMember(authorization, now);
		return requests.findActiveVotes(userId, now).stream()
				.map(row -> new ActiveVoteItem(row.getMatchRequestId(), row.getRequesterGroupId(), row.getRequesterGroupName(),
						row.getTargetGroupId(), row.getTargetGroupName(), row.getHasVoted(), row.getExpiresAt(),
						remainingSeconds(now, row.getExpiresAt())))
				.toList();
	}

	public record ActiveVoteItem(long matchRequestId, long requesterGroupId, String requesterGroupName,
			long targetGroupId, String targetGroupName, boolean hasVoted, Instant expiresAt, long remainingSeconds) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public VoteStatus findVoteStatus(String authorization, long matchRequestId) {
		if (matchRequestId <= 0) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		long userId = sessions.requireActiveMember(authorization);
		var request = requests.findById(matchRequestId)
				.orElseThrow(() -> new CustomException(ErrorCode.MATCH_REQUEST_NOT_FOUND));
		if (!members.existsByGroupIdAndUserIdAndLeftAtIsNull(request.getRequesterGroupId(), userId)
				&& !members.existsByGroupIdAndUserIdAndLeftAtIsNull(request.getTargetGroupId(), userId)) {
			throw new CustomException(ErrorCode.MATCH_VOTE_FORBIDDEN);
		}
		var groups = voteGroups.findVoteStatus(matchRequestId, MatchVoteChoice.APPROVE, MatchVoteChoice.REJECT).stream()
				.map(group -> new VoteGroupStatus(group.getGroupId(), group.getGroupName(), group.getGroupDescription(),
						group.getEligibleVoterCount(), group.getApproveCount(),
						group.getRejectCount(), group.getEligibleVoterCount() - group.getApproveCount() - group.getRejectCount()))
				.toList();
		var myChoice = votes.findEligibleChoiceByMatchRequestIdAndUserId(matchRequestId, userId).orElse(null);
		long remainingSeconds = 0;
		if (request.getStatus() == MatchRequestStatus.VOTING) {
			remainingSeconds = remainingSeconds(clock.statementTime(), request.getExpiresAt());
		}
		boolean canVote = remainingSeconds > 0
				&& findVotingGroup(eligibilities.findByMatchRequestIdAndUserId(matchRequestId, userId), userId).isPresent();
		return new VoteStatus(matchRequestId, request.getStatus(), myChoice, canVote, remainingSeconds, groups);
	}

	@Transactional(readOnly = true)
	public VoteHistoryPage findMyVoteHistory(String authorization, String cursorValue) {
		long userId = sessions.requireActiveMember(authorization);
		var cursor = decodeHistoryCursor(cursorValue);
		var rows = voteHistory.findCompletedVotes(userId, cursor, 21);
		boolean hasNext = rows.size() > 20;
		var visible = rows.stream().limit(20).toList();
		String nextCursor = hasNext ? encodeHistoryCursor(visible.getLast().voteEndedAt(), visible.getLast().matchRequestId()) : null;
		var votes = visible.stream().map(row -> new VoteHistoryItem(row.matchRequestId(), row.myGroupId(), row.myGroupName(),
				row.targetGroupId(), row.targetGroupName(), row.myChoice(), row.status(), row.failureReason(), row.voteEndedAt())).toList();
		return new VoteHistoryPage(votes, nextCursor);
	}

	private MatchVoteHistoryQueryRepository.Cursor decodeHistoryCursor(String value) {
		if (value == null) {
			return null;
		}
		try {
			if (value.isEmpty() || value.length() > 256) {
				throw new IllegalArgumentException();
			}
			String decoded = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
			String[] fields = decoded.split("\\|", -1);
			if (fields.length != 2) {
				throw new IllegalArgumentException();
			}
			var cursor = new MatchVoteHistoryQueryRepository.Cursor(Instant.parse(fields[0]), Long.parseLong(fields[1]));
			if (cursor.matchRequestId() <= 0
					|| !encodeHistoryCursor(cursor.voteEndedAt(), cursor.matchRequestId()).equals(value)) {
				throw new IllegalArgumentException();
			}
			return cursor;
		} catch (RuntimeException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	private String encodeHistoryCursor(Instant voteEndedAt, long matchRequestId) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(
				(voteEndedAt + "|" + matchRequestId).getBytes(StandardCharsets.UTF_8));
	}

	@Transactional(readOnly = true)
	public PairStatus findPairStatus(String authorization, long targetGroupId) {
		if (targetGroupId <= 0) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		long userId = sessions.requireActiveMember(authorization);
		if (!groups.existsByIdAndStatus(targetGroupId, GroupStatus.ACTIVE)) {
			throw new CustomException(ErrorCode.MATCH_TARGET_NOT_FOUND);
		}
		OptionalLong selection = currentGroupSelection.findCurrentGroupId(userId);
		if (selection.isEmpty() || !members.findActiveGroupIdsNewestFirst(userId).contains(selection.getAsLong())) {
			return new PairStatus(null, MatchPairStatus.NONE, null, null);
		}
		long selectedGroupId = selection.getAsLong();
		// 신청 API와 같이 차단 여부를 드러내지 않도록 상태가 없는 것으로 응답한다.
		if (selectedGroupId == targetGroupId || blocks.existsBetweenGroups(selectedGroupId, targetGroupId)) {
			return new PairStatus(selectedGroupId, MatchPairStatus.NONE, null, null);
		}
		var active = requests.findActivePair(selectedGroupId, targetGroupId, ACTIVE_STATUSES);
		if (active.isPresent()) {
			var request = active.get();
			var status = request.getStatus() == MatchRequestStatus.MATCHED ? MatchPairStatus.MATCHED : MatchPairStatus.VOTING;
			return new PairStatus(selectedGroupId, status, request.getId(), null);
		}
		var now = clock.statementTime();
		return requests.findLatestCooldownEnd(selectedGroupId, targetGroupId)
				.map(endedAt -> endedAt.plus(FAILED_REAPPLICATION_DELAY))
				.filter(now::isBefore)
				.map(availableAt -> new PairStatus(selectedGroupId, MatchPairStatus.COOLDOWN, null, availableAt))
				.orElseGet(() -> new PairStatus(selectedGroupId, MatchPairStatus.NONE, null, null));
	}

	@Transactional
	public MatchCreated create(String authorization, long targetGroupId) {
		if (targetGroupId <= 0) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		long userId = sessions.requireActiveMember(authorization);
		List<Long> availableGroupIds = members.findActiveGroupIdsNewestFirst(userId);
		long requesterGroupId = resolveRequesterGroupId(userId, availableGroupIds);
		if (requesterGroupId == targetGroupId) {
			throw new CustomException(ErrorCode.MATCH_REQUEST_SELF_CONFLICT);
		}

		var lockOrder = List.of(requesterGroupId, targetGroupId).stream().sorted(Comparator.naturalOrder()).toList();
		for (long groupId : lockOrder) {
			var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE).orElse(null);
			if (group == null) {
				throw new CustomException(groupId == requesterGroupId ? ErrorCode.MATCH_REQUEST_GROUP_NOT_AVAILABLE
						: ErrorCode.MATCH_TARGET_NOT_FOUND);
			}
		}
		sessions.requireActiveMember(authorization);
		if (!availableGroupIds.contains(requesterGroupId)
				|| !members.existsByGroupIdAndUserIdAndLeftAtIsNull(requesterGroupId, userId)) {
			throw new CustomException(ErrorCode.MATCH_REQUEST_FORBIDDEN);
		}
		// 차단 여부를 드러내지 않도록 대상 그룹이 없는 것과 같은 오류로 응답한다.
		if (blocks.existsBetweenGroups(requesterGroupId, targetGroupId)) {
			throw new CustomException(ErrorCode.MATCH_TARGET_NOT_FOUND);
		}

		var snapshotAt = clock.statementTime();
		var requesterVoters = members.findVoteEligibilityCandidates(requesterGroupId, snapshotAt);
		var targetVoters = members.findVoteEligibilityCandidates(targetGroupId, snapshotAt);
		var sharedUserIds = members.findSharedActiveUserIds(requesterGroupId, targetGroupId);
		List<Long> eligibleUserIds = new ArrayList<>();
		requesterVoters.stream().filter(candidate -> candidate.getInvalidReason() == null)
				.filter(candidate -> !sharedUserIds.contains(candidate.getUserId()))
				.forEach(candidate -> eligibleUserIds.add(candidate.getUserId()));
		if (eligibleUserIds.size() < MIN_ELIGIBLE_VOTERS
				|| targetVoters.stream().filter(candidate -> candidate.getInvalidReason() == null)
						.filter(candidate -> !sharedUserIds.contains(candidate.getUserId())).count() < MIN_ELIGIBLE_VOTERS) {
			throw new CustomException(ErrorCode.MATCH_VOTERS_TOO_FEW);
		}

		if (requests.existsActivePair(requesterGroupId, targetGroupId, ACTIVE_STATUSES)) {
			throw new CustomException(ErrorCode.MATCH_PAIR_ALREADY_IN_PROGRESS);
		}
		var now = clock.statementTime();
		var latestFailedAt = requests.findLatestCooldownEnd(requesterGroupId, targetGroupId);
		if (latestFailedAt.isPresent() && now.isBefore(latestFailedAt.get().plus(FAILED_REAPPLICATION_DELAY))) {
			throw new CustomException(ErrorCode.MATCH_REAPPLICATION_COOLDOWN);
		}
		if (requests.countActiveByGroupId(requesterGroupId, ACTIVE_STATUSES) >= MAX_ACTIVE_REQUESTS_PER_GROUP
				|| requests.countActiveByGroupId(targetGroupId, ACTIVE_STATUSES) >= MAX_ACTIVE_REQUESTS_PER_GROUP) {
			throw new CustomException(ErrorCode.MATCH_GROUP_ACTIVE_LIMIT_EXCEEDED);
		}

		var request = requests.saveAndFlush(new MatchRequest(requesterGroupId, targetGroupId, userId, now,
				now.plus(VOTING_DURATION)));
		var requesterVoteGroup = voteGroups.saveAndFlush(new MatchVoteGroup(request.getId(), requesterGroupId));
		var targetVoteGroup = voteGroups.saveAndFlush(new MatchVoteGroup(request.getId(), targetGroupId));
		var eligibilityRows = new ArrayList<MatchVoteEligibility>();
		requesterVoters.forEach(candidate -> {
			String reason = sharedUserIds.contains(candidate.getUserId()) ? "COMMON_MEMBER" : candidate.getInvalidReason();
			eligibilityRows.add(new MatchVoteEligibility(requesterVoteGroup.getId(), candidate.getGroupMemberId(),
					candidate.getUserId(), reason == null, now, reason));
		});
		targetVoters.forEach(candidate -> {
			String reason = sharedUserIds.contains(candidate.getUserId()) ? "COMMON_MEMBER" : candidate.getInvalidReason();
			eligibilityRows.add(new MatchVoteEligibility(targetVoteGroup.getId(), candidate.getGroupMemberId(),
					candidate.getUserId(), reason == null, now, reason));
		});
		eligibilities.saveAllAndFlush(eligibilityRows);
		var notificationRecipients = java.util.stream.Stream.concat(requesterVoters.stream(), targetVoters.stream())
				.filter(candidate -> candidate.getInvalidReason() == null)
				.map(GroupMemberRepository.VoteEligibilityCandidate::getUserId).distinct().toList();
		notifications.recordMatchVotingStarted(request.getId(), notificationRecipients, now);
		return new MatchCreated(request.getId(), request.getStatus(), request.getStartedAt(), request.getExpiresAt());
	}

	@Transactional
	public void endVotesForDisbandedGroup(long groupId, Instant disbandedAt) {
		for (var request : requests.lockVotingByGroupId(groupId, disbandedAt)) {
			Instant now = clock.statementTime();
			if (request.getStatus() == MatchRequestStatus.VOTING && request.getExpiresAt().isAfter(now)) {
				failForInsufficientVoters(request, now);
			}
		}
	}

	@Transactional
	public void removeVotingEligibility(long groupId, long userId, java.time.Instant leftAt) {
		for (var request : requests.lockVotingByGroupId(groupId, leftAt)) {
			var stateAt = clock.statementTime();
			if (request.getStatus() != MatchRequestStatus.VOTING || !request.getExpiresAt().isAfter(stateAt)) continue;
			invalidateForGroup(request, groupId, userId, leftAt, "GROUP_LEFT");
			completeMatchIfApproved(request, clock.statementTime());
		}
	}

	@Transactional
	public void invalidateSharedVotingEligibility(long groupId, long userId, java.time.Instant joinedAt) {
		for (var request : requests.lockVotingByGroupId(groupId, joinedAt)) {
			var stateAt = clock.statementTime();
			if (request.getStatus() != MatchRequestStatus.VOTING || !request.getExpiresAt().isAfter(stateAt)) continue;
			long otherGroupId = request.getRequesterGroupId() == groupId ? request.getTargetGroupId() : request.getRequesterGroupId();
			if (members.existsByGroupIdAndUserIdAndLeftAtIsNull(otherGroupId, userId)) {
				invalidateForGroup(request, request.getRequesterGroupId(), userId, joinedAt, "COMMON_MEMBER");
				invalidateForGroup(request, request.getTargetGroupId(), userId, joinedAt, "COMMON_MEMBER");
				completeMatchIfApproved(request, clock.statementTime());
			}
		}
	}

	@Transactional
	public void restrictVotingEligibility(List<Long> groupIds, long userId, Instant restrictedAt) {
		if (groupIds.isEmpty()) {
			return;
		}
		for (var request : requests.lockVotingByGroupIds(groupIds, restrictedAt)) {
			if (request.getStatus() != MatchRequestStatus.VOTING || !request.getExpiresAt().isAfter(clock.statementTime())) {
				continue;
			}
			if (groupIds.contains(request.getRequesterGroupId())) {
				invalidateForGroup(request, request.getRequesterGroupId(), userId, restrictedAt, "USER_RESTRICTED");
			}
			if (groupIds.contains(request.getTargetGroupId())) {
				invalidateForGroup(request, request.getTargetGroupId(), userId, restrictedAt, "USER_RESTRICTED");
			}
			completeMatchIfApproved(request, clock.statementTime());
		}
	}

	private void invalidateForGroup(MatchRequest request, long groupId, long userId, java.time.Instant at, String reason) {
		var voteGroup = voteGroups.findAllByMatchRequestId(request.getId()).stream()
				.filter(candidate -> candidate.getGroupId() == groupId).findFirst().orElse(null);
		if (voteGroup == null || voteGroup.getStatus() != com.domeet.backend.domain.matching.enums.MatchVoteGroupStatus.VOTING) {
			return;
		}
		eligibilities.lockEligibleByRequestGroupAndUser(request.getId(), groupId, userId)
				.forEach(eligibility -> eligibility.invalidate(reason, at));
		if (eligibilities.countEligibleByVoteGroupId(voteGroup.getId()) < MIN_ELIGIBLE_VOTERS) {
			var failedAt = clock.statementTime();
			if (request.getExpiresAt().isAfter(failedAt)) {
				failForInsufficientVoters(request, failedAt);
			}
		}
	}

	private void failForInsufficientVoters(MatchRequest request, Instant failedAt) {
		request.failInsufficientVoters(failedAt);
		voteGroups.findAllByMatchRequestId(request.getId()).forEach(MatchVoteGroup::fail);
		notifications.recordMatchFailure(request.getId(), eligibilities.findActiveResultRecipients(request.getId()), failedAt);
	}

	private long resolveRequesterGroupId(long userId, List<Long> availableGroupIds) {
		return resolveRequesterGroupId(currentGroupSelection.findCurrentGroupId(userId), availableGroupIds);
	}

	static long resolveRequesterGroupId(OptionalLong selection, List<Long> availableGroupIds) {
		if (selection.isEmpty() || !availableGroupIds.contains(selection.getAsLong())) {
			throw new CustomException(ErrorCode.MATCH_REQUEST_GROUP_NOT_AVAILABLE);
		}
		return selection.getAsLong();
	}

	static long remainingSeconds(java.time.Instant now, java.time.Instant expiresAt) {
		var remaining = Duration.between(now, expiresAt);
		if (remaining.isNegative() || remaining.isZero()) {
			return 0;
		}
		return remaining.getSeconds() + (remaining.getNano() == 0 ? 0 : 1);
	}

	static long requiredApprovals(long eligibleVoterCount) {
		return (eligibleVoterCount + 1) / 2;
	}

	private void completeMatchIfApproved(MatchRequest request, java.time.Instant at) {
		if (request.getStatus() != MatchRequestStatus.VOTING || !request.getExpiresAt().isAfter(at)) {
			return;
		}
		var statuses = voteGroups.findVoteStatus(request.getId(), MatchVoteChoice.APPROVE, MatchVoteChoice.REJECT);
		if (statuses.size() != 2 || statuses.stream().anyMatch(status -> status.getEligibleVoterCount() < MIN_ELIGIBLE_VOTERS
				|| status.getApproveCount() < requiredApprovals(status.getEligibleVoterCount()))) {
			return;
		}
		request.markMatched(at);
		voteGroups.findAllByMatchRequestId(request.getId()).forEach(group -> group.pass(at));
		officialChats.create(request.getId(), request.getRequesterGroupId(), request.getTargetGroupId(), at);
	}

	public record MatchCreated(long matchRequestId, MatchRequestStatus status, java.time.Instant startedAt,
			java.time.Instant expiresAt) {
	}

	public record VoteStatus(long matchRequestId, MatchRequestStatus status, MatchVoteChoice myChoice, boolean canVote,
			long remainingSeconds,
			List<VoteGroupStatus> groups) {
	}

	public record VoteGroupStatus(long groupId, String groupName, String groupDescription,
			long eligibleVoterCount, long approveCount, long rejectCount,
			long pendingCount) {
	}

	public record VoteHistoryPage(List<VoteHistoryItem> votes, String nextCursor) {
	}

	public record PairStatus(Long selectedGroupId, MatchPairStatus status, Long matchRequestId, Instant reapplyAvailableAt) {
	}

	public record VoteHistoryItem(long matchRequestId, long myGroupId, String myGroupName, long targetGroupId,
			String targetGroupName, MatchVoteChoice myChoice, MatchRequestStatus status, String failureReason,
			Instant voteEndedAt) {
	}
}
