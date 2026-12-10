# CHAT-002 텍스트 메시지 스키마

[#59](https://github.com/team-domeet/domeet-backend/issues/59) · [논리 ERD](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53) · [API 계약](../openapi/chat-002.yaml)

- `chat_messages`의 방과 발신자 참여는 우리 그룹 채팅용으로 이미 적용된 `group_chat_rooms`와 `group_chat_members`에 대응한다. 복합 FK가 메시지와 발신자 참여의 방 일치를 보장한다.
- 멱등 키는 ERD의 `(chat_room_id, sender_participant_id, client_message_id)`를 사용한다. 동일 참여 이력에서 키와 본문이 일치하면 최초 응답을 반환한다. 본문이 다르면 409를 반환한다.
- 현재 테이블은 텍스트 메시지를 저장한다.
- HTTP는 기존 `ChatController`와 `ChatApi`에 둔다. `ChatMessageService`는 읽기 전용 목록과 별도로 전송 트랜잭션을 관리한다. 그룹 탈퇴·해체가 사용하는 그룹 잠금을 먼저 획득한 뒤 세션과 현재 참여를 확인한다. 방·참여 확인과 메시지 저장은 같은 트랜잭션에 포함한다.
## 읽음 위치

- [#72](https://github.com/team-domeet/domeet-backend/issues/72) · [API 계약](../openapi/chat-read-position.yaml)
- `chat_read_positions`는 채팅 참여 이력마다 마지막으로 읽은 메시지와 갱신 시각을 저장한다. 복합 FK로 참여 이력과 마지막 메시지가 같은 방에 속하도록 제한한다. 메시지를 물리 삭제하면 그 메시지를 가리키는 읽음 위치도 정리된다.
- 채팅 전송과 같은 그룹 잠금을 사용해 탈퇴·해체 및 동시 갱신과 직렬화한다. 메시지 조회와 같은 전송 시각·메시지 ID 순서로 위치를 비교한다. 재가입하면 새 참여 이력에서 읽음 위치를 시작한다.
- 메시지별 미읽음 참여자는 발송 시각이 참여 구간(입장 포함, 퇴장 제외)에 속하는 이력에서 발신자를 제외해 계산한다. 읽음 확인에는 그 당시 참여 이력의 읽음 위치를 사용한다. 기존 메시지도 같은 조건을 사용한다.

## 모두에게 삭제

- [#84](https://github.com/team-domeet/domeet-backend/issues/84) · [API 계약](../openapi/chat-002.yaml)
- 삭제 시 `content`를 제거하고 `is_deleted`와 `deleted_at`을 저장한다. 메시지 ID와 전송 시각을 유지해 조회 순서와 읽음 위치를 보존한다.
- 기존 채팅 전송과 같은 그룹 잠금을 사용한다. 삭제된 요청 ID는 유지하며 전송 재시도 시 409를 반환한다.

## 공식 매칭 채팅방 참여 이력

- V22는 [논리 ERD](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)의 채팅 참여 이력 사유를 기존 `group_chat_members.leave_reason`에 반영한다. 자발적 퇴장은 `VOLUNTARY`, 그룹 소속 종료는 `GROUP_MEMBERSHIP_ENDED`를 저장한다.
- 기존 퇴장 이력의 사유는 NULL로 보존한다. 자발적 퇴장 기록이 확인된 경우에만 재초대한다.
- 공식방 재초대는 기존 매칭 행 잠금 안에서 동일 그룹의 연속 소속과 활성 계정을 확인하고 별도 참여 이력을 생성한다. 기존 부분 유일 인덱스로 사용자별 활성 참여 한 건을 유지한다.
- V26은 메시지의 사진 수·재전송 다이제스트와 사진 순서·크기를 저장한다. 이 배포에서는 비공개 PostgreSQL BYTEA에 최적화 JPEG를 저장해 전송·삭제를 메시지와 같은 트랜잭션으로 처리한다. 원본 파일은 별도로 보관하지 않는다.
- V27은 기존 종료 공식방·해체 그룹방의 일반 메시지 본문과 사진을 정리한다. 새 종료는 방 상태 변경과 같은 트랜잭션에서 사진을 삭제하고 본문·사진 메타데이터를 제거한다. 메시지 ID와 읽음 위치는 보존하고, 이미 삭제된 행의 삭제 시각은 유지한다.
