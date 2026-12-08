# 그룹 생성 연동과 개발용 목

GROUP-001 · 그룹 API·서비스·그룹 테이블. 인증·제재·사진·채팅은 별도 도메인에서 담당한다.

[API 계약](../openapi/group-001.yaml) · [스키마](../database/group-schema.md)

## 현재 동작

그룹 저장은 실제 DB를 사용한다. 인증은 기존 Access Token·활성 회원·기기별 세션을 검증한다. 인증 목이나 임의 회원 ID 헤더는 없다.

`group-mock` 프로필에서만 DevelopmentGroupIntegrations가 활성화된다. 미등록 회원은 403, 미등록 사진이나 다른 회원의 사진 키는 400이다. 그룹 채팅방과 최초 참여 기록은 모든 프로필에서 JPA 어댑터가 실제 DB에 저장한다.

일반 프로필의 UnavailableGroupIntegrations는 회원 생성 자격과 사진 소유권을 확인할 수 없어 503 GROUP_INTEGRATION_UNAVAILABLE을 반환한다. 채팅방 저장은 연결되어 있지만, 자격·사진 연동 전에는 일반 프로필의 그룹 생성이 완료되지 않는다.

## 로컬 fixture 사용

1. 기존 DB·인증 설정과 실제 ACTIVE 회원·로그인 Access Token을 준비한다. 가입 토큰을 대신 사용하지 않는다.
2. 지역·관심사 마스터가 없다면 **로컬 전용 DB에 한해** [group-fixtures.sql](group-fixtures.sql)을 명시적으로 실행한다. Spring Boot·Flyway는 이 파일을 자동 실행하지 않는다. 실제 지역 경계·관심사 운영 목록을 뜻하지 않는다.
3. 실제 회원 ID가 42인 예시에서는 다음처럼 명시적으로 목을 켠다. 값은 해당 개발 DB의 회원 ID와 등록할 개발 자산 키로 바꾼다.

```sh
./gradlew bootRun --args='--spring.profiles.active=group-mock --domeet.group.mock.allowed-user-ids=42 --domeet.group.mock.photo-owners=group-fixture/42.jpg=42'
```

`domeet.group.mock.allowed-user-ids`는 쉼표로 구분한 회원 ID다. `domeet.group.mock.photo-owners`는 `사진키=회원ID`를 쉼표로 구분한다. 두 설정의 기본값은 빈 목록이며 사용자·이미지 파일을 자동 생성하지 않는다. 사진을 생략하면 사진 소유권 검사를 호출하지 않는다. 목 사진 키는 실제 파일 업로드 완료를 뜻하지 않는다.

다음 본문에 기존 로그인 Access Token과 새 UUID `Idempotency-Key`를 전달한다. 요청을 재시도할 때 키와 본문을 유지한다.

```json
{"name":"우리 그룹","regionCode":"fixture-dong","interestIds":[32001,32002]}
```

본문의 문자열 필드와 정수 관심사 ID는 JSON 타입을 엄격히 검사한다. boolean·숫자를 문자열로, 소수·문자열을 관심사 ID로 변환하지 않는다. 이름은 Java whitespace·space character와 U+0085(NEL)를 포함해 양끝 공백을 선형 시간으로 제거한다.

응답은 `201`과 `id`·`createdAt`이다. 동일 요청 재시도는 생성 당시의 두 값을 반환한다. 이후 그룹장·이름·관심사·소속·해체 상태를 원복하지 않는다. 상세 API·초대·선택 그룹 기능은 후속 PR이다.

## 별도 도메인 연결 계약

계약은 `domain/group/service`에 있다. HTTP DTO를 인자로 넘기거나 다른 도메인의 테이블을 그룹에서 직접 수정하지 않는다.

