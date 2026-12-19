# Apple 인증 자격 폐기 · AUTH-002 / AUTH-005

- Apple 토큰 교환에서 받은 refresh token을 서버 전용 32바이트 키로 AES-256-GCM 암호화해서 저장한다. `subject_key`는 Apple 제공자 식별자의 SHA-256이며 암호화의 인증 데이터로 사용한다. 토큰이나 원문 식별자를 API 응답과 로그에 남기지 않는다.
- V43 `apple_authorizations`는 제공자별 현재 자격과 폐기 요청·선점 시각을 관리한다. 실제 계정과 연결되기 전에도 자격을 기록하여 이후 가입·탈퇴를 지원한다.
- 회원 탈퇴 및 만료 가입 삭제 트랜잭션에서 폐기 요청을 등록한다. 새 인증으로 만료 가입을 즉시 다시 시작하는 경우 새 자격을 유지한다. 30일간 가입 계정과 연결되지 않은 자격은 정리 대상으로 등록한다.
- 외부 Apple 폐기 API 호출은 별도 트랜잭션 밖에서 실행한다. 실패하면 재시도하며 두밋 계정 삭제는 외부 호출 결과와 독립적으로 완료한다.
- 폐기 성공 시 암호화 자격을 삭제하고 완료 시각만 10분간 보관한다. 폐기 진행 중 또는 폐기 이전에 시작된 Apple 인증은 해당 자격을 다시 저장할 수 없다. 이후 새 인증은 새 계정으로 가입할 수 있다.
- `DOMEET_APPLE_TOKEN_ENCRYPTION_KEY`는 표준 Base64로 인코딩한 별도 32바이트 무작위 키다. 모든 서버 인스턴스가 동일한 키를 사용해야 하며 기존 암호화 자격이 있는 상태에서 임의로 교체하지 않는다.

관련 문서: [Apple 토큰 폐기](https://developer.apple.com/documentation/signinwithapplerestapi/revoke-tokens), [Apple 계정 삭제 처리](https://developer.apple.com/documentation/technotes/tn3194-handling-account-deletions-and-revoking-tokens-for-sign-in-with-apple).
