# GROUP-002 그룹 상세 조회 설계

- 상태: 사용자 승인 2026-12-07
- 기능: GROUP-002 · MVP · P0
- 이슈: https://github.com/team-domeet/domeet-backend/issues/36
- 선행 기능: GROUP-001 · `develop` 병합 완료

## 근거

기능 명세는 그룹명·사진·소개·지역·관심사·멤버·인원을 최신 상태로 반환하도록 한다. 화면 설계는 상세 화면 하단의 관심 등록·해제와 그룹 간 참여 신청, 유효한 그룹장 초대에서 가입 진입을 설명한다. 처리 설계는 상세 조회가 DISCOVER-003, MATCH, GROUP-004와 연결되며 해체·이용 제한 상태 접근은 정책을 따르도록 한다.

- 기능 명세: https://app.notion.com/p/40bf7bfe3aab81799b58c0be319266e8
- 화면 설계: https://app.notion.com/p/GROUP-002-415f7bfe3aab8131b290d9fc3d3f15a7
- 처리 설계: https://app.notion.com/p/GROUP-002-415f7bfe3aab815f9322e7ad2d0e574a
- API 명세서에서 GROUP-002 경로와 응답 계약은 확인되지 않았다.

## 결정

사용자는 승인 요청 없이 진행하도록 명시했다. 아래는 기존 명세를 보완하는 구현 계약이다.

1. `GET /api/v1/groups/{groupId}`를 제공한다. 기존 access bearer 세션을 필수로 하고, 그룹 소속과 무관하게 모든 활성 회원에게 ACTIVE 그룹 상세를 제공한다. 초대 링크는 이 API에서 검증하거나 가입 처리하지 않는다. GROUP-004가 가입 진입을 소유한다.
2. 응답은 그룹명·그룹 사진 키·소개·지역 코드/이름·관심사 ID/이름·활성 멤버·활성 멤버 수를 반환한다. 멤버 개인정보는 닉네임과 프로필 사진 키만 공개한다. 성별·출생연도·소개·개인 지역·개인 관심사는 반환하지 않는다.
3. 활성 그룹의 활성 소속(`left_at IS NULL`)과 ACTIVE 회원 프로필만 멤버 목록에 포함한다. 수는 공개된 멤버 목록 길이와 같다. 소속 변경은 GROUP-004/007에서 다룬다.
4. 존재하지 않거나 DISBANDED인 그룹은 같은 `GROUP_NOT_FOUND` 404로 응답한다. 그룹 상세와 멤버 프로필 캐시는 `Cache-Control: no-store`로 차단한다.
5. 인증은 기존 `LoginSessionService.requireActiveMember`를 재사용한다. 별도 제재·사진 연동, 관심 등록·매칭·초대 수락, 목록·페이지네이션, 공유 링크, 그룹 수정, DB 스키마 변경은 이 범위에 추가하지 않는다.

## 응답 초안

```json
{
  "id": 42,
  "name": "우리 그룹",
  "profileImageKey": "group/42/cover.jpg",
  "description": "주말에 만나요",
  "region": {"code": "...", "name": "..."},
  "interests": [{"id": 1, "name": "..."}],
  "members": [{"userId": 7, "nickname": "...", "profileImageKey": "profile/7.jpg"}],
  "memberCount": 1
}
```

그룹/지역/관심사 값은 GROUP-001과 기존 마스터 테이블에서 읽는다. 멤버 데이터는 `group_members.left_at IS NULL`, `users.status = ACTIVE`, `user_profiles`를 결합해 조회한다. 최대 그룹원 6명 정책으로 멤버 목록은 작고 고정 상한이며 페이지네이션을 추가하지 않는다.

## 검증

실제 PostgreSQL에서 활성 그룹 상세와 비멤버 접근, 최신 저장값, 지역·관심사·멤버 정렬 및 수, 공개되지 않는 프로필 필드, 탈퇴·비활성 회원 제외, 인증 오류, 비존재/해체 그룹의 동일 404를 검증한다. OpenAPI 경로·응답·오류와 `Cache-Control`도 확인한다.
