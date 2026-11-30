package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

	private final UserRepository users;

	public UserService(UserRepository users) {
		this.users = users;
	}

	@Transactional
	public long createPending() {
		return users.save(User.createPending()).getId();
	}
}
