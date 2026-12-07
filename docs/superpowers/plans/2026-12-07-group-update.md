# GROUP-006 그룹 정보 수정 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 정식 그룹장이 그룹 정보를 안전하게 갱신하고 진행 중 투표에 변경 사실을 알린다.

**Architecture:** 기존 GroupController·GroupApi에 PUT을 추가하고 GroupService가 같은 그룹 상세·생성 검증을 재사용한다. 그룹 잠금 아래 그룹과 관심사를 갱신하고 GroupInformationUpdateEffects를 호출해 투표 알림 경계를 분리한다.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, PostgreSQL, JUnit 5.

**Spec:** [GROUP-006 설계](../specs/2026-12-07-group-update-design.md), 이슈 #45, Notion GROUP-006 기능·기술·UI 명세.

## Global Constraints

- 개인 이름·토큰·비밀값을 코드나 기록에 넣지 않는다.
- API 계약은 제안임을 OpenAPI와 이슈에 표시한다.
- 외부 도메인 테이블을 직접 수정하지 않고 기본 프로필은 연동 부재 시 실패 폐쇄한다.
- DB 스키마·마이그레이션·의존성은 추가하지 않는다.
- 기존 Controller/API/Service 계층과 생성 검증을 우선 재사용한다.
- 주석은 이유 설명에 꼭 필요한 경우만 추가한다.

## Review Focus

- 그룹장 권한과 활성 그룹 확인은 그룹 행 잠금 뒤 수행한다.
- null 사진·소개와 누락·잘못된 문자열 요청을 구분한다.
- 관심사 교체·연동 실패 시 전체 트랜잭션이 유지되거나 롤백된다.
- 동일 내용 갱신은 투표 알림을 중복 요청하지 않는다.
- 활성 투표의 대상·표·마감은 변경하지 않는다.

---

### Task 1: 그룹 정보 PUT 유스케이스

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/group/controller/GroupController.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/controller/docs/GroupApi.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/dto/GroupRequest.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/dto/GroupResponse.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/GroupService.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/entity/Group.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupUpdatePostgresTests.java`

**Interfaces:** `PUT /api/v1/groups/{groupId}` accepts complete editable group fields; 200 returns existing detail response shape. GroupService locks an active group and checks the formal leader before updating.

- [x] Write integration tests for successful update and nonleader rejection.
- [x] Run tests and observe missing-route failure.
- [x] Implement entity replacement, shared normalization, active group lock, leader authorization, detail response mapping.
- [x] Run focused tests.
- [x] Commit: `feat: 그룹 정보 수정 API 추가`.

### Task 2: Field validation and atomic persistence

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/group/dto/GroupRequest.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/GroupService.java`
- Modify: `src/main/java/com/domeet/backend/global/exception/ErrorCode.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupUpdatePostgresTests.java`

- [x] Add tests for invalid region/interests/name/photo ownership and nullable photo/description clearing.
- [x] Run tests and observe expected bad behavior; initial failure was the nullable JDBC test assertion, then the corrected test passed. Review later caught omitted nullable fields clearing data; regression tests confirmed and the DTO now requires these fields while allowing explicit null.
- [x] Implement shared field normalization/reference validation and a 403 update error.
- [x] Verify updated detail reflects current values and old interests are replaced.
- [x] Commit: included in final GROUP-006 implementation commit after integration tests.

### Task 3: Active vote update effects

**Files:**
- Create: `src/main/java/com/domeet/backend/domain/group/service/GroupInformationUpdateEffects.java`
- Create: `src/main/java/com/domeet/backend/domain/group/service/DevelopmentGroupInformationUpdateEffects.java`
- Create: `src/main/java/com/domeet/backend/domain/group/service/UnavailableGroupInformationUpdateEffects.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/GroupService.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupUpdatePostgresTests.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupUpdateUnavailablePostgresTests.java`

- [x] Test changed information requests an effect once; unchanged information does not request it.
- [x] Test a failing effect rolls back group fields and interests.
- [x] Implement profile adapters: group-mock logs only; general profile returns GROUP_INTEGRATION_UNAVAILABLE.
- [x] Run focused PostgreSQL tests.
- [x] Commit: included in final GROUP-006 implementation commit after integration tests.

### Task 4: API, integration docs, verification and review

**Files:**
- Create: `docs/openapi/group-006.yaml`
- Modify: `docs/openapi/README.md`
- Modify: `docs/integration/group-creation.md`
- Create: `.superpowers/sdd/2026-12-07-group-update/progress.md`

- [x] Document the proposed API contract and effect boundary.
- [x] Parse OpenAPI YAML and run `./gradlew build` against the configured PostgreSQL test database.
- [x] Run `git diff --check` and ensure no personal names were added.
- [x] Request read-only code review; require nullable fields in PUT while preserving explicit-null clearing; rerun tests and full build.
- [ ] Re-review the fix, commit, push and create PR closing #45.
