# MATCH-004 그룹별 투표 현황 구현 계획

> 실행 방식: 단일 작업 트리에서 계획 순서대로 구현하고 완료 후 독립 리뷰를 받는다.

## 파일 경계

- `MatchingController`: 새 조회 서비스 결과를 HTTP 200과 no-store로 매핑한다.
- `MatchingApi`: 제안 GET 경로와 권한·응답 문서를 추가한다.
- `MatchingResponse`: 그룹 집계와 요청 상태 응답 record를 추가한다.
- `MatchRequestService`: 인증, 매칭 요청 존재, 현재 그룹 참여 권한을 검증하고 조회 결과를 조합한다.
- `MatchVoteGroupRepository` 또는 `MatchVoteEligibilityRepository`: 식별자가 없는 그룹별 집계 projection을 제공한다.
- `MatchVoteRepository`: 현재 사용자의 유효 표 선택만 조회한다.
- `GroupMemberRepository`: 요청에 속한 그룹의 현재 활성 멤버인지 확인하는 쿼리를 재사용 또는 보강한다.
- `MatchRequestPostgresTests`: 실제 PostgreSQL에서 집계와 접근 권한을 검증한다.
- `OpenApiTests` 및 `docs/openapi/match-004.yaml`, `docs/openapi/README.md`: 새 경로와 계약을 검증·기록한다.
- `docs/superpowers/specs/2026-12-09-match-004-vote-status-design.md`: 제안 계약과 구현 경계를 기록한다.

## Task 1: RED — 집계 조회 통합 테스트

- `GET /api/v1/match-requests/{id}/vote-status` 성공 테스트를 추가한다.
- 양쪽 그룹의 유효자, 찬성, 반대, 미투표 수를 확인한다.
- 무효화된 자격과 그 표가 집계에서 빠지는지 확인한다.
- 요청에 속하지 않은 그룹 회원은 403, 없는 요청은 404인지 확인한다.
- 로그인한 구성원은 VOTING 및 종료 요청의 집계를 읽을 수 있음을 확인한다.
- 응답 JSON에 회원 ID 등 다른 사람의 개별 데이터가 없고 유효한 본인 선택만 포함되는지 확인한다.
- OpenAPI 경로 테스트가 신규 GET operation을 요구하도록 추가한다.
- 새 테스트를 실행해 구현 부재로 실패하는지 확인한다.

## Task 2: GREEN — 집계 API 구현

- Repository는 그룹 ID 기준으로 eligible 분모, APPROVE/REJECT 수를 집계한다. 미투표는 분모에서 양쪽 표 수를 뺀다.
- Service가 활성 로그인, 요청 존재, 양쪽 요청 그룹 중 현재 활성 소속을 확인한다.
- 기존 Controller와 API 문서 인터페이스를 확장하고 내부 record DTO만 반환한다.
- 모든 응답에 `Cache-Control: no-store`를 적용한다.
- OpenAPI YAML과 README를 기능 구현에 맞춰 갱신한다.
- RED 테스트, 관련 전체 테스트를 실행한다.

## Task 3: 리팩터링 및 검증

- 집계 JPQL/프로젝션의 정확성 및 권한 확인 순서를 점검한다.
- 전체 Gradle 테스트를 격리된 PostgreSQL에서 실행하고 OpenAPI 테스트를 확인한다.
- `git diff --check`를 실행한다.
- 변경 파일과 검증 근거를 PR에 작성하고 독립 코드 리뷰를 받은 뒤 findings를 반영한다.

## Review Focus

- Aggregates must count only currently eligible snapshots and their associated votes.
- Only a caller's own still-valid choice may be returned; no other member-level data may escape.
- Access must require current membership in either group of the requested match.
- Request status, aggregate, and caller choice must come from one repeatable-read snapshot.
