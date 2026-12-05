#!/usr/bin/env bash
# Nightly PocketBase backup into server/backups/.
#
# PocketBase's own backup API is used (it snapshots pb_data consistently and
# keeps the zip inside the container); the archive is then copied to the host,
# where the rotation keeps the newest $KEEP files.
#
# Usage:
#   PB_ADMIN_EMAIL=admin@example.com PB_ADMIN_PASS='…' ./scripts/backup.sh
#
# Optional environment:
#   PB_CONTAINER   docker container name   (default: magsin-pocketbase)
#   BACKUP_DIR     host directory          (default: <server>/backups)
#   KEEP           archives to retain      (default: 7)
set -euo pipefail

cd "$(dirname "$0")/.."

CONTAINER=${PB_CONTAINER:-magsin-pocketbase}
BACKUP_DIR=${BACKUP_DIR:-$PWD/backups}
KEEP=${KEEP:-7}

: "${PB_ADMIN_EMAIL:?set PB_ADMIN_EMAIL}"
: "${PB_ADMIN_PASS:?set PB_ADMIN_PASS}"

# JSON-escape the credentials before they go into the auth payload.
json_escape() {
  printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g'
}

NAME="magsin_$(date +%Y%m%d_%H%M%S).zip"

payload=$(printf '{"identity":"%s","password":"%s"}' \
  "$(json_escape "$PB_ADMIN_EMAIL")" "$(json_escape "$PB_ADMIN_PASS")")

# The password goes in on stdin, not in the container's process list.
token=$(printf '%s' "$payload" | docker exec -i "$CONTAINER" \
  curl -sS -X POST http://127.0.0.1:8090/api/collections/_superusers/auth-with-password \
  -H 'Content-Type: application/json' -d @- |
  sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

if [ -z "$token" ]; then
  echo "backup: superuser login failed (check PB_ADMIN_EMAIL / PB_ADMIN_PASS)" >&2
  exit 1
fi

printf '{"name":"%s"}' "$NAME" | docker exec -i "$CONTAINER" \
  curl -sS -f -X POST http://127.0.0.1:8090/api/backups \
  -H "Authorization: $token" -H 'Content-Type: application/json' -d @- >/dev/null

mkdir -p "$BACKUP_DIR"
docker cp "$CONTAINER:/pb/pb_data/backups/$NAME" "$BACKUP_DIR/$NAME"

# Rotation on both sides: the container volume must not grow forever either.
ls -1t "$BACKUP_DIR"/magsin_*.zip 2>/dev/null |
  tail -n +$((KEEP + 1)) | xargs -r rm -f --
docker exec "$CONTAINER" sh -c \
  "ls -1t /pb/pb_data/backups/magsin_*.zip 2>/dev/null | tail -n +$((KEEP + 1)) | xargs -r rm -f --" \
  >/dev/null 2>&1 || true

echo "backup: wrote $BACKUP_DIR/$NAME (keeping $KEEP)"
