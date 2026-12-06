package com.domeet.backend.domain.group.service;

public interface GroupPhotoAccess {
	void requireOwned(long userId, String imageKey);
}
