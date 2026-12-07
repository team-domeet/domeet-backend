package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.entity.GroupMember;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.interest.repository.InterestRepository;
import com.domeet.backend.domain.region.repository.RegionRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
public class GroupService {

	private final LoginSessionService sessions;
	private final UserRepository users;
	private final GroupRepository groups;
	private final GroupMemberRepository members;
	private final RegionRepository regions;
	private final InterestRepository interests;
	private final GroupCreationEligibility eligibility;
	private final GroupPhotoAccess photos;
	private final GroupChatCreator chats;
	private final GroupInformationUpdateEffects informationUpdates;
	private final DatabaseClock clock;
	private final TransactionTemplate transaction;

	public GroupService(LoginSessionService sessions, UserRepository users, GroupRepository groups,
			GroupMemberRepository members, RegionRepository regions, InterestRepository interests,
			GroupCreationEligibility eligibility, GroupPhotoAccess photos, GroupChatCreator chats,
			GroupInformationUpdateEffects informationUpdates, DatabaseClock clock, PlatformTransactionManager transactionManager) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.members = members;
		this.regions = regions;
		this.interests = interests;
		this.eligibility = eligibility;
		this.photos = photos;
		this.chats = chats;
		this.informationUpdates = informationUpdates;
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

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public GroupDetail getDetail(String authorization, long groupId) {
		sessions.requireActiveMember(authorization);
		return detail(groupId);
	}

	@Transactional
	public GroupDetail update(String authorization, long groupId, GroupFields command) {
		long userId = sessions.requireActiveMember(authorization);
		GroupFields normalized = normalize(command);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		sessions.requireActiveMember(authorization);
		if (group.getLeaderUserId() != userId) {
			throw new CustomException(ErrorCode.GROUP_UPDATE_FORBIDDEN);
		}
		validateReferences(userId, normalized);
		boolean changed = group.replaceInformation(normalized.name(), normalized.description(), normalized.profileImageKey(),
				normalized.regionCode(), new HashSet<>(normalized.interestIds()));
		groups.flush();
		if (changed) {
			informationUpdates.notifyActiveVoteParticipants(groupId, clock.statementTime());
		}
		return detail(groupId);
	}

	private GroupDetail detail(long groupId) {
		var group = groups.findDetailByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		var members = this.members.findActiveDetailByGroupId(groupId, UserStatus.ACTIVE).stream()
				.map(member -> new MemberDetail(member.getNickname(), member.getProfileImageKey())).toList();
		var groupInterests = interests.findDetailsByGroupId(groupId).stream()
				.map(interest -> new InterestDetail(interest.getId(), interest.getName())).toList();
		return new GroupDetail(group.getId(), group.getName(), group.getProfileImageKey(), group.getDescription(),
				new RegionDetail(group.getRegionCode(), group.getRegionName()), groupInterests, members, members.size());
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
		validateReferences(userId, command);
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

	private void validateReferences(long userId, GroupFields command) {
		if (!regions.existsByCodeAndActiveTrueAndLevel(command.regionCode(), "EUPMYEONDONG")) {
			throw new CustomException(ErrorCode.INVALID_GROUP_REGION);
		}
		var ids = new HashSet<>(command.interestIds());
		if (interests.countActiveInterests(ids) != ids.size()) {
			throw new CustomException(ErrorCode.INVALID_GROUP_INTERESTS);
		}
		if (command.profileImageKey() != null) {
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
			List<InterestDetail> interests, List<MemberDetail> members, int memberCount) {
	}

	public record RegionDetail(String code, String name) {
	}

	public record InterestDetail(short id, String name) {
	}

	public record MemberDetail(String nickname, String profileImageKey) {
	}
}