| 계약 | 입력과 책임 | 실패 |
| --- | --- | --- |
| GroupCreationEligibility.requireEligible | userId. 현재 제재·계정 이용 범위에서 그룹 생성 허용 여부를 확인한다. users.status의 ACTIVE 검사와 별도 책임 | GROUP_CREATION_FORBIDDEN / GROUP_INTEGRATION_UNAVAILABLE |
| GroupPhotoAccess.requireOwned | userId·imageKey. 업로드 완료·소유권·사용 가능한 이미지 자산 여부 확인 | INVALID_GROUP_PHOTO / GROUP_INTEGRATION_UNAVAILABLE |
| GroupChatCreator.create | groupId·leaderUserId. chat 도메인 JPA 어댑터가 우리 그룹 방과 그룹장 최초 참여 기록을 같은 DB 트랜잭션에 저장 | DB 저장 예외는 전체 그룹 생성을 롤백 |
| GroupChatMemberAdder.addMember | groupId·userId·joinedAt. 초대 수락 시 기존 우리 그룹 방에 그룹 가입과 같은 시각의 참여 기록을 저장 | 방이 없으면 GROUP_INTEGRATION_UNAVAILABLE, 저장 실패 시 그룹 가입과 초대 소비를 함께 롤백 |
| GroupChatAccessRemover.removeChatAccess | groupId·userId·leftAt. 그룹 탈퇴와 같은 시각에 우리 그룹 채팅 참여 종료. 활성 참여가 없으면 변경 없음 | 저장 실패 시 그룹 탈퇴 롤백 |
| GroupDepartureEffects.removeVotingEligibility | groupId·userId·leftAt. 마감 전 투표에서 탈퇴자의 자격을 영구 무효화하고 기존 선택 이력을 보존 | 저장 실패 시 그룹 탈퇴 롤백 |
| GroupMemberAddedEffects.invalidateSharedVotingEligibility | groupId·userId·joinedAt. 초대 가입으로 양쪽 그룹에 소속되면 마감 전 투표 자격을 영구 무효화 | 저장 실패 시 그룹 가입과 초대 소비 롤백 |
| GroupDisbandmentEffects.endActiveVotes | groupId·disbandedAt. 해당 그룹의 진행 중 투표 종료 | GROUP_INTEGRATION_UNAVAILABLE |
| GroupDisbandmentEffects.removeFromDiscovery | groupId. 탐색·관심 그룹 목록에서 제외 | GROUP_INTEGRATION_UNAVAILABLE |
| GroupDisbandmentEffects.deleteGroupChatContentPreservingEvidence | groupId·disbandedAt. 우리 그룹 채팅방과 일반 메시지·사진을 삭제하고 신고 증거는 보존 | GROUP_INTEGRATION_UNAVAILABLE |
| GroupDisbandmentEffects.closeOfficialChatsIfGroupHasNoParticipants | groupId·disbandedAt. 그룹 관련 공식 채팅의 참가자가 0명인 경우에만 종료 | GROUP_INTEGRATION_UNAVAILABLE |
| GroupInformationUpdateEffects.notifyActiveVoteParticipants | groupId·updatedAt. 진행 중 투표 참가자에게 그룹 정보 변경을 반영·안내하며 투표 대상·선택·마감은 유지 | GROUP_INTEGRATION_UNAVAILABLE |

GROUP-007 위임 수락 시 그룹장 교체, 기존 그룹장의 그룹 탈퇴와 우리 그룹 채팅 참여 종료를 같은 트랜잭션에서 처리한다. MATCH-002 매칭 어댑터는 모든 프로필에서 탈퇴·위임 수락·초대 가입 시 자격을 갱신한다. 한쪽의 유효 투표자가 2명 미만이 되면 같은 트랜잭션에서 요청과 양쪽 투표를 실패 종료한다.

GROUP-008에서 마지막 활성 멤버가 탈퇴하면 위 네 가지 해체 효과를 같은 트랜잭션에서 호출한다. 신고 증거 보존·공식 채팅 참가자 계산은 소유 도메인의 정책을 따른다. 하나라도 실패하면 group status와 멤버십 종료가 롤백된다. group-mock은 실제 데이터를 만들거나 삭제하지 않으며 호출 요청만 기록한다.

