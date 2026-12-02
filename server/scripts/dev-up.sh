#!/usr/bin/env bash
# Starts the mock PasarGuard panel + a local PocketBase with the Magsin hooks,
# for development and for the smoke test. Not used in production.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PB_BIN="${PB_BIN:-/tmp/mag-pb/pocketbase.exe}"
DATA_DIR="${DATA_DIR:-/tmp/mag-pb/pb_data}"
LOG_DIR="${LOG_DIR:-/tmp/mag-pb}"
PB_ADMIN_EMAIL="${PB_ADMIN_EMAIL:-admin@magsin.local}"
PB_ADMIN_PASS="${PB_ADMIN_PASS:-MagsinAdmin12345}"

mkdir -p "$LOG_DIR"

wait_for() {
  local url="$1" tries="$2"
  for _ in $(seq 1 "$tries"); do
    curl -fsS "$url" >/dev/null 2>&1 && return 0
    sleep 0.5
  done
  return 1
}

# --- mock panel -------------------------------------------------------------
if wait_for "http://127.0.0.1:8080/healthcheck" 1; then
  echo "mock PasarGuard already running on :8080"
else
  echo "starting mock PasarGuard on :8080"
  ( cd "$ROOT" && nohup bun mock/pasarguard-mock.mjs >"$LOG_DIR/mock.log" 2>&1 </dev/null & )
  wait_for "http://127.0.0.1:8080/healthcheck" 40 || { echo "mock failed to start"; tail -20 "$LOG_DIR/mock.log"; exit 1; }
fi

# --- pocketbase -------------------------------------------------------------
if wait_for "http://127.0.0.1:8090/api/health" 1; then
  echo "PocketBase already running on :8090"
else
  # Bootstrap the data dir + superuser BEFORE serving: the running server holds
  # the SQLite lock, so `superuser upsert` must not race it.
  if [ ! -d "$DATA_DIR" ]; then
    echo "bootstrapping PocketBase data dir + superuser"
    "$PB_BIN" superuser upsert "$PB_ADMIN_EMAIL" "$PB_ADMIN_PASS" --dir="$DATA_DIR" >/dev/null
  fi

  echo "starting PocketBase on :8090"
  ( cd "$ROOT" && \
    PG_BASE_URL="http://127.0.0.1:8080" \
    PG_SUB_PATH="sub" \
    PG_TIMEOUT_MS="4000" \
    MAGSIN_CACHE_TTL="60" \
    PG_ADMIN_USER="${MOCK_ADMIN_USER:-admin}" \
    PG_ADMIN_PASS="${MOCK_ADMIN_PASS:-mockpass}" \
    nohup "$PB_BIN" serve \
      --http=127.0.0.1:8090 \
      --dir="$DATA_DIR" \
      --hooksDir="$ROOT/pb_hooks" \
      --migrationsDir="$ROOT/pb_migrations" \
      --publicDir="$ROOT/pb_public" \
      >"$LOG_DIR/pb.log" 2>&1 </dev/null & )
  wait_for "http://127.0.0.1:8090/api/health" 60 || { echo "PocketBase failed to start"; tail -30 "$LOG_DIR/pb.log"; exit 1; }
fi

# Local dev instance: rate limiting off, because the smoke test logs in
# repeatedly. Production settings come from configure.mjs defaults.
if [ "${APPLY_DEV_SETTINGS:-true}" = "true" ]; then
  RATE_LIMIT_ENABLED=false \
  PB_URL="http://127.0.0.1:8090" \
  PB_ADMIN_EMAIL="$PB_ADMIN_EMAIL" \
  PB_ADMIN_PASS="$PB_ADMIN_PASS" \
  node "$ROOT/scripts/configure.mjs" >/dev/null 2>&1 || true
fi

echo "ready: PocketBase http://127.0.0.1:8090 (admin $PB_ADMIN_EMAIL)"
