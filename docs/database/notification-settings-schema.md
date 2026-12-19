# 알림 수신 설정 · NOTIFY-005

정재 실행서의 전체 푸시 수신 설정과 채팅방별 음소거를 구현한다. 전체 푸시는 계정 단위로 저장하며 기존 회원·신규 회원의 기본값은 허용이다. OS 권한과 기기 토큰 등록은 기존 기기별 계약을 사용한다.

- `users.push_enabled BOOLEAN NOT NULL DEFAULT true`: 전체 푸시 수신 여부.
- `chat_notification_settings`: 논리 설계의 사용자·채팅방 복합 PK, `push_muted`, `updated_at`을 실제 `group_chat_rooms`에 연결한다. 설정이 없으면 음소거 해제 상태다.
- 채팅방별 설정은 현재 활성 참여자만 조회·변경한다. 계정 탈퇴 시 설정을 삭제한다.
- 푸시 대기열 등록과 실제 발송 직전에 설정을 확인한다. 채팅방 음소거는 새 메시지와 재초대 푸시에 적용한다. 앱 내 알림과 채팅 읽음 집계는 푸시 설정에 의존하지 않는다.

관련 명세: [NOTIFY-005](https://app.notion.com/p/40bf7bfe3aab81e3aea0e28a4956b724), [테이블 상세 명세](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)
