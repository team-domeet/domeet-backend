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
