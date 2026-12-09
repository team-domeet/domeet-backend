package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SocialLoginUserLookup {

	private final SocialAccountRepository socialAccounts;

	public SocialLoginUserLookup(SocialAccountRepository socialAccounts) {
		this.socialAccounts = socialAccounts;
	}

	public Result findUser(SocialProvider provider, String verifiedSubject) {
		return socialAccounts.findLinkedUser(provider, verifiedSubject)
				.map(user -> new Result(switch (user.status()) {
					case ACTIVE -> State.EXISTING_USER;
					case PENDING -> State.SIGNUP_INCOMPLETE;
					case WITHDRAWN -> State.WITHDRAWN_USER;
				}, user.id()))
				.orElseGet(() -> new Result(State.NO_LINKED_USER, null));
	}

	public record Result(State state, Long userId) {
	}

	public enum State {
		EXISTING_USER,
		SIGNUP_INCOMPLETE,
		WITHDRAWN_USER,
		NO_LINKED_USER
	}
}
