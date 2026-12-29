package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.entity.GroupMember;
import com.domeet.backend.domain.group.enums.GroupGenderFilter;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupDiscoveryRepository;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.discover.repository.FavoriteGroupRepository;
import com.domeet.backend.domain.discover.service.DiscoverFilterService;
import com.domeet.backend.domain.interest.repository.InterestRepository;
import com.domeet.backend.domain.region.repository.RegionRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.domain.user.service.ProfileAccess;
import com.domeet.backend.domain.user.service.ProfilePhotoStorage;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

@Service
public class GroupService {

	private final LoginSessionService sessions;
	private final ProfileAccess profileAccess;
	private final UserRepository users;
	private final GroupRepository groups;
	private final FavoriteGroupRepository favorites;
	private final GroupDiscoveryRepository discovery;
	private final RegionAdjacencyProvider regionAdjacency;
	private final GroupMemberRepository members;
	private final RegionRepository regions;
	private final InterestRepository interests;
	private final GroupCreationEligibility eligibility;
	private final GroupPhotoAccess photos;
	private final GroupPhotoStorage groupPhotos;
	private final ProfilePhotoStorage profilePhotos;
	private final GroupChatCreator chats;
	private final GroupInformationUpdateEffects informationUpdates;
	private final GroupActingLeadership leadership;
	private final DatabaseClock clock;
	private final TransactionTemplate transaction;

