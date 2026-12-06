# Magsin backend

PocketBase (behind Caddy, HTTPS) + two custom routes. The Android app talks only
to this service and never sees the panel address, an admin token or the raw
subscription URL.

```
Android app ──► Caddy (TLS) ──► PocketBase ──► PasarGuard /sub/{token}
                                  │
                                  └─ users.pg_sub_url  (hidden field)
```

## Verified PasarGuard endpoints

Read from `PasarGuard/panel` v5.6.0 `app/routers/subscription.py`. The router is
mounted at `/{PATH}/`, where `PATH` comes from the panel's Subscription settings
(`PG_SUB_PATH`, default `sub`):

| Method | Path | Returns |
| --- | --- | --- |
| GET | `/sub/{token}` | Auto-detected format (User-Agent / Accept) |
| GET | `/sub/{token}/info` | `SubscriptionUserResponse` JSON |
| GET | `/sub/{token}/links` | **Plain-text links**, newline separated, with `Subscription-Userinfo` |
| GET | `/sub/{token}/raw` | JSON envelope `{ body: { user, links, apps } }` — no userinfo header |
| GET | `/sub/{token}/{fmt}` | `links`, `links_base64`, `xray`, `sing_box`, `clash`, `clash_meta`, `outline`, `wireguard`, `block` |
| GET | `/sub/{token}/usage` | Usage statistics |

Only the per-user token is needed — no admin credential. `/{token}/info` fields
used by the hooks: `username`, `status`
(`active|disabled|expired|limited|on_hold`), `used_traffic`,
`lifetime_used_traffic`, `data_limit`, `expire` (ISO datetime or null).

### Verified against the live panel (`w2.awdns.ir:2083`, v5.6.0)

Measured, not assumed:

| Path | Content-Type | Body | `Subscription-Userinfo` |
| --- | --- | --- | --- |
| `/sub/{t}/info` | `application/json` | full user object | – |
| `/sub/{t}/links` | `text/plain` | 5 VLESS links, one per line | yes |
| `/sub/{t}/raw` | `application/json` | `{ body: { user, links[5], apps[9] } }` | **no** |
| `/sub/{t}` | `text/plain` | one base64 line | yes |
| `/sub/{t}/clash` | `text/yaml` | Clash config | yes |

Two consequences baked into the hooks:

- `/links` is preferred; `/raw` is only a fallback, and both a JSON envelope and
a base64 blob are understood (`extractLinks()`).
- `PG_BASE_URL=https://w2.awdns.ir:2083` + `PG_SUB_PATH=sub` is the correct
fallback pair for this panel.

> Note: `/info` on this panel also returns `proxy_settings` (uuids/passwords).
> The hooks read only the fields they need, so nothing extra reaches the app —
> but anyone holding a subscription link can read those credentials directly
> from the panel. That is inherent to shareable subscription URLs.

## Endpoints exposed to the app

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| POST | `/api/collections/users/auth-with-password` | – | Login (`identity`, `password`) |
| POST | `/api/collections/users/auth-refresh` | token | Extend the session |
| GET | `/api/magsin/me` | token | Subscription state |
| GET | `/api/magsin/configs` | token | Structured config list |
| POST | `/api/magsin/password` | token | Change the caller's own password (`current_password`, `new_password`) |
| POST | `/api/magsin/event` | token | One support signal per type (`connected`, `configs_ok`, `connect_failed`) |
| GET | `/api/magsin/invite` | token | The caller's invite code, share link, invite count and earned GB |
| GET | `/i/{code}` | public | Invite landing: opens `magsin://invite?code=CODE`, or offers the APK when the app is not installed |
| POST | `/api/magsin/invite/redeem` | token | Redeem a friend's code once (`code`); adds the bonus GB to both subscriptions |
| GET | `/api/magsin/app-version` | – | Latest app `version_code` / `version_name` / `url` for the in-app update check |
| GET | `/api/magsin/admin/user-status?username=` | superuser | App login + last events + live panel state, for support |
| GET | `/api/magsin/admin/users/{id}` | superuser | One user + its current panel groups |
| PATCH | `/api/magsin/admin/users/{id}` | superuser | Edit quota, expiry, group, note, password or the sign-in lock |
| POST | `/api/magsin/admin/users/{id}/revoke-sub` | superuser | Revoke the subscription token and store the new link |
| GET | `/api/magsin/status` | – | Liveness probe |

