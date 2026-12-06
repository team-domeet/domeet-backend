# GROUP-004 그룹 멤버 초대 설계

- 기능: GROUP-004 · MVP · P0
- 이슈: https://github.com/team-domeet/domeet-backend/issues/38
- 선행 기능: GROUP-001 그룹 생성, GROUP-002 그룹 상세 조회 (`develop` 병합 완료)
- 기준 문서: [기능 명세](https://app.notion.com/p/40bf7bfe3aab814eb3f4ca96474f04dc), [처리 설계](https://app.notion.com/p/GROUP-004-415f7bfe3aab810dba98ea0e069cd95f), [화면 설계](https://app.notion.com/p/GROUP-004-415f7bfe3aab81e3be61cacfa66e2fca), [ERD 상세](https://app.notion.com/p/40-416f7bfe3aab811f85fcd50d790cdb53)
- 결정 상태: 사용자가 승인 대기 없이 다음 기능을 진행하도록 위임해 구현 초안으로 선택함. Notion API 명세에는 GROUP-004 경로·응답·오류 계약이 없음.

## 목표와 제외 범위

그룹장이 유효기간 7일의 일회용 초대 링크를 발급하고, 링크를 받은 회원이 명시적으로 참여를 수락하면 그룹 가입 이력을 만든다. 수락 시 1~6명 정원, 회원당 5개 활성 그룹 한도, 중복 가입, 그룹 상태, 이용 제한을 서버에서 다시 검증하고 초대와 가입을 원자적으로 처리한다.

그룹 탈퇴·강퇴·그룹장 위임, 초대 목록·폐기 화면, 일반 공유(GROUP-003), 알림 전송, 채팅 서버 자체 구현, 모바일 구현은 제외한다. 정재 소유의 제재 및 채팅 참여 확인은 인터페이스 뒤 명시적 `group-mock` fixture로 둔다. 일반 프로필에서는 필요한 연동이 없으면 가입을 503으로 실패 처리한다.

## API 계약 초안

1. `POST /api/v1/groups/{groupId}/invitations`는 로그인된 활성 회원 중 정식 그룹장만 호출한다. 201 응답은 평문 `token`과 `expiresAt`을 반환한다. 토큰은 32바이트 암호학적 난수를 base64url 인코딩하고 응답은 `no-store`로 설정한다. DB에는 SHA-256 해시만 저장한다.
2. `GET /api/v1/group-invitations/{token}`은 로그인 전 화면을 위한 bearer-token 미리보기다. 활성 초대의 그룹 ID·이름·사진 키·현재 인원·만료 시각만 반환한다. 멤버 개인정보는 포함하지 않는다. 미리보기에서 그룹 참여를 자동 처리하지 않는다.
3. `POST /api/v1/group-invitations/{token}/accept`는 로그인된 활성 회원의 명시적 수락이다. 201 응답은 `groupId`, `joinedAt`을 반환한다. 같은 토큰 재요청, 이미 가입된 회원, 정원 초과, 만료, 사용 완료는 별개 오류로 응답한다.

오류 초안: 잘못된 토큰·해체 그룹 `GROUP_INVITATION_NOT_FOUND` 또는 `GROUP_NOT_FOUND` 404, 만료 `GROUP_INVITATION_EXPIRED` 410, 사용 완료 `GROUP_INVITATION_ALREADY_USED` 409, 이미 가입 `GROUP_ALREADY_MEMBER` 409, 정원 초과 `GROUP_FULL` 409, 회원당 활성 소속 한도 `GROUP_MEMBERSHIP_LIMIT_EXCEEDED` 409, 탈퇴 이후 발급된 새 링크 필요 `GROUP_INVITATION_REISSUE_REQUIRED` 409, 이용 제한 `GROUP_JOIN_FORBIDDEN` 403, 미연결 제재·채팅 확인 `GROUP_INTEGRATION_UNAVAILABLE` 503.

초대 발급마다 독립 토큰을 만든다. 새 링크 발급이 이전 링크를 취소하지 않는다. 그룹장이 복수 인원을 초대할 때 한 사람이 수락하면 해당 토큰 하나만 소모한다. 탈퇴 이력이 있는 사람은 새로 발급한 초대만 사용할 수 있다.

## 데이터·동시성

새 Flyway migration에서 ERD의 `group_invitations`를 추가한다. 기존 V7 migration은 수정하지 않는다. UNIQUE SHA-256 token hash, 그룹·발급자 FK, 7일 `expires_at`, nullable `used_by`·`used_at`, `created_at`을 저장한다. 사용 시각과 사용 회원은 함께 NULL이거나 함께 설정되도록 DB 제약을 둔다.

수락은 기존 `LoginSessionService`로 회원을 확인하고 사용자 행 잠금으로 회원당 그룹 수 제한을 직렬화한다. 이어 ACTIVE 그룹 행을 잠가 그룹당 좌석 수를 직렬화하고 초대 행을 잠근다. `group_members` 신규 이력, 초대 소모, 채팅 참여 요청은 한 Spring DB 트랜잭션에서 수행한다. 외부 연동 adapter는 mock/no-op이므로 현재 테스트에서 트랜잭션 실패가 DB 전체를 rollback하는지 검증한다.

## 가정과 비용

- 로그인 전 미리보기는 토큰을 소유한 사람에게만 그룹 이름·사진·인원을 공개한다. 초대 토큰이 유출되면 그 정보도 공개될 수 있다. bearer token은 URL·응답 어디에도 서버 로그로 남기지 않는다.
- 임시 그룹장(`acting_leader_user_id`)은 이 스펙의 “그룹장”에 포함하지 않고 정식 `leader_user_id`만 발급할 수 있다. 요구가 다르면 그룹 위임 정책을 먼저 합의해야 한다.
- 신청 시 초대된 회원이 이미 정원에 가득 찬 그룹을 보면 상세 미리보기가 아닌 `GROUP_FULL` 오류를 보여준다. 그룹원이 변경되면 수락 시에도 같은 조건을 다시 확인한다.
- 제재 API와 채팅 멤버 등록 계약은 이 저장소에 연결되어 있지 않다. mock 프로필에서만 fixture 응답을 제공하고, 기본 프로필에서는 fail-closed 503을 반환한다.

## 검증

실제 PostgreSQL에서 발급 권한·토큰 해시·7일 경계·미리보기 개인정보·명시적 수락·실패 시 미소모·단일 사용·회원/정원 제한·재가입 정책·해체 상태·동시 수락 및 채팅/제재 미연동 rollback을 검증한다. 생성된 Swagger와 수기 OpenAPI가 일치해야 한다.

## 구현 계약 및 확인 결과

- 구현 경로는 `POST /api/v1/groups/{groupId}/invitations`, `GET /api/v1/group-invitations/{token}`, `POST /api/v1/group-invitations/{token}/accept`이다.
- 실제 응답 스키마는 `GroupInvitationIssueResponse`, `GroupInvitationPreviewResponse`, `GroupInvitationAcceptedResponse`이며 업무 오류는 `ErrorResponse`를 사용한다.
- 발급·수락 응답과 공개 미리보기는 `Cache-Control: no-store`다. 로그인 필요한 경로는 access bearer security를 사용하고 미리보기는 공개 경로다.
- 실제 제재·채팅 시스템은 아직 연결되지 않았다. `group-mock` 프로필은 allowlist와 chat no-op fixture를 쓰고 기본 프로필은 `GROUP_INTEGRATION_UNAVAILABLE`로 가입을 fail-closed 처리한다.
- `docs/openapi/group-004.yaml`은 Ruby 표준 YAML 파서로 유효성을 확인했다. 실제 생성 Swagger의 세 경로·상태·스키마·보안·캐시 헤더는 `OpenApiTests`에서 비교한다.
- 현재 PostgreSQL 대상 테스트 20개가 통과했고, 전체 `build --rerun-tasks`는 새 임시 PostgreSQL에서 실행 중이다.
