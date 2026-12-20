# AUTH-001 소셜 계정 추가 연결

기존 `social_accounts`의 제공자·제공자 식별자 및 회원·제공자 유일 제약을 유지한다. 추가 연결은 인증된 활성 회원의 기존 제공자 재인증과 새 제공자 인증을 순서대로 수행한다. 가입 미완료 및 다른 회원에 연결된 소셜 계정은 연결할 수 없다.

`social_login_attempts`에 `purpose`와 `session_id`를 추가한다. 기존 로그인 행은 `LOGIN`이며 세션 참조가 없다. `LINK_REAUTH`와 `LINK_TARGET`은 현재 기기 세션 FK에 묶인다. Google은 연결 전용 시도에서만 허용한다. 새 제공자 시도는 기존 제공자의 동일 회원 확인 이후에만 발급한다. 시도별 nonce 해시, 5분 만료, 일회용 소비 및 기존 만료 정리 작업을 재사용한다. 세션 삭제 시 그 세션의 연결 시도도 삭제한다.

연결 저장은 활성 회원·세션 재검증 및 잠금, 가입과 공유하는 제공자 식별자 잠금, 기존 DB 유일 제약을 함께 사용한다. 계정 탈퇴나 동시 가입 요청과 충돌해도 계정 연결을 중복 생성하지 않는다. Apple 연동은 기기 검증과 함께 후속 지원한다.

V44 마이그레이션을 사용한다. 로컬 검증 DB에 Apple 초안의 V43이 이미 적용되어 있어 그 번호와 적용 순서를 유지한다. 기존 Apple PR의 V43 DDL을 그대로 포함해 이미 적용된 DB와 신규 DB 모두 V44까지 검증할 수 있게 한다. Apple 로그인과 토큰 폐기 구현은 기존 초안에서 별도로 검증한다.

제공자 nonce 검증 참조: [Google Credential Manager](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation), [카카오 OpenID Connect](https://developers.kakao.com/docs/ko/kakaologin/utilize).
