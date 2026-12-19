# 운영자 관리 화면

백엔드가 실행되는 동일 origin의 `/operator/index.html`에서 신고, 회원 제재, 이의제기를 처리한다. 사용자의 일반 모바일 화면과 별도 진입 경로를 사용한다.

## 운영 환경

1. `DOMEET_GOOGLE_CLIENT_ID`에 설정한 기존 Google 웹 클라이언트의 승인된 JavaScript origin에 운영 서버 HTTPS origin을 등록한다. 로컬 검증 시에는 실제 사용하는 localhost origin을 등록한다.
2. 이미 가입을 완료한 운영자용 Google 계정을 준비한다. 기존 `admin_accounts`의 활성 운영자 등록 절차를 사용한다. 이의제기 처리에는 최초 제재 담당자와 다른 운영자가 필요하다.
3. 운영자 관리 화면에서 Google 로그인 후 현재 운영자 권한 확인이 완료되면 관리 화면이 표시된다. 액세스 토큰은 현재 브라우저 탭의 메모리에만 유지하며 만료 시 다시 로그인한다.
4. 신고 상세, 회원 제재 조회, 이의제기 상세, 증거 사진 조회에는 기존 운영자 권한과 감사 로그를 적용한다. 화면 이탈 또는 로그아웃 시 증거 이미지 객체 URL과 화면 데이터를 제거한다.

## 기능 검증

- 일반 회원·세션 만료·비활성 운영자는 관리 API에 접근할 수 없어야 한다.
- 신고 목록과 상세, 채팅 및 프로필 증거 사진 열람, 검토 시작, 조치 없음, 제재 적용 및 근거 있는 보존 연장을 확인한다.
- 회원 ID 조회, 활성 제한과 최근 이력, 임시 제한·기간제 정지 해제, 정식 제재 유형별 처리를 확인한다.
- 이의제기 원제재 정보, 증빙 열람, 최초 담당자 및 다른 지정 담당자의 결정 제한, 기한 연장·유지·감경·해제 결과를 확인한다.
- 실제 운영 환경의 Google OAuth origin과 운영자 계정 구성은 서버 배포 후 검증한다.

[Google Identity Services 웹 설정](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid) · [ADMIN-002 기술 설계](https://app.notion.com/p/414f7bfe3aab81b580f4f4e9be6aa3ff)
