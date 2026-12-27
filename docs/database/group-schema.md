# 그룹 생성 스키마 대조

GROUP-001 · [이슈 #34](https://github.com/team-domeet/domeet-backend/issues/34) · [승인 설계](../superpowers/specs/2026-12-06-group-creation-design.md)

V7은 기존 V1~V6 이후 그룹 생성에 필요한 세 테이블을 추가한다. regions·interests·users는 기존 테이블을 참조한다. 기존 마이그레이션·인증 테이블은 수정하지 않는다. 채팅 테이블은 별도 V11에서 생성한다.

| 테이블 | 매핑·제약 |
| --- | --- |
| groups | 그룹명·소개·선택 사진·지역·정식/임시 그룹장·ACTIVE/DISBANDED·생성/수정/해체 시각. Group은 BaseTimeEntity 사용. V37부터 영구 정지 후 승계 가능한 멤버가 없는 그룹의 정식 그룹장 ID는 null. |
| group_members | 독립 가입 이력 ID·그룹/회원 FK·가입/탈퇴/생성 시각·탈퇴 사유. 활성 (group_id,user_id) 부분 UNIQUE |
| group_interests | (group_id,interest_id) 복합 PK. 그룹·관심사 FK. Group의 ElementCollection으로 저장 |

V11은 CHAT-006의 그룹 채팅 영속화를 위해 다음 테이블을 추가한다.

| 테이블 | 매핑·제약 |
| --- | --- |
| group_chat_rooms | 그룹 FK·생성 시각. group_id UNIQUE로 그룹당 방 하나 보장 |
| group_chat_members | 방·회원 FK·가입/나감/생성 시각. 활성 (chat_room_id,user_id) 부분 UNIQUE |

## 승인된 논리 설계 확장

2026-12-07 사용자가 그룹 생성 API·중복 방지 컬럼 2개·목 연동 설계를 승인했다.

- `groups.creation_request_id UUID NOT NULL`: 전역 UNIQUE `uq_groups_creation_request`.
- `groups.creation_request_hash CHAR(64) NOT NULL`: 소문자 16진수 64자리 CHECK. JPA는 `@JdbcTypeCode(SqlTypes.CHAR)`로 고정 길이 타입을 일치시킨다.
- 두 컬럼은 JPA에서 `updatable=false`다. 그룹장 변경에 종속시키지 않는다.
- 해시는 서버에서 검증한 최초 회원 ID와 이름·소개·사진 키·지역·정렬된 관심사 ID를 JSON 배열로 직렬화한 SHA-256이다. NULL과 빈 문자열을 구별하며 그룹 정보 수정으로 다시 계산하지 않는다.
- 생성 키와 해시는 외부 응답에 노출하지 않는다. 응답은 id·DB created_at만 반환하므로 위임·수정·해체 이후에도 최초 결과를 재현한다.

기존 Notion 테이블 상세에 없던 위 두 컬럼은 이 승인 문서와 V7에 명시한다. 원격 Notion·ERD Cloud는 자동 수정하지 않았다. PR 리뷰에서 팀 공유와 마이그레이션 번호 중복을 확인한다.

## DB와 서비스의 책임

DB는 이름 길이, 그룹 상태/해체 시각 일치, 가입/탈퇴 시각 순서, 탈퇴 사유 일치, FK·PK·생성 키 UNIQUE·활성 소속 부분 UNIQUE를 검증한다. 무조건적인 CASCADE는 사용하지 않는다.

그룹장 자격·회원별 소속 5개·그룹장 3개·그룹 정원 6명·관심사 1~5개와 활성 마스터 여부는 서비스가 판정한다. 현재 API는 생성자 한 명으로 그룹을 생성한다. 후속 가입 API에서도 사용자 → 그룹 순으로 잠그고 정원을 재검증해야 한다.

GroupService는 사용자 잠금을 얻은 후 활성 회원·세션을 다시 검사하고 제재 계약을 호출한다. 같은 생성 키의 재시도는 한도·마스터·사진 재검사 전에 처리한다. 신규 생성은 그룹·최초 소속·관심사와 같은 트랜잭션에 참여하는 채팅 계약이 모두 성공해야 커밋한다. 생성 키 경합의 지정된 UNIQUE 위반만 409로 변환하며 다른 DB 오류를 일괄 충돌로 바꾸지 않는다.

서버 시각은 TIMESTAMPTZ·Instant를 유지한다. 생성 응답은 SQL 스칼라 projection으로 DB에 저장된 시각을 읽어 JVM과 PostgreSQL의 정밀도 차이가 재시도 응답에 나타나지 않게 한다.

## 검증

- 빈 PostgreSQL 17에서 V1~V7 적용·Hibernate validate·전체 테스트.
- 별도 V1~V6 DB에 V7 적용한 뒤 기존 회원 데이터 보존·그룹 생성 검증.
- 실제 DB에서 FK·관심사 PK·생성 키 UNIQUE·활성 소속 부분 UNIQUE와 과거 가입 이력 공존 검증.
- 같은 키·다른 회원·한도 경합, 로그아웃 경합, 연동 실패 전체 롤백 검증.

V11은 `group_chat_rooms`와 `group_chat_members`를 생성한다. 그룹당 방 하나는 group_id UNIQUE로, 방 안의 활성 사용자 중복은 부분 UNIQUE로 보호한다. 각 테이블은 그룹·회원 FK와 생성 시각을 가진다. `JpaGroupChatCreator`가 그룹 생성 트랜잭션에 참여해 방·그룹장 참여를 저장하며, 실제 PostgreSQL 통합 테스트에서 재시도·동시성·전체 롤백을 검증한다.

## DISCOVER-003 관심 그룹 상태

V12는 `favorite_groups`를 추가한다. `(user_id, group_id)` 복합 기본 키와 사용자·그룹 FK가 중복을 막고, DB 기본값으로 `created_at`을 기록한다. 사용자별 최근 등록 조회를 위해 `(user_id, created_at DESC, group_id DESC)` 인덱스를, 그룹 해체 정리를 위해 `group_id` 인덱스를 둔다. 관심 관계는 물리 cascade 삭제 대신 그룹 해체 트랜잭션의 탐색 정리 단계에서 삭제한다.

사용자당 100개 제한은 관계 행만으로 검사할 수 없으므로 등록 Service가 사용자 행을 먼저 잠그고 개수 확인과 삽입을 같은 트랜잭션에서 수행한다. 그룹 행도 잠가 해체와 신규 등록을 직렬화한다.

## MATCH-001 그룹 간 참여 신청

V13은 `match_requests`, `match_vote_groups`, `match_vote_eligibilities`를 추가한다. 요청은 그룹 쌍·신청자·상태·시작·마감·종료 시각을 저장한다. `LEAST/GREATEST` 정렬 부분 유일 인덱스가 방향과 무관하게 VOTING 또는 MATCHED인 같은 그룹 쌍의 중복을 막는다. 그룹별 활성 요청 수 인덱스로 최대 5건을 조회한다.

요청 생성은 두 그룹 행을 ID 오름차순으로 잠근다. 양쪽 활성 회원과 계정 상태를 검사하고, 요청·그룹별 VOTING 행·회원별 자격 스냅샷을 같은 트랜잭션에 저장한다. 활성 계정이 아닌 소속은 자격 없음과 사유·무효 시각을 남긴다. EXPIRED 또는 INSUFFICIENT_VOTERS 사유의 최신 실패 종료 시각을 기준으로 7일 재신청 대기를 검증한다.

MY-001의 `user_group_contexts`는 회원당 현재 선택한 그룹 한 건을 `user_id` 기본 키와 사용자·그룹 FK로 저장하고 변경 시각을 기록한다. 사용자별 선택 조회에는 기본 키를 사용하며 그룹 해체·정리 때 선택 참조를 찾을 수 있도록 `group_id` 인덱스를 둔다. 실제 현재 선택은 활성 회원의 활성 그룹 소속이어야 하며, 선택 행은 다음 MY-001 조회 때 유효성을 확인해 정리한다.

## MATCH-002 최초 투표

V14 `match_votes`는 투표 그룹·회원별 최초 선택을 저장하고, 자격 스냅샷 복합 FK와 유일 제약으로 비대상 표·중복 최초 표를 막는다. V13에서 시작한 미마감 요청도 원래 소속 행의 탈퇴 시각과 상대 그룹 소속 기간을 대조해 자격을 이관한다. 탈퇴 후 재가입했거나 투표 도중 발생한 공통 소속이 해소된 경우에도 최초 무효 시각과 사유를 보존한다. 유효 투표자가 한쪽에서 2명 미만이 되면 요청과 양쪽 투표 그룹을 `INSUFFICIENT_VOTERS`로 종료하고 7일 재신청 대기를 적용한다. 투표 변경·집계·결과·채팅 연결은 후속 MATCH-003/004/006 범위이며 종료 이력 정리는 MATCH-008/MY-004 범위다.

V23은 MY-004 본인 완료 투표 조회를 위해 `match_votes(user_id, match_vote_group_id)` 인덱스를 추가한다. 기존 복합 UNIQUE 인덱스는 투표 그룹을 선두로 하므로 사용자별 이력 조회에 적합하지 않다. MY-004 조회는 본인 최종 선택이 저장된 MATCHED/ENDED/FAILED 요청만 읽는다. 종료 이력 정리와 개인 투표 보존 기간은 정책이 확정되지 않아 변경하지 않는다.

## GROUP-007 위임 상태

V9은 그룹장 위임 요청 이력을 저장하는 group_leadership_delegations를 추가한다. 그룹 FK와 요청자·대상 회원 FK, PENDING/ACCEPTED/REJECTED/EXPIRED/CANCELLED 상태, 만료·생성·처리 시각을 저장한다. 그룹당 대기 요청은 부분 UNIQUE로 하나만 허용한다. 새 요청은 기존 대기 요청을 취소한 뒤 만든다.

위임 수락 시 그룹장 변경, 요청자의 그룹 소속·우리 그룹 채팅 참여 종료, 요청 상태 전이를 한 트랜잭션에서 처리한다. 채팅 참여는 GroupChatAccessRemover가 종료한다. GroupDepartureEffects는 모든 프로필에서 매칭 도메인을 통해 진행 중인 투표 자격을 갱신한다. 마지막 멤버 탈퇴에 따른 그룹 해체는 GROUP-008 범위다.

GROUP-008은 V7에 이미 있는 groups.status=DISBANDED와 disbanded_at을 재사용한다. 마지막 활성 멤버 탈퇴, group_members 이력 종료, 그룹 상태 전이는 같은 트랜잭션에 저장하며 그룹·멤버 이력과 관심사는 물리 삭제하지 않는다. 투표·탐색·채팅 효과는 GroupDisbandmentEffects에 위임한다.

## 지난 매칭 투표 조회 인덱스

기존 V22 인덱스 이력만 적용된 개발 DB에서는 새 V22 채팅 마이그레이션과 checksum 충돌이 발생한다. 해당 DB는 V22 이력과 실제 스키마를 확인하고 백업한 뒤 최신 migration 파일로 Flyway `repair`를 실행한다. 이어 V23을 적용하면 이미 존재하는 투표 인덱스는 유지하고 누락된 채팅 컬럼·제약을 보완한다.

## DISCOVER-001 홈 노출 관리 (#256)

- V48에서 groups.discovery_hidden BOOLEAN NOT NULL DEFAULT FALSE 추가. 기존 및 신규 그룹은 기본 공개하며 ACTIVE 상태와 공개 여부를 동시에 검사한다.
- 운영자의 홈 숨김은 홈 목록과 전국 그룹명 검색에만 적용한다. 해산·멤버십·관심 기록·초대 상태는 별개다.
- 실제 변경 시 admin_audit_logs에 대상 GROUP, 운영자, HIDE_GROUP_FROM_DISCOVERY 또는 RESTORE_GROUP_TO_DISCOVERY, 변경 시각을 같은 트랜잭션으로 기록한다.
