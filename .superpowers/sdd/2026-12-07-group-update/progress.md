# SDD ledger — plan: docs/superpowers/plans/2026-12-07-group-update.md

# GROUP-006 진행 기록

- [x] 전체 기능 명세에서 MVP P1 상태와 변경 필드 확인.
- [x] GROUP-006 기술 설계·화면 설계 확인. 진행 중 투표 대상·선택·마감 유지와 참여자 안내 확인.
- [x] Notion API 명세에 GROUP-006 경로·요청·응답 계약이 없는 점 확인, 제안 계약을 이슈 #45에 기록.
- [x] 이슈 #45 생성, 병합된 develop 기준 feat/45-group-update worktree 생성.
- [x] 수정 전 PostgreSQL 전체 빌드 기준선 통과.
- [x] 설계·구현 계획 작성.
- [x] PostgreSQL TDD 테스트 작성 및 실패 확인.
- [x] 기능·연동 경계 구현.
- [x] OpenAPI·연동 문서 동기화.
- [x] 전체 검증, 코드 리뷰, 커밋, PR 생성.

Pre-flight: Task 1 produces `GroupService.update` and the route; Task 2 consumes the shared field normalization and persistence behavior; interface matches the design.
Pre-flight: Task 3 adds `GroupInformationUpdateEffects`, which Task 1/2 update paths will call; design requires this as a conditional port boundary and no existing implementation is available.

Execution note: installed executing-plans bundle has `task-brief` but no `task-done` helper; rerun the task command directly and record command/result here.
Task 1: RED confirmed: both PostgreSQL integration cases failed on unregistered PUT before implementation. GREEN: `./gradlew test --tests com.domeet.backend.domain.group.controller.GroupUpdatePostgresTests` → 2 tests passed after implementation.
Task 2: invalid input, nullable clearing, interest replacement tests added. Focused suite passes; corrected a test-only nullable JDBC assertion after observing failure.
Task 3: changed content invokes the effects port; no-op update does not; effect failure rolls back fields and interests. Both `group-mock` and default-profile focused PostgreSQL suites pass.
Task 4 verification: `./gradlew build` → BUILD SUCCESSFUL; Ruby YAML parser accepted `docs/openapi/group-006.yaml`; `git diff --check` clean; added diff contains no personal names.
Review finding resolved: OpenAPI omitted nullable fields from `required` while the DTO treated omission like null and cleared existing data. The DTO now requires both fields but accepts explicit null; tests reject omitted fields and preserve stored values. Focused PostgreSQL tests and the full build pass after the fix.
Read-only review confirmed the fix. PR: https://github.com/team-domeet/domeet-backend/pull/46. The PR closes issue #45 when merged.
