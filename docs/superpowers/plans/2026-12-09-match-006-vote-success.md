# MATCH-006 매칭 투표 성공 판정 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 양쪽 그룹의 유효 투표자 중 `ceil(n / 2)`명이 찬성하면 요청과 두 투표 그룹을 한 트랜잭션에서 성공으로 확정한다.

**Architecture:** 기존 투표 제출 흐름에서 이미 잠근 MatchRequest와 MATCH-004 그룹별 집계를 이용해 기준을 판정한다. 양측 통과 시 요청 상태를 `MATCHED`, 두 그룹 상태를 `PASSED`로 전환해 이후 투표와 변경을 거절한다.

**Tech Stack:** Java 21, Spring Boot, Spring Data JPA, PostgreSQL, JUnit 5, MockMvc.

**Spec:** `docs/superpowers/specs/2026-12-09-match-006-vote-success-design.md`

## Global Constraints
- 그룹별 필요 찬성 수는 `ceil(n / 2)`이며 n=2,3,4,5,6의 결과는 1,2,2,3,3이다.
- 양쪽 그룹이 모두 기준을 충족해야 성공한다.
- 그룹별 기준만 충족한 동안에는 양측 모두 선택 변경이 가능하다.
- MATCH-007 공식 채팅 생성, MATCH-008 만료 실패, 개인별 선택 공개는 구현하지 않는다.
- 상태 전이는 PostgreSQL 요청 행 잠금으로 투표와 자격 변경 간 직렬성을 유지한다. 자격 변경 경로는 요청 잠금 직후 만료 여부를 확인하고, 상태 판정에는 잠금 뒤 얻은 DB 시각을 쓴다.
- 자격 변경 뒤 최신 인원 기준을 다시 계산하고, 배포 전 이미 충족된 미만료 요청은 마이그레이션으로 보정한다.
- V18은 요청 테이블 배타 잠금으로 이전 버전의 진행 중 쓰기를 끝낸 뒤 집계해 롤아웃 경합을 막는다.
- 보정 후 구버전 인스턴스가 요청 쓰기를 계속하지 않도록 V18 배포 시 쓰기 트래픽을 현재 버전으로 전환한다.

## Review Focus
- 한쪽만 기준 충족, 3·5명 홀수 그룹 경계, 마지막 두 찬성의 동시 요청은 비율 오판이나 중복 성공을 만들 수 있다.
- 성공 직전 자격 무효화와 만료 직전 투표는 요청 상태 또는 기준 인원을 잘못 판정할 수 있다.
- 성공 처리 후 기존 선택 변경을 허용하면 완료된 결과가 뒤집힐 수 있다.

---

### Task 1: 성공 조건과 기준 경계 테스트

**Files:**
- Test: `src/test/java/com/domeet/backend/domain/matching/service/MatchRequestServiceTest.java`
- Test: `src/test/java/com/domeet/backend/domain/matching/controller/MatchRequestPostgresTests.java`

- [x] **Step 1: 필요한 찬성 수 단위 테스트 작성**
  - `requiredApprovals(2..6)` 결과가 각각 `1, 2, 2, 3, 3`인지 확인한다.
- [x] **Step 2: 단위 테스트를 실행해 RED 확인**
  - `./gradlew test --tests '*MatchRequestServiceTest.requiredApprovalsUsesCeilingForEachGroupSize'`
- [x] **Step 3: PostgreSQL 통합 테스트 작성**
  - 한쪽만 통과하면 요청은 계속 `VOTING`이다.
  - 양쪽 모두 통과하면 요청은 `MATCHED`, 각 그룹은 `PASSED`, 성공 뒤 변경 투표는 409다.
  - 3명 그룹은 2명 찬성 전에는 통과하지 않으며 양측 충족 전까지 선택 변경을 허용한다.
- [x] **Step 4: 통합 테스트를 실행해 RED 확인**
  - `./gradlew test --tests '*MatchRequestPostgresTests.matchSucceedsOnlyAfterBothGroupsMeetTheirApprovalThreshold' --tests '*MatchRequestPostgresTests.rejectsVoteChangesAfterMatchSucceeds'`

### Task 2: 원자적 성공 전이 구현

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/matching/entity/MatchRequest.java`
- Modify: `src/main/java/com/domeet/backend/domain/matching/entity/MatchVoteGroup.java`
- Modify: `src/main/java/com/domeet/backend/domain/matching/service/MatchRequestService.java`
- Modify: `src/test/java/com/domeet/backend/domain/matching/controller/MatchRequestPostgresTests.java`

- [x] **Step 1: 실패 테스트에 맞춰 MatchRequest의 성공 전이 메서드를 추가**
  - `markMatched(Instant voteEndedAt)`은 `status=MATCHED`, `voteEndedAt`을 설정하고 `endedAt`은 null로 둔다.
- [x] **Step 2: MatchVoteGroup의 성공 전이 메서드를 추가**
  - `pass(Instant passedAt)`은 `status=PASSED`, `passedAt`을 설정한다.
- [x] **Step 3: `recordVote`가 신규·변경 투표 저장 후 양측 기준을 판정하도록 구현**
  - 필요 찬성 수는 `(eligibleVoterCount + 1) / 2`로 계산한다.
  - 양측 모두 통과하면 요청을 성공시키고 두 그룹을 통과 상태로 바꾼다.
  - 기존 요청 행 잠금과 트랜잭션을 사용하고 같은 DB 시각을 기록한다.
- [x] **Step 4: 집중 PostgreSQL 테스트 실행**
  - 위 RED 테스트 및 기존 투표 변경·마감 테스트를 실행한다.

### Task 3: 동시성·문서·최종 검증

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/matching/controller/docs/MatchingApi.java`
- Modify: `docs/openapi/match-002.yaml`
- Modify: `docs/openapi/README.md`
- Test: `src/test/java/com/domeet/backend/domain/matching/controller/MatchRequestPostgresTests.java`
- Test: `src/test/java/com/domeet/backend/global/config/OpenApiTests.java`

- [x] **Step 1: 양측 마지막 찬성 동시 요청 PostgreSQL 테스트 작성**
  - 각 요청은 성공하고 최종 요청은 `MATCHED`, 투표 그룹 2개는 `PASSED`이며 상태 전이는 한 번만 기록되는지 확인한다.
- [x] **Step 2: 동시성 테스트를 실행해 RED 확인**
- [x] **Step 3: OpenAPI·README에 MATCH-006 성공 판정 규칙 추가**
- [x] **Step 4: 자격 변경 재판정 및 배포 보정 구현**
  - PostgreSQL 테스트로 이탈·다른 그룹 합류 이후 성공 판정과 V18 데이터 보정을 확인한다.
- [x] **Step 5: 전체 Gradle 테스트, OpenAPI YAML 파싱, `git diff --check` 실행**
  - `./gradlew test`: 351 tests, 0 failures, 0 errors.
  - `docs/openapi/match-002.yaml` Ruby YAML parse passed; `git diff --check` passed.
- [ ] **Step 6: 독립 리뷰 결과를 반영하고 변경을 커밋해 PR 생성**
