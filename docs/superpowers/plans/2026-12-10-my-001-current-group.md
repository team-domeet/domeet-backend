# MY-001 구현 계획

## 인터페이스

- 읽기: `GET /api/v1/users/me/groups` → `{ selectedGroupId, groups: [{ groupId, name, profileImageKey, joinedAt }] }`
- 쓰기: `PUT /api/v1/users/me/groups/selected` `{ groupId }` → `{ selectedGroupId }`
- 관련 계약은 `docs/superpowers/specs/2026-12-10-my-001-current-group-design.md`를 따른다.

## 작업

1. `MyGroupContextPostgresTests`에서 인증된 활성 그룹 목록·최신 그룹 자동 선택을 검증하고 테스트를 먼저 실행해 미구현 경로에서 실패하는지 확인한다.
2. 회원별 선택값이 저장·재조회되는 테스트와 타인·탈퇴·해체 그룹 선택 거절 테스트를 추가한다.
3. 로컬 데이터베이스 문서에 `user_group_contexts`를 먼저 기록한 뒤 Flyway 마이그레이션과 JPA 엔티티·Repository를 추가한다.
4. 그룹 조회·선택 업무 규칙을 `MyGroupService`로 구현하고 그룹 API 계약·Controller·요청/응답 DTO를 추가한다. MATCH-001의 현재 그룹 provider가 계정 저장값을 사용하도록 연결한다.
5. 선택된 그룹 이탈 뒤 다음 조회에서 최근 활성 소속으로 전환되고, 활성 소속이 없으면 빈 상태가 되는 통합 테스트를 추가한다. MATCH-001 신청이 저장한 현재 그룹을 요청 그룹으로 사용하는지 검증한다.
6. OpenAPI YAML과 `docs/openapi/README.md`를 갱신하고 전체 `./gradlew test`, `git diff --check`를 실행한다.
7. 코드 리뷰를 반영하고 `feat: 현재 그룹 선택 및 조회 구현`으로 커밋한 뒤 PR을 만든다.

## 리뷰 초점

- 다른 계정의 그룹을 선택할 수 없고 존재 여부를 통해 소속 정보를 노출하지 않는가.
- 동시에 선택 변경·탈퇴가 발생해도 탈퇴가 완료된 그룹을 유효한 선택으로 반환하지 않는가.
- 최초 기본 선택 생성이 동시 요청에서 유실되거나 명시 선택을 덮어쓰지 않는가.
- Flyway 기존 DB·빈 DB 양쪽에서 테이블이 적용되고 FK가 정확한가.
