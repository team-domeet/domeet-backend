# SDD ledger — MATCH-006 vote success

Design evidence: repository AGENTS.md lines 69-72 and local execution guide lines 250-254, 277-288, 418-419. Notion URLs are not accessible in this environment; the checked-in workspace instructions and local execution guide both provide the same exact approval threshold and success boundary.

Ruling: Keep both vote groups in VOTING until both groups meet `ceil(n/2)`, then transition both together — the execution guide says voting locks when both thresholds are met; cost if wrong: voters in an already-qualified group could change their choice while the other group is still voting.
Ruling: Do not fail early when the remaining pending voters cannot reach the threshold — early rejection policy is absent from available feature evidence and MATCH-008 owns expiry failure; cost if wrong: a request with an impossible threshold remains open until expiry.
Ruling: Exclude official chat creation and notification — execution guide assigns that integration to MATCH-007 and a separate service owner; cost if wrong: matched requests will await the following feature before users can enter an official room.
Ruling: Re-evaluate after voter eligibility changes and reconcile already-qualified, unexpired VOTING requests in V18 — otherwise a smaller electorate could meet the threshold without another vote, or pre-deployment matches could stay open; cost if wrong: a request satisfying the confirmed rule could be completed during rollout.
Ruling: Keep the original membership event time for invalidation records, but use a fresh database statement time after acquiring the request lock for expiry and success — otherwise lock contention can backdate a match or complete it after expiry.
Ruling: Take an access-exclusive lock on `match_requests` before V18 tallies — this drains earlier row-locking transactions and blocks new request writers until reconciliation commits, preventing a stale pre-lock tally from overriding a changed vote.
Ruling: The V18 rollout must route all writes to the current backend before migration commit; a previous binary serving requests after the lock is released would not run the new completion rule.

Base: cce21fd82aae7fb120c75167416353dfe6963c51 (develop merged at 84464f1)
Task 1: complete — `requiredApprovalsUsesCeilingForEachGroupSize` RED (missing method) → GREEN; PostgreSQL success and post-success vote-lock tests RED (`VOTING` persisted) → GREEN.
Task 2: complete — `recordVote` now checks both group aggregates under the existing request row lock and transitions the managed request and both managed vote groups atomically.
Task 3: complete — independent reviews identified missed threshold re-evaluation, stale event times after request-lock waits, and rollout snapshot races. Added RED/GREEN PostgreSQL tests for membership changes, minimum voters waiting past expiry, and V18 backfill. V18 takes an access-exclusive request-table lock before its tally. Full suite: 352/352; OpenAPI YAML parse and `git diff --check` passed. Updated shared group test cleanup for the `user_interests` foreign key added on develop; without removing child fixtures, pre-existing group tests could not reset their shared user fixtures.