	public GroupService(LoginSessionService sessions, ProfileAccess profileAccess, UserRepository users, GroupRepository groups,
			FavoriteGroupRepository favorites,
			GroupDiscoveryRepository discovery,
			RegionAdjacencyProvider regionAdjacency, GroupMemberRepository members,
			RegionRepository regions, InterestRepository interests,
			GroupCreationEligibility eligibility, GroupPhotoAccess photos, GroupPhotoStorage groupPhotos,
			ProfilePhotoStorage profilePhotos, GroupChatCreator chats,
			GroupInformationUpdateEffects informationUpdates, GroupActingLeadership leadership, DatabaseClock clock,
			PlatformTransactionManager transactionManager) {
		this.sessions = sessions;
		this.profileAccess = profileAccess;
		this.users = users;
		this.groups = groups;
		this.favorites = favorites;
		this.discovery = discovery;
		this.regionAdjacency = regionAdjacency;
		this.members = members;
		this.regions = regions;
		this.interests = interests;
		this.eligibility = eligibility;
		this.photos = photos;
		this.groupPhotos = groupPhotos;
		this.profilePhotos = profilePhotos;
		this.chats = chats;
		this.informationUpdates = informationUpdates;
		this.leadership = leadership;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	public CreatedGroup create(String authorization, String requestKey, GroupFields command) {
		long userId = sessions.requireActiveMember(authorization);
		UUID key = parseRequestKey(requestKey);
		var normalized = normalize(command);
		String hash = fingerprint(userId, normalized);
		try {
			return transaction.execute(status -> createLocked(authorization, userId, key, hash, normalized));
		} catch (DataIntegrityViolationException exception) {
			if (isRequestKeyConflict(exception)) {
				throw new CustomException(ErrorCode.GROUP_CREATION_REQUEST_CONFLICT);
			}
			throw exception;
		}
	}

	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public GroupDetail getDetail(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		var result = detail(groupId, userId);
		discovery.recordView(userId, groupId, clock.statementTime());
		return result;
	}

	@Transactional
	public String uploadGroupPhoto(String authorization, MultipartFile photo) {
		long userId = sessions.requireActiveMember(authorization);
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		eligibility.requireEligible(userId);
		return groupPhotos.upload(userId, photo);
	}

	@Transactional(readOnly = true)
	public byte[] getGroupPhoto(String authorization, long groupId) {
		sessions.requireActiveMember(authorization);
		var group = groups.findDetailByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		if (group.getProfileImageKey() == null) {
			throw new CustomException(ErrorCode.PROFILE_PHOTO_NOT_FOUND);
		}
		return groupPhotos.readPublishedPhoto(group.getProfileImageKey());
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public List<PublicMemberProfile> getPublicMemberProfiles(String authorization, long groupId) {
		profileAccess.requireProfileMember(authorization);
		if (!groups.existsByIdAndStatus(groupId, GroupStatus.ACTIVE)) {
			throw new CustomException(ErrorCode.GROUP_NOT_FOUND);
		}
		int year = clock.statementTime().atZone(java.time.ZoneId.of("Asia/Seoul")).getYear();
		var rowsByMember = members.findPublicProfiles(groupId, UserStatus.ACTIVE).stream()
				.collect(Collectors.groupingBy(GroupMemberRepository.PublicProfileRow::getMembershipId,
						LinkedHashMap::new, Collectors.toList()));
		return rowsByMember.values().stream().map(rows -> {
			var profile = rows.getFirst();
			var profileInterests = rows.stream().filter(row -> row.getInterestId() != null)
					.map(row -> new InterestDetail(row.getInterestId(), row.getInterestName())).toList();
			return new PublicMemberProfile(profile.getNickname(), profile.getProfileImageKey(), profile.getBio(),
					profileInterests, profile.getPublicBirthYear() == null ? null : year - profile.getPublicBirthYear(),
					profile.getPublicGender(), profile.getGroupLeader());
		}).toList();
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public byte[] getPublicMemberPhoto(String authorization, long groupId, String key) {
		var profiles = getPublicMemberProfiles(authorization, groupId);
		if (profiles.stream().noneMatch(profile -> profile.profileImageKey().equals(key))) {
			throw new CustomException(ErrorCode.PROFILE_PHOTO_NOT_FOUND);
		}
		return profilePhotos.readPublishedPhoto(key);
	}

	@Transactional(readOnly = true)
	public GroupPage list(String authorization, String name, List<String> regionCodes, String gender,
			List<Short> interestIds, Short minAge, Short maxAge, String cursorValue) {
		long userId = sessions.requireActiveMember(authorization);
		DiscoverFilterService.validateAge(minAge, maxAge);
		boolean allAges = minAge != null && minAge == 19 && maxAge == 60;
		regionCodes = regionCodes == null ? List.of() : regionCodes.stream().distinct().toList();
		interestIds = interestIds == null ? List.of() : interestIds.stream().distinct().toList();
		if (name != null && (name.isBlank() || name.codePointCount(0, name.length()) > 100
				|| name.codePoints().anyMatch(point -> point == 0))
				|| regionCodes.stream().anyMatch(code -> code == null || code.isBlank() || code.length() > 20)
				|| interestIds.stream().anyMatch(id -> id == null || id <= 0)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		GroupGenderFilter genderFilter;
		try {
			genderFilter = gender == null ? GroupGenderFilter.ALL
					: GroupGenderFilter.valueOf(gender.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		if (!interestIds.isEmpty() && interests.countActiveInterests(new HashSet<>(interestIds)) != interestIds.size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var selection = DiscoverFilterService.normalizeRegions(regions, regionCodes);
		// 전국 검색에서도 지정된 지역 코드의 유효성은 검사한다.
		regionCodes = name == null ? selection.stream().map(RegionRepository.SelectionRow::getCode).toList() : List.of();
		String preferredRegionCode = name == null && selection.size() == 1
				&& "EUPMYEONDONG".equals(selection.getFirst().getLevel()) ? selection.getFirst().getCode() : null;
		if (preferredRegionCode != null) {
			var configuredAdjacent = regionAdjacency.adjacentRegionCodes(preferredRegionCode);
			if (configuredAdjacent == null || configuredAdjacent.stream()
					.anyMatch(code -> code == null || code.isBlank() || code.length() > 20)) {
				throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
			}
			var adjacent = configuredAdjacent.stream()
					.filter(code -> !code.equals(preferredRegionCode)).distinct().toList();
			var activeAdjacent = discovery.findActiveDongCodes(adjacent);
			if (activeAdjacent.size() != adjacent.size()) {
				throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
			}
			regionCodes = java.util.stream.Stream.concat(java.util.stream.Stream.of(preferredRegionCode), adjacent.stream())
					.distinct().toList();
		}
		var cursor = decodeCursor(cursorValue, name != null);
		var rows = discovery.findCards(userId, name, regionCodes, preferredRegionCode, genderFilter, interestIds,
				allAges ? null : minAge, allAges ? null : maxAge, cursor);
		boolean hasNext = rows.size() > 20;
		var visible = rows.stream().limit(20).toList();
		var cards = visible.stream().map(row -> new GroupCard(row.id(), row.name(), row.profileImageKey(),
				new RegionDetail(row.regionCode(), row.regionName()), row.memberCount(), parseInterests(row.interests()),
				row.description(), row.averageAge(), row.memberProfileImageKeys())).toList();
		String next = hasNext ? encodeCursor(visible.getLast()) : null;
		return new GroupPage(cards, next);
	}

	private GroupDiscoveryRepository.Cursor decodeCursor(String value, boolean searching) {
		if (value == null) {
			return null;
		}
		try {
			if (value.length() > 256) {
				throw new IllegalArgumentException();
			}
			String decoded = new String(Base64.getUrlDecoder().decode(value), java.nio.charset.StandardCharsets.UTF_8);
			String[] fields = decoded.split("\\|", -1);
			if (fields.length != 2 && fields.length != 3) {
				throw new IllegalArgumentException();
			}
			int sortPriority = fields.length == 3 ? Integer.parseInt(fields[2]) : 0;
			var cursor = new GroupDiscoveryRepository.Cursor(Instant.parse(fields[0]), Long.parseLong(fields[1]),
					sortPriority);
			String canonical = fields.length == 2 ? encodeLegacyCursor(cursor.createdAt(), cursor.id())
					: encodeCursor(cursor.createdAt(), cursor.id(), sortPriority);
			if (cursor.id() <= 0 || sortPriority < 0 || sortPriority > (searching ? 2 : 1)
					|| !canonical.equals(value)) {
				throw new IllegalArgumentException();
			}
			return cursor;
		} catch (RuntimeException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	private String encodeCursor(GroupDiscoveryRepository.GroupCardRow row) {
		return encodeCursor(row.createdAt(), row.id(), row.sortPriority());
	}

	private String encodeCursor(Instant createdAt, long id, int sortPriority) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((createdAt + "|" + id + "|" + sortPriority)
				.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private String encodeLegacyCursor(Instant createdAt, long id) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((createdAt + "|" + id)
				.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private List<InterestDetail> parseInterests(String value) {
		if (value == null || value.isEmpty()) {
			return List.of();
		}
		var interests = tools.jackson.databind.json.JsonMapper.shared().readTree(value);
		var result = new java.util.ArrayList<InterestDetail>();
		interests.forEach(item -> result.add(new InterestDetail((short) item.path("id").asInt(), item.path("name").asString())));
		return List.copyOf(result);
	}

	@Transactional
	public GroupDetail update(String authorization, long groupId, GroupFields command) {
		long userId = sessions.requireActiveMember(authorization);
		GroupFields normalized = normalize(command);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		Instant now = clock.statementTime();
		sessions.requireActiveMember(authorization, now);
		if (!leadership.canManageLockedGroup(group, userId, now)) {
			throw new CustomException(ErrorCode.GROUP_UPDATE_FORBIDDEN);
		}
		validateReferences(userId, normalized, group.getProfileImageKey());
		boolean changed = group.replaceInformation(normalized.name(), normalized.description(), normalized.profileImageKey(),
				normalized.regionCode(), new HashSet<>(normalized.interestIds()));
		groups.flush();
		if (changed) {
			informationUpdates.notifyActiveVoteParticipants(groupId, clock.statementTime());
		}
		return detail(groupId, userId);
	}

	private GroupDetail detail(long groupId, long userId) {
		var group = groups.findDetailByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		var members = this.members.findActiveDetailByGroupId(groupId, UserStatus.ACTIVE).stream()
				.map(member -> new MemberDetail(member.getNickname(), member.getProfileImageKey())).toList();
		var groupInterests = interests.findDetailsByGroupId(groupId).stream()
				.map(interest -> new InterestDetail(interest.getId(), interest.getName())).toList();
		return new GroupDetail(group.getId(), group.getName(), group.getProfileImageKey(), group.getDescription(),
				new RegionDetail(group.getRegionCode(), group.getRegionName()), groupInterests, members, members.size(),
				favorites.existsByUserIdAndGroupId(userId, groupId));
	}

	private CreatedGroup createLocked(String authorization, long userId, UUID key, String hash, GroupFields command) {
		// Keep the user lock first so creation, future joins and leadership transfers share the same limit boundary.
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		eligibility.requireEligible(userId);
		var existing = groups.findReceiptByRequestId(key);
		if (existing.isPresent()) {
			return receipt(existing.get(), hash);
		}
		requireWithinLimits(userId);
		validateReferences(userId, command, null);
		var group = groups.saveAndFlush(new Group(command.name(), command.description(), command.profileImageKey(),
				command.regionCode(), userId, new HashSet<>(command.interestIds()), key, hash));
		members.saveAndFlush(new GroupMember(group.getId(), userId, clock.statementTime()));
		chats.create(group.getId(), userId);
		return receipt(groups.findReceiptByRequestId(key).orElseThrow(), hash);
	}

	private void requireWithinLimits(long userId) {
		if (members.countActiveMemberships(userId) >= 5) {
			throw new CustomException(ErrorCode.GROUP_MEMBERSHIP_LIMIT_EXCEEDED);
		}
		if (groups.countByLeaderUserIdAndStatus(userId, GroupStatus.ACTIVE) >= 3) {
			throw new CustomException(ErrorCode.GROUP_LEADERSHIP_LIMIT_EXCEEDED);
		}
	}

	private void validateReferences(long userId, GroupFields command, String currentPhoto) {
		if (!regions.existsByCodeAndActiveTrueAndLevel(command.regionCode(), "EUPMYEONDONG")) {
			throw new CustomException(ErrorCode.INVALID_GROUP_REGION);
		}
		var ids = new HashSet<>(command.interestIds());
		if (interests.countActiveInterests(ids) != ids.size()) {
			throw new CustomException(ErrorCode.INVALID_GROUP_INTERESTS);
		}
		if (command.profileImageKey() != null && !java.util.Objects.equals(command.profileImageKey(), currentPhoto)) {
			photos.requireOwned(userId, command.profileImageKey());
		}
	}

	private GroupFields normalize(GroupFields command) {
		if (command == null || command.name() == null || command.regionCode() == null || command.interestIds() == null) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		for (String text : Arrays.asList(command.name(), command.description(), command.regionCode(), command.profileImageKey())) {
			requireValidText(text);
		}
		String name = trimName(command.name());
		if (length(name) < 2 || length(name) > 20 || length(command.description()) > 200
				|| command.regionCode().isBlank() || length(command.regionCode()) > 20
				|| command.interestIds().isEmpty() || command.interestIds().size() > 5
				|| command.interestIds().stream().anyMatch(id -> id == null || id <= 0)
				|| new HashSet<>(command.interestIds()).size() != command.interestIds().size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String photo = command.profileImageKey();
		if (photo != null && (photo.isBlank() || length(photo) > 500 || photo.startsWith("/")
				|| photo.contains(":") || photo.contains("\\") || Arrays.asList(photo.split("/", -1)).contains(".."))) {
			throw new CustomException(ErrorCode.INVALID_GROUP_PHOTO);
		}
		return new GroupFields(name, command.description(), photo, command.regionCode(), command.interestIds().stream().sorted().toList());
	}

	private void requireValidText(String value) {
		if (value != null && value.codePoints().anyMatch(point -> point == 0
				|| (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE))) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	private String trimName(String value) {
		int start = 0;
		int end = value.length();
		while (start < end && isNameEdgeSpace(value.charAt(start))) {
			start++;
		}
		while (end > start && isNameEdgeSpace(value.charAt(end - 1))) {
			end--;
		}
		return value.substring(start, end);
	}

	private boolean isNameEdgeSpace(char value) {
		return Character.isWhitespace(value) || Character.isSpaceChar(value) || value == '\u0085';
	}

	private int length(String value) {
		return value == null ? 0 : value.codePointCount(0, value.length());
	}

	private UUID parseRequestKey(String value) {
		try {
			UUID id = UUID.fromString(value);
			if (!id.toString().equalsIgnoreCase(value)) {
				throw new IllegalArgumentException();
			}
			return id;
		} catch (IllegalArgumentException | NullPointerException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	private String fingerprint(long userId, GroupFields command) {
		var fields = Arrays.asList(userId, command.name(), command.description(), command.profileImageKey(), command.regionCode(), command.interestIds());
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JsonMapper.shared().writeValueAsBytes(fields)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	private CreatedGroup receipt(GroupRepository.CreationReceipt receipt, String hash) {
		if (!hash.equals(receipt.getRequestHash())) {
			throw new CustomException(ErrorCode.GROUP_CREATION_REQUEST_CONFLICT);
		}
		return new CreatedGroup(receipt.getId(), receipt.getCreatedAt());
	}

	private boolean isRequestKeyConflict(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation && "uq_groups_creation_request".equals(violation.getConstraintName())) {
				return true;
			}
		}
		return false;
	}

	public record GroupFields(String name, String description, String profileImageKey, String regionCode, List<Short> interestIds) {
	}

	public record CreatedGroup(long id, Instant createdAt) {
	}

	public record GroupDetail(long id, String name, String profileImageKey, String description, RegionDetail region,
			List<InterestDetail> interests, List<MemberDetail> members, int memberCount, boolean isFavorite) {
	}

	public record GroupCard(long id, String name, String profileImageKey, RegionDetail region, int memberCount,
			List<InterestDetail> interests, String description, Integer averageAge, List<String> memberProfileImageKeys) {
	}

	public record GroupPage(List<GroupCard> groups, String nextCursor) {
	}

	public record RegionDetail(String code, String name) {
	}

	public record InterestDetail(short id, String name) {
	}

	public record MemberDetail(String nickname, String profileImageKey) {
	}

	public record PublicMemberProfile(String nickname, String profileImageKey, String bio,
			List<InterestDetail> interests, Integer age, String gender, boolean isLeader) {
	}
}