Errors are `{ "error": "<code>", "message": "<Persian copy>" }` with codes:
`account_disabled`, `subscription_missing`, `subscription_inactive`,
`account_locked` (the admin blocked sign-in; the login is rejected by an
`onRecordAuthRequest` hook before any token is issued),
`subscription_exhausted`, `subscription_not_found`, `panel_unreachable`,
`panel_rate_limited`, `device_limit`, `internal_error`. The referral routes add
`invite_code_required`, `invite_code_invalid`, `invite_code_own`,
`invite_already_used` (one reward per account), `invite_disabled` and
`invite_reward_failed` (the panel refused the quota change; nothing is
recorded, so the invitee can retry).

`device_limit` means the panel refused a second simultaneous connection for
the account (the app shows "already connected on another device" instead of a
generic connect failure).

Support signals live in the `magsin_events` collection: one row per
(user, type) with the latest timestamp, app version and device model. No
address, link or credential is stored, and no client rule can read it.

Both `/me` and `/configs` send `Cache-Control: no-store`, and panel responses are
cached server-side for `MAGSIN_CACHE_TTL` seconds (default 60) so a phone polling
Home does not hammer the panel.

## Deploy

```bash
cd server
cp .env.example .env        # set DOMAIN, ACME_EMAIL, PG_BASE_URL, PG_SUB_PATH
docker compose up -d --build
```

Caddy obtains the certificate automatically. PocketBase applies
`pb_migrations/` on boot and loads `pb_hooks/` from the mount.

Create the first superuser:

```bash
docker compose exec pocketbase /pb/pocketbase superuser upsert admin@magsin.example 'a-long-password'
```

Then apply settings (app name, rate limits, trusted proxy) **with the limiter
enabled**:

```bash
PB_URL=https://vpn-api.magsin.example \
PB_ADMIN_EMAIL=admin@magsin.example \
PB_ADMIN_PASS='a-long-password' \
node scripts/configure.mjs
```

### Reaching the dashboard

Port 8090 is not published. Use an SSH tunnel:

```bash
ssh -L 8090:127.0.0.1:8090 user@your-server
# then open http://127.0.0.1:8090/_/
```

## Web admin panel

`https://<DOMAIN>/panel/` is served by PocketBase from `pb_public/panel/`.
Log in with the **PocketBase superuser** account (the same one as the
dashboard); the page keeps that token in `sessionStorage` only.

Creating a customer is one form:

| Panel field | What it does |
| --- | --- |
| username | empty → generated (lowercase alphanumerics, 4/6/8/10 chars) |
| password | empty → generated (14 chars, shown once) |
| data limit (GB) | `0` means unlimited |
| validity | 30/60/90/180/365 days, an exact date, or never |
| group | PasarGuard group applied to the new user |

The layout is a fixed sidebar (Pasargard-style) with three sections; the last one
you opened is remembered for the browser tab:

| Section | Contents |
| --- | --- |
| آمار | five KPIs (users, active, expiring in 7 days, allocated quota, new in 7 days), a status breakdown (paused, expired, no subscription, unlimited), two share meters, and the fourteen day creation chart |
| کاربران | the users table (search, per-row usage bars, status pills, copy-subscription/delete) plus the create form with its **single** / **bulk** sub-tabs and the result cards |
| تنظیمات | live panel state and version, group list and default group, subscription path, request timeout, cache TTL, fallback addresses, support link, which admin env keys are set, the app update channel and the session info |

