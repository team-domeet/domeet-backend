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
- 본인인증은 포트원 V2 채널 설정이 필요하다. `PORTONE_IDENTITY_VERIFICATION_CHANNEL_TYPE`은 기본 TEST이며 운영 채널에서는 LIVE로 설정한다. 약관 API는 `DOMEET_DRAFT_TERMS_ENABLED=true`에서만 개발용 초안 목록 조회·동의를 처리한다.

## 구현 문서와 계약 초안

미완료 가입은 마지막으로 저장한 가입 단계로부터 30일 후 만료된다. 만료 계정의 진행 데이터·본인확인 시도·임시 사진은 정리하며, 같은 소셜 계정으로 다시 인증하면 약관 단계부터 진행할 수 있다. 활성 계정에는 이 정리를 적용하지 않는다.

운영자 신고 조회·검토, 증거 보존 연장 및 신고자 상태 조회는 [ADMIN-001/002/003 신고 API](admin-report-read.md)를 참고한다.

임시 이용 제한 API는 [ADMIN-003 임시 이용 제한](temporary-restrictions.md)을 참고한다.

자동 생성 문서는 실제 Controller가 구현한 `/api/v1/**` 요청만 표시한다. 별도 YAML은 기능별 계약 검토용이며 Swagger UI에 병합하지 않는다.

