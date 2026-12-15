# ADMIN-002 운영자 신고 조회

[기술 설계](https://app.notion.com/p/414f7bfe3aab81b580f4f4e9be6aa3ff) · [ERD](https://app.notion.com/p/416f7bfe3aab811f85fcd50d790cdb53)

모든 요청은 로그인 액세스 토큰과 활성 `admin_accounts` 계정이 필요하다. 지원 역할은 `ADMIN`, `SUPER_ADMIN`이다. 토큰이 없거나 유효하지 않으면 401, 활성 운영자 계정이 없으면 403을 반환한다. 성공 응답에는 `Cache-Control: no-store`를 설정한다.

| GET 경로 | 응답 |
| --- | --- |
| `/api/v1/admin/reports` | 신고 ID 내림차순으로 최대 20개를 반환한다. `nextBeforeId`가 있으면 다음 요청의 `beforeId`에 전달한다. |
| `/api/v1/admin/reports/{reportId}` | 신고 요약과 상세 설명, 유효한 채팅 증거를 순서대로 반환한다. 증거가 모두 만료되면 빈 목록을 반환한다. |
| `/api/v1/admin/reports/{reportId}/evidence/{evidenceId}/images/{position}` | 해당 신고의 유효한 증거 사진을 JPEG로 반환한다. `position`은 1부터 시작한다. |

조회할 수 없는 신고·증거는 404를 반환한다. 증거 만료는 DB 시각과 비교하며, 연장된 증거가 남아 있으면 해당 신고도 열람할 수 있다. 사진은 접수 당시 저장한 증거 사본에서 읽는다.

Flyway V30은 `admin_accounts`와 `admin_audit_logs`를 추가한다. 일반 회원에게 운영자 권한이 자동 부여되지 않는다. 상세와 사진 조회에 성공하면 운영자 ID, 신고 ID, 시각을 같은 트랜잭션에서 기록한다. 사진 조회는 증거 ID와 사진 위치도 기록한다. 감사 로그는 신고 ID로 추적하며 신고 데이터 정리와 별개로 남는다.

## 검토와 신고자 상태

| 경로 | 계약 |
| --- | --- |
| `POST /api/v1/admin/reports/{reportId}/reviews` | `RECEIVED`를 `REVIEWING`으로 전환하고 검토를 시작한 운영자를 담당자로 저장한다. 성공 시 204. |
| `POST /api/v1/admin/reports/{reportId}/no-action-resolutions` | `REVIEWING`을 `COMPLETED`로 전환하고 `NO_ACTION`과 처리 시간을 기록한다. 성공 시 204. |
| `GET /api/v1/users/me/reports/{reportId}` | 신고자 본인에게 `reportId`와 `status`만 반환한다. 다른 사용자의 신고와 1년이 지난 신고는 404. |
| `POST /api/v1/admin/reports/{reportId}/evidence-retention-extensions` | `basis` (`LEGAL_OBLIGATION` 또는 `ONGOING_DISPUTE`), `reason`, ISO 8601 `expiresAt`을 받는다. 성공하면 `extendedEvidenceCount`를 반환한다. |

잘못된 상태 전이는 409를 반환한다. 증거 보존 연장은 DB 시각에서 유효하고 요청 시각보다 먼저 만료될 증거에 적용한다. 연장 가능한 증거가 없으면 409를 반환한다. 보존 근거와 새 만료 시각, 연장된 증거 수는 감사 이력에 기록한다.

Flyway V31은 검토를 시작한 운영자와 처리 결과·시각을 `reports`에 추가한다. 운영자 상세 응답의 `assignedAdminId`, `resolution`, `resolvedAt`에서 확인할 수 있다.

## 사용자·그룹 신고 접수

- `POST /api/v1/users/{targetId}/reports`는 활성 사용자 프로필, `POST /api/v1/groups/{targetId}/reports`는 활성 그룹을 신고한다.
- 로그인 액세스 토큰과 `reason`이 필요하다. `description`은 선택이다. 성공하면 201과 `reportId`, `RECEIVED` 상태를 반환한다. 미처리 중복은 409다.
- 공개 프로필 필드를 접수 시점에 저장한다. 원본에 사진이 있으면 증거에 사본을 저장한다. 사진을 읽을 수 없으면 503을 반환하고 접수를 롤백한다.
- 운영자 상세의 `profileEvidence`에서 스냅샷을 확인한다. `hasPhoto`가 참이면 기존 증거 사진 경로에 위치 1을 전달한다. 기존 감사·만료·연장 규칙을 적용한다.
