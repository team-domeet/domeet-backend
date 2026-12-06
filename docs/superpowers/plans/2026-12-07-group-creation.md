# GROUP-001 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 실제 그룹 생성·가입 이력·관심사를 저장하고 재시도·한도 경합을 보호하는 API를 구현한다.

**Architecture:** 기존 인증과 사용자 잠금을 재사용한다. 그룹 Service가 같은 트랜잭션에서 JPA 저장과 채팅 계약 호출을 조합한다. 정재 소유의 자격·사진·채팅은 세 작은 인터페이스로 분리하고 group-mock 프로필에서만 fixture 기반 구현을 연결한다.

**Tech Stack:** Java 21, Spring Boot 4.1.2, JPA, PostgreSQL 17, Flyway, MockMvc, JUnit. 신규 의존성 없음.

**Spec:** `docs/superpowers/specs/2026-12-06-group-creation-design.md` (2026-12-07 승인)

## Global Constraints

- 선우 담당 GROUP-001만 구현하며 AUTH·PROFILE·CHAT·NOTIFY·ADMIN 내부와 모바일을 수정하지 않는다.
- 그룹명 2~20자·소개 200자·선택 사진·활성 동 지역·서로 다른 활성 관심사 1~5개.
- 회원 소속 최대 5개·정식 그룹장 최대 3개. 재시도는 불변 id·createdAt 반환.
- groups에 전역 UNIQUE UUID 생성 키와 최초 회원·정규화 본문 SHA-256 두 컬럼 추가.
- 기존 BaseTimeEntity·DTO 내부 record·Docs API·중앙 ErrorCode·생성자 주입 컨벤션 유지.
- 제품 코드 전에 HTTP/DB 관찰 테스트의 실패를 실행하고 실제 일회용 PostgreSQL로 검증한다.

## Review Focus

- UUID 축약·깨진 헤더는 400으로 거절한다. Task 2에 헤더 테스트 추가.
- 이모지 길이는 UTF-16 길이가 아닌 코드 포인트로 판단한다. Task 2에 경계 테스트 추가.
- 그룹장 변경·관심사 순서 변경·해체 후 재시도는 새 그룹/채팅을 만들지 않는다. Task 2에 재시도 테스트 추가.
- 다른 회원이 같은 생성 키를 동시 사용해도 DB 오류·그룹 정보를 노출하지 않는다. Task 2에 경합 테스트 추가.
- 연동 실패 뒤 DB 저장은 모두 롤백되고 재시도할 수 있다. Task 2에 실패 어댑터 테스트 추가.

### Task 1: 그룹 생성 API의 실제 저장 경로

**Files:**
- Create: `src/main/resources/db/migration/V7__create_group_tables.sql`
- Create: `src/main/java/com/domeet/backend/domain/group/{entity,enums,repository,service,controller,controller/docs,dto}/*`
- Create: `src/main/java/com/domeet/backend/domain/region/{entity,repository}/*`
- Create: `src/main/java/com/domeet/backend/domain/interest/{entity,repository}/*`
- Modify: `src/main/java/com/domeet/backend/global/exception/ErrorCode.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupCreationPostgresTests.java`

**Interfaces:**
- Consumes: `LoginSessionService.requireActiveMember(String)`, `UserRepository.lockById(long)`, `DatabaseClock.statementTime()`.
- Produces: `GroupService.create(String authorization, String requestKey, CreateCommand command): CreatedGroup` with nested service records. `GroupRequest.Create` maps to command in Controller; `GroupResponse.Created` exposes id·createdAt.
- Produces: `GroupCreationEligibility.requireEligible(long)`, `GroupPhotoAccess.requireOwned(long,String)`, `GroupChatCreator.create(long groupId,long leaderUserId)`.
- Produces: `DevelopmentGroupIntegrations` (group-mock), `UnavailableGroupIntegrations` (!group-mock). Properties `domeet.group.mock.allowed-user-ids`, `domeet.group.mock.photo-owners` are explicit fixture allowlists; they do not create users/master data.

