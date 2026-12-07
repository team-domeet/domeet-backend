# GROUP-004 그룹 초대 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 정식 그룹장이 7일 일회용 초대 토큰을 발급하고 활성 회원이 명시적으로 가입을 수락할 수 있게 한다.

**Architecture:** `GroupInvitationService`에서 발급·미리보기·수락 흐름을 소유하고 JPA entity/repository로 초대 상태를 관리한다. 수락 시 사용자 → 그룹 → 초대 순으로 잠그고 멤버 기록·토큰 소모·제재 및 채팅 연동 확인을 한 트랜잭션에서 처리한다. 제재와 채팅 연결은 명시적 mock profile에서만 제공한다.

**Tech Stack:** Java 21, Spring Boot 4.1.2, JPA, Flyway, PostgreSQL 17, MockMvc, JUnit. 새 의존성 없음.

**Spec:** `docs/superpowers/specs/2026-12-07-group-invitation-design.md` (2026-12-07 구현 계약으로 선택)

## Global Constraints

- GROUP-004 MVP P0만 구현하고 GROUP-003/005/006/007/008, 알림, 모바일은 제외한다.
- 정식 그룹장만 7일 유효한 초대 링크를 발급하고 성공한 가입에서 한 번만 사용한다.
- 그룹 최대 6명, 회원 활성 소속 최대 5개이며, 탈퇴 회원 재가입은 새 초대가 필요하다.
- 원문 토큰은 32-byte base64url capability로 반환하고 DB에는 SHA-256 해시만 보관한다.
- DB 변경은 V8 migration으로 추가한다. V1~V7은 수정하지 않는다.
- DTO 내부 record·Docs API·중앙 ErrorCode·JPA Repository·생성자 주입·탭 들여쓰기를 유지한다.
- 제재·채팅 연결은 `group-mock`에서만 명시적으로 mock하고 일반 프로필은 fail-closed 503으로 처리한다.

## Review Focus

- 만료 경계의 직전·동일 시각·직후 token을 API 전체가 일관되게 분류하는지 확인한다.
- 서로 다른 사용자의 동시 수락이 마지막 한 자리를 초과 배정하지 않는지 확인한다.
- 이미 사용된 token, 중복 활성 가입, 탈퇴 후 같은 token 재사용을 구분하는지 확인한다.
- 미리보기 응답에 초대받은 사용자 외 그룹 멤버 개인정보가 섞이지 않는지 확인한다.
- 제재 또는 채팅 mock에서 예외가 발생하면 가입 이력과 초대 소모가 모두 rollback되는지 확인한다.

### Task 1: Invitation issue and preview

**Files:**
- Create: `src/main/resources/db/migration/V8__create_group_invitations.sql`
- Create: `src/main/java/com/domeet/backend/domain/group/entity/GroupInvitation.java`
- Create: `src/main/java/com/domeet/backend/domain/group/repository/GroupInvitationRepository.java`
- Create: `src/main/java/com/domeet/backend/domain/group/service/GroupInvitationService.java`
- Create: `src/main/java/com/domeet/backend/domain/group/controller/GroupInvitationController.java`
- Create: `src/main/java/com/domeet/backend/domain/group/controller/docs/GroupInvitationApi.java`
- Create: `src/main/java/com/domeet/backend/domain/group/dto/GroupInvitationResponse.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupRepository.java`
- Modify: `src/main/java/com/domeet/backend/global/exception/ErrorCode.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupInvitationIssuePostgresTests.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupInvitationPreviewPostgresTests.java`

**Interfaces:**
- Consumes: `LoginSessionService.requireActiveMember(String): long`, `GroupRepository`, `GroupMemberRepository`, `DatabaseClock`.
- Produces: `GroupInvitationService.issue(String,long): InviteCreated`; `preview(String): InvitePreview`; API schemas `GroupInvitationIssueResponse`, `GroupInvitationPreviewResponse`.

- [x] Write `issuesSevenDayHashedInviteOnlyForFormalLeader`: 201, returned token is canonical 43-character base64url, expiry is exactly seven days from DB statement time, only its hash is stored, active leader only.
- [x] Run this test against disposable PostgreSQL before creating the route; confirm failure is the missing endpoint.
- [x] Write `previewsValidInviteWithoutAuthenticationAndWithoutMemberData`: valid token returns only group ID/name/image/count/expiry and `Cache-Control: no-store`.
- [x] Write `distinguishesInvalidExpiredUsedFullAndDisbandedInvites`: assert exact error codes and HTTP states for each invitation state.
- [x] Add V8 table, checks, foreign keys, indexes and entity/repository projections. Keep V7 unchanged.
- [x] Implement issuance and preview under `GroupInvitationService`; never persist or log raw token.
- [x] Run the two targeted PostgreSQL test classes and OpenAPI tests.
- [x] Commit `feat: 그룹 초대 링크 발급 및 미리보기 (#38)`.

