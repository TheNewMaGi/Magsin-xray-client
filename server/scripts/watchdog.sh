#!/usr/bin/env bash
# Uptime check for the Magsin API, meant for cron every few minutes.
#
# Checks the public status route through Caddy. On failure it restarts the
# PocketBase container once and, if MAGSIN_ALERT_WEBHOOK is set, posts a short
# JSON message there (Slack/Discord/Telegram-bot style webhooks accept it).
#
# Usage:
#   MAGSIN_HEALTH_URL=https://vpn-api.example.com/api/magsin/status \
#     ./scripts/watchdog.sh
#
# Optional environment:
#   PB_CONTAINER          docker container name   (default: magsin-pocketbase)
#   MAGSIN_ALERT_WEBHOOK  webhook URL for alerts
#   MAGSIN_LOG            log file                (default: <server>/watchdog.log)
set -uo pipefail

cd "$(dirname "$0")/.."

CONTAINER=${PB_CONTAINER:-magsin-pocketbase}
LOG=${MAGSIN_LOG:-$PWD/watchdog.log}
: "${MAGSIN_HEALTH_URL:?set MAGSIN_HEALTH_URL, e.g. https://api.example.com/api/magsin/status}"

log() {
  printf '%s %s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$*" >>"$LOG"
}

alert() {
  [ -n "${MAGSIN_ALERT_WEBHOOK:-}" ] || return 0
  payload=$(printf '{"text":"Magsin API: %s"}' "$1")
  curl -sS -m 10 -X POST "$MAGSIN_ALERT_WEBHOOK" \
    -H 'Content-Type: application/json' -d "$payload" >/dev/null || true
}

code=$(curl -sS -o /dev/null -w '%{http_code}' -m 10 "$MAGSIN_HEALTH_URL" || echo 000)

if [ "$code" = "200" ]; then
  exit 0
fi

log "status $code from $MAGSIN_HEALTH_URL - restarting $CONTAINER"
alert "health check returned $code; restarting PocketBase"

if docker restart "$CONTAINER" >/dev/null 2>&1; then
  log "restart issued"
else
  log "restart FAILED - is docker running and $CONTAINER present?"
  alert "restart failed; manual attention needed"
  exit 1
fi

# Give PocketBase a moment, then report whether the restart helped.
sleep 8
code=$(curl -sS -o /dev/null -w '%{http_code}' -m 10 "$MAGSIN_HEALTH_URL" || echo 000)
if [ "$code" = "200" ]; then
  log "recovered after restart"
else
  log "still unhealthy after restart ($code)"
  alert "still unhealthy after restart ($code)"
  exit 1
fi
