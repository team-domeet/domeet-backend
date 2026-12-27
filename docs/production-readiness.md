# 운영 배포 설정 준비

## 백엔드 설정

운영 환경의 설정 또는 비밀 저장소에서 다음 값을 주입한다. 개발용 DB와 운영 DB, 인증 자격을 분리한다.

| 설정 | 용도 |
| --- | --- |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `DOMEET_DB_PASSWORD` | 운영 PostgreSQL 연결 |
| `DOMEET_GOOGLE_CLIENT_ID`, `DOMEET_KAKAO_CLIENT_ID` | 모바일 공개 OAuth 식별자와 서버 검증 대상 일치 |
| `domeet.auth.social-login-attempts-enabled=true` | 카카오 로그인 시도 발급 |
| `domeet.auth.kakao-unlink-enabled=true`, `DOMEET_KAKAO_UNLINK_ADMIN_KEY` | 회원 탈퇴 시 카카오 제공사 연결 해제. 연결 끊기 권한이 있는 서버 전용 키 |
| `DOMEET_SIGNUP_TOKEN_SECRET`, `DOMEET_ACCESS_TOKEN_SECRET`, `DOMEET_IDENTITY_HMAC_SECRET` | 각각 별도로 생성한 32바이트 이상 표준 Base64 키, 동일 환경의 인스턴스 간 유지 |
| `PORTONE_STORE_ID`, `PORTONE_IDENTITY_VERIFICATION_CHANNEL_KEY`, `PORTONE_API_SECRET` | 운영 본인인증 채널 자격 |
| `PORTONE_IDENTITY_VERIFICATION_CHANNEL_TYPE=LIVE` | 운영 결과만 수용. 개발 기본값은 TEST |
| `DOMEET_TERMS_DIRECTORY`, `DOMEET_DRAFT_TERMS_ENABLED=false` | 확정 이용약관·개인정보 문서 등록 |
| `DOMEET_SIGNUP_PHOTO_DIRECTORY` | 영속 볼륨에 프로필 사진 저장 |
| `DOMEET_NICKNAME_RESERVED_NAMES`, `DOMEET_NICKNAME_BLOCKED_WORDS` | 기본 금칙어 외 운영 확정 목록. 쉼표로 구분하며 전자는 정규화된 전체 이름, 후자는 포함 여부 검사 |
| `DOMEET_FCM_ENABLED=true`, `DOMEET_FCM_PROJECT_ID` | Android 푸시 발송 설정 |
| Google Application Default Credentials | FCM HTTP v1 메시지 발송 권한 |
| `DOMEET_API_DOCS_ENABLED=false` | 공개 운영 환경의 API 문서 비활성화 |

포트원 조회는 인증 ID, 지정 채널 유형과 키, 완료 상태를 검증한다. 운영 채널을 개설한 뒤 신규 가입 및 제재 이의제기 본인인증을 각각 실기기로 확인한다. [포트원 V2 본인인증 응답](https://developers.portone.io/api/rest-v2/identityVerification)

약관 문서 준비 방법은 [운영 약관 문서 설정](production-terms.md), Android 푸시는 [푸시 연동](integration/android-push-delivery.md)을 참고한다.

## 배포 검증 순서

1. 운영 DB 백업과 Flyway 적용 및 Hibernate 매핑 검증을 확인한다.
2. HTTPS 주소에서 상태 확인 API, `GET /api/v1/terms`의 `draft=false`, 공개 개인정보처리방침 조회를 확인한다.
3. 실제 운영 OAuth 서명으로 Google·카카오 로그인과 신규 가입을 확인한다.
4. 운영 채널 본인인증, 프로필 사진 및 가입 완료, 로그아웃과 토큰 갱신을 확인한다.
5. 내부 테스트 트랙에서 채팅, 알림, 푸시 수신 및 신고·제재·이의제기 흐름을 확인한다.
6. 운영자 계정의 역할 부여 및 접근 제어를 확인한다.

## 출시 전 남은 연동 확인

- 일반 프로필의 그룹 생성·가입은 활성 세션, 제재, 회원 프로필을 검증한다. 그룹 사진은 `DOMEET_SIGNUP_PHOTO_DIRECTORY` 아래 그룹 전용 디렉터리에 JPEG로 저장하므로 영속 볼륨을 유지한다. 운영 탐색 상태·인접 지역·정보 변경 안내 연동을 추가 확인한다.
- 가입 지역·관심사 데이터 및 운영자 계정을 준비한다. `GET /api/v1/users/profile-options`는 활성 읍면동과 관심사 마스터를 제공한다. V46으로 현재 가입 화면의 관심사 16개를 등록하며, 출시 전 승인된 지역 코드 및 최종 관심사 목록을 확인한다.
- 확정 약관, 운영 OAuth·포트원·Firebase 자격, HTTPS 배포 주소, Android 업로드 키 및 스토어 심사 준비를 완료한다.
- 카카오 연결 해제 설정을 활성화한 뒤 테스트 계정으로 탈퇴 및 재동의를 확인한다. 외부 호출 실패 시 탈퇴 트랜잭션을 롤백하고 재시도하며, 이미 연결이 끊긴 응답은 성공으로 처리한다. 개발 환경에서는 기본 비활성화한다. [카카오 연결 끊기](https://developers.kakao.com/docs/ko/kakaologin/rest-api#unlink)
- Google Android 탈퇴는 서버가 응답으로 반환한 본인 계정 식별자를 통해 기기 SDK에서 권한을 철회한다. 기기에 계정 정보가 없거나 철회가 실패하면 Google 계정 관리에서 마무리할 수 있도록 안내한다. 운영 Android 기기에서 연결된 Google 계정의 철회 및 재동의를 검증한다. [Google AuthorizationClient](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient)
- Apple 로그인 및 iOS 푸시는 별도 출시 검증 범위다.

### 홈 탐색 배포 확인 (#254)

- 그룹 노출 제한 연동(#239) 전에는 일반 프로필에서 목록 조회가 503으로 차단된다. 운영 환경에서 group-mock을 사용하지 않는다.
- V47의 region_adjacencies에는 검증된 직접 인접 읍면동 코드만 작은 코드, 큰 코드 순서로 한 번 등록한다. 구역 변경 시 양쪽 활성 상태와 경계를 재검증하고 같은 트랜잭션에서 관계를 갱신한다.
- 단일 동 선택 시 인접 데이터가 없거나 비활성 코드가 포함되면 503으로 응답한다. 실제 경계 데이터 공급과 인접 지역이 없는 섬의 처리 기준은 #241에서 확인한다.

로컬 목록 검증에만 Spring 프로필 `group-mock`과 `domeet.group.mock.discovery-allow-all=true`를 함께 사용한다. 단일 동 필터는 같은 프로필에서 `domeet.group.mock.adjacency-fixtures=선택동코드=인접동코드1,인접동코드2`를 지정한다. 실제 활성 코드를 사용하고, 인접 지역이 없는 테스트 동은 `선택동코드=`로 지정한다. 이 프로필은 다른 그룹 연동도 모의 처리하므로 운영 배포에서 제외한다.
