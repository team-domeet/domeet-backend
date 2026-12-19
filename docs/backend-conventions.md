# 백엔드 코드 작성 및 영속화 기준

COMMON-001 · [이슈 #13](https://github.com/team-domeet/domeet-backend/issues/13)

두 개발자가 같은 기준으로 코드를 읽고 수정할 수 있도록 한다. 애플리케이션 데이터 접근은 JPA Repository로 통일하고, DB 구조 변경은 Flyway로 관리한다. 회원 도메인의 `User`와 `UserRepository`를 첫 적용 예제로 사용한다.

## 이름과 메서드

- 도메인별로 `domain/auth`, `domain/user`, `domain/terms`, `domain/group`, `domain/matching`, `domain/chat` 등에 배치한다. 필요한 클래스가 생길 때 패키지를 추가한다.
- 클래스는 PascalCase, 메서드·변수는 camelCase, 상수는 UPPER_SNAKE_CASE를 사용한다.
- 이름으로 대상과 목적을 드러낸다. `process`, `handleData`보다 `findGoogleUser`, `createPending`처럼 동작을 구체적으로 표현한다.
- 메서드는 한 가지 작업을 설명할 수 있는 단위로 나눈다. 줄 수를 맞추기 위한 분리나 호출만 전달하는 계층은 추가하지 않는다.
- 실패 조건은 앞에서 검사하고 조기 반환하거나 예외를 던진다. 정상 흐름을 깊은 `if` 안에 넣지 않는다.
- 같은 의미의 값은 enum이나 이름 있는 상수로 표현한다. 서로 다른 도메인 상태를 이름이 같다는 이유만으로 합치지 않는다.
- 기존 Java 파일처럼 탭 들여쓰기를 사용하고 IDE에서 import를 정리한다. 생성자 주입을 사용한다.
- 주석은 필요한 메서드에 코드만으로 알기 어려운 이유를 한 줄 정도로 남긴다. 동시성 제어, 개인정보 보호, 외부 제약이 해당하며, 이름으로 알 수 있는 동작 설명과 모든 메서드의 의무적인 주석은 피한다.
- 공통 코드와 추상 클래스는 실제 공유할 구현이 생겼을 때 추출한다. 새 라이브러리는 필요성과 기존 버전 호환성을 확인한다.

## 도메인 구조와 DTO 통합

COMMON-005 · [이슈 #21](https://github.com/team-domeet/domeet-backend/issues/21)

사용자 용어는 `user`, 엔티티는 `User`, 테이블은 기존 `users`로 통일한다. 도메인 코드는 `domain` 하위에 모으고 공통 설정·시간 엔티티·예외는 `global`에서 관리한다.

```text
domain/
├── auth/
│   ├── controller/AuthController.java
│   ├── controller/docs/AuthApi.java
│   ├── service/
│   ├── entity/SocialAccount.java, SignupProgress.java, IdentityVerification.java
│   ├── repository/
│   ├── dto/AuthRequest.java, AuthResponse.java
│   ├── enums/SocialProvider.java, SignupStep.java
│   └── client/
│       ├── oauth/OAuthClient.java, OAuthClientFactory.java, OAuthUserInfo.java, GoogleOAuthClient.java
│       └── portone/PortOneClient.java, PortOneResponse.java
├── user/
│   ├── entity/
│   ├── enums/
│   ├── repository/
│   └── service/
└── terms/
    ├── controller/TermsController.java
    ├── controller/docs/TermsApi.java
    ├── dto/TermsResponse.java
    └── service/
global/
├── config/
├── entity/
├── persistence/DatabaseClock.java
└── exception/
```

| 경계 | 책임 |
| --- | --- |
| `auth/AuthController`·`AuthApi` | 인증·가입 네 API의 단일 HTTP 진입점과 문서 계약 |
| `auth/AuthService` | 소셜 검증·가입 토큰 검증·인증 흐름의 공통 진입점 |
| `auth/SignupService` | 가입 단계의 전체 흐름, 소셜 계정 연결, 하나의 트랜잭션 |
| `user/UserService` | 사용자 생성. UserRepository의 JPA 저장 재사용 |
| `terms/TermsController`·`TermsApi` | 필수 초안 약관 목록 조회와 문서 계약 |
| `terms/TermsService` | 초안 활성 설정, 공통 목록 제공, 필수 약관·버전·중복 검증 |
| `auth/SignupProgressRepository` | 가입 진행 조회, 계정별 가입 직렬화와 자격 잠금 |
| `auth/IdentityVerificationService` | 본인인증 시작·확인, 외부 조회 후 자격 재검사와 재시도 |
| `auth/client/oauth` | 제공자 선택과 Google ID Token 검증. 외부 오류를 공통 업무 예외로 변환 |
| `auth/client/portone` | 포트원 본인인증 채널 확인과 결과 조회 |
| `auth/SocialAccountRepository` | 소셜 계정 연결·조회. 사용자 상태는 user의 UserStatus 재사용 |

관련 API는 Controller·Api 각 하나로 시작한다. 현재 auth는 로그인·약관 동의·본인인증 시작·결과 확인을 AuthController·AuthApi로 통합한다. Controller는 AuthService 호출과 HTTP 응답만 담당한다. Service는 가입·사용자·약관·본인인증의 업무 책임을 유지하며, 외부 인증 호출 전체에 긴 DB 트랜잭션을 걸지 않는다.

의존 방향은 `auth → user`, `auth → terms`, `domain → global`이다. user·terms는 auth의 DTO·Repository·Service를 참조하지 않는다. 가입 서비스가 공개된 기능을 조합하고 동일한 JPA 트랜잭션 안에서 사용자·소셜 계정·가입 진행을 저장한다. 도메인별로 서로의 내부 저장을 구현하지 않는다. auth는 TermsService와 이 서비스의 내부 record인 Term만 참조하고 terms의 HTTP DTO·Controller·Repository에는 의존하지 않는다. SignupProgressRepository는 검증된 버전 Map을 받아 JSON을 저장하므로 terms를 참조하지 않는다.

`TermsController`는 GET /api/v1/terms에서 현재 개발용 필수 초안의 ID·버전·필수 여부와 draft=true를 제공한다. TermsService의 같은 목록을 가입 검증에도 사용한다. DOMEET_DRAFT_TERMS_ENABLED는 terms에서 읽으며 기본 비활성이다. 정식 약관 본문·상세 조회·독립 동의 이력 테이블은 정책 확정 후 구현한다. 동의 저장은 기존 signup_progress JSON의 호환 책임으로 남기고 `SignupProgressRepository`에서 처리한다. 만료·재동의 정책은 기존 동작을 유지한다. 기존 POST /api/v1/auth/signup/terms-consents는 사용자 생성·소셜 연결·가입 진행을 한 트랜잭션으로 조합하는 가입 API다. 이를 terms로 옮겨 terms가 auth를 호출하게 만들지 않는다.

### DTO 방식 B

- Java record를 기본으로 하고 도메인별 `{Domain}Request`, `{Domain}Response` 안에 관련 record를 묶는다. 바깥 클래스는 final과 private 생성자를 사용한다.
- `AuthRequest.SocialLogin`, `AuthRequest.Consent`, `AuthResponse.SignupRequired`, `TermsResponse.Catalog`처럼 사용한다. `DTO` 접미사는 붙이지 않는다.
- 실제 요청·응답이 없는 UserRequest·UserResponse나 빈 도메인 패키지는 만들지 않는다. 파일의 책임이 달라지거나 비대해지면 기능 단위로 분리한다.
- 입력 검증·필드 설명·예시는 내부 record에 둔다. 단순 파일 통합 때문에 JSON 필드나 API 경로를 바꾸지 않는다.
- 기존 공개 OpenAPI 이름은 `@Schema(name = "SocialLoginRequest")` 등으로 유지한다. 내부 record의 간단한 이름이 다른 도메인과 같아도 공개 스키마 이름은 구별한다.
- 응답 생성의 from()은 필요한 경우에 사용한다. 요청의 toEntity()를 의무화하지 않고 사용자 생성 등 규칙이 필요한 변경은 Service와 엔티티 생성 메서드를 거친다.
- 외부 연동 DTO는 해당 연동 패키지에서 관리한다. 현재 포트원 반환 모델은 `PortOneResponse.VerificationChannel`·`VerifiedFields`로 묶는다. Google ID Token 검증은 client/oauth/GoogleOAuthClient에 두고 기존 issuer·audience·서명·만료 검증을 유지한다.
- OAuthClient와 OAuthClientFactory는 실제 GoogleOAuthClient를 연결한다. 현재 지원하지 않는 카카오·Apple 요청은 기존 501 오류를 유지한다. Google 로그인은 사용자와 연결된 세션을 저장하고 Refresh Token은 해시로 보관한다. 추후 제공자를 추가할 때 해당 제공자의 검증 방식과 가입 토큰·회원 조회 계약도 함께 구현한다.
- 토큰이 있는 record는 toString()에 토큰을 포함하지 않는다. Service 전용 결과는 실제 경계에서 필요할 때만 추가한다. 약관 서비스 전용 ID·버전은 TermsService.Term 내부 record로 전달한다. 검증 결과는 불변 버전 Map으로 반환한다. 별도 model 폴더·결과 래퍼를 만들지 않는다. AuthService가 요청 DTO를 서비스 값으로 변환하며 HTTP DTO는 다른 도메인·Service를 참조하지 않는다. TermsController가 서비스 결과를 TermsResponse로 변환하고 auth Repository는 terms를 참조하지 않는다.

## 계층별 책임

| 계층 | 책임 |
| --- | --- |
| Controller | 요청 바인딩·검증, 서비스 호출, API 계약에 따른 응답 |
| Service | 업무 규칙, 권한·현재 상태 확인, 트랜잭션 경계 |
| Repository | 엔티티 조회·저장, 쿼리와 DB 접근 |
| Entity | 테이블 매핑과 해당 객체의 상태·불변 조건 |
| DTO | API 요청·응답에 필요한 필드 |

- Controller에 SQL을 작성하거나 Repository를 직접 연결하지 않는다.
- 요청 DTO는 Bean Validation으로 입력 형식을 검사하고 Controller에서 `@Valid`를 적용한다. 본인 소유 여부, 현재 이용 상태, 중복 요청 같은 업무 조건은 Service에서 확인한다.
- 요청과 응답 DTO를 구분하고 엔티티를 API 응답으로 직접 반환하지 않는다. 인증 식별값 등 내부 필드는 응답 DTO에 포함하지 않는다.
- 예외는 처리할 수 있는 계층에서 구체적인 유형으로 다룬다. 실패를 빈 성공 응답으로 바꾸거나 원인을 잃는 포괄적인 `catch (Exception)`을 피한다.
- 업무 오류는 중앙 `ErrorCode`와 공통 `CustomException`으로 전달하고 전역 Advice가 응답으로 변환한다. HTTP 상태·오류 코드·응답 형식의 변경은 API 계약 합의 후 반영하며, 모든 응답을 감싸는 래퍼는 추가하지 않는다.

## 어노테이션 배치

| 위치 | 사용하는 어노테이션과 기준 |
| --- | --- |
| Controller | `@RestController`·`@Override`. 생성자 주입과 HTTP 응답 처리 |
| Docs의 Api 인터페이스 | `@Tag`·`@Operation`·`@ApiResponse`와 MVC 매핑·바인딩·`@Valid` |
| Request DTO | `@Schema`·`@NotBlank`·`@NotNull`·`@Size` 등 입력 형식 검증 |
| Response DTO | `@Schema`. 엔티티를 그대로 반환하지 않고 record 사용 |
| Service | `@Service`·필요한 DB 경계의 `@Transactional`. 문서·HTTP 매핑 어노테이션 제외 |
| Entity | JPA 매핑·Hibernate 타입·Auditing 등 영속성에 필요한 어노테이션. Swagger 제외 |
| Repository | `JpaRepository`·`@Query`·`@Modifying`·필요한 트랜잭션. JPA 인터페이스의 별도 `@Repository` 불필요 |
| Client | `@Component`와 외부 연동 설정. 현재 RestClient·JWT Decoder를 사용하며 `@HttpExchange`는 의무가 아님 |
| Config | `@Configuration`·필요한 `@Bean`. OpenApiConfig의 문서 메타데이터는 이곳에서 설정 |

- 공유 오류 DTO인 global/exception/ErrorResponse의 `@Schema`는 API 응답 명세다. 오류 처리 Service나 Entity에 문서 어노테이션을 넣지 않는다.
- DB 조회 Service는 필요한 읽기 전용 트랜잭션을 선언하고 쓰기 메서드는 `@Transactional`을 적용한다. AuthService처럼 외부 인증을 조합하거나 본인인증 confirm처럼 네트워크를 호출하는 전체 흐름에는 클래스 단위 트랜잭션을 적용하지 않는다.
- 현재 Lombok 의존성 없이 명시적 생성자·접근자를 사용한다. 향후 도입하면 Getter·RequiredArgsConstructor·Slf4j·JPA의 protected 기본 생성자 등 필요한 범위로 제한한다. Entity의 Data·공개 Setter 일괄 생성은 피하고 ToString·EqualsAndHashCode는 지연 로딩·연관관계·식별자 정책을 검토한다.
- 서비스 전용 전달 값이 작으면 해당 Service의 내부 record로 시작한다. HTTP DTO를 서비스의 공용 계약으로 재사용하거나 model·converter 등 새로운 계층을 형식적으로 추가하지 않는다.

## 중앙 집중형 공통 예외 처리

COMMON-004 · [이슈 #19](https://github.com/team-domeet/domeet-backend/issues/19)

오류 정의·발생·응답·변환을 `global/exception`의 네 파일로 관리한다. auth를 포함한 모든 도메인이 같은 enum과 예외를 사용한다.

| 파일 | 책임 |
| --- | --- |
| `ErrorCode` | 전체 오류를 한 enum에 정의. HTTP 상태와 고정 메시지 보관 |
| `CustomException` | 오류 코드와 필요한 원인을 전달하는 공통 업무 예외 |
| `ErrorResponse` | 외부 응답의 `code`·`message`. `from(ErrorCode)`로 생성 |
| `GlobalExceptionHandler` | 업무 예외·MVC 예외·예상하지 못한 예외의 HTTP 응답 변환 |

- 새 업무 오류는 `ErrorCode`에 항목을 추가한다. 공통·인증·회원·그룹·채팅 등은 enum 안에서 주석으로 구분하며 실제 기능이 생길 때 추가한다.
- 각 도메인은 공통 파일을 import해서 사용한다. 도메인별 예외 enum·예외 클래스·Advice는 추가하지 않는다.
- enum 이름 자체를 공개 오류 코드로 사용한다. `AUTH_001` 같은 별도 번호나 중복 코드 필드는 만들지 않는다. 공개된 enum 이름은 API 계약이므로 임의로 바꾸지 않는다.
- Lombok이나 새로운 의존성 없이 기존 Java 작성 방식을 따른다. 공통 예외를 상속하는 오류별 클래스도 만들지 않는다.

```java
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;

if (!eligible) {
	throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
}
```

외부 API·저장소 경계에서 의미가 확정된 실패를 변환할 때는 `new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception)`처럼 원인을 전달할 수 있다. 포트원 응답 원문처럼 민감정보가 섞이는 원인은 기존 비노출 기준에 따라 보존 여부를 정한다. 모든 DB 제약 오류를 409로, 모든 `IllegalArgumentException`을 400으로 일괄 분류하지 않는다.

### 오류 응답 계약

| 오류 종류 | 응답 예시 |
| --- | --- |
| 업무 오류 | `{"code":"SIGNUP_STATE_CONFLICT","message":"현재 가입 단계에서 처리할 수 없습니다."}` |
| MVC 요청 오류 | `{"code":"HTTP_400","message":"요청을 처리할 수 없습니다."}` |
| 예상하지 못한 예외 | `{"code":"INTERNAL_SERVER_ERROR","message":"서버 내부 오류입니다."}` |

- 업무 오류는 enum의 HTTP 상태·이름·고정 메시지를 사용한다. `ErrorResponse.from(ErrorCode)`로 응답을 만든다.
- `GlobalExceptionHandler`는 `ResponseEntityExceptionHandler`를 상속한다. Validation 실패·JSON 파싱 실패·타입 변환·잘못된 HTTP 메서드 등은 `handleExceptionInternal`에서 `HTTP_상태번호`와 공통 메시지로 변환한다.
- MVC 5xx의 코드는 `HTTP_500` 등이며 메시지는 `서버 내부 오류입니다.`이다. MVC 이외의 미처리 예외는 `INTERNAL_SERVER_ERROR`를 사용한다. 예외 원문·SQL·토큰·개인정보·스택을 응답에 넣지 않는다. 기본 오류 로그에는 예외 유형만 남긴다.
- Spring이 제공한 상태와 `Allow`·`Accept` 등의 응답 헤더는 유지한다. 기존 가입 토큰 오류의 `WWW-Authenticate: Bearer`도 전역 Handler에서 유지한다.
- 기존 auth 오류도 `code`·`message`로 통일한다. 소셜 로그인 401·501·503의 빈 본문은 제거하고 가입 오류에는 `message`를 추가한다. 성공 응답·업무 상태·SQL·DB 구조는 유지한다.
- `*Api`에는 공통 `ErrorResponse` 스키마와 실제 코드·메시지 예시를 작성한다. 모든 enum 항목을 모든 API에 자동으로 붙이지 않는다. HTTP 코드와 본문·헤더를 함께 테스트한다.
- Spring Security 필터 단계의 인증·인가 오류와 필드별 상세 Validation 메시지는 후속 범위다. 현재 기준은 MVC 요청 처리의 공통 오류 응답이다.

## API 인터페이스와 Swagger

COMMON-002 · [이슈 #15](https://github.com/team-domeet/domeet-backend/issues/15)

| 위치 | 작성할 내용 |
| --- | --- |
| 도메인의 `controller/docs/*Api` | 경로·HTTP 메서드, 요청 바인딩·검증, `@Tag`·`@Operation`·응답·인증 설명 |
| `controller/*Controller` | `@RestController`, 인터페이스 구현과 `@Override`, 서비스 호출과 응답 처리 |
| `dto` | 필드의 `@Schema`, Bean Validation, 요청·응답 구조 |
| `global/config/OpenApiConfig` | 문서 제목과 재사용할 인증 방식 |

- 매핑과 파라미터의 `@RequestBody`, `@RequestHeader`, `@PathVariable`, `@Valid`는 인터페이스에 함께 둔다. 구현 메서드에 검증 제약을 중복 선언하지 않는다.
- Controller가 인터페이스를 구현하면 Spring MVC와 springdoc이 계약을 읽는다. 비즈니스 규칙과 SQL을 인터페이스에 넣지 않는다.
- DTO의 설명·예시는 `@Schema`에 쓰고 `@Operation`에 필드 설명을 반복하지 않는다. 토큰·CI·실제 개인정보는 예시나 로그에 넣지 않는다.
- 실제 성공·실패 상태와 응답을 명시한다. 본문 없는 오류는 `content = @Content`로 성공 DTO가 표시되지 않도록 한다. 여러 오류 코드가 같은 상태를 쓰면 응답 예시로 구분한다.
- 인증이 필요한 API에만 `@SecurityRequirement`를 둔다. 가입 API의 `signupBearer`는 가입 토큰이며, 로그인 세션 토큰과 구별한다. Authorization 헤더는 Swagger의 Authorize로 입력하고 개별 파라미터에서는 숨긴다.
- 공통 예외 처리의 모든 오류가 모든 API에 발생하는 것으로 표시되지 않도록 `override-with-generic-response: false`를 사용한다. 실제 발생 가능한 응답은 해당 인터페이스에서 관리한다.
- 같은 설명을 주석과 문서 어노테이션에 두 번 쓰지 않는다. 문서 재사용만을 위한 인터페이스 상속이나 조합 어노테이션은 반복과 필요가 확인된 뒤 도입한다.

```java
// controller/docs/ExampleApi.java의 계약 예시
@Operation(summary = "예제 요청 처리")
@PostMapping("/api/v1/examples")
ResponseEntity<ExampleResponse> create(@Valid @RequestBody ExampleRequest request);
```

```java
// Controller 구현 메서드에는 처리 흐름을 남긴다.
@Override
public ResponseEntity<ExampleResponse> create(ExampleRequest request) {
	return ResponseEntity.ok(service.create(request));
}
```

접속·비활성화 방법과 기존 정적 계약 초안의 범위는 [OpenAPI 문서 관리](openapi/README.md)를 따른다. API 변경 시 인터페이스·DTO·관련 정적 계약을 함께 확인하고, `/v3/api-docs`와 실제 요청을 테스트한다.

## 사용자 엔티티와 JPA

첫 적용 파일:

- `src/main/java/com/domeet/backend/domain/user/entity/User.java`
- `src/main/java/com/domeet/backend/domain/user/enums/UserStatus.java`
- `src/main/java/com/domeet/backend/domain/user/repository/UserRepository.java`

`User`는 기존 `users` 테이블의 7개 컬럼을 매핑한다. `UserStatus`는 기존 CHECK의 `PENDING`, `ACTIVE`, `WITHDRAWN` 값을 사용한다. 회원 제재는 별도 도메인이므로 임의로 상태값을 늘리지 않는다.

```java
// 가입 흐름은 사용자 도메인의 기능을 호출한다.
long userId = userService.createPending();
```

```java
// 사용자 도메인이 실제 JPA 저장을 담당한다.
return users.save(User.createPending()).getId();
```

가입 토큰 검증·약관 동의·본인확인·소셜 계정 연결은 각 Service의 규칙을 따른다.

- 엔티티에는 JPA용 `protected` 기본 생성자를 두고, 새 객체는 목적이 드러나는 생성 메서드로 만든다.
- 필드 접근 매핑과 명시적인 테이블·컬럼명을 사용한다. `BIGINT` 식별자는 `Long`, 가입 중 비어 있을 수 있는 `SMALLINT` 출생 연도는 `Short`, `TIMESTAMPTZ`는 `Instant`로 매핑한다.
- enum은 `EnumType.STRING`으로 저장한다. 순서 번호를 저장하는 `ORDINAL`은 사용하지 않는다.
- 공개 setter를 일괄 제공하지 않는다. 상태 변경이 필요한 기능을 구현할 때 업무 의미가 있는 메서드와 검증을 추가한다. 아직 구현하지 않은 가입 완료·탈퇴 처리 메서드를 먼저 만들지 않는다.
- 생성·수정 시각이 모두 필요한 엔티티는 `BaseTimeEntity`를 상속하고 JPA Auditing으로 기록한다. 벌크 쓰기는 해당 쿼리에서 필요한 시각을 관리한다.
- 현재 사용하지 않는 양방향 연관관계나 전체 도메인 객체 그래프는 추가하지 않는다. 연관관계가 필요하면 조회 목적과 소유자를 먼저 정하고 to-one 관계도 지연 로딩을 명시한다.
- `CascadeType.ALL`, `REMOVE`, `orphanRemoval`은 삭제·보존 정책을 확인한 관계에만 적용한다. 회원·채팅·신고 증거를 일괄 연쇄 삭제하지 않는다.
- 읽기 전용 Service에는 `@Transactional(readOnly = true)`, 변경 Service에는 `@Transactional`을 사용한다. 변경 감지와 지연 로딩은 트랜잭션 안에서 처리한다.
- `open-in-view: false`로 설정한다. 응답에 필요한 데이터는 Service의 트랜잭션 안에서 준비한다.
- 잠금, PostgreSQL 전용 기능 등 직접 SQL이 필요한 경우에는 Repository에 두고 이유를 설명한다. 외부 API 호출을 긴 DB 잠금 안에 포함하지 않도록 트랜잭션 범위를 검토한다.

## 공통 시간 엔티티와 JPA Auditing

COMMON-003 · [이슈 #16](https://github.com/team-domeet/domeet-backend/issues/16)

- `global/entity/BaseTimeEntity`는 `@MappedSuperclass`로 `createdAt`·`updatedAt` 매핑과 조회 메서드를 제공한다. 자체 테이블은 생성하지 않으며, 상속한 각 엔티티의 테이블에 두 컬럼이 필요하다.
- `@CreatedDate`·`@LastModifiedDate`와 `AuditingEntityListener`가 JPA 저장 시 두 시각을 기록하고 실제 변경 시 수정 시각을 갱신한다. 조회나 변경 없는 flush만으로는 갱신하지 않는다. 시각은 영속성 콜백 실행 시점을 기준으로 하며 커밋 완료 시각을 보장하지 않는다.
- 생성 시각 컬럼에는 `updatable = false`를 사용한다. 외부 입력이나 공개 setter로 생성·수정 시각을 직접 지정하지 않는다.
- `global/config/JpaAuditingConfig`에서 `@EnableJpaAuditing`을 활성화한다. 시각만 기록하므로 사용자 추적용 `AuditorAware`는 추가하지 않는다.
- Java 타입은 `Instant`, PostgreSQL 타입은 `TIMESTAMPTZ`, 컬럼명은 기존 `created_at`·`updated_at`을 유지한다. API에서 시각을 제공할 때도 명시적인 응답 DTO로 변환한다.

```java
@Entity
@Table(name = "users")
public class User extends BaseTimeEntity {
	// 회원 고유 필드와 생성·변경 메서드를 둔다.
}
```

```java
User user = userRepository.saveAndFlush(User.createPending());
Instant createdAt = user.getCreatedAt();
Instant updatedAt = user.getUpdatedAt();
```

| 테이블에 필요한 시각 | 적용 기준 |
| --- | --- |
| 생성·수정 시각 모두 필요 | 확정 스키마의 두 컬럼을 확인하고 `BaseTimeEntity` 상속. 현재 `users`가 해당 |
| 생성 시각만 필요 | 생성 시각만 매핑. 사용하지 않는 수정 컬럼을 상속 편의 때문에 추가하지 않음 |
| 연결·만료·확인 등 업무 시각 | `linked_at`·`expires_at`·`confirmed_at` 등 도메인 의미와 기록 시점을 유지 |
| 삭제 시각 필요 | 대상 도메인의 삭제·복구·보관 정책을 확정한 뒤 `deleted_at` 등 별도 매핑 검토 |

`deleted_at`을 모든 테이블의 공통 부모에 넣거나 삭제를 일괄 소프트 삭제로 전환하지 않는다. 삭제 시각 필드만으로 조회 제외·접근 차단·복구가 구현되지는 않는다. 회원 탈퇴 시 비식별화, 채팅 종료 시 접근 차단, 신고 증거 독립 보존은 각 서비스의 확정 정책대로 처리한다.

네이티브 SQL·JPQL 벌크 수정은 엔티티 Auditing을 거치지 않는다. 필요한 경우 쿼리에서 `updated_at`을 함께 갱신하고, 같은 트랜잭션의 JPA 영속성 컨텍스트와 상태를 맞춘다. 본인인증 확인은 DB 시각과 조건부 갱신을 사용한다. 사용자 생성은 JPA Auditing을 적용한다.

기존 `users`의 두 컬럼을 부모 클래스로 옮기는 이번 변경에는 새 Flyway 마이그레이션이 필요하지 않다. 이후 다른 테이블에 시각 컬럼이 필요하면 승인된 설계와 기존 행의 초기값을 확인한 뒤 새 마이그레이션으로 반영한다. [Spring Data JPA Auditing](https://docs.spring.io/spring-data/jpa/reference/auditing.html)

## 인증 영속화와 외부 연동

- `User`·`SocialAccount`·`SignupProgress`·`IdentityVerification`은 기존 V1~V3의 네 테이블을 매핑한다. 새 테이블이나 컬럼은 추가하지 않는다. `IdentityVerification`은 현재 가입 테스트 시도 테이블이며 정식 본인인증 완료 모델을 새로 정의한 것이 아니다.
- 애플리케이션은 JPA Repository로 DB에 접근한다. 일반 조회·저장은 JPQL·JpaRepository를 사용하고 Service에 SQL·JdbcClient를 두지 않는다. 테스트의 JDBC는 독립적인 데이터 준비·검증에 사용한다.
- 같은 Google 계정의 동시 가입은 사용자 행 생성 전부터 PostgreSQL advisory transaction lock으로 직렬화한다. 단순 행 잠금으로 대체하지 않는다. 가입 저장 중 실패하면 사용자·소셜 연결·진행 정보가 함께 롤백된다.
- 가입 진행의 JSONB 구조, 필수 약관 버전, 재시도 시 동의 시각 보존과 30일 만료 기준은 유지한다. 공통 DatabaseClock의 DB 기준 시각으로 만료를 계산하고 기존 JSONB는 Map으로 매핑한다. service·privacy 키 이름은 약관 검증 결과에서 전달받으며 가입 엔티티·Repository에 별도 필수 약관 목록을 정의하지 않는다.
- 본인인증 시작은 Service의 @Transactional 쓰기 트랜잭션에서 SignupProgressRepository가 사용자·계정·가입 진행을 잠그고 현재 자격·가입 토큰 만료를 확인한 뒤 엔티티를 저장한다. SignupProgress.canVerifyIdentity가 SignupStep.IDENTITY_VERIFICATION과 만료를 확인한다. 현재 구현된 단계만 enum에 정의하고 후속 단계는 기능 구현 시 추가한다. 시도 만료는 가입 토큰 만료와 15분 중 빠른 시각이다.
- 본인인증 확인은 조회 → 트랜잭션 밖 포트원 호출 → 조건부 갱신 순서다. 갱신은 Service의 TransactionTemplate으로 짧게 묶는다. Repository에 별도 읽기 전용 트랜잭션이나 갱신 트랜잭션 범위를 정의하지 않는다. 갱신에서 소유권·회원 상태·가입 단계·만료를 재검사하며, 동시 확인에서 먼저 저장된 결과를 재사용한다.
- PostgreSQL 전용 잠금·DB 시각·원자적 조건부 갱신에 필요한 네이티브 쿼리는 JPA Repository에 둔다. 벌크 갱신은 미반영 변경을 flush하고 컨텍스트를 정리한 뒤 재조회한다. 모든 저장에 saveAndFlush·clear를 일괄 적용하지 않는다.
- 외부 연동을 포함하는 AuthService·본인인증 confirm 전체에 클래스 단위 트랜잭션을 걸지 않는다. 읽기 전용 DB 서비스는 `@Transactional(readOnly = true)`, 쓰기는 필요한 메서드에 `@Transactional`을 적용한다.

## Flyway와 스키마 변경

```yaml
spring:
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
```

```mermaid
flowchart LR
    A["ERD 변경 검토·합의"] --> B["새 버전의 Flyway SQL"]
    B --> C["PostgreSQL 스키마 반영"]
    C --> D["Hibernate 엔티티 매핑 검증"]
```

- 테이블·컬럼·인덱스·제약조건의 생성과 변경은 Flyway가 담당한다. Hibernate의 `update`, `create`, `create-drop`으로 로컬·테스트·운영 스키마를 따로 만들지 않는다.
- 엔티티 추가만으로 DB 구조가 바뀌지는 않는다. 기존 테이블에 맞는 엔티티를 추가할 때는 불필요한 마이그레이션을 만들지 않는다.
- 변경이 필요하면 기능 명세와 확정 ERD를 대조하고 팀 합의를 거쳐 스키마 문서와 새 SQL을 함께 변경한다.
- 파일명은 `V<버전>__<설명>.sql`이다. 버전 번호는 PR 병합 전에 다른 작업자와 조율한다.
- 이미 적용한 SQL은 수정·삭제하지 않는다. 되돌리기도 검토한 후속 마이그레이션으로 작성한다. 이력 테이블을 수동 삭제하거나 `repair`, `clean`으로 검증 오류를 우회하지 않는다.
- `validate`는 엔티티 매핑을 검사하며, UNIQUE·CHECK·부분 인덱스·삭제 정책 전체를 검증하는 도구는 아니다. 이 제약들은 실제 PostgreSQL에서 별도로 확인한다.
- 현재 대조 결과와 보류 사항은 [회원 스키마 대조](database/user-schema.md)를 따른다.

## 검증과 리뷰

- 테스트는 대응하는 `src/test/java` 패키지에 작성한다. 상태 전이·권한 거절·만료·중복 및 동시 요청을 변경했다면 해당 동작을 검증한다.
- JPA 매핑·트랜잭션·PostgreSQL 제약은 실제 PostgreSQL에서 확인한다. 공유 개발 데이터와 분리된 테스트 DB를 사용한다.
- 기존 DB에 새 코드를 적용하는 경우와, 빈 DB에 마이그레이션을 처음부터 적용하는 경우를 확인한다.
- 설정 변경에는 `BackendApplicationTests`, 회원 영속화에는 `UserRepositoryPostgresTests`, auth와 공존하는 변경에는 기존 auth 통합 테스트를 실행한다.
- 비밀번호는 환경변수나 Git에서 제외한 로컬 설정으로 전달한다. 테스트 로그와 커밋에도 비밀값을 남기지 않는다.
- 커밋은 검증 가능한 목적 단위로 나누고 `docs: 개발 기준 문서화`처럼 유형 뒤에 한국어 변경 내용을 적는다.
- PR은 기존 저장소처럼 변경 사항·실제 검증 결과·리뷰 요청 사항과 `Closes #이슈번호`를 작성한다. 구조 변경에는 현재·변경 후 비교 그림을 덧붙인다.

## 기준 문서

- [백엔드 개발 협업 규칙](https://app.notion.com/p/419f7bfe3aab81048938c5b187f2bc2a)
- [테이블 상세 명세](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)
- [Spring Boot DB 초기화](https://docs.spring.io/spring-boot/how-to/data-initialization.html)


### Repository 책임과 DB 시각

- SignupProgressRepository는 SignupProgress만 반환한다. 본인인증 시도의 조회·조건부 갱신은 IdentityVerificationRepository가 담당한다. 소유권·현재 자격을 원자적으로 확인하는 JOIN은 이 갱신의 정합성 조건으로 유지한다.
- SQL의 소셜 제공자는 파라미터로 받는다. 현재 가입 토큰과 공개 가입 흐름은 검증된 Google 계정에 한정되므로 해당 Service는 SocialProvider.GOOGLE을 전달한다. 이 정리로 카카오·Apple API가 활성화되지는 않는다.
- 트랜잭션은 Service에서 조합한다. SignupService가 엔티티 생성·저장과 전체 롤백을 맡고 Repository에 생성·검증 흐름을 넣지 않는다. 본인인증 시작은 잠금과 저장을 한 트랜잭션으로, 확인은 외부 조회 후 원자적 저장 구간만 TransactionTemplate으로 묶는다.
- DatabaseClock은 JPA를 이용해 PostgreSQL의 트랜잭션 시작 시각과 현재 문장 시작 시각을 제공한다. 가입 30일 보관 계산에는 transactionTime, 본인인증 만료 경계에는 statementTime을 사용한다. 기존 시간 의미를 유지하고 각 Repository의 중복 시각 쿼리를 제거한다.