The bulk form takes a count (1–50), a username length and one plan, then shows
the credentials with copy-all and a CSV download. The user list is loaded on
demand (it does live panel lookups), so opening the panel only fetches stats.

### Operator features

| Feature | Where | Notes |
| --- | --- | --- |
| Two-step login (TOTP) | تنظیمات → ورود دو مرحله‌ای | standard `otpauth://` secret, works with any authenticator app; recovery is disabling the flag in the dashboard, so keep the superuser password safe |
| Short sessions | automatic | the PocketBase token is exchanged once for a 12-hour panel session (60-minute idle timeout), sent as `X-Magsin-Session`; logout revokes it |
| Login lockout | automatic | five failed attempts in ten minutes lock the account for fifteen |
| Audit log | تنظیمات → لاگ فعالیت | every create/renew/update/revoke/delete with the actor, target and time |
| Payments | edit dialog → پرداخت‌ها | amount, method and note per renewal, so revenue shows on the dashboard |
| Plan presets | create form → قالب | saved GB/days templates (`plan_presets`), applied with one tap |
| Bulk actions | کاربران → checkboxes | renew +days or set a custom date for many users at once |
| Server-side search | کاربران → search/filter | username search plus `expiring / expired / locked / no sub / active` filters |
| CSV export | کاربران → CSV | exports exactly the current filter, UTF-8 with BOM for Excel |
| Connection dashboard | آمار → خطاها و پشتیبانی | recent tunnel/handshake failures and reports sent from the app |
| Health + reconcile | تنظیمات | panel reachability, cache age, session/payment counts, manual reconcile |
| Expiry pause | تنظیمات → قفل خودکار | optional nightly job setting `is_active=false` for expired users; a renewal turns them back on |
| Referral program | تنظیمات → برنامهٔ دعوت | every user has one code (shown in the app under «دعوت دوستان»); when a new account redeems it, MAGSIN_REFERRAL_BONUS_GB (default 3) is added to both PasarGuard quotas and the pair is written to `referrals`. A bonus also revives a blocked account, otherwise the extra GB is unusable: an expired plan gets MAGSIN_REFERRAL_RENEW_DAYS (default 7, minimum 1) more days, a data-exhausted one has its `limited` status cleared, and an unlimited plan gains no quota (the app says the GB went to the inviter). The card shows the bonus, successful invites and the latest pairs. Shares use this server's `/i/{code}` landing (override with MAGSIN_INVITE_URL), which deep-links into the app and falls back to MAGSIN_APP_APK_URL |

Nightly maintenance runs from `pb_hooks/cron.pb.js`: reconcile at 02:30,
expiry pause at 03:00 (when enabled) and session cleanup at 04:15.

### Editing a user

Every row has **Edit** (ویرایش), which loads the local record plus the user's
current panel groups and lets an admin change any of these without recreating
the account:

| Field | Effect |
| --- | --- |
| quota (GB) | `PATCH`/`PUT /api/user/{username}` with `data_limit`; `0` = unlimited |
| validity | 30/60/90/180/365 days, an exact date, or never — sent as `expire` |
| panel group | `group_ids`, resolved against `GET /api/groups` |
| note | appended to the plan summary in the panel's `note` |
| password | PocketBase password only; the app session is invalidated by the token rotation |
| **Lock sign-in** | `is_locked` on the PocketBase record — the login route rejects the account with 403 and `/me` returns `account_locked` |

Only the fields that changed are sent, so a password/lock-only edit still works
when the panel is unreachable. The same dialog has **New subscription link**
(`POST /api/user/{username}/revoke_sub`): it needs a second click to confirm,
then the old link dies immediately, the new one is stored in `pg_sub_url` and
the admin can copy it from the row again.

The header of the sidebar carries two switches, both kept in `localStorage`:

| Switch | Effect |
| --- | --- |
| فا / EN | Persian (RTL) or English (LTR): every label, placeholder, number and date is translated by the `I18N` table in `app.js` |
| حالت روشن / تاریک | light or dark theme, driven by `data-theme` on `<html>` |

