# 사용자 스키마 대조

COMMON-001 · [이슈 #13](https://github.com/team-domeet/domeet-backend/issues/13)

확정된 논리 ERD와 현재 V1~V3 마이그레이션을 대조한다. 논리 ERD의 MVP 40개 테이블은 전체 구현 범위이며, 현재 마이그레이션은 회원·가입 관련 4개 테이블을 생성한다. 포트원 테스트 시도 테이블은 40개 목록과 별도로 상세 명세에 추가되어 있다.

## 현재 구현 범위

| 테이블 | 마이그레이션 | 대조 결과 | 현재 접근 방식 |
| --- | --- | --- | --- |
| `users` | V1 | 7개 컬럼·회원 상태가 논리 설계와 일치 | User·UserRepository JPA 생성·조회 |
| `social_accounts` | V1 | 회원 FK, 제공자 계정 및 회원·제공자 UNIQUE 일치 | SocialAccount·SocialAccountRepository JPA |
| `signup_progress` | V2 | 회원 PK/FK, JSONB 초안·진행·만료 시각 일치 | SignupProgress·SignupProgressRepository JPA·JSONB 매핑 |
| `signup_identity_verification_attempts` | V3 | 가입 진행 FK, 인증 시도 UUID·시각·제공 여부 일치 | IdentityVerification·IdentityVerificationRepository JPA·조건부 갱신 |

사용자 생성은 domain/user의 UserService·UserRepository가 담당한다. 소셜 계정·가입 진행·본인인증 시도도 auth의 JPA 엔티티와 Repository로 접근한다. 가입 단계는 기존 VARCHAR(30)을 SignupStep으로 매핑한다. Service에 JDBC·SQL을 두지 않으며 PostgreSQL 전용 잠금·시각·조건부 갱신은 Repository의 네이티브 쿼리로 처리한다.

COMMON-005는 Java 패키지·책임·DTO와 JPA 영속화를 정비한다. 초안 약관 목록 조회·검증은 terms, 가입 흐름은 auth가 맡는다. 조회 API는 DB를 변경하거나 회원을 생성하지 않는다. 기존 동의 JSON과 30일 만료 기준은 유지하고 정식 약관·동의 이력 테이블이나 새 DDL은 추가하지 않는다.

## users 매핑

| DB 컬럼 | SQL 타입 | Java 필드 | Java 타입 | 기준 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT IDENTITY | `id` | `Long` | DB가 생성 |
| `status` | VARCHAR(20), NOT NULL | `status` | `UserStatus` | `PENDING` / `ACTIVE` / `WITHDRAWN`, 문자열 저장 |
| `birth_year` | SMALLINT, NULL 허용 | `birthYear` | `Short` | 가입 중 비어 있을 수 있음 |
| `verified_identity_key` | VARCHAR(255), NULL 허용 | `verifiedIdentityKey` | `String` | 본인확인 식별값; API에 직접 노출하지 않음 |
| `verified_at` | TIMESTAMPTZ, NULL 허용 | `verifiedAt` | `Instant` | 본인확인 시각 |
| `created_at` | TIMESTAMPTZ, NOT NULL | `createdAt` | `Instant` | `BaseTimeEntity`에서 상속, JPA Auditing으로 최초 기록. JDBC 기본값 유지 |
| `updated_at` | TIMESTAMPTZ, NOT NULL | `updatedAt` | `Instant` | `BaseTimeEntity`에서 상속, JPA Auditing으로 생성·변경 시 기록. JDBC는 SQL이 관리 |

기존 `users` 구조에 맞는 매핑을 추가했으므로 COMMON-001에서 새로운 DDL은 필요하지 않다. V1~V3의 내용과 체크섬을 유지한다. 회원 제재 상태는 `users.status`에 임의 추가하지 않고 별도 `user_sanctions` 설계를 따른다.

COMMON-003의 공통 시간 엔티티 전환도 Java 매핑만 변경한다. `BaseTimeEntity` 전용 테이블이나 새 컬럼은 추가하지 않는다. `social_accounts`의 연결 시각, `signup_progress`의 수정·만료 시각, 본인인증 시도의 생성·만료·확인 시각은 기존 업무 의미를 유지한다. `deleted_at` 추가와 회원 삭제 방식 변경은 포함하지 않는다. [공통 시간 엔티티 적용 기준](../backend-conventions.md#공통-시간-엔티티와-jpa-auditing)

## 로그인 세션

V6의 `user_sessions`는 사용자 FK, 세션 UUID, Refresh Token의 SHA-256 해시와 생성·활동·만료·폐기 시각을 보관한다.
로그인에서는 생성 시각을 최초 활동 시각으로 기록하고 30일 후로 초기 만료를 설정한다. 갱신은 회원과 세션을 잠근 뒤 같은 세션 행의 해시·활동·만료 시각을 교체한다. 현재 기기 로그아웃은 동일한 잠금 순서로 대상 세션의 `revoked_at`을 최초 한 번 기록한다.

## 후속 구현 전에 조율할 사항

- PROFILE-002·003 V51은 user_profiles에 age_public, gender_public을 추가한다. 기존 회원과 신규 회원 모두 각 열은 BOOLEAN NOT NULL DEFAULT FALSE다. 가입 시 동의나 기존 성별 입력으로 공개 설정을 변경하지 않는다. 연 나이는 한국 시간 기준 올해에서 users.birth_year를 빼서 계산한다. 리더는 groups.leader_user_id로 판정한다.
- V5에서 `user_profiles`, `user_interests`, `interests`, `regions`를 추가한다. 가입 프로필 초안은 `signup_progress.draft_data`에 저장하고, 가입 완료 트랜잭션은 프로필·관심사를 저장한 뒤 사용자를 활성화하고 초안을 제거한다. V46은 가입 화면에서 사용하는 관심사 16개(ID 30001~30016)를 기본 등록하며 기존 ID의 설정은 보존한다. 지역 마스터 데이터는 별도로 공급한다.
- 가입 미완료 정보의 만료 기준은 기능·기술 명세의 **마지막 진행 시점부터 30일**과 테이블 상세의 **최초 진행 시점부터 30일** 문구가 다르다. 현재 auth 동작을 바꾸기 전에 정책을 확인한다.
- V4는 `users.verified_identity_key`에 UNIQUE 제약을 추가한다. 통과 시 출생 연도와 CI HMAC을 기록한다. 같은 CI의 새 검증에서 만료된 PENDING 예약을 발견하면 기존 식별값과 인증 기록 필드를 비워 예약을 해제한다. 탈퇴에 따른 식별값 처리는 탈퇴 설계에서 정한다.

## 회원 탈퇴

- 탈퇴 트랜잭션은 회원 행을 잠그고 그룹·채팅 접근을 종료한 뒤 사용자 상태를 `WITHDRAWN`으로 변경한다. 소셜 연결, 세션, 가입·본인확인 정보, 미완료 이의제기 본인확인 시도, 프로필 및 개인 투표 기록을 삭제한다. 세션에 종속된 푸시 토큰과 소셜 연결 인증 시도도 연쇄 삭제한다.
- 공동 채팅의 메시지와 운영 증거는 보관 정책을 따른다. 공동 메시지 응답에는 탈퇴한 작성자의 회원 ID를 반환하지 않는다. 참조 무결성에 필요한 최소 사용자 행은 유지한다.
- V38의 `profile_photo_cleanup_pending`은 탈퇴 트랜잭션이 커밋된 회원의 사진 폴더 삭제를 예약한다. 삭제에 실패한 건은 다시 시도한다.

## 기기 푸시 등록

- V39의 `user_push_tokens`는 기기 토큰을 회원과 로그인 세션에 연결한다. 동일 토큰은 한 행에서 소유 세션을 갱신하며 세션당 활성 등록은 하나다.
- 복합 FK는 토큰의 회원과 세션의 회원이 일치하게 하고, 탈퇴로 세션을 삭제하면 연결된 토큰도 삭제한다.
- 현재 기기 로그아웃은 해당 세션, 모든 기기 로그아웃은 해당 회원의 등록을 비활성화한다.
- 발송 대상은 활성 등록과 만료·폐기되지 않은 로그인 세션을 함께 확인해야 한다.

## 검증 방법

1. 기존 V1~V3가 적용된 별도 PostgreSQL 테스트 DB에서 엔티티를 추가한 코드가 `ddl-auto=validate`로 시작하는지 확인한다.
2. 빈 PostgreSQL 테스트 DB에 V1~V3를 처음부터 적용하고 컨텍스트·회원 Repository·기존 auth 테스트를 실행한다.
3. JDBC가 저장한 모든 회원 상태와 NULL·본인확인·시간 컬럼을 JPA로 조회한다.
4. JPA로 저장한 회원과 소셜 계정·가입 진행을 auth에서 조회하고, 실패 시 JPA 트랜잭션 전체가 롤백되는지 확인한다.
5. 스키마 이력에 V1~V3만 남아 있고 기존 마이그레이션 파일이 변경되지 않았는지 확인한다.
6. 가입 마지막 저장 실패 시 사용자 생성·소셜 연결·가입 진행이 함께 롤백되는지 확인한다.
7. 본인인증 동시 확인·외부 조회 중 만료·회원 상태 변경을 실제 PostgreSQL에서 검증하고, 외부 호출 시 DB 트랜잭션이 열리지 않았는지 확인한다.
8. JPA 변경 감지 시 생성 시각이 보존되고 수정 시각만 갱신되는지, 조회만 하거나 JPQL 벌크 수정 시 Auditing이 호출되지 않는지 확인한다.

테스트 결과는 검증한 커밋과 실행 환경을 함께 PR에 기록한다. 실제 개발 DB의 데이터나 인증 정보는 문서에 복사하지 않는다.

## 참조

- [테이블 상세 명세](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)
- [ERD 최종 검수](https://app.notion.com/p/416f7bfe3aab81e1b2cee73488614daa)
- [DB 제약 및 보관 정책](https://app.notion.com/p/416f7bfe3aab8104a6a3efd6baced2db)
- [코드 작성 및 영속화 기준](../backend-conventions.md)
