# MY-003 관심 그룹 목록 Implementation Plan

**Goal:** 로그인 사용자의 활성 관심 그룹을 최근 등록 순으로 20개 단위 커서 페이지네이션하여 반환한다.

**Architecture:** 기존 DiscoverApi/Controller/Service에 GET을 추가한다. FavoriteGroupQueryRepository는 JdbcClient scalar projection으로 활성 그룹, 공개 지역, 활성 회원 수를 조회한다. Service는 인증, canonical cursor 검증·생성, DTO 매핑을 담당한다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring MVC, JdbcClient, PostgreSQL, MockMvc/JUnit. 새 의존성 및 마이그레이션 없음.

**Spec:** `docs/superpowers/specs/2026-12-10-my-003-favorite-groups-design.md`

## Constraints
- GET `/api/v1/users/me/favorite-groups`, 선택 cursor query; 고정 20개.
- 관심 등록 시각 DESC, group ID DESC. 두 정렬키를 cursor/keyset 조건에 모두 포함한다.
- ACTIVE 그룹, ACTIVE 회원만 조회한다. 개인정보와 다른 계정의 관심 관계를 반환하지 않는다.
- 응답 `Cache-Control: no-store`; 잘못된 cursor는 기존 `INVALID_REQUEST` 400.
- 기존 DISCOVER-003 관심 등록/해제와 `favorite_groups` 스키마를 변경하지 않는다.
- 원본 Notion 계약 접근 불가를 OpenAPI/PR에 명시한다.

## Review focus
- cursor canonical decoding, 양수 ID, 과대 입력 및 잘못된 시각 거부.
- 같은 timestamp의 group ID tie-breaker와 다음 페이지의 중복/누락 방지.
- 다른 사용자 관계 격리, DISBANDED/비활성 그룹 및 비활성 회원 제외.
- 집계 조인으로 인한 memberCount 중복, 목록 순서 변경 및 개인정보 노출 방지.

### Task 1: Contract-first PostgreSQL tests and query
- [ ] Add list tests to `FavoriteGroupPostgresTests`: authenticated own favorites, stable cursor across tied timestamps, 20 + remaining page, empty page, invalid cursor, missing/invalid auth, inactive/disbanded group and member-count visibility.
- [ ] Run new tests and confirm endpoint absent failures.
- [ ] Add `FavoriteGroupQueryRepository` scalar projection with limit 21 and stable keyset order.
- [ ] Add `DiscoverService.listFavorites`, canonical cursor parsing, and response records.
- [ ] Extend `DiscoverApi`/`DiscoverController` with thin GET endpoint, no-store.
- [ ] Run focused PostgreSQL and OpenApiTests.

### Task 2: OpenAPI, review and PR
- [ ] Add `docs/openapi/my-003.yaml`; update README and OpenApiTests path/schema assertions.
- [ ] Run full `./gradlew test` and `git diff --check`.
- [x] Complete independent code review; document Cache-Control in generated OpenAPI and assert active-member count excludes left/withdrawn members.
- [ ] Commit with Korean conventional message, push branch, update issue #122, create PR targeting `develop`.
- [ ] Merge only after tests/review pass; verify merge and close issue.