The panel bundles the Vazir web font (`Vazirmatn` Regular/Medium/SemiBold/Bold,
`pb_public/panel/fonts/`) instead of loading a CDN font. It is a static folder,
so a panel-only change needs no container rebuild: `git pull` and reload the
page.

On submit `pb_hooks/lib/admin.js`:

1. creates the PasarGuard user (`POST /api/user`) with the same name, quota and
   expiry, using `group_ids` (falling back to inbound tags on Marzban-style
   panels);
2. stores the returned `subscription_url` in the hidden `pg_sub_url` of a new
   PocketBase user, together with the chosen password;
3. rolls the panel user back if step 2 fails, so the two systems never drift.

Environment (see `.env.example`): `PG_ADMIN_USER`, `PG_ADMIN_PASS`, optionally
`PG_DEFAULT_GROUP` and `PG_SUB_URL_TEMPLATE`.

### Manual workflow (fallback)

Dashboard → `users` → **New record**:

| Field | Value |
| --- | --- |
| `username` | what the customer types in the app (unique; the panel only allows letters and digits, 1–32 chars) |
| `password` | what the customer types in the app |
| `pg_sub_url` | the customer's subscription link from PasarGuard, e.g. `https://panel.example/sub/abc123` — **paste the full link** (recommended), or just the token |
| `is_active` | on |
| `plan_note` | optional, shown in the app, e.g. `۵۰ گیگ · ماهانه` |

The app only needs `username` + `password`; everything else is resolved
server-side. Setting `is_active` off makes every API call return 403 and the app
logs the user out.

### Why the full link is recommended

`pg_sub_url` is resolved like this:

- **Absolute URL** (starts with `http://` or `https://`): its own origin and
  path are used, with `/info` and `/raw` appended and any `?query` stripped. So
  it does not matter which host/port actually serves the subscription.
- **Bare token**: `PG_BASE_URL` + `PG_SUB_PATH` + `/{token}` is used.

This matters for real panels: on `w2.awdns.ir:2083` the dashboard answers, but
`/sub/...` is **not** mounted there, so a token-only setup would fail until
`PG_BASE_URL` points at whatever host serves subscriptions.

## Security properties (verified by the smoke test)

- No public sign-up: `create` rule is superuser-only.
- A user can read only their own record (`viewRule: id = @request.auth.id`).
- `pg_sub_url` is a **hidden** field: the owner's own API read does not contain it.
- Rate limiter on `*:auth` (10 per 60s per IP) — 11th bad login returns 429.
- `trustedProxy: X-Real-IP` so Caddy's forwarded client IP is what gets limited.
- Tokens are never logged (OkHttp logging is BASIC, bodies are not printed).

## Local development

```bash
PB_BIN=/path/to/pocketbase bash scripts/dev-up.sh   # mock panel + PocketBase
node scripts/smoke-test.mjs                          # 58 assertions, all mock shapes
```

Against the real panel (read-only unless noted):

```bash
SUB_URL='https://panel/sub/TOKEN' node scripts/verify-real-sub.mjs      # shapes only
SUB_URL='https://panel/sub/TOKEN' node scripts/probe-sub-formats.mjs    # every format
SUB_URL='https://panel/sub/TOKEN' node scripts/verify-real-e2e.mjs      # full API, temp user
```

`verify-real-e2e.mjs` creates a temporary PocketBase user with the real
subscription URL, logs in as that customer, calls `/me` and `/configs`, checks
nothing leaks, and deletes the user again.

`dev-up.sh` starts `mock/pasarguard-mock.mjs` on :8080 (implements the real
routes above, including `Subscription-Userinfo`) and a local PocketBase on :8090
with rate limiting disabled, since the smoke test logs in repeatedly.

## Admin API reference

