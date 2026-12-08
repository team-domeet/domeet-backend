# SDD ledger — MATCH-006 vote success

Design evidence: repository AGENTS.md lines 69-72 and local execution guide `work/선우_extracted.txt` lines 250-254, 277-288, 418-419. Notion URLs are not accessible in this environment; the checked-in workspace instructions and extracted execution guide both provide the same exact approval threshold and success boundary.

Ruling: Keep both vote groups in VOTING until both groups meet `ceil(n/2)`, then transition both together — the execution guide says voting locks when both thresholds are met; cost if wrong: voters in an already-qualified group could change their choice while the other group is still voting.
Ruling: Do not fail early when the remaining pending voters cannot reach the threshold — early rejection policy is absent from available feature evidence and MATCH-008 owns expiry failure; cost if wrong: a request with an impossible threshold remains open until expiry.
Ruling: Exclude official chat creation and notification — execution guide assigns that integration to MATCH-007 and a separate service owner; cost if wrong: matched requests will await the following feature before users can enter an official room.

Base: 7d0e23f1d38883fb4747dcf388abf19207146f1c
Task 1: complete — `requiredApprovalsUsesCeilingForEachGroupSize` RED (missing method) → GREEN; PostgreSQL success and post-success vote-lock tests RED (`VOTING` persisted) → GREEN.
Task 2: complete — `recordVote` now checks both group aggregates under the existing request row lock and transitions the managed request and both managed vote groups atomically.
Task 3: complete — concurrent final approvals test RED (success condition disabled) → GREEN; OpenAPI test RED (missing ceil/dual-group text) → GREEN; `./gradlew test` 336/336, YAML parse passed, `git diff --check` passed.
