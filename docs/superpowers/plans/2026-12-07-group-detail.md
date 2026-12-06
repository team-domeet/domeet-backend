# GROUP-002 그룹 상세 조회 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 인증된 회원에게 활성 그룹의 최신 상세와 공개 가능한 활성 멤버 정보를 제공한다.

**Architecture:** `GroupService`가 기존 `LoginSessionService`를 확인하고 JPA repository의 scalar projections로 그룹·지역·관심사·멤버를 읽는다. DTO는 필요한 공개 필드만 반환하고 비존재·해체 그룹은 같은 404로 숨긴다. DB 스키마와 외부 연동은 추가하지 않는다.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, PostgreSQL 17, MockMvc, JUnit. 신규 의존성 없음.

**Spec:** `docs/superpowers/specs/2026-12-07-group-detail-design.md` (2026-12-07 승인)

## Global Constraints

- GROUP-002 MVP·P0만 구현하고 GROUP-003/004/006, 관심 등록, 매칭, 모바일은 변경하지 않는다.
- GET `/api/v1/groups/{groupId}`는 현재 활성 access session이 필수이며 비멤버도 ACTIVE 그룹을 읽는다.
- 멤버 출력은 활성 소속 + ACTIVE 회원이며 닉네임·프로필 사진 키만 공개한다.
- 존재하지 않거나 DISBANDED 그룹은 `GROUP_NOT_FOUND` 404, 조회 응답은 `Cache-Control: no-store`.
- 기존 JPA repository, DTO 내부 record, Docs API, 중앙 `ErrorCode`, 명시적 생성자 주입과 탭 들여쓰기를 유지한다.
- DB DDL·새 의존성·새 연동 계약을 추가하지 않는다.

## Review Focus

- 비멤버가 유효한 access session으로 ACTIVE 그룹을 조회하고도 그룹 생성 eligibility 목에 묶이지 않는지 확인한다.
- 그룹원 탈퇴·계정 WITHDRAWN 시 이름·사진이 목록에 남거나 인원 수가 목록과 달라지지 않는지 확인한다.
- 성별·출생연도·bio·개인 지역·개인 관심사 등 승인되지 않은 프로필 필드가 JSON에 노출되지 않는지 확인한다.
- 존재하지 않는 ID와 해체 그룹이 동일한 404 코드·응답을 반환해 그룹 존재 여부를 구별하지 못하게 한다.
- DTO 변환 후 영속성 세션 밖의 lazy loading이 발생하지 않고 필요한 응답값이 최신 저장 상태인지 확인한다.

### Task 1: 그룹 상세 조회 데이터 경로와 API

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/group/controller/GroupController.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/controller/docs/GroupApi.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/dto/GroupResponse.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/GroupService.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupMemberRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/interest/repository/InterestRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/region/entity/Region.java` (map the existing `name` column)
- Modify: `src/main/java/com/domeet/backend/global/exception/ErrorCode.java`
- Modify: `src/test/java/com/domeet/backend/domain/group/controller/GroupTestSupport.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupDetailPostgresTests.java`
- Test: `src/test/java/com/domeet/backend/global/config/OpenApiTests.java`

**Interfaces:**
- Consumes: `LoginSessionService.requireActiveMember(String): long`, GROUP-001 `GroupStatus.ACTIVE`, JPA mappings for `Group`, `GroupMember`, `Region`, `Interest`, `User`, `UserProfile`.
- Produces: `GroupService.getDetail(String authorization, long groupId): GroupDetail`; `GroupRepository.findActiveDetailById(long): Optional<GroupDetailRow>`; `GroupMemberRepository.findActiveDetailByGroupId(long): List<MemberRow>`; `InterestRepository.findDetailsByGroupId(long): List<InterestRow>`; `GroupResponse.Detail` with nested `Region`, `Interest`, `Member` records.

- [x] Write `returnsLatestActiveGroupDetailToAuthenticatedNonMember`: update persisted group fields after creation, add two ordered ACTIVE profiles, call as a nonmember, assert the current fields, two members and count, exact top-level/member JSON field sets, no gender/birthYear/bio/private profile data, and `Cache-Control: no-store`.
- [x] Write `rejectsGroupDetailWithoutActiveSession`: missing bearer returns 401 `INVALID_ACCESS_TOKEN`.
- [x] Write `returnsSameNotFoundForUnknownAndDisbandedGroups`: both IDs return 404 `GROUP_NOT_FOUND` with the same error body.
- [x] Write `excludesLeftAndWithdrawnMembersFromMembersAndMemberCount`: left memberships and WITHDRAWN accounts are absent and count equals the remaining list length.
- [x] Run `./gradlew test --tests '*GroupDetailPostgresTests'`; observed all four tests fail because the GET route is absent (404/HTTP_404).
- [x] Implement repository scalar projections; do not return JPA entities from the service or controller.
- [x] Implement service auth, ACTIVE-only lookup, detail mapping, and `GROUP_NOT_FOUND` central error.
- [x] Implement Docs GET contract and thin controller, returning `Cache-Control: no-store`.
- [x] Run targeted detail and OpenAPI tests; all pass, including privacy, nullable schema, path and cache assertions.
- [x] Commit `feat: 그룹 상세 조회 API 구현 (#36)`.

### Task 2: OpenAPI and completion verification

**Files:**
- Create: `docs/openapi/group-002.yaml`
- Modify: `docs/openapi/README.md`
- Modify: `docs/superpowers/specs/2026-12-07-group-detail-design.md` only to record final implemented names/evidence if they differ from approved design.

**Interfaces:**
- Consumes: Task 1 HTTP, DTO, error, authentication and cache contracts.
- Produces: OpenAPI contract matching tests and PR-ready implementation evidence.

- [x] Document GET path, active bearer requirement, fields, 200/400/401/404/500 and no-store response.
- [x] Validate YAML syntax and compare documented fields/statuses against MockMvc and OpenAPI tests.
- [ ] Run full `./gradlew build --rerun-tasks` against a fresh disposable PostgreSQL and `git diff --check`.
- [ ] Complete independent code review and address material findings with failing tests first.
- [ ] Commit `docs: GROUP-002 상세 조회 계약 문서화 (#36)`.
- [ ] Push only `feat/36-group-detail`, update issue #36, create a review-ready PR targeting `develop`; do not merge.
