# MY-003 관심 그룹 목록 설계

- 기능: MY-003 · 마이페이지 관심 그룹 목록
- issue: #122
- 기준: DISCOVER-003의 `favorite_groups` 관계 및 #60에 명시된 MY-003 범위(관심 목록, 커서 페이지네이션)
- 원본 MY-003 UI/API 상세 명세와 페이지 크기는 연결된 Notion에서 확인되지 않았다. 아래는 기존 그룹 탐색·채팅 API의 고정 20개 커서 규칙에 맞춘 제안 계약이다.

## 의도와 범위
인증된 사용자가 저장한 관심 그룹을 마이페이지에서 확인하고 상세 화면으로 이동할 수 있도록 한다. DISCOVER-003의 등록·해제 및 그룹 상세 동작은 그대로 둔다.

## 제안 API
`GET /api/v1/users/me/favorite-groups?cursor={nextCursor}`

응답은 `groups`와 nullable `nextCursor`를 포함한다. 각 그룹 항목은 `groupId`, `name`, `profileImageKey`, `region`(code/name), `memberCount`, `favoritedAt`으로 한정한다. 페이지당 최대 20개를 반환한다. 빈 첫 페이지는 빈 배열과 null cursor다.

정렬은 관심 등록 시각 내림차순, 동률이면 group ID 내림차순이다. Base64 URL-safe cursor는 `created_at|group_id`를 담고 canonical 형식만 허용한다. 다음 페이지는 두 키의 내림차순 keyset 조건으로 조회한다.

해체된 그룹, 비활성 그룹, 비활성 회원은 결과에서 제외한다. 조회는 현재 인증된 계정의 관심 관계만 사용하며 상세 회원 개인정보는 반환하지 않는다. 응답은 `Cache-Control: no-store`다.

## 접근 방식
1. 새 `/my/favorite-groups` 컨트롤러·서비스를 따로 만든다: 관심 조회 도메인이 분리되나 기존 DISCOVER-003 API prefix와 서비스에 중복이 생긴다.
2. 기존 `DiscoverApi`·`DiscoverController`·`DiscoverService`에 GET을 추가하고 조회 전용 JDBC repository projection을 사용한다: 등록·해제와 같은 관심 관계 경계를 유지하면서, 복합 집계 쿼리와 cursor keyset을 기존 그룹 발견 조회와 구분할 수 있어 이를 선택한다.

## 목표·비목표
- 목표: 본인 관계만 조회, 활성 그룹만 노출, 최근 관심 순의 안정된 페이지 경계, 인증·cursor 오류 처리, OpenAPI·PostgreSQL 테스트.
- 비목표: 관계 등록·해제, 목록 검색·필터, 그룹 발견 정책, 새로운 DB 테이블/의존성, 모바일 구현.
- 실패 기준: 다른 사용자의 관심 목록 노출, 해체·비활성 그룹 노출, 페이지 경계 중복/누락, 비정상 커서가 첫 페이지로 조용히 처리됨.

## 구현자 결정
고정 page size 20, `cursor` 하나만 공개하고 `created_at`과 `group_id`를 결합한 keyset으로 구성한다. 관심 등록 API의 사용자당 100개 제한은 목록 크기와 별개로 유지한다. 원본 명세 접근이 복구되면 제안 경로·필드·크기를 모바일 연결 전에 대조한다.
