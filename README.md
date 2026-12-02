# Magsin VPN

A VPN client for Android where the customer logs in with the username and
password Magsin gave them — no manual subscription link, ever.

```
Android (Kotlin/Compose)        Your server                    Your panel
┌──────────────────────┐   ┌──────────────────────┐   ┌───────────────────┐
│ Login  ──────────────┼──►│ PocketBase           │   │ PasarGuard        │
│ /me, /configs        │   │  users (auth)        │──►│ /sub/{token}/info │
│ Xray core (libv2ray) │   │  pg_sub_url (hidden) │   │ /sub/{token}/raw  │
└──────────────────────┘   │  behind Caddy + TLS  │   └───────────────────┘
                           └──────────────────────┘
```

The app never learns the panel address, the admin token or the raw subscription
URL. PocketBase is the auth layer because PasarGuard has no end-user login: each
user has a subscription token, and the server holds it.

## Layout

| Path | What it is |
| --- | --- |
| `server/` | Docker Compose stack: PocketBase + Caddy, migration, hooks, mock panel, smoke test |
| `android/` | Kotlin / Jetpack Compose app |
| `android/app/libs/libv2ray.aar` | Prebuilt Xray core (see its README) |

## Status

| Stage | State |
| --- | --- |
| 1. Read PasarGuard + PocketBase docs, confirm endpoints | Done, from source and the official docs |
| 2. Compose stack + `/me` + `/configs` hooks, tested with curl | Done — 58/58 assertions against real PocketBase 0.40.6, **plus** an end-to-end run against the live PasarGuard panel |
| 3. Full Android UI with fake data | Done (fake data via `-PmagsinUseFakeData=true`, the default) |
| 4. UI wired to PocketBase | Done in code; **not** run on a device here |
| 5. VPN core integration | Wired against the verified `libv2ray` API; **compiled into a debug APK**, **not** run on a device or emulator here |

### What was actually verified in this environment

- Backend: real PocketBase binary + a mock PasarGuard that implements the real
  route shapes. `node server/scripts/smoke-test.mjs` covers login by username,
  blocked sign-up, the hidden field, 401s, caching, disabled/expired/limited
  accounts, a missing panel subscription, and VLESS/VMess/Trojan/SS parsing
  (including Persian remarks and Reality/WS/gRPC transports).
- Rate limiting: 10 wrong passwords → `400 … 429`.
- Live panel (`w2.awdns.ir:2083`, PasarGuard v5.6.0): `/me` returned the real
  subscription (56.74 / 80 GiB used, no expiry) and `/configs` returned all 5 real
  VLESS-over-WS configs with correct host/port/`Host` header, and no credentials
  or subscription URL leaked to the client.
- Found and fixed against reality: `/raw` is a **JSON envelope** on this panel,
  not plain text (plain text is `/links`); a remark like `... 80.0 GB` used to be
  read as country code `GB`.
- Android: **compiled for real** with JDK 21, Android SDK 35, build-tools 35.0.0
  and Gradle 8.9. `assembleDebug` succeeds and produces
  `android/app/build/outputs/apk/debug/app-debug.apk` (169 MB, all ABIs).
  The APK contains `libgojni.so` (the Xray core from `libv2ray.aar`), the JNA
  dispatcher, and a manifest with `BIND_VPN_SERVICE`, `INTERNET` and
  `FOREGROUND_SERVICE_SPECIAL_USE` plus `MagsinVpnService`.
- Compile errors found by the real build (all fixed): `toDomain` mappers were used
  in `SubscriptionRepository` without an import, and the build needed build-tools
  **34.0.0** in addition to 35.0.0.
- **Not verified**: nothing ran on a device. Install, VPN tunnel, notifications
  and the Xray core loading are untested.

## Run the backend

```bash
cd server
cp .env.example .env     # MAGsin: set DOMAIN, ACME_EMAIL, PG_BASE_URL, PG_SUB_PATH
docker compose up -d --build
```

Full deployment and admin workflow: [`server/README.md`](server/README.md).

Local, no Docker:

```bash
PB_BIN=/path/to/pocketbase bash server/scripts/dev-up.sh
node server/scripts/smoke-test.mjs
```

## Build the app

```bash
cd android
./gradlew assembleDebug                                   # fake data
./gradlew assembleDebug -PmagsinUseFakeData=false \
  -PmagsinBaseUrl=https://api.awdns.ir/                   # real backend
```

`magsinBaseUrl` must end with `/`. Cleartext HTTP is allowed only for
`10.0.2.2` / `127.0.0.1` / `localhost` (see `network_security_config.xml`).

### Toolchain kept off the C: drive

Two helper scripts install and use a complete toolchain under `L:\tools`, because
this machine's C: drive has only a few gigabytes free (the Gradle dependency
cache alone is ~800 MB):

```bash
bash tools/setup-android.sh    # SDK 35 + build-tools 35.0.0 and 34.0.0 + Gradle 8.9
bash tools/build-android.sh    # assembleDebug with ANDROID_HOME/GRADLE_USER_HOME on L:
```

`setup-android.sh` needs a JDK 21 already installed (`JAVA_HOME`). It downloads
from Google's repository through the Tencent mirror, because `dl.google.com` is
not reachable from Iranian networks.

Two build-environment facts worth knowing:

- `maven.google.com` is unreachable, so `android/settings.gradle.kts` lists Maven
  Central first and adds Aliyun's mirror of Google Maven **last**. The mirror
  answers `502` for some groups and Gradle treats that as fatal, so it must never
  be the first repository a plugin is looked up in.
- AGP 8.7.3 needs build-tools `34.0.0` even though `compileSdk = 35`; both 34.0.0
  and 35.0.0 are installed.

The debug APK is 169 MB because it ships the Xray core for seven ABIs
(`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, plus legacy `armeabi`/`mips`).
`ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }` would cut it to roughly
a third.

## Design

- Palette: background `#120A22`, card `#1C1233`, elevated `#241645`, accent
  `#7C3AED` / `#A78BFA`, text `#F3EEFF`, secondary `#B3A6D6`, borders `#2E2150`
  / `#3A2A63`.
- Vazirmatn (variable TTF, `res/font/vazirmatn.ttf`), Persian and RTL throughout
  (`LocalLayoutDirection = Rtl`).
- 14–18dp corners, 48dp minimum touch targets, Magsin mark = rounded purple
  square with an `M`.
- Bottom bar: خانه / سرورها / حساب.

## Security notes

- `pg_sub_url` is a PocketBase **hidden** field — not readable by the customer's
  own token.
- No public sign-up; only an admin creates users.
- Auth tokens live in `EncryptedSharedPreferences` and are excluded from backups.
- Sessions are extended with `auth-refresh`; a 401 or `is_active=false` logs out.
- Server-side cache (60s) keeps the panel load low.

## Open questions for you

1. ~~Panel URL and version~~ — resolved: `https://w2.awdns.ir:2083`, PasarGuard
   v5.6.0, subscriptions under `/sub/`. Verified end-to-end.
2. **Domain** — resolved: `api.awdns.ir` → `91.228.23.25` (A record live,
   nothing listening on :443 yet, which is expected until it is deployed).
3. **Split tunnelling** is plumbed (excluded-package set + toggle) but there is
   no app picker UI yet.
4. **Play Store**: `libv2ray.aar` is LGPL-3.0; see `android/app/libs/README.md`
   before publishing.
5. **Not deployed**: the stack has only been run locally. Ports 80/443 must be
   free on `91.228.23.25` for Caddy.
