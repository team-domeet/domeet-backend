# GROUP-007 진행 기록

- [x] 기능 명세/기술 설계/UI/API 명세 확인. API 명세에 GROUP-007 계약이 없어 이슈 #41에 제안 계약을 기록.
- [x] issue #41 생성, develop 기반 feat/41-group-leave worktree 생성.
- [x] 설계 및 구현 계획 작성.
- [x] PostgreSQL TDD 테스트 작성. 실행 시점에 테스트 DB 연결 실패(FlywaySqlUnableToConnectToDbException) 확인. DB 접근 가능 환경에서 결과 재확인 필요.
- [x] 핵심 구현 및 컴파일 통과. DB 통합 테스트 미실행 상태.
- [x] API/연동 문서 갱신.
- [x] 임시 PostgreSQL 17 기반 전체 Gradle build: 240 tests, 0 failures/errors.
- [x] 코드 리뷰: 차단 이슈 없음. 오류 코드 문서 및 동시 수락·대기 요청 교체 테스트 반영.
- [x] OpenAPI YAML 파싱 및 git diff --check 통과.
- [x] 커밋 4d9e75c 및 PR #42 생성.
