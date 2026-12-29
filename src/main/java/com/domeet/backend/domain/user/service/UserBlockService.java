package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.user.repository.UserBlockRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserBlockService {
	private final LoginSessionService sessions;
	private final UserRepository users;
	private final UserBlockRepository blocks;

	public UserBlockService(LoginSessionService sessions, UserRepository users, UserBlockRepository blocks) {
		this.sessions = sessions;
		this.users = users;
		this.blocks = blocks;
	}

	@Transactional
	public void block(String authorization, long targetUserId) {
		long userId = sessions.requireActiveMember(authorization);
		if (targetUserId == userId) {
			throw new CustomException(ErrorCode.USER_BLOCK_SELF_NOT_ALLOWED);
		}
		if (!users.existsById(targetUserId)) {
			throw new CustomException(ErrorCode.USER_BLOCK_TARGET_NOT_FOUND);
		}
		blocks.insertIgnoringDuplicate(userId, targetUserId);
	}

	@Transactional
	public void unblock(String authorization, long targetUserId) {
		long userId = sessions.requireActiveMember(authorization);
		blocks.deleteByBlockerUserIdAndBlockedUserId(userId, targetUserId);
	}

	@Transactional(readOnly = true)
	public List<BlockedUser> list(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return blocks.findBlockedUsers(userId).stream()
				.map(row -> new BlockedUser(row.getUserId(), row.getNickname(), row.getBlockedAt())).toList();
	}

	public record BlockedUser(long userId, String nickname, Instant blockedAt) {
	}
}
