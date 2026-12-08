package com.domeet.backend.domain.matching.service;

import java.util.OptionalLong;

public interface CurrentGroupSelection {
	OptionalLong findCurrentGroupId(long userId);
}