| API | 현재 구현 범위 |
| --- | --- |
| `POST /api/v1/groups` | 그룹·최초 가입·관심사와 그룹 채팅방·최초 참여 기록 실제 저장. 활성 회원 프로필·제재·사진 소유권 검증 |
| `POST /api/v1/groups/photos` | 그룹 사진 업로드 및 소유 사진 키 발급 |
| `GET /api/v1/groups/{groupId}/photo` | 인증된 활성 회원의 현재 활성 그룹 사진 조회 |
| `GET /api/v1/groups/{groupId}` | 활성 회원의 활성 그룹 상세 조회. 비멤버도 조회 가능하며 해체 그룹은 동일 404. 멤버는 닉네임·사진 키만 반환 |
| `GET /api/v1/groups/{targetGroupId}/match-status` | 현재 선택 그룹과 대상 그룹의 NONE·VOTING·MATCHED·COOLDOWN 상태, 진행 요청 ID와 재신청 가능 시각. 선택 그룹 없음·같은 그룹·차단은 NONE. [계약 초안](match-pair-status.yaml) |
| `POST /api/v1/groups/{targetGroupId}/match-requests` | MATCH-001 자격 검증 후 매칭 요청·양측 투표 그룹·자격 스냅샷 생성. MY-001에 저장된 현재 그룹을 사용하며, 미선택·유효하지 않은 경우 충돌 처리 |
| `POST /api/v1/match-requests/{matchRequestId}/votes` | MATCH-002 고정 자격 회원의 APPROVE/REJECT 저장, MATCH-003 진행 중 요청에서 마지막 선택 변경, MATCH-006 양측 각각 `ceil(n / 2)` 찬성 시 성공·투표 잠금 및 MATCH-007 공식 채팅방·성공 이벤트 생성. 자격 변경 후 기준 재판정. 제출 응답에는 선택값을 포함하지 않는 제안 계약 |
| `GET /api/v1/chat-rooms` | CHAT-001 그룹·공식 채팅 목록. `roomType`으로 구분하고 공식 방은 `matchRequestId`를 반환 |
| `GET /api/v1/match-requests/{matchRequestId}/vote-status` | MATCH-004 참여 그룹 활성 회원에게 양쪽 그룹 합계와 본인의 유효한 투표 선택을 제공하고 MATCH-005 DB 시각 기준 잔여 초를 반환. 타인의 개별 선택은 제외한 제안 계약 |
| `GET /api/v1/users/me/match-votes` | MY-004 본인이 제출한 완료 투표를 최근 종료 순으로 20개 커서 조회. 제안 계약이며 보존 기간은 변경하지 않음 |
| `GET /api/v1/users/me/active-match-votes` | MY-001 현재 소속 그룹의 진행 중 투표 요약. 미투표 우선 및 종료 임박순. 모바일 연동 제안 계약 |
| `GET /api/v1/users/me/groups` | MY-001 본인의 활성 그룹과 계정 단위 현재 선택을 반환. 최초 조회 또는 선택 만료 시 최근 가입 그룹을 기본 선택. 원본 API 명세 미확인으로 제안 계약 |
| `PUT /api/v1/users/me/groups/selected` | MY-001 본인의 활성 소속 그룹을 계정 단위로 선택. 원본 API 명세 미확인으로 제안 계약 |
| `PUT /api/v1/users/me/favorite-groups/{groupId}` | 현재 사용자의 그룹 관심 등록. 멱등, 사용자당 최대 100개 |
| `DELETE /api/v1/users/me/favorite-groups/{groupId}` | 현재 사용자의 그룹 관심 해제. 멱등 |
| `GET /api/v1/users/me/favorite-groups` | MY-003 본인의 활성 관심 그룹을 최근 등록 순으로 20개 커서 조회. 원본 API 명세 미확인으로 제안 계약 |
| `GET /api/v1/users/me/recent-groups` | DISCOVER-001 본인의 최근 30일 조회 기록 최대 30개 조회. 제안 계약 |
| `DELETE /api/v1/users/me/recent-groups/{groupId}` | DISCOVER-001 본인의 최근 조회 기록 개별 삭제. 제안 계약, 멱등 |
| `GET /api/v1/notifications/unread-status` | 미만료 본인 알림 중 미확인 항목 존재 여부 조회 (`hasUnread`) |
| `PUT /api/v1/admin/groups/{groupId}/discovery-visibility` | [운영자 홈 숨김·복원](admin-console.yaml) |
| `GET /api/v1/groups` | DISCOVER-001·002 홈 그룹 카드 20개 커서 조회. 공개 활성 그룹만 목록·전국 그룹명·활성 관심사명 통합검색 결과에 포함. 조회자와 어느 방향이든 차단 관계인 현재 멤버가 있는 그룹은 제외 |
| `/api/v1/users/me/blocks/**` | [회원 차단](user-blocks.yaml) 등록·해제·목록. 매칭 신청과 채팅 조회에도 반영. 제안 계약 |
| `GET /api/v1/users/me/discover-filter` | 계정별 마지막 적용 필터 조회 |
| `PUT /api/v1/users/me/discover-filter` | 지역·성별·평균 연령·관심사 필터 저장 |
| `GET /api/v1/users/me/discover-filter-options` | 활성 행정구역 계층 및 관심사 조회 |
| `PUT /api/v1/groups/{groupId}` | GROUP-006 정식·임시 그룹장 정보 수정 및 투표 참여자 알림 |
| `GET /api/v1/groups/{groupId}/management` | 소속 멤버의 수정·초대 권한 및 정식 그룹장 위임 후보 |
| `DELETE /api/v1/groups/{groupId}/members/me` | GROUP-007 일반 탈퇴·위임 및 GROUP-008 마지막 멤버 탈퇴 시 자동 해체 |
| `/api/v1/groups/{groupId}/leadership-delegations/**` | 그룹장 위임 생성·대상 조회·수락·거절. 제안 API 계약으로 명세와 구현을 동기화 |
| `POST /api/v1/groups/{groupId}/invitations` | 정식 또는 임시 그룹장의 7일 일회용 링크 발급. 32-byte base64url 토큰은 한 번만 반환하고 DB에는 SHA-256 해시만 저장 |
| `GET /api/v1/group-invitations/{token}` | 로그인 전 공개 미리보기. 그룹 기본 정보만 반환하고 가입·정원 예약은 하지 않음 |
| `POST /api/v1/group-invitations/{token}/accept` | 명시적 가입 수락. 최대 6명·회원당 활성 그룹 5개와 이용 자격을 재검증하고 초대 소모·가입 이력을 트랜잭션으로 기록 |
| `GET /api/v1/auth/social-accounts` | AUTH-001 현재 연결 제공자 목록 |
| `POST /api/v1/auth/social-account-link-attempts` | 기존 계정 재인증 nonce 발급 |
| `POST /api/v1/auth/social-account-link-reauthentications` | 기존 계정 검증 및 새 계정 nonce 발급 |
| `POST /api/v1/auth/social-account-links` | 새 소셜 계정 연결 |
| `GET /api/v1/users/me/profile/photo` | PROFILE-001 현재 본인 프로필 사진 |
| `GET /api/v1/groups/{groupId}/member-profile-photos?key=...` | PROFILE-003 현재 공개 구성원 사진 |
| `GET /api/v1/users/profile-options` | AUTH-001·PROFILE-002 활성 읍면동 및 관심사 조회 |
| `GET /api/v1/terms` | 필수 약관 ID·버전·필수 여부·제목·본문 및 draft 여부 |
| `POST /api/v1/auth/social-logins` | 활성 Google 회원의 세션 발급과 신규·가입 중 계정의 가입 진입 및 재개 |
| `POST /api/v1/auth/token-refreshes` | 동일 세션 토큰 갱신 및 리프레시 토큰 교체 |
| `POST /api/v1/auth/logouts` | Access Token을 사용한 현재 세션 폐기 |
| `POST /api/v1/auth/signup/terms-consents` | 필수 약관 동의와 가입 진행 저장 |
| `POST /api/v1/auth/signup/identity-verifications` | 포트원 본인인증 시도 발급 |
| `POST /api/v1/auth/signup/identity-verifications/{id}/confirm` | 포트원 결과 확인. 가입 완료와 세션 발급은 포함하지 않음 |
| `POST /api/v1/auth/signup/profile-photos` | 가입 프로필 사진 업로드 |
| `PUT /api/v1/auth/signup/profile` | 프로필 초안 저장 및 관심사 단계 이동 |
| `POST /api/v1/auth/signup/completions` | 관심사 제출 및 가입 완료. `issueSession=true`인 최초 완료 요청에서 세션 발급, 재제출은 완료 결과 반환 |