GROUP-006 정보 수정은 실제 필드가 바뀐 경우에만 투표 반영 경계를 호출한다. group-mock은 요청 로그만 남기며 투표 화면·참가자 알림 데이터는 수정하지 않는다. 일반 환경은 실제 adapter가 연결될 때까지 503을 반환하고 그룹 변경도 롤백한다.

자격 거절은 GROUP_CREATION_FORBIDDEN, 사진 부적합은 INVALID_GROUP_PHOTO, 연동 미연결·사용 불가는 GROUP_INTEGRATION_UNAVAILABLE로 변환한다. 서비스 예외에는 외부 응답·토큰·파일 경로를 노출하지 않는다.

실제 구현 클래스는 소유 도메인에 두고 위 인터페이스를 구현하거나 얇은 연결 클래스로 위임한다. 실제 빈을 활성화할 때 `!group-mock`의 UnavailableGroupIntegrations를 제거하거나 실제 빈이 선택되도록 등록 조건을 바꾼다. 여러 구현을 동시에 등록해 임의 선택하게 하지 않는다. 그룹 API·입력·한도 로직을 다시 작성할 필요는 없다.

## 트랜잭션·잠금·재시도 계약

- 그룹 생성은 생성자 users 행을 먼저 잠근다. 그 뒤 세션 재검증 → 자격 → 생성 키 재사용 확인 → 한도·마스터·사진 → 저장 → 채팅 계약 순서다.
- 제재·사진 검사는 현재 이 짧은 DB 트랜잭션 안에 있다. 실제 구현이 외부 네트워크를 호출해야 한다면 잠금을 잡은 채 호출하지 않도록 경계를 재설계하고 문서·테스트를 함께 갱신한다.
- 채팅방과 최초 참여 저장은 같은 DB·트랜잭션에 참여한다. REQUIRES_NEW·비동기·외부 서버 호출로 따로 커밋하지 않는다. 별도 서버로 바뀌면 원자성 설계부터 다시 조율한다.
- V11은 groupId 기준 방 하나와 활성 그룹 참여자 중복을 DB 제약으로 보호한다. 그룹·회원 FK도 마이그레이션에 둔다.
- 동일 생성 키 재시도는 채팅 계약을 다시 호출하지 않는다. 다른 회원의 키 충돌은 그룹 저장 시점에 차단돼 채팅에 도달하지 않는다.
- 그룹 저장이나 채팅 생성이 실패하면 같은 키로 다시 시도할 수 있다. 실패한 트랜잭션의 키는 예약되지 않는다.
- 후속 가입·탈퇴·위임·제재는 사용자 → 그룹 잠금 순서와 현재 한도를 공유해야 한다. 여러 사용자·그룹을 잠글 때 ID 오름차순으로 맞춘다.

## 남은 실제 연동 확인 항목

CHAT-006의 방·최초 참여 같은 커밋 저장, 저장 실패 롤백, 재시도·동시 생성 동작은 PostgreSQL 통합 테스트에서 확인한다. 회원 제재와 운영 사진 소유권 검증은 아직 연결되지 않았다. 이 연동 전에는 GROUP-001의 운영 준비 완료로 표시하지 않는다.

## 자동 테스트

프로젝트의 Java 21·PostgreSQL 연결 환경변수를 별도 테스트 DB로 지정한 뒤 실행한다.

```sh
./gradlew test --tests '*Group*PostgresTests'
./gradlew build
```

테스트는 독립된 `test-g34-dong`·관심사 31001~31005·회원 ID 900000001~900000003 fixture를 사용한다. 사용자 생성은 테스트 코드에만 있다. 공유 개발 DB에서 실행하지 않는다. 각 그룹 테스트 클래스가 종료될 때 Spring 컨텍스트를 닫아 DB 연결을 회수한다.
