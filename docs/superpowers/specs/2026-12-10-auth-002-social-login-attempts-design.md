# AUTH-002 소셜 로그인 시도 저장 설계안

[이슈 #108](https://github.com/team-domeet/domeet-backend/issues/108) · [AUTH-002 기술 설계](https://app.notion.com/p/414f7bfe3aab81cd802af54830f746bf)

## 기존 계약

`POST /api/v1/auth/social-login-attempts`는 카카오 또는 Apple 로그인 전에 호출한다. 응답으로 받은 `nonce`는 제공자 SDK에 전달하고, `attemptId`는 기존 소셜 로그인 완료 요청에 포함한다. 만료 시간의 예시는 300초다. Google 로그인은 기존 계약을 유지한다.

## 논리 스키마 제안

| 컬럼 | 용도 |
| --- | --- |
| `id UUID` | 앱에 반환하는 시도 ID 및 기본 키 |
| `provider VARCHAR(20)` | KAKAO 또는 APPLE |
| `nonce_hash BYTEA` | 난수 nonce를 SHA-256으로 해시한 값 |
| `created_at TIMESTAMPTZ` | DB 기준 발급 시각 |
| `expires_at TIMESTAMPTZ` | 만료 경계 및 정리 기준 |
| `used_at TIMESTAMPTZ NULL` | 로그인 완료 시각. 미사용이면 NULL |

공급자 값과 시각 순서를 CHECK로 검증하고, 만료 시각에 정리용 인덱스를 둔다. 로그인 전에 발급하므로 회원 FK를 요구하지 않는다. 발급 시 앱에 원문 nonce를 한 번 반환한다. 토큰 검증에서 SDK별 nonce 전달 방식을 먼저 확인하고, DB에는 그 방식에 대응할 수 있는 검증값을 저장한다.

## 완료 흐름과 검증

- 제공자 토큰의 서명·발급자·대상·만료와 nonce를 검증한다.
- 로그인 완료 트랜잭션에서 제공자 일치, 미만료, 미사용 조건으로 시도를 한 번만 소비하고 세션 발급 또는 가입 응답을 처리한다.
- 지원하지 않는 제공자, 정확한 만료 경계, 재사용, 동시 완료, DB 오류 시 롤백 및 기존 Google 로그인을 검증한다.

## 병합 전 확인

ERD 상세에서 로그인 시도 테이블의 확정 컬럼을 확인할 수 없었다. 초안 DDL은 V20으로 작성했다. MATCH-007에 계획된 V19가 먼저 병합되는지와 다른 버전 충돌 여부를 확인한다. SDK별 nonce 표현 검증, 시도 소비, 만료 데이터 정리까지 연결한 후 운영에서 발급을 활성화한다.
