# MY-004 지난 매칭 투표 Implementation Plan

**Goal:** 로그인 회원의 본인 완료 투표 이력을 최근 종료 순으로 20개씩 반환한다.

**Architecture:** MatchingApi/Controller/MatchRequestService에 GET을 추가한다. `MatchVoteHistoryQueryRepository`가 본인 vote rows와 finalized requests를 scalar projection으로 읽는다. Service는 종료·cursor 검증과 페이지 구성, DTO는 공개 필드 변환을 담당한다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring MVC, JdbcClient, PostgreSQL, MockMvc/JUnit. 새 라이브러리 없음.

**Spec:** `docs/superpowers/specs/2026-12-10-my-004-past-match-votes-design.md`

## Constraints
- GET `/api/v1/users/me/match-votes`, 선택 cursor query, 고정 20개.
- 본인이 제출한 표와 종료 요청만 포함. `VOTING` 및 다른 사용자 기록 제외.
- `MATCHED`, `ENDED`, `FAILED` 결과 포함. `failureReason` nullable.
- `vote_ended_at DESC, match_request_id DESC`로 정렬·cursor 일치.
- 본인 최종 `myChoice`만 표시. 타인의 선택 데이터는 응답에 넣지 않는다.
- 90일 정리·기록 보존은 미정 정책이므로 데이터 변경·삭제를 구현하지 않는다.
- 기존 스키마와 맞춰 V22에 user-keyed 조회 인덱스를 추가하고 `docs/database/group-schema.md`를 갱신한다.

## Review focus
- `match_votes.user_id`와 활성 세션에서 본인 데이터를 도출해 요청 파라미터로 사용자 ID를 받지 않는다.
- finalized status 필터가 MATCHED/ENDED/FAILED만 포함하고 VOTING은 배제하는지 확인한다.
- keyset sort/cursor가 동일 timestamp tie-breaker를 포함하는지 확인한다.
- group name 외 개인정보와 다른 회원 선택·집계가 응답에 노출되지 않는지 확인한다.
- 인덱스가 `user_id` 선두로 사용자 투표 조회를 지원하고, query가 limit 21로 bounded인지 확인한다.

### Task 1: Red tests and query/API
- [ ] PostgreSQL 테스트에서 21개 완료 투표, timestamp 동률, 다른 사용자 투표, 진행 요청, 본인 선택, 페이지 경계, 빈 페이지, 잘못된 cursor, 인증을 검증한다.
- [ ] 엔드포인트 부재로 새로운 테스트가 실패함을 확인한다.
- [ ] V22 user-keyed match vote lookup 인덱스를 추가하고 DB 스키마 문서를 갱신한다.
- [ ] `MatchVoteHistoryQueryRepository` projection/keyset query 구현.
- [ ] matching service, response DTO, API interface/controller 구현.
- [ ] 집중 PostgreSQL 및 OpenAPI 테스트 통과.

### Task 2: Docs, review, PR
- [ ] 제안 OpenAPI YAML·README·OpenApiTests를 갱신한다.
- [ ] 전체 `./gradlew test`, YAML 파싱, `git diff --check` 실행.
- [ ] 독립 코드 리뷰 후 중요 finding 해결.
- [ ] 한국어 conventional commit, push, issue #126 연결 PR을 `develop` 대상으로 생성.
- [ ] 사용자 승인된 워크플로에 따라 PR 병합, issue 종료, 원격 branch 정리, 최신 develop fetch.
