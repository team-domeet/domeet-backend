# CHAT-002 텍스트 메시지 스키마

[#59](https://github.com/team-domeet/domeet-backend/issues/59) · [논리 ERD](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53) · [API 계약](../openapi/chat-002.yaml)

- `chat_messages`의 방과 발신자 참여는 우리 그룹 채팅용으로 이미 적용된 `group_chat_rooms`와 `group_chat_members`에 대응한다. 복합 FK가 메시지와 발신자 참여의 방 일치를 보장한다.
- 멱등 키는 ERD의 `(chat_room_id, sender_participant_id, client_message_id)`를 사용한다. 동일 참여 이력에서 키와 본문이 일치하면 최초 응답을 반환한다. 본문이 다르면 409를 반환한다.
- 이번 테이블은 텍스트 전송 범위의 필드를 저장한다. 사진과 삭제 상태에 필요한 필드는 해당 기능에서 다룬다.
- HTTP는 기존 `ChatController`와 `ChatApi`에 둔다. `ChatMessageService`는 읽기 전용 목록과 별도로 전송 트랜잭션을 관리한다. 그룹 탈퇴·해체가 사용하는 그룹 잠금을 먼저 획득한 뒤 세션과 현재 참여를 확인한다. 방·참여 확인과 메시지 저장은 같은 트랜잭션에 포함한다.