### Task 2: Atomic invitation acceptance

**Files:**
- Create: `src/main/java/com/domeet/backend/domain/group/service/GroupMembershipEligibility.java`
- Create: `src/main/java/com/domeet/backend/domain/group/service/GroupChatMemberAdder.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/GroupInvitationService.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/DevelopmentGroupIntegrations.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/service/UnavailableGroupIntegrations.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupMemberRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/repository/GroupInvitationRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/controller/docs/GroupInvitationApi.java`
- Modify: `src/main/java/com/domeet/backend/domain/group/dto/GroupInvitationResponse.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupInvitationAcceptPostgresTests.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupInvitationConcurrencyPostgresTests.java`
- Test: `src/test/java/com/domeet/backend/domain/group/controller/GroupInvitationRollbackPostgresTests.java`

**Interfaces:**
- Consumes: Task 1 invitation persistence; `UserRepository.lockById(long)`; existing group-member history and active-count query.
- Produces: `GroupInvitationService.accept(String,String): InviteAccepted`; `GroupMembershipEligibility.requireEligible(long)`; `GroupChatMemberAdder.addMember(long,long)`.

- [x] Write `acceptsInviteOnlyAfterAuthenticatedExplicitRequest`: valid session accepts, adds one active membership history row, sets `used_by` and `used_at`, returns group ID and joined time.
- [x] Run tests and confirm missing accept route returns 404 before implementation.
- [x] Write `rejectsMissingSessionFullMembershipDuplicateAndReusedInvite`: assert 401, existing group full 409, existing member 409, used token 409, group member cap six, user membership cap five.
- [x] Write `doesNotConsumeInviteWhenEligibilityOrChatIntegrationFails`: rejected eligibility and unavailable/default chat profile produce 403/503 and leave no membership or used token.
- [x] Write `allowsNewInviteAfterLeaveButNeverReusesConsumedInvite`: old used token stays unusable after `left_at`; new invitation creates a new membership history row.
- [x] Write `serializesConcurrentAcceptsForOneInviteAndLastGroupSlot`: PostgreSQL concurrent requests produce one success, no duplicate membership, and no group above six.
- [x] Implement the acceptance transaction with user → group → invitation lock order; enforce slot and user limits while locked; save membership and consume invite in one transaction.
- [x] Run the targeted PostgreSQL acceptance, concurrency, and rollback tests. Do not add asynchronous invitation state or management APIs.
- [x] Commit `feat: 그룹 초대 수락과 가입 한도 동시성 보호 (#38)`.

### Task 3: Contract, review, and delivery

**Files:**
- Create: `docs/openapi/group-004.yaml`
- Modify: `docs/openapi/README.md`
- Modify: `docs/superpowers/specs/2026-12-07-group-invitation-design.md` only to record final schema names and evidence.
- Modify: `docs/superpowers/plans/2026-12-07-group-invitation.md` to record completed steps.

**Interfaces:**
- Consumes: actual Task 1/2 HTTP, error, auth, cache, persistence, integration and profile contracts.
- Produces: complete reviewer-ready PR linked to issue #38.

- [x] Document issue, preview, accept, public preview security, exact statuses/errors/cache headers and mock-only chat/eligibility integration.
- [x] Validate OpenAPI YAML syntax and compare generated Swagger schemas/routes against integration tests.
- [x] Run full `./gradlew build --rerun-tasks` against a fresh disposable PostgreSQL; run `git diff --check`.
- [x] Complete one independent whole-branch review and fix material findings with red tests first; see final review fixes and deferred minor items in the SDD ledger.
- [x] Consolidate all five group resource endpoints into `GroupController` while keeping group and invitation use-case services separate; preserve endpoint paths and OpenAPI metadata.
- [x] Commit `docs: GROUP-004 초대 API 계약 문서화 (#38)`.
- [x] Push only `feat/38-group-invitation`, create review-ready PR against `develop` with closes #38; leave it open for review.