- [group-001.yaml](group-001.yaml)은 GROUP-001의 승인·구현 계약이다. 우리 그룹 채팅방·그룹장 최초 참여는 실제 저장한다. 일반 프로필에서 완료된 회원 프로필과 제재·그룹 사진 소유권을 검증한다.
- [group-002.yaml](group-002.yaml)은 GROUP-002 상세 조회의 경로·접근·응답 계약이다. `isFavorite`은 현재 인증 사용자 기준이며 성공 시 사용자별 최근 조회 기록도 갱신한다.
- [discover-003.yaml](discover-003.yaml)은 DISCOVER-003 관심 등록·해제 계약이다. 원본 API 명세에 세부 경로가 없어 `/users/me/favorite-groups/{groupId}`를 제안해 구현했으며 모바일 연동 전에 경로를 함께 확인한다.
- [my-001.yaml](my-001.yaml)은 MY-001 현재 그룹 조회·선택 제안 계약이다. 선택은 계정 단위로 저장하고, 최초 조회와 선택 그룹 이탈 후 최근 활성 그룹을 기본으로 사용한다. 원본 Notion API 명세를 확인할 수 없어 앱 연동 전에 경로·필드를 확인해야 한다.
- [my-001-active-votes.yaml](my-001-active-votes.yaml)은 진행 중 투표 카드 조회와 순서의 제안 계약이다.
- [my-003.yaml](my-003.yaml)은 MY-003 관심 그룹 목록과 커서 페이지네이션 제안 계약이다. 원본 API 명세의 응답·페이지 크기를 확인할 수 없어 모바일 연결 전에 대조해야 한다.
- [my-004.yaml](my-004.yaml)은 MY-004 본인 완료 투표 이력과 cursor 제안 계약이다. 타인의 개별 선택은 제외하며, 90일 정리·개인 투표 보존 기간은 미정 정책으로 구현하지 않았다.
- [match-001.yaml](match-001.yaml)은 MATCH-001 신청과 양측 투표 시작의 제안 계약이다. 세부 경로·응답은 원본 API 명세에 없어 모바일 연동 전에 확인한다. 찬반 입력은 MATCH-002에서 연결한다.
- [match-002.yaml](match-002.yaml)은 MATCH-002 최초 찬반 제출, MATCH-003 진행 중 투표 변경, MATCH-006 양측 그룹별 찬성 기준 성공 판정과 자격 변경 후 기준 재판정의 제안 계약이다. MATCH-008/MY-004 90일 이력 정리는 포함하지 않는다. 계정 정지 상태는 현재 UserStatus에 없어 별도 상태 도입 전까지 투표 제한에 반영할 수 없다.
- [match-004.yaml](match-004.yaml)은 MATCH-004 그룹별 투표 현황 및 MATCH-005 잔여 시간 조회 제안 계약이다. 원본 API 명세에서 경로와 응답을 확인할 수 없어 모바일 연동 전 확인이 필요하며, 응답은 활성 그룹별 최신 이름·소개, 그룹별 합계, 본인의 유효한 선택과 DB 기준 잔여 초를 제공한다.
- [group-discover-001.yaml](group-discover-001.yaml)은 DISCOVER-001·002 홈 목록 계약이다. 전국 그룹명·활성 관심사명 통합검색, 소개·평균 연 나이(소수점 버림)·멤버 사진 키 최대 3개를 제공한다. 필터는 원래 평균으로 판정한다. 공개 활성 그룹만 제공한다. 단일 동 인접은 V47·V49·V50 기준이다. 이웃이 없는 섬은 선택 범위만 제공한다.
- [지역 지도 API](regions.yaml) · DISCOVER-002 활성 지역 계층 및 부분 검색, 단건 GeoJSON, 좌표 역조회. [데이터 출처·갱신](../database/region-map.md) · [모바일 연동](../integration/region-map.md)
- [discover-filter.yaml](discover-filter.yaml)은 DISCOVER-002의 계정별 마지막 적용값 저장 및 활성 선택 목록 계약이다. 전체 연령은 null, 상한 60은 60세 이상을 포함한다. 탈퇴 시 저장 필터가 삭제된다.
- 그룹 상세 조회 시 사용자별 최근 조회 기록을 최대 30개 유지한다. 30일이 지난 기록은 상세 조회와 별개로 매분 최대 500개씩 정리한다.
- [discover-recent-groups.yaml](discover-recent-groups.yaml)은 DISCOVER-001 최근 기록 조회·삭제의 모바일 연동 제안 계약이다.
- [GROUP-006](../openapi/group-006.yaml) 실제 변경이 있을 때 마감 전 진행 투표별로 양측 유효 참여자에게 MATCH_GROUP_UPDATED를 저장한다. 알림함에서 해당 투표로 이동하며 푸시 발송 전 자격·기한을 재검사한다. 표와 마감은 유지한다. 일반 프로필에서 알림 저장 실패 시 수정도 롤백한다.
- [group-007.yaml](group-007.yaml)은 탈퇴·위임·마지막 멤버 해체와 본인 관리 권한 조회 계약이다.
- [group-004.yaml](group-004.yaml)은 초대 발급·공개 미리보기·명시적 수락의 실제 구현 계약이다. 초대 토큰은 URL에서 자격 증명처럼 보호하고 접근 로그에 남기지 않는다. 일반 프로필은 활성 세션·제재 및 완료된 회원 프로필을 검증하고 그룹 가입과 채팅 참여 기록을 저장한다.
- [auth-002.yaml](auth-002.yaml)은 Google·카카오 로그인과 카카오·Apple 로그인 시도 발급 계약을 포함한다. 카카오는 `DOMEET_KAKAO_CLIENT_ID`와 `domeet.auth.social-login-attempts-enabled=true` 설정이 필요하다. Apple 로그인 완료 연동은 후속 작업이다.
- [auth-001.yaml](auth-001.yaml)은 현재 가입 검증 API의 계약이다. 관심사 제출 성공 시 회원을 활성화한다. 세션 발급은 기존 회원의 AUTH-002 로그인에서 수행한다.
- [terms.yaml](terms.yaml)은 COMMON-005에서 추가한 초안 목록 조회 계약이다. 정식 문서 설정 시 본문과 내용 기반 버전을 제공한다. 기존 Notion API 명세의 가입 네 API 경로·응답은 변경하지 않는다.
- API 변경 시 `*Api`·DTO·해당 YAML을 대조한다. 예정 계약을 구현 응답으로 오인하게 표시하지 않는다. HTTP 상태·오류 코드·본문·헤더 변경은 앱과 합의한다.

