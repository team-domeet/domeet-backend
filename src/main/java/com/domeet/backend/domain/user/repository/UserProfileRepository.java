package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.user.entity.UserProfile;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
	String PROFILE_FIELDS = """
			select p.nickname as nickname, p.profileImageKey as profileImageKey, p.bio as bio,
				r.code as regionCode, r.name as regionName, i.id as interestId, i.name as interestName
			""";
	String PROFILE_JOINS = """
			from UserProfile p
			join Region r on r.code = p.regionCode
			left join p.interests interestId
			left join Interest i on i.id = interestId
			""";
	String PROFILE_BY_MEMBER = """
			where p.userId = :userId
			order by i.displayOrder, i.id
			""";

	@Query(PROFILE_FIELDS + PROFILE_JOINS + PROFILE_BY_MEMBER)
	List<ProfileRow> findProfileDetails(long userId);

	@Query(PROFILE_FIELDS + ", p.gender as gender, u.birthYear as birthYear " + PROFILE_JOINS
			+ "join User u on u.id = p.userId " + PROFILE_BY_MEMBER)
	List<ProfileEditRow> findProfileEditDetails(long userId);

	interface ProfileEditRow extends ProfileRow {
		String getGender();
		Short getBirthYear();
	}

	interface ProfileRow {
		String getNickname();
		String getProfileImageKey();
		String getBio();
		String getRegionCode();
		String getRegionName();
		Short getInterestId();
		String getInterestName();
	}

	@Query(value = "SELECT EXISTS (SELECT 1 FROM regions WHERE code = :code AND is_active AND level = 'EUPMYEONDONG')",
			nativeQuery = true)
	boolean isActiveNeighborhood(String code);

	@Query(value = "SELECT count(*) FROM interests WHERE id IN (:ids) AND is_active", nativeQuery = true)
	long countActiveInterests(Set<Short> ids);
}