Every route needs a superuser token (`Authorization: Bearer <token>` from
`/api/collections/_superusers/auth-with-password`):

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/magsin/admin/meta` | panel groups + configuration status |
| POST | `/api/magsin/admin/ping` | verify panel credentials |
| GET | `/api/magsin/admin/stats` | counters + 14 day creation series |
| POST | `/api/magsin/admin/users` | create app login + panel user |
| POST | `/api/magsin/admin/users/bulk` | create up to 50 randomly named users |
| GET | `/api/magsin/admin/users?live=1` | list users with live usage |
| DELETE | `/api/magsin/admin/users/{id}` | delete both sides |

`POST /api/magsin/admin/users` body:

```json
{
  "username": "optional",
  "password": "optional",
  "data_limit_gb": 30,
  "expire_days": 90,
  "expire_date": "2027-01-01",
  "group_ids": [1],
  "note": "optional"
}
```

Either `expire_days` or `expire_date`; omit both (or send `0`) for no expiry.
Empty `username`/`password` are generated server-side and returned once in
`credentials` plus the `generated` flags.

`username_length` (1–16, default 6) controls generated names. Usernames are
lowercase alphanumerics only — no dots, dashes or underscores — and 1 to 32
characters long; anything else is rejected with `422 invalid_username`.

`POST /api/magsin/admin/users/bulk` takes `count` (1–50), `username_length`,
`data_limit_gb`, `expire_days`/`expire_date`, `group_ids` and `note`, and
returns every created `/credentials` with its `subscription_url` plus any
per-row `errors`. One failed row does not abort the batch, and a name collision
retries with a fresh random name up to four times.

### Local end-to-end test

```bash
PB_BIN=./pocketbase bash scripts/dev-up.sh            # mock panel + PocketBase
PB_URL=http://127.0.0.1:8090 \
  PB_ADMIN_EMAIL=admin@magsin.local \
  PB_ADMIN_PASS='a-long-password' \
  node scripts/admin-e2e.mjs                          # 24 assertions
```

It creates real users (manual and random credentials), checks that the app can
log in and read the provisioned plan and configs, verifies duplicates, invalid
and special-character usernames are refused, creates a three user batch, checks
the statistics endpoint against the user list, then deletes everything again.

> PasarGuard's user-creation schema differs between builds. The client tries
> group-based, inbound-based and minimal payloads in order and reports which
> one the panel rejected, so a version mismatch shows up as a clear message
> instead of a silent failure.

## Backups and monitoring

Both scripts run on the host, next to `docker-compose.yml`.

**Backups** use PocketBase's own consistent snapshot API and rotate locally:

```bash
cd server
chmod +x scripts/backup.sh scripts/watchdog.sh
PB_ADMIN_EMAIL=admin@example.com PB_ADMIN_PASS='…' ./scripts/backup.sh
```

Archives land in `server/backups/` (git-ignored) and the newest `KEEP=7` are
kept, in the container too. Restore by copying one back:

```bash
docker compose stop pocketbase
docker cp backups/magsin_20260101_030000.zip magsin-pocketbase:/pb/pb_data/backups/
docker compose start pocketbase
# then dashboard → Settings → Backups → Restore, or `POST /api/backups/<name>/restore`
```

**Uptime check**:

```bash
MAGSIN_HEALTH_URL=https://vpn-api.example.com/api/magsin/status \
MAGSIN_ALERT_WEBHOOK='https://hooks.slack.com/services/…' \
  ./scripts/watchdog.sh
