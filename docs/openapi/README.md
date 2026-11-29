# OpenAPI 문서 관리

COMMON-002 · [이슈 #15](https://github.com/team-domeet/domeet-backend/issues/15)

Spring Boot 4.1.2 / Java 21에서 `springdoc-openapi-starter-webmvc-ui:3.2.1`을 사용한다. 버전 변경 시 [공식 호환성 표](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot)를 확인하고 실제 실행과 생성 결과를 검증한다.

## 실행과 접속

기존 DB·인증 환경변수를 제공하고 IDE의 Spring Boot 실행 또는 `./gradlew bootRun`으로 실행한다.

| 문서 | 기본 주소 |
| --- | --- |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |

- 문서는 기본 활성화된다. 외부에 공개하지 않을 실행 환경에서는 `DOMEET_API_DOCS_ENABLED=false`를 설정하면 JSON·UI를 함께 비활성화한다. 이 설정은 API 인증·접근 제어를 대신하지 않는다.
- 가입 API 테스트 시 Authorize에 `signupToken` 값만 넣는다. 헤더에는 `Bearer`가 자동으로 붙는다. 실제 토큰을 문서 예시나 Git에 저장하지 않는다.
- 브라우저의 인증값 영구 저장과 외부 Swagger 검증기 호출은 비활성화한다.
- 본인인증은 포트원 V2 테스트 채널 설정이 필요하다. 약관 API는 `DOMEET_DRAFT_TERMS_ENABLED=true`에서만 개발용 초안 동의를 처리한다.

## 구현 문서와 계약 초안

자동 생성 문서는 실제 Controller가 구현한 `/api/v1/**` 요청만 표시한다. 별도 YAML은 기능별 계약 검토용이며 Swagger UI에 병합하지 않는다.

| API | 현재 구현 범위 |
| --- | --- |
| `POST /api/v1/auth/social-logins` | Google 검증·회원 조회, 미연결 계정의 가입 진입. 그 외 제공자·연결된 회원은 501 |
| `POST /api/v1/auth/signup/terms-consents` | 개발용 필수 약관 동의와 가입 진행 저장 |
| `POST /api/v1/auth/signup/identity-verifications` | 포트원 테스트 시도 발급 |
| `POST /api/v1/auth/signup/identity-verifications/{id}/confirm` | 포트원 결과 확인. 가입 완료와 세션 발급은 포함하지 않음 |

- [auth-002.yaml](auth-002.yaml)은 세션 발급·가입 재개·카카오·Apple·로그인 시도 발급을 포함하는 예정 계약이다. `social-login-attempts`는 아직 서버에 구현되지 않았다.
- [auth-001.yaml](auth-001.yaml)은 현재 가입 검증 API의 계약이다. 초안 약관 및 포트원 테스트 결과 확인의 범위를 넘어 가입 완료를 보장하지 않는다.
- API 변경 시 `*Api`·DTO·해당 YAML을 대조한다. 예정 계약을 구현 응답으로 오인하게 표시하지 않는다. HTTP 상태·오류 코드·본문·헤더 변경은 앱과 합의한다.

문서 작성 위치와 예시는 [백엔드 컨벤션](../backend-conventions.md#api-인터페이스와-swagger)을 따른다.

## 오류 응답

`global/exception`의 `ErrorCode`, `CustomException`, `ErrorResponse`, `GlobalExceptionHandler`를 모든 도메인이 공통으로 사용한다. 오류 응답은 `code`·`message` 두 필드로 통일한다.

- 업무 오류: enum 이름과 고정 메시지. 예: `SIGNUP_STATE_CONFLICT` / `현재 가입 단계에서 처리할 수 없습니다.`
- MVC 오류: `HTTP_400`, `HTTP_405`, `HTTP_415` 등 상태 기반 코드. 4xx 메시지는 `요청을 처리할 수 없습니다.`이다.
- MVC 5xx: `HTTP_500` 등 상태 기반 코드와 `서버 내부 오류입니다.` 메시지.
- 예상하지 못한 예외: `INTERNAL_SERVER_ERROR` / `서버 내부 오류입니다.`
- 기존 auth에도 적용한다. 소셜 로그인 오류의 빈 본문은 공통 응답으로 바꾸고 가입 오류에는 message를 추가한다. 업무 상태와 성공 응답은 유지한다.
- `WWW-Authenticate: Bearer`, `Allow`, `Accept` 등 응답 헤더는 유지한다. 내부 예외 메시지·SQL·토큰·개인정보는 응답 예시에 포함하지 않는다.
- 입력 필드별 상세 메시지와 Security 필터 오류 처리는 후속 범위다.

`*Api`는 공통 ErrorResponse 스키마와 실제 발생 가능한 업무 오류·MVC 오류·500 예시를 명시한다. 정적 YAML의 예정 계약과 현재 구현을 구별한다. [공통 예외 컨벤션](../backend-conventions.md#중앙-집중형-공통-예외-처리)
