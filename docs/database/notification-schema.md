# 앱 내 알림 스키마

[NOTIFY-003 설계](https://app.notion.com/p/415f7bfe3aab81dcb6a0f51959f1fe9a) · [논리 ERD](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)

- V24는 `notification_events`와 `notifications`를 추가한다. `event_key`와 `(event_id, user_id)` 제약으로 이벤트와 수신자별 알림을 보호한다.
- 공식 채팅방이 생성되는 트랜잭션에서 해당 시점의 양측 활성 회원 목록을 사용한다. 두 그룹에 중복 소속된 회원은 한 번만 포함한다. 기존 매칭 성공 이력에는 알림을 소급 발행하지 않는다.
- 알림은 생성 후 30일까지만 조회하고 읽음 상태를 갱신할 수 있다. 읽음 처리는 본인 알림의 최초 DB 시각만 기록한다. 만료 행의 물리 삭제는 후속이다.
- `target_id`는 채팅방 식별자를 저장한다. 알림은 채팅 접근 권한을 부여하지 않으며, 조회 시 현재 참여 여부와 매칭·방 상태를 재확인한다.
