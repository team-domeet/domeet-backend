package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteGroup;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchVoteGroupRepository extends JpaRepository<MatchVoteGroup, Long> {
	@Query("select g from MatchVoteGroup g where g.matchRequestId=:matchRequestId")
	List<MatchVoteGroup> findAllByMatchRequestId(long matchRequestId);

	@Query("""
			select g.groupId as groupId, info.name as groupName, info.description as groupDescription,
				count(e.id) as eligibleVoterCount,
				count(case when v.choice=:approve then v.id end) as approveCount,
				count(case when v.choice=:reject then v.id end) as rejectCount
			from MatchVoteGroup g
			left join Group info on info.id=g.groupId and info.status=com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			left join MatchVoteEligibility e on e.matchVoteGroupId=g.id and e.eligible=true
			left join MatchVote v on v.matchVoteGroupId=e.matchVoteGroupId and v.userId=e.userId
			where g.matchRequestId=:matchRequestId
			group by g.id, g.groupId, info.name, info.description
			order by g.id
			""")
	List<VoteStatusProjection> findVoteStatus(long matchRequestId, MatchVoteChoice approve, MatchVoteChoice reject);

	interface VoteStatusProjection {
		long getGroupId();
		String getGroupName();
		String getGroupDescription();
		long getEligibleVoterCount();
		long getApproveCount();
		long getRejectCount();
	}
}