문서 작성 위치와 예시는 [백엔드 컨벤션](../backend-conventions.md#api-인터페이스와-swagger)을 따른다.

- [chat-001.yaml](chat-001.yaml)은 현재 참여 중인 우리 그룹 채팅방의 목록 조회 계약이다.

- [chat-002.yaml](chat-002.yaml)은 우리 그룹 채팅방의 텍스트 전송과 동일 요청 재시도 계약이다.
- [chat-002-photos.yaml](chat-002-photos.yaml)은 사진 전송·재시도와 권한 기반 다운로드 계약이다.

- [chat-003.yaml](chat-003.yaml)은 우리 그룹 채팅방의 이전 텍스트 메시지 조회 계약이다.
- [chat-004.yaml](chat-004.yaml)은 우리 그룹 및 공식 매칭 채팅방의 텍스트 메시지 검색과 원문 조회 계약이다.
- [chat-005.yaml](chat-005.yaml)은 공식 매칭 채팅방 퇴장, 재초대 대상 조회, 재초대 및 방 종료 계약이다.
- [notify-003.yaml](notify-003.yaml)은 매칭 신청·투표 시작 및 성공·실패·만료 알림과 본인 알림 조회·읽음 처리 계약이다.

- [chat-read-position.yaml](chat-read-position.yaml)은 현재 참여 중인 우리 그룹 채팅방의 읽음 위치 갱신 계약이다.
- [chat-view-presence.yaml](chat-view-presence.yaml)은 기기별 열람 상태 갱신과 해제 계약이다.
- [notify-005.yaml](notify-005.yaml)은 계정 전체 푸시 수신 설정과 채팅방별 음소거 계약이다.
- [admin-console.yaml](admin-console.yaml)은 운영자 권한, 회원 제재 이력 및 이의제기의 상세 조회 계약이다.

- [profile-001.yaml](profile-001.yaml)은 가입을 완료한 회원의 본인 프로필 조회 계약이다.
- [profile-002.yaml](profile-002.yaml)은 본인 프로필 수정 화면의 초기값 조회, 사진 업로드, 저장 및 나이·성별 공개 설정 계약이다.
- [profile-003.yaml](profile-003.yaml)은 그룹 화면에 표시할 구성원 공개 프로필 조회 계약이다.
- [auth-005.yaml](auth-005.yaml)은 본인 계정 탈퇴와 세션 폐기 계약이다.
- [notify-004-push-token.yaml](notify-004-push-token.yaml)은 현재 로그인 세션의 기기 푸시 토큰 등록·해제 계약이다.

## 오류 응답

`global/exception`의 `ErrorCode`, `CustomException`, `ErrorResponse`, `GlobalExceptionHandler`를 모든 도메인이 공통으로 사용한다. 오류 응답은 `code`·`message` 두 필드로 통일한다.

- 업무 오류: enum 이름과 사용자 안내 메시지. 예: `SIGNUP_STATE_CONFLICT` / `현재 가입 단계에서 처리할 수 없습니다.` 본인확인 후 중복 가입 오류는 기존 계정의 제공자 이름만 안내한다.
- MVC 오류: `HTTP_400`, `HTTP_405`, `HTTP_415` 등 상태 기반 코드. 4xx 메시지는 `요청을 처리할 수 없습니다.`이다.
- MVC 5xx: `HTTP_500` 등 상태 기반 코드와 `서버 내부 오류입니다.` 메시지.
- 예상하지 못한 예외: `INTERNAL_SERVER_ERROR` / `서버 내부 오류입니다.`
- 기존 auth에도 적용한다. 소셜 로그인 오류의 빈 본문은 공통 응답으로 바꾸고 가입 오류에는 message를 추가한다. 업무 상태와 성공 응답은 유지한다.
- `WWW-Authenticate: Bearer`, `Allow`, `Accept` 등 응답 헤더는 유지한다. 내부 예외 메시지·SQL·토큰·개인정보는 응답 예시에 포함하지 않는다.
- 입력 필드별 상세 메시지와 Security 필터 오류 처리는 후속 범위다.

`*Api`는 공통 ErrorResponse 스키마와 실제 발생 가능한 업무 오류·MVC 오류·500 예시를 명시한다. 정적 YAML의 예정 계약과 현재 구현을 구별한다. [공통 예외 컨벤션](../backend-conventions.md#중앙-집중형-공통-예외-처리)

## 도메인별 DTO 파일 통합

인증·가입 HTTP DTO는 domain/auth의 AuthRequest·AuthResponse, 약관 조회 HTTP DTO는 domain/terms의 TermsResponse로 묶는다. 조회에 입력값이 없으므로 빈 TermsRequest는 만들지 않는다. 내부 Java 타입은 바꾸되 URL·JSON 필드·오류·헤더는 유지한다.

| 기존 타입 / 공개 스키마 | 새 Java 타입 |
| --- | --- |
| SocialLoginRequest | AuthRequest.SocialLogin |
| SignupRequiredResponse | AuthResponse.SignupRequired |
| IdentityVerificationStartResponse | AuthResponse.IdentityVerificationStart |
| IdentityVerificationConfirmResponse | AuthResponse.IdentityVerificationConfirm |
| SignupTermsRequest | AuthRequest.Consent |
| Consent | AuthRequest.Item |

기존 스키마 이름은 각 record의 @Schema(name)으로 유지한다. 약관 성공 응답의 기존 nextStep 객체는 AuthResponse.SignupProgress로 명시하고 새 SignupTermsResponse 스키마로 설명한다. 서비스 간 약관 ID·버전은 TermsService.Term 내부 record로 전달하고 검증 결과는 불변 버전 Map으로 반환한다. 별도 model 폴더를 두지 않으며 HTTP DTO와 서비스 전달 값을 구분한다. 약관 조회 응답은 TermsResponse.Catalog·Item이다.

[도메인·DTO 작성 기준](../backend-conventions.md#도메인-구조와-dto-통합)

현재 인증·가입 네 API는 단일 AuthController와 AuthApi로 제공한다. Swagger 태그는 인증·가입으로 통합하고 가입 토큰 보안 요구사항은 가입 API 세 개에만 둔다. 기존 경로·스키마 이름·operationId는 유지한다.


## 약관 조회와 가입 동의 경계

- `GET /api/v1/terms`는 TermsController·TermsApi에서 제공하며 가입 토큰을 요구하지 않는다. 정식 문서 또는 개발용 초안 활성 상태에서 목록을 반환하고 비활성 시 503 TERMS_UNAVAILABLE을 반환한다.
- 조회·검증에 사용하는 약관 ID와 버전은 TermsService 한 곳에 정의한다. AuthService는 약관 활성 여부를 이 서비스에 확인하고 기존 가입 API의 비활성 오류 SIGNUP_TERMS_UNAVAILABLE을 유지한다.
- AuthService가 `AuthRequest.Consent`를 TermsService.Term으로 변환한다. SignupService가 TermsService를 호출해 검증된 버전 Map을 얻은 뒤 사용자·소셜 계정·가입 진행을 저장한다. terms는 auth를 호출하지 않는다.
- 현 단계는 service@draft-1·privacy@draft-1이라는 개발 검증 정보만 제공한다. 정식 본문·문서 URL·시행일·재동의·철회 정책을 임의로 만들지 않는다. 본문을 제공하는 상세 조회 및 정식 동의 이력은 후속 명세 확정이 필요하다.


가입 사진을 사용하려면 `DOMEET_SIGNUP_PHOTO_DIRECTORY`에 서버가 쓰기 가능한 비공개 저장 경로를 설정한다.
여러 인스턴스에서 실행할 때는 동일한 파일 저장소를 사용한다. 기본 Java 이미지 리더는 JPEG·PNG를 지원하며 HEIC는 호환 이미지 리더가 필요하다.
가입 환경에는 활성 읍면동 코드 데이터를 공급해야 한다. V46은 현재 가입 화면의 관심사 16개를 기본 등록한다. 출시 전 최종 관심사 목록을 확인한다.


AUTH-002 세션 발급에는 `DOMEET_ACCESS_TOKEN_SECRET`이 필요하다. 가입 토큰 키와 별도로 생성한
무작위 32바이트 이상을 표준 Base64로 인코딩해 설정한다. Access Token은 30분 동안 유효하고,
세션의 초기 만료는 로그인 시각부터 30일이다. 로그인 요청마다 별도의 세션을 만들며
갱신 성공 시 활동 및 만료 시각을 갱신한다. 현재 기기 및 모든 기기 로그아웃은 [AUTH-003 계약](auth-003.yaml)을 따른다. 보호 API 구현 시 `LoginSessionService.requireActiveMember`로 토큰, 세션, 회원 상태를 검증한다.