- [x] Write `createsGroupWithCreatorAndInterests`: HTTP 201, exactly id·createdAt, groups.name normalized, group_members creator row, two group_interests rows.
- [x] Run `./gradlew test --tests '*GroupCreationPostgresTests'`; expect 404 rather than 201 before endpoint exists.
- [x] Add approved V7 DDL with FK·CHECK·partial UNIQUE; map JPA entities and master repositories without changing V1~V6.
- [x] Implement service transaction, immutable request fingerprint, user lock, eligibility·limits·master·photo checks, group save and chat creation.
- [x] Implement Docs interface·DTO·Controller with no-store response and central errors. Keep standard MVC HTTP_400 for binding failures; business input validation uses INVALID_REQUEST.
- [x] Implement explicit mock fixtures and fail-closed default integrations.
- [x] Run targeted tests; expect pass. Run whole suite and `git diff --check` before commit.
- [x] Commit `feat: 그룹 생성과 명시적 목 연동 구현 (#34)`.

### Task 2: 권한·경계·재시도·동시성·롤백

**Files:**
- Modify: Task 1 production files only when failing tests expose gaps.
- Test: `GroupCreationPostgresTests.java`, `GroupCreationUnavailablePostgresTests.java`, `GroupCreationRollbackPostgresTests.java`, `GroupSchemaPostgresTests.java` under matching test packages.

**Interfaces:**
- Consumes: Task 1 API and integration contracts. Test-only adapters can throw after DB writes; production code gets no test cleanup methods.
- Produces: regression coverage proving the approved transaction and disclosure contract.

- [x] Write failing tests for missing/invalid UUID; Unicode 2/20/21 boundaries; description 200/201; 0/6/null/duplicate/inactive interests; invalid/inactive/non-leaf region; unowned photo.
- [x] Write failing tests for missing/tampered/expired/revoked token, non-ACTIVE member, eligibility rejection and normal-profile unavailability.
- [x] Write failing tests for 4→5 membership, 2→3 leadership, existing max rejection, inactive history exclusion.
- [x] Write failing tests for same-key sequential/concurrent replay, changed payload conflict, cross-user key race and different-key limit races. Expected group count never exceeds limit and creation hook executes once per committed creation.
- [x] Write replay tests after direct fixture changes to leader/name/interests/status and verify immutable response and no new rows.
- [x] Write rollback test with transaction-participating test chat adapter: persist marker, throw, assert no group/member/interest/marker, allow retry then one creation.
- [x] Write DB constraint tests for membership partial uniqueness, history coexistence, FK and malformed names/status/request hashes.
- [x] Run each added test before its fix, inspect failure, implement only missing behavior, rerun to green.
- [x] Run whole suite and `git diff --check`, commit `test: 그룹 생성 경계와 동시성 및 롤백 검증 (#34)` (include fixes if needed).

### Task 3: 계약·통합 안내와 최종 검증

**Files:**
- Create: `docs/openapi/group-001.yaml`, `docs/database/group-schema.md`, `docs/integration/group-creation.md`
- Modify: `docs/openapi/README.md`, approved design status·plan checklist.

**Interfaces:**
- Consumes: actual implemented request/response/error/configuration contracts.
- Produces: reviewer-ready PR with exact fixture setup, three replacement contracts and actual validation evidence.

- [x] Document API fields·security·statuses·UUID retry semantics and current mock-only integration status.
- [x] Document DDL expansion and join/leave/transfer locking obligations without implementing those features.
- [x] Document actual mock property format, no automatic production fixtures, and transaction/idempotency requirements for Jaengjae's adapters.
- [x] Validate YAML syntax, compare Swagger against endpoint tests, run clean full build and migration upgrade V1~V6→V7 against disposable DB.
- [x] Apply `requesting-code-review` with one independent whole-branch reviewer; fix material findings with failing tests first.
- [x] Run final full build (210 tests / 32 classes), HTTP smoke, `git diff --check`, commit docs, push only feature branch, rewrite PR #35 as implementation with Closes #34 and mark ready. Do not merge.
