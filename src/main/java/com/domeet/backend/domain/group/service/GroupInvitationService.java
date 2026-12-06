package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.entity.GroupInvitation;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupInvitationRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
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

	public GroupInvitationService(LoginSessionService sessions, GroupRepository groups,
			GroupInvitationRepository invitations, DatabaseClock clock) {
		this.sessions = sessions;
		this.groups = groups;
		this.invitations = invitations;
		this.clock = clock;
	}

	@Transactional
	public InviteCreated issue(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		Long leaderId = groups.findLeaderIdByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		if (leaderId != userId) {
			throw new CustomException(ErrorCode.GROUP_INVITATION_ISSUE_FORBIDDEN);
		}
		Instant createdAt = clock.statementTime();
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
		return new InvitePreview(invitation.getGroupId(), invitation.getGroupName(), invitation.getProfileImageKey(),
				invitation.getMemberCount().intValue(), invitation.getExpiresAt());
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
	}

	public record InvitePreview(long groupId, String groupName, String profileImageKey, int memberCount, Instant expiresAt) {
	}
}
