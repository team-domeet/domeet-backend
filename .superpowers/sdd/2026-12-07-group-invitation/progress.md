# SDD ledger — plan: docs/superpowers/plans/2026-12-07-group-invitation.md

## Pre-flight interface scan
| Tasks | Producer → consumer | Finding |
|---|---|---|
| 1 → 2 | Invitation persistence/service/repository → acceptance transaction | Shares invitation entity, repository, service, controller/API/DTO and group repository; intended extension, no signature conflict found. |
| 1 → 3 | Issue/preview routes and DTOs → final OpenAPI contract | Task 3 documents actual contract; no conflict. |
| 2 → 3 | Accept route, integrations, limits/errors → final OpenAPI contract | Task 3 consumes implementation; no conflict. |
| Task 1 self-check | Issue/preview tests and source files | Files and behavior align. `distinguishes...full...` includes acceptance-only state; will keep this check scoped to invitation preview only where meaningful, and verify `GROUP_FULL` at accept in Task 2. |
| Task 2 self-check | Accept + concurrency/rollback tests and integrations | Files and behavior align; full conditions require transactional checks. |
| Task 3 self-check | OpenAPI/docs and verification/review/delivery | Files and work align. |

Initial ruling (reversed after independent review): `GROUP_FULL` was treated as accept-time only because preview does not reserve a seat. The binding design explicitly requires full-group preview to return `GROUP_FULL` 409, so preview now checks capacity without reserving a seat. The earlier assumption conflated visibility with reservation; keeping it would have shown a usable invitation for a group that could not accept another member.

## Progress
Task 1: RED confirmed missing issue endpoint (404); GREEN targeted PostgreSQL tests: `GroupInvitationIssuePostgresTests`, `GroupInvitationPreviewPostgresTests`, `OpenApiTests` → 4 invitation + 9 OpenAPI tests passed.
Task 1: complete (commits 51947ac..HEAD, tests passed)

Task 2: Ruling: membership eligibility and chat member adapters are separate profile beans — both adapters expose semantically different services and replacing a shared multi-interface bean by type breaks Spring test overrides; cost if wrong is extra integration bean configuration.
Task 2: RED confirmed missing acceptance endpoint (404); GREEN PostgreSQL tests: acceptance 3, concurrency 1, rollback 2, default fail-closed 1, OpenAPI 9 → 16 passed.
Task 2: complete (commits a2e51bc..HEAD, review pending)

Task 3: Ruby YAML parse passed; generated Swagger tests compare all three routes, statuses, response schemas, bearer security and cache headers. Initial disposable PostgreSQL full `build --rerun-tasks` passed (227 tests, 0 failures/errors); `git diff --check` passed.

Final independent review fixes (each regression was observed failing before its implementation):
- Full-group preview now returns `GROUP_FULL` 409 without reserving a seat; preview regression passed.
- A member who left can only rejoin through an invitation created after their latest leave. Older links remain usable for other new members; rejoin/duplicate ordering regression passed.
- Acceptance revalidates the active session after user/group/invitation locks, using the same database statement time as `joinedAt`; lock-wait expiry regression passed.
- Invitation token records mask `toString`, request printing was removed, and issue/preview/accept error responses receive `Cache-Control: no-store` and `Referrer-Policy: no-referrer`.
- OpenAPI contract and generated Swagger assertions include full/reissue errors and security headers; docs index references GROUP-004.
- Targeted PostgreSQL/OpenAPI suite after fixes passed. A fresh disposable PostgreSQL full `build --rerun-tasks` passed (229 tests, 0 failures/errors/skips). JUnit XML scan found no raw invitation URLs; OpenAPI YAML parsing and `git diff --check` passed.

Final minor items deferred: exact expiry boundary coverage immediately before/equal/after expiration; generated schema assertions do not yet compare all static OpenAPI token/member-count bounds. Neither changes observed runtime behavior; follow-up contract-hardening issue may cover these.

Architecture decision after reference review: all five group resource endpoints use one `GroupController`, while `GroupService` and `GroupInvitationService` remain separate because group create/detail and invitation accept have distinct responsibilities, dependency sets, and transaction/locking rules. API count alone is not used as the service boundary. A clean full build after controller consolidation passed (229 tests, 0 failures/errors/skips).
