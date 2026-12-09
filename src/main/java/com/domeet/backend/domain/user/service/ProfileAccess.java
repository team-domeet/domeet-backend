package com.domeet.backend.domain.user.service;

public interface ProfileAccess {
	long requireProfileMember(String authorization);
}
