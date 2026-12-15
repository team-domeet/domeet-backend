package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.GroupInvitation;
import com.domeet.backend.domain.group.entity.GroupMember;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupInvitationRepository;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupInvitationService {

	private static final Duration INVITATION_LIFETIME = Duration.ofDays(7);
	private static final SecureRandom RANDOM = new SecureRandom();
	private final LoginSessionService sessions;
	private final GroupRepository groups;
	private final GroupInvitationRepository invitations;
	private final DatabaseClock clock;
	private final UserRepository users;
	private final GroupMemberRepository members;
	private final GroupMembershipEligibility eligibility;
	private final GroupChatMemberAdder chats;
	private final GroupMemberAddedEffects memberAddedEffects;
	private final GroupActingLeadership leadership;

	public GroupInvitationService(LoginSessionService sessions, GroupRepository groups,
			GroupInvitationRepository invitations, DatabaseClock clock, UserRepository users, GroupMemberRepository members,
			GroupMembershipEligibility eligibility, GroupChatMemberAdder chats, GroupMemberAddedEffects memberAddedEffects,
			GroupActingLeadership leadership) {
		this.sessions = sessions;
		this.groups = groups;
		this.invitations = invitations;
		this.clock = clock;
		this.users = users;
		this.members = members;
		this.eligibility = eligibility;
		this.chats = chats;
		this.memberAddedEffects = memberAddedEffects;
		this.leadership = leadership;
	}

	@Transactional
	public InviteCreated issue(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		var group = groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		Instant createdAt = clock.statementTime();
		sessions.requireActiveMember(authorization, createdAt);
		if (!leadership.canManageLockedGroup(group, userId, createdAt)) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_ISSUE_FORBIDDEN);
		}
		String token = newToken();
		Instant expiresAt = createdAt.plus(INVITATION_LIFETIME);
		invitations.saveAndFlush(new GroupInvitation(groupId, userId, hash(token), expiresAt, createdAt));
		return new InviteCreated(token, expiresAt);
	}

	@Transactional(readOnly = true)
	public InvitePreview preview(String token) {
		var invitation = groups.findInvitationByTokenHash(hashToken(token))
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_INVITATION_NOT_FOUND));
		if (!"ACTIVE".equals(invitation.getGroupStatus())) {
			throw new CustomException(ErrorCode.GROUP_NOT_FOUND);
		}
		if (invitation.getUsedAt() != null) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_ALREADY_USED);
		}
		if (!invitation.getExpiresAt().isAfter(clock.statementTime())) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_EXPIRED);
		}
		if (invitation.getMemberCount() >= 6) {
			throw new CustomException(ErrorCode.GROUP_FULL);
		}
		return new InvitePreview(invitation.getGroupId(), invitation.getGroupName(), invitation.getProfileImageKey(),
				invitation.getMemberCount().intValue(), invitation.getExpiresAt());
	}

	@Transactional
	public InviteAccepted accept(String authorization, String token) {
		long userId = sessions.requireActiveMember(authorization);
		String tokenHash = hashToken(token);
		var candidate = groups.findInvitationByTokenHash(tokenHash)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_INVITATION_NOT_FOUND));
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		var group = groups.lockByIdAndStatus(candidate.getGroupId(), GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		var invitation = invitations.lockByTokenHash(tokenHash)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_INVITATION_NOT_FOUND));
		Instant joinedAt = clock.statementTime();
		sessions.requireActiveMember(authorization, joinedAt);
		if (invitation.getUsedAt() != null) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_ALREADY_USED);
		}
		if (!invitation.getExpiresAt().isAfter(joinedAt)) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_EXPIRED);
		}
		if (members.existsByGroupIdAndUserIdAndLeftAtIsNull(candidate.getGroupId(), userId)) {
			throw new CustomException(ErrorCode.GROUP_ALREADY_MEMBER);
		}
		Instant lastLeftAt = members.findLastLeftAt(candidate.getGroupId(), userId);
		if (lastLeftAt != null && !invitation.getCreatedAt().isAfter(lastLeftAt)) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_REISSUE_REQUIRED);
		}
		eligibility.requireEligible(userId);
		if (members.countActiveMembers(candidate.getGroupId(), UserStatus.ACTIVE) >= 6) {
			throw new CustomException(ErrorCode.GROUP_FULL);
		}
		if (members.countActiveMemberships(userId) >= 5) {
			throw new CustomException(ErrorCode.GROUP_MEMBERSHIP_LIMIT_EXCEEDED);
		}
		members.saveAndFlush(new GroupMember(candidate.getGroupId(), userId, joinedAt));
		leadership.reconcileLockedGroup(group, joinedAt);
		invitation.consume(userId, joinedAt);
		invitations.saveAndFlush(invitation);
		chats.addMember(candidate.getGroupId(), userId, joinedAt);
		memberAddedEffects.invalidateSharedVotingEligibility(candidate.getGroupId(), userId, joinedAt);
		return new InviteAccepted(candidate.getGroupId(), joinedAt);
	}

	private String newToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private String hashToken(String token) {
		try {
			if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
				throw new IllegalArgumentException();
			}
			byte[] decoded = Base64.getUrlDecoder().decode(token);
			if (decoded.length != 32 || !Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(token)) {
				throw new IllegalArgumentException();
			}
			return hash(token);
		} catch (IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_NOT_FOUND);
		}
	}

	private String hash(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	public record InviteCreated(String token, Instant expiresAt) {
		@Override
		public String toString() {
			return "InviteCreated[token=<redacted>, expiresAt=" + expiresAt + "]";
		}
	}

	public record InvitePreview(long groupId, String groupName, String profileImageKey, int memberCount, Instant expiresAt) {
	}

	public record InviteAccepted(long groupId, Instant joinedAt) {
	}
}
