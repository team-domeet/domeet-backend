# MATCH-005 매칭 투표 잔여 시간 구현 계획

## 파일 경계

- MatchRequestService: 기존 findVoteStatus에서 DB 시각을 조회하고 잔여 초를 계산한다.
- MatchRequestService.VoteStatus: 응답용 서비스 결과에 남은 초를 추가한다.
- MatchingResponse.VoteStatus와 MatchingController: HTTP 응답에 remainingSeconds를 노출한다.
- MatchRequestPostgresTests: PostgreSQL에서 남은 시간 계산과 상태 비변경을 검증한다.
- OpenApiTests, docs/openapi/match-004.yaml, docs/openapi/README.md: 구현 계약을 갱신한다.

## Task 1: RED — 잔여 시간 통합 테스트

- 투표 현황 응답에 양수의 remainingSeconds가 있는지 확인한다.
- DB 만료 시각이 지난 VOTING 요청은 0을 반환하고 VOTING 상태를 변경하지 않는지 확인한다.
- 종료 상태는 미래 만료 시각이 남아 있어도 0을 반환하는지 확인한다.
- OpenAPI 스키마에 필수 정수 필드와 설명이 있는지 확인한다.
- 테스트를 실행해 신규 동작 부재로 실패하는지 확인한다.

## Task 2: GREEN — 서버 시각 기반 응답 구현

- DB 시각 기준으로 마감까지 남은 기간을 계산하고 양수는 초 단위 올림, 음수·0은 0으로 반환한다.
- VOTING 이외 상태는 즉시 0으로 처리한다.
- 기존 조회 결과 DTO와 응답 DTO, Controller 매핑을 확장한다.
- OpenAPI 제안 계약과 README를 갱신한다.
- 집중 테스트와 전체 Gradle 테스트를 실행한다.

## Task 3: 리팩터링 및 최종 검증

- 상태별 경계와 시간 계산을 점검한다.
- 전체 Gradle 테스트, YAML 파싱, git diff --check를 실행한다.
- 독립 리뷰의 Critical/Important 지적을 수정하고 이슈·PR을 병합한다.

## Review Focus

- 클라이언트 시각이나 JVM 로컬 시각 대신 DatabaseClock을 사용한다.
- 양수 분수 초는 내림되어 조기 0이 되지 않는다.
- 타이머 조회는 MATCH-008 만료 전이를 수행하지 않는다.
