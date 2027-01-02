package com.domeet.backend.domain.matching.enums;

/** 현재 선택 그룹과 대상 그룹 사이의 매칭 진행 상태. */
public enum MatchPairStatus {
	NONE,
	VOTING,
	MATCHED,
	COOLDOWN
}
