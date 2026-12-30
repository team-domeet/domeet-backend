# 운영 서버 배포

단일 서버에서 Docker Compose로 Spring 백엔드, PostgreSQL, Caddy를 실행한다. Caddy가 `DOMEET_API_DOMAIN`의 HTTPS 인증서를 자동 발급·갱신한다. 설정 항목은 [운영 배포 설정 준비](production-readiness.md) 참고.

| 파일 | 역할 |
| --- | --- |
| `Dockerfile` | 서버에서 직접 빌드하는 실행 이미지. 비루트 사용자, `MaxRAMPercentage=60` |
| `deploy/compose.yaml` | `postgres`·`app`·`caddy`. DB와 앱 포트는 외부에 공개하지 않는다 |
| `deploy/Caddyfile` | HTTPS 종료, `/actuator/health` 외 actuator 차단 |
| `deploy/.env.example` | 환경변수 키 목록. 서버에서 `deploy/.env`로 복사해 값을 채운다 |
| `deploy/backup.sh` | DB 덤프와 사진 압축본 생성, 보관 기간 경과분 삭제 |

`deploy/.env`, `deploy/terms/*`, `deploy/secrets/*`, `deploy/backups/`는 커밋하지 않는다.

## 서버 준비

- AWS EC2 서울 리전 t4g.small(arm64, 2 GiB), Ubuntu 24.04, gp3 30 GiB 암호화 볼륨, Elastic IP.
- 보안그룹 인바운드는 22(관리자 IP), 80, 443만 연다. 80은 인증서 발급에 필요하다.
- DNS A 레코드 `api` → Elastic IP.
- 스왑 2 GiB와 `vm.swappiness=10`, 시간대 `Asia/Seoul`, 자동 보안 업데이트, Docker Engine과 Compose 플러그인 설치.
- 이미지는 서버에서 빌드한다. x86 PC에서 만든 이미지는 arm64 서버에서 실행되지 않는다.

## 최초 배포

```bash
git clone https://github.com/team-domeet/domeet-backend.git ~/domeet-backend
cd ~/domeet-backend/deploy
cp .env.example .env
chmod 600 .env
nano .env                      # 비밀값 입력. 토큰·HMAC 키는 `openssl rand -base64 48`로 각각 생성
docker compose up -d --build   # 최초 빌드는 수 분 소요
docker compose ps
curl -fsS https://api.domeet.kr/actuator/health
```

- 최초 기동 시 Flyway가 전체 마이그레이션과 전국 행정구역(V50)을 적재한다.
- 확정 약관은 `deploy/terms/`에 `service.txt`, `privacy-consent.txt`, `privacy-policy.txt`를 두고 `DOMEET_TERMS_DIRECTORY=/run/domeet/terms`로 지정한다.
- FCM 서비스 계정 키는 `deploy/secrets/fcm-service-account.json`에 두고 `chmod 644`로 컨테이너 사용자가 읽을 수 있게 한 뒤 `GOOGLE_APPLICATION_CREDENTIALS=/run/domeet/secrets/fcm-service-account.json`을 지정한다.

## 웹 계정 삭제 (AUTH-005)

- 공개 주소는 `https://api.domeet.kr/account-deletion.html`. 로그인 화면에서 연결하기 전에 운영 주소에서 HTML과 JS 응답, 개인정보처리방침 공개, 문의 주소 및 실제 보관 기간을 확인한다.
- 웹 삭제는 운영 포트원 채널(`PORTONE_IDENTITY_VERIFICATION_CHANNEL_TYPE=LIVE`)에서만 시작한다. 인증 채널과 서비스 도메인을 등록하고 가입 시 사용한 CI 식별 키를 유지한다. TEST에서는 인증을 시작하지 않고 이메일 문의를 안내한다. 운영 전환 전에 기존 가입·이의제기 경로도 검증한다.
- API와 화면을 같은 HTTPS 호스트에서 제공한다. Caddy 보안 헤더와 쿠키 설정은 배포 파일 예시를 참고한다. 세션은 단일 서버 메모리에만 있고 서버가 재시작되면 다시 인증해야 한다. 여러 인스턴스로 확장할 때는 세션 고정 또는 공유 정책을 먼저 결정한다.
- 계정 삭제용 테스트 회원으로 브라우저 팝업 및 모바일 리다이렉트 각각에서 인증 취소, CI 미제공, 최종 취소, 신규 시도 후 삭제, 모든 기기 세션 만료를 확인한다. 웹에서 Google 기기 SDK에 접근할 수 없어 계정 관리에서 권한을 해제하도록 안내한다.
- 성공 시 스토어 계정 삭제 URL을 등록하고 모바일 링크를 배포한다. 인증기관 결과나 일회용 헤더를 운영 로그에 추가하지 않는다.

## 업데이트

```bash
cd ~/domeet-backend
git pull --ff-only
cd deploy
./backup.sh
docker compose up -d --build app
docker compose logs -f --tail=100 app
```

마이그레이션 실패 시 앱이 기동하지 않는다. 직전 커밋으로 되돌리기 전에 Flyway 기록과 백업 시점을 확인한다.

## 백업

```bash
crontab -e
# 매일 04:00 KST
0 4 * * * /home/ubuntu/domeet-backend/deploy/backup.sh >> /home/ubuntu/domeet-backup.log 2>&1
```

- 기본 위치는 `deploy/backups/`, 보관 7일. `DOMEET_BACKUP_DIR`, `DOMEET_BACKUP_RETENTION_DAYS`로 변경한다.
- 채팅 이미지와 이의제기 첨부는 DB에 저장되므로 DB 덤프에 포함된다. 프로필·그룹 사진은 `photos` 볼륨 압축본에 포함된다.
- 같은 디스크의 백업은 서버 장애에 대비하지 못한다. EC2 콘솔 **Elastic Block Store → Lifecycle Manager**에서 볼륨 일일 스냅샷 정책(보관 7개)을 함께 설정한다.

## 복구

```bash
cd ~/domeet-backend/deploy
docker compose stop app
docker compose exec -T postgres dropdb -U domeet domeet
docker compose exec -T postgres createdb -U domeet domeet
docker compose exec -T postgres pg_restore -U domeet -d domeet --no-owner < backups/db-YYYYMMDD-HHMMSS.dump
docker compose run --rm --no-deps -T --entrypoint tar app -C /data/photos -xzf - < backups/photos-YYYYMMDD-HHMMSS.tar.gz
docker compose start app
```

## 운영 점검

- `docker compose ps`, `docker stats --no-stream`, `df -h`로 상태·메모리·디스크를 확인한다. 컨테이너 로그는 서비스별 10 MB × 5개로 회전한다.
- 로컬 검증(2026-12-29): 이미지 빌드, 빈 DB 52개 마이그레이션, 기동 후 `/actuator/health` UP, 앱 메모리 약 460 MiB, 백업 덤프의 별도 DB 복원 확인.
