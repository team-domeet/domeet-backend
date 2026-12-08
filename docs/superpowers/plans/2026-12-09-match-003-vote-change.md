# MATCH-003 Vote Change Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Allow an eligible member to replace their vote while the matching request remains open.

**Architecture:** Keep the existing POST endpoint and response. Reuse the locked matching request transaction, update the existing vote entity, and preserve the private-choice response policy. Update the OpenAPI contract and PostgreSQL tests.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Data JPA, PostgreSQL, JUnit Platform, MockMvc.

**Spec:** `docs/superpowers/specs/2026-12-09-match-003-vote-change-design.md`

## Global Constraints
- Keep APIs under `/api/v1` and HTTP DTOs grouped in domain request/response records.
- Use JPA repositories for application database access.
- Use Flyway only when the schema changes; this plan requires no schema change.
- Keep comments only where the code cannot explain the reason.
- Use the existing `type: Korean change description` commit convention.

## Review Focus
- A second request must update the same voter’s existing row and never create a second row.
- Closed, expired, ineligible, or inactive-session requests must not change a previously saved vote.
- Concurrent changes must serialize and leave one row whose choice is one of the submitted requests; aggregate counts are outside this endpoint’s current scope.
- Responses and logs must not expose the individual choice.
- An account suspension state is absent from the current UserStatus contract; do not fabricate a state or claim suspension-event integration.

### Task 1: Persist vote changes through the existing endpoint

**Files:**
- Modify: `src/main/java/com/domeet/backend/domain/matching/entity/MatchVote.java`
- Modify: `src/main/java/com/domeet/backend/domain/matching/repository/MatchVoteRepository.java`
- Modify: `src/main/java/com/domeet/backend/domain/matching/service/MatchRequestService.java`
- Test: `src/test/java/com/domeet/backend/domain/matching/controller/MatchRequestPostgresTests.java`

**Interfaces:**
- Consumes: current POST `/api/v1/match-requests/{matchRequestId}/votes` and its choice request.
- Produces: `MatchVote.changeChoice(MatchVoteChoice)` and repository lookup by vote group and user.

- [x] Write `changesExistingVoteChoiceWhileRequestIsActive`: submit APPROVE, then REJECT; expect both calls 201, one persisted vote row, final choice REJECT, and response without either choice.
- [x] Write `serializesConcurrentVoteChangesAndKeepsOneCurrentChoice`: concurrently submit APPROVE and REJECT; expect both calls 201, one persisted vote row, and its choice equals one of the submitted choices.
- [x] Run both focused tests and confirm they fail because duplicate vote currently returns 409.
- [x] Implement entity mutation and repository lookup; replace the duplicate-vote rejection with updating the managed row. Preserve request/status/eligibility/session checks.
- [x] Re-run both focused tests and confirm they pass.
- [ ] Commit as `feat: 진행 중 매칭 투표 선택 변경 구현`.

### Task 2: Preserve closure and concurrency guarantees

**Files:**
- Modify: `src/test/java/com/domeet/backend/domain/matching/controller/MatchRequestPostgresTests.java`
- Modify: `src/main/java/com/domeet/backend/domain/matching/controller/docs/MatchingApi.java`
- Modify: `docs/openapi/match-002.yaml`
- Modify: `docs/openapi/README.md`
- Modify: `src/main/java/com/domeet/backend/global/exception/ErrorCode.java`
- Modify: `src/test/java/com/domeet/backend/global/config/OpenApiTests.java`

**Interfaces:**
- Consumes: Task 1’s update behavior.
- Produces: OpenAPI description that repeated POST replaces the caller’s current choice while the vote is open; closed and expired requests remain rejected.

- [x] Write a regression test that a closed/expired request cannot replace a prior choice; confirm the original choice remains stored.
- [x] Run the closure regression test and confirm the existing closure guard rejects the change while preserving the original choice.
- [x] Update endpoint annotations and YAML to document replacement behavior and remove `MATCH_VOTE_ALREADY_CAST` from applicable response documentation.
- [x] Update OpenAPI tests to assert the endpoint remains POST, the response schema stays private, and the changed conflict documentation is present.
- [x] Run targeted tests and OpenAPI tests.
- [ ] Commit as `docs: MATCH-003 투표 변경 API 계약 갱신`.

### Task 3: Verify and prepare the PR

**Files:**
- Verify all modified files and plan checklist.

- [x] Run full `./gradlew test` against an isolated PostgreSQL database.
- [x] Run `git diff --check` and inspect the full branch diff.
- [x] Request a fresh read-only code review; reviewer found no Critical or Important findings.
- [x] Push the feature branch and open [PR #69](https://github.com/team-domeet/domeet-backend/pull/69) linked with `Closes #67`.
