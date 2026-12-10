# ADMIN-003 조사 중 임시 이용 제한

[ADMIN-003 기술 설계](https://app.notion.com/p/414f7bfe3aab8154b28fc77bac127d09)

| 요청 | 응답 |
| --- | --- |
| `POST /api/v1/admin/users/{userId}/temporary-restrictions` | 활성 운영자가 `days`(1~7)와 `reason`으로 시작한다. 201과 제한 ID, 시작·종료 시각을 반환한다. 현재 제한 중이면 409. |
| `POST /api/v1/admin/users/{userId}/temporary-restrictions/{restrictionId}/releases` | 활성 운영자가 `reason`을 제출해 해제한다. 성공 시 204, 대상 또는 유효한 제한이 없으면 404. |
| `GET /api/v1/users/me/temporary-restriction` | 유효한 회원 세션으로 본인의 제한 여부와 시작·종료 시각을 확인한다. |

일반 회원 API에서 활성 제한이 조회되면 403 `ACCOUNT_TEMPORARILY_RESTRICTED`를 반환한다. 안내 조회와 로그인·세션 갱신은 유지된다. 제한은 DB 시각이 종료 시각에 도달하는 즉시 접근 판정에서 해제되고, 만료 작업이 상태와 해제 시각을 기록한다. 운영자의 시작과 수동 해제는 감사 로그를 남긴다.

임시 제한을 시작하면 진행 중인 투표에서 대상 회원의 자격을 제외하고 그룹별 찬성 기준을 재계산한다. 기존 선택은 투표 종료 정책에 따라 보관하며, 집계와 변경은 차단한다. 제한 중 시작한 투표에도 자격이 부여되지 않는다. 해제 후 새 투표부터 자격을 다시 판정한다.

그룹장 임시 승계를 연결한 뒤 이 API를 배포한다.
