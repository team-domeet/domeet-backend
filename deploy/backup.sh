#!/usr/bin/env bash
# DB 덤프와 사진 압축본을 만들고 보관 기간이 지난 백업을 삭제한다.
# 사용: deploy/backup.sh  (cron 예시는 docs/production-deploy.md 참고)
set -euo pipefail

cd "$(dirname "$0")"
BACKUP_DIR="${DOMEET_BACKUP_DIR:-$PWD/backups}"
RETENTION_DAYS="${DOMEET_BACKUP_RETENTION_DAYS:-7}"
STAMP="$(date +%Y%m%d-%H%M%S)"

mkdir -p "$BACKUP_DIR"
umask 077

docker compose exec -T postgres pg_dump -U domeet -d domeet -Fc > "$BACKUP_DIR/db-$STAMP.dump.tmp"
mv "$BACKUP_DIR/db-$STAMP.dump.tmp" "$BACKUP_DIR/db-$STAMP.dump"

docker compose exec -T app tar -C /data/photos -czf - . > "$BACKUP_DIR/photos-$STAMP.tar.gz.tmp"
mv "$BACKUP_DIR/photos-$STAMP.tar.gz.tmp" "$BACKUP_DIR/photos-$STAMP.tar.gz"

find "$BACKUP_DIR" -maxdepth 1 -type f \( -name 'db-*.dump' -o -name 'photos-*.tar.gz' \) -mtime +"$RETENTION_DAYS" -delete
find "$BACKUP_DIR" -maxdepth 1 -type f -name '*.tmp' -mmin +60 -delete

echo "backup done: $STAMP"
