# 공식 채팅 재초대 Android 푸시

공식 채팅 재초대가 성공하면 앱 내 알림과 Android 기기별 발송 항목을 같은 트랜잭션에서 저장한다. 채팅방 종료 알림은 앱 내에만 저장한다.

## 개발 환경

1. Android 앱을 등록한 Firebase 프로젝트에서 FCM HTTP v1 API를 활성화한다.
2. 백엔드 실행 환경에 `DOMEET_FCM_ENABLED=true`와 `DOMEET_FCM_PROJECT_ID`를 설정한다.
3. 해당 프로젝트에 메시지를 보낼 수 있는 Application Default Credentials를 제공한다. 로컬에서 파일을 사용할 때는 `GOOGLE_APPLICATION_CREDENTIALS`에 서버 전용 자격 파일의 경로를 지정한다.
4. Android에서 알림 권한을 허용하고 푸시 토큰을 등록한 뒤, 종료되지 않은 공식 채팅에서 해당 계정을 재초대한다.

## 발송 및 실패 처리

- 다음 재시도 시각이 발송 기한과 같거나 이후이면 발송 건을 대기열에서 즉시 제거한다.
- Android 푸시의 FCM 보관 시간은 발송 자격 확인 시점의 남은 유효 시간을 초 단위로 내림해 최대 300초로 요청한다. 1초 미만이면 FCM에 즉시 전달만 요청한다.
- FCM 발송은 별도 스케줄러에서 실행해 외부 응답 대기가 매칭 만료와 데이터 정리 작업을 지연시키지 않도록 한다.
- 선점 시간이 만료된 작업은 발송 데이터 조회, 완료, 재시도 갱신이 거절된다. 후속 작업자가 다시 선점해 처리한다.

- V40 발송 대기열은 알림과 활성 Android 토큰을 연결한다. 발송 전에 현재 토큰 소유자, 세션 만료·폐기, 이용 상태와 채팅 접근을 다시 확인한다.
- 서버는 DB 잠금을 해제한 뒤 FCM으로 전송한다. 일시 오류는 최대 다섯 번 시도하고, 15분이 지난 요청은 발송하지 않는다. FCM에서 `UNREGISTERED`를 명시하면 발송 때 사용한 등록만 비활성화한다.
- FCM 수락 직후 프로세스가 중단되면 같은 요청이 다시 전송될 수 있다. 같은 Android 알림 태그로 표시되는 알림을 교체한다.
- Android 재초대 푸시는 `data.destination=notification_inbox`로 알림함 진입을 표시한다. 앱에서 알림과 채팅방 접근 권한을 다시 확인한다.
- 새 메시지 푸시 발송과 iOS APNs는 후속 작업이다.

[Firebase FCM HTTP v1 문서](https://firebase.google.com/docs/cloud-messaging/send/v1-api)