```

It exits quietly on HTTP 200; otherwise it restarts the container once, posts
to the webhook (if configured) and logs to `server/watchdog.log`.

Cron on the server:

```cron
30 3 * * *  cd /srv/magsin/server && PB_ADMIN_EMAIL=… PB_ADMIN_PASS=… ./scripts/backup.sh
*/5 * * * * cd /srv/magsin/server && MAGSIN_HEALTH_URL=https://…/api/magsin/status ./scripts/watchdog.sh
```

## Troubleshooting `504 panel_unreachable`

The container — not the host — must be able to reach `PG_BASE_URL`. Every
attempt is logged with the transport reason:

```bash
docker logs --tail 80 magsin-pocketbase | grep -E 'panel fetch failed|panel answered status|subscription fallback'
# e.g. magsin: panel fetch failed https://w2.awdns.ir:2083/sub/TOKEN/info: dial tcp ...: i/o timeout
# e.g. magsin: panel answered status 404 for https://w2.awdns.ir:2083/sub/TOKEN/info body: {"detail":"Not Found"}
```

A `panel answered status ...` line means the connection is fine and the panel
rejected that particular route. The client then falls back to the subscription
URL itself (`/sub/TOKEN`, whose `Subscription-Userinfo` header carries the
quota) and to the bare subscription body for the configs, so a panel that does
not mount `/info`, `/links` or `/raw` still works.

A `502` whose body is a Cloudflare page (`/cdn-cgi/assets/...`) is **not** the
panel: the subscription link stored on the user points at a proxied hostname
that cannot reach its origin. The same path on the panel's own origin
(`PG_BASE_URL`, e.g. `:2083`) answers correctly, so it is tried automatically:

```
magsin: panel answered via https://w2.awdns.ir:2083 instead of https://w2.awdns.ir
```

That is the normal, recovered case — the app loads. The failed origin may also
be dropped from the panel's settings, or `PG_BASE_URL` pointed at the direct
origin, but no change is required for Magsin to work.

All panel calls go through `pb_hooks/lib/panelhttp.js`, which

- sends `timeout` in **seconds** (`$http.send` ignores milliseconds, so the old
  code effectively waited forever);
- retries a failing request against `PG_BASE_URL`, then each of
  `PG_BASE_URL_FALLBACK`, then the same port on `host.docker.internal` (the
  compose file sets `extra_hosts: host.docker.internal:host-gateway`);
- logs which origin answered when it was not the configured one:

```
magsin: panel answered via http://host.docker.internal:2083 (configured origin https://w2.awdns.ir:2083 is unreachable from the container)
```

That line means the request was recovered and the app loads normally; moving
`PG_BASE_URL` to the logged origin makes it explicit instead of a fallback.

If every origin fails, `504 panel_unreachable` is returned and the log/superuser
detail lists each attempt. Read the reason before changing anything:

| Reason in the log | Cause | Fix |
| --- | --- | --- |
| `no such host` / `server misbehaving` | container DNS cannot resolve the panel | pin it (`extra_hosts: ["w2.awdns.ir:91.228.23.25"]`), set `dns: [1.1.1.1]`, or add the panel's IP to `PG_BASE_URL_FALLBACK` |
| `connection refused` | nothing listens on that port for the container (panel bound to `127.0.0.1`, or published to loopback only) | publish the panel on `0.0.0.0`, or reach it by service name on the panel's docker network — the `host.docker.internal` fallback covers the loopback case |
| `i/o timeout` | packets dropped (firewall/DDoS rules blocking the docker bridge, or a hairpin-NAT miss when the panel is on this same host) | allow the docker bridge subnet to the panel port, or point `PG_BASE_URL` at an address the container can reach |
| `x509:` / `tls:` | certificate not trusted inside the container | `apk add ca-certificates` is already in the image; check the panel's certificate chain for hostname mismatch |

Probe both sides from the server to tell host from container apart:

```bash
# 1) host: proves the panel itself is up
curl -s -o /dev/null -w 'host %{http_code}\n' --max-time 5 https://w2.awdns.ir:2083/api/system

# 2) inside the app container: this is the path that returns 504
docker exec magsin-pocketbase curl -s -o /dev/null -w 'container %{http_code}\n' --max-time 5 https://w2.awdns.ir:2083/api/system
```

If (1) answers `401` and (2) fails, the panel is healthy and only the container's
route/DNS to it is broken — add the working address to `PG_BASE_URL_FALLBACK`
and run `docker compose up -d` (no rebuild needed for `.env` changes).
