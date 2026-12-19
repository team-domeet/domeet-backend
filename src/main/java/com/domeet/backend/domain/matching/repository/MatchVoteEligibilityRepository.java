package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteEligibility;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchVoteEligibilityRepository extends JpaRepository<MatchVoteEligibility, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select e from MatchVoteEligibility e, MatchVoteGroup g
			where g.id = e.matchVoteGroupId and g.matchRequestId = :matchRequestId and e.userId = :userId
			order by e.id
			""")
	List<MatchVoteEligibility> lockByMatchRequestIdAndUserId(long matchRequestId, long userId);

	@Query("select e from MatchVoteEligibility e, MatchVoteGroup g where g.id=e.matchVoteGroupId and g.matchRequestId=:matchRequestId and e.userId=:userId")
	List<MatchVoteEligibility> findByMatchRequestIdAndUserId(long matchRequestId, long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from MatchVoteEligibility e, MatchVoteGroup g where g.id=e.matchVoteGroupId and g.matchRequestId=:matchRequestId and g.groupId=:groupId and e.userId=:userId and e.eligible=true")
	List<MatchVoteEligibility> lockEligibleByRequestGroupAndUser(long matchRequestId, long groupId, long userId);

	@Query("select count(e) from MatchVoteEligibility e where e.matchVoteGroupId=:voteGroupId and e.eligible=true")
	long countEligibleByVoteGroupId(long voteGroupId);

	String ACTIVE_RESULT_RECIPIENTS = """
			select distinct e.userId from MatchVoteEligibility e
			join MatchVoteGroup voteGroup on voteGroup.id = e.matchVoteGroupId
			join MatchRequest request on request.id = voteGroup.matchRequestId
			join GroupMember membership on membership.id = e.groupMemberId
			join Group g on g.id = membership.groupId
			join User account on account.id = e.userId
			where request.id = :matchId and e.eligible = true and membership.leftAt is null
				and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
				and account.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
				and not exists (
					select other.id from GroupMember other where other.userId = e.userId and other.leftAt is null
						and other.groupId <> membership.groupId
						and other.groupId in (request.requesterGroupId, request.targetGroupId))
			""";

	@Query(ACTIVE_RESULT_RECIPIENTS + " order by e.userId")
	List<Long> findActiveResultRecipients(long matchId);

	@Query(ACTIVE_RESULT_RECIPIENTS + """
			and not exists (select v.id from MatchVote v
				where v.matchVoteGroupId = e.matchVoteGroupId and v.userId = e.userId)
			order by e.userId
			""")
	List<Long> findPendingReminderRecipients(long matchId);
}
