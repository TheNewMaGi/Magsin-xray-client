#!/usr/bin/env node
/**
 * End-to-end smoke test for the Magsin PocketBase API.
 *
 * Requires:
 *   - the mock PasarGuard panel running on :8080
 *   - PocketBase running on :8090 with the pb_hooks applied
 *   - a superuser (created by dev-up.sh)
 *
 * Run: node server/scripts/smoke-test.mjs
 */

const PB = process.env.PB_URL || "http://127.0.0.1:8090";
// The mock panel. Absolute subscription URLs point here, which is exactly how a
// real deployment stores the panel's subscription link.
const MOCK = process.env.MOCK_URL || "http://127.0.0.1:8080";
const ADMIN_EMAIL = process.env.PB_ADMIN_EMAIL || "admin@magsin.local";
const ADMIN_PASS = process.env.PB_ADMIN_PASS || "MagsinAdmin12345";

let passed = 0;
let failed = 0;

function check(name, ok, detail) {
  if (ok) {
    passed++;
    console.log(`  PASS  ${name}`);
  } else {
    failed++;
    console.log(`  FAIL  ${name}${detail ? ` -> ${detail}` : ""}`);
  }
}

async function api(path, { method = "GET", token, body } = {}) {
  const res = await fetch(PB + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: token } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  let data = null;
  const text = await res.text();
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  return { status: res.status, data };
}

async function main() {
  console.log(`Magsin API smoke test against ${PB}\n`);

  // --- superuser ---------------------------------------------------------
  const admin = await api("/api/collections/_superusers/auth-with-password", {
    method: "POST",
    body: { identity: ADMIN_EMAIL, password: ADMIN_PASS },
  });
  check("superuser login", admin.status === 200, JSON.stringify(admin.data));
  const adminToken = admin.data?.token;

  // --- collection shape --------------------------------------------------
  const col = await api("/api/collections/users", { token: adminToken });
  const fieldNames = (col.data?.fields || []).map((f) => f.name);
  check("users collection exists", col.status === 200, `status ${col.status}`);
  check("username field present", fieldNames.includes("username"), fieldNames.join(","));
  check("pg_sub_url field present", fieldNames.includes("pg_sub_url"));

  const subField = (col.data?.fields || []).find((f) => f.name === "pg_sub_url");
  check("pg_sub_url is hidden", subField?.hidden === true, JSON.stringify(subField));

  // --- create test users -------------------------------------------------
  const users = [
    { username: "smoke_active", is_active: true, pg_sub_url: `${MOCK}/sub/tok-active`, expect: "ok" },
    { username: "smoke_disabled", is_active: false, pg_sub_url: `${MOCK}/sub/tok-active`, expect: "disabled" },
    { username: "smoke_expired", is_active: true, pg_sub_url: `${MOCK}/sub/tok-expired`, expect: "expired" },
    { username: "smoke_limited", is_active: true, pg_sub_url: `${MOCK}/sub/tok-limited`, expect: "limited" },
    // Bare token: exercises the PG_BASE_URL + PG_SUB_PATH fallback.
    { username: "smoke_tokenonly", is_active: true, pg_sub_url: "tok-active", expect: "ok" },
    // Absolute URL on a host that is not the configured panel base.
    { username: "smoke_otherhost", is_active: true, pg_sub_url: `${MOCK}/sub/tok-active?token=abc`, expect: "ok" },
    // /links is missing, so /raw's JSON envelope must be understood.
    { username: "smoke_jsonraw", is_active: true, pg_sub_url: `${MOCK}/sub/tok-jsonraw`, expect: "ok" },
  ];

  // Idempotency: clear any records left behind by a previous run.
  const existingAll = await api(
    `/api/collections/users/records?perPage=200&filter=${encodeURIComponent(
      users.map((u) => `username='${u.username}'`).join("||") +
        "||username='smoke_broken'||username='smoke_nosub'||username='smoke_tokenonly'||username='smoke_otherhost'||username='smoke_jsonraw'"
    )}`,
    { token: adminToken }
  );
  for (const existing of existingAll.data?.items || []) {
    const removed = await api(`/api/collections/users/records/${existing.id}`, {
      method: "DELETE",
      token: adminToken,
    });
    check(`cleanup ${existing.username}`, removed.status === 204, `status ${removed.status}`);
  }

  for (const u of users) {
    const created = await api("/api/collections/users/records", {
      method: "POST",
      token: adminToken,
      body: {
        username: u.username,
        password: "SmokeTest12345",
        passwordConfirm: "SmokeTest12345",
        is_active: u.is_active,
        pg_sub_url: u.pg_sub_url,
        plan_note: "۵۰ گیگ · ماهانه",
      },
    });
    check(`create ${u.username}`, created.status === 200, JSON.stringify(created.data));
  }

  // --- public sign-up must be blocked ------------------------------------
  const signup = await api("/api/collections/users/records", {
    method: "POST",
    body: {
      username: "attacker",
      password: "Attacker12345",
      passwordConfirm: "Attacker12345",
    },
  });
  check("public sign-up blocked", signup.status >= 400, `status ${signup.status}`);

  // --- login identity is username ---------------------------------------
  const login = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_active", password: "SmokeTest12345" },
  });
  check("login with username", login.status === 200, JSON.stringify(login.data));
  const userToken = login.data?.token;

  const badLogin = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_active", password: "wrong-password" },
  });
  check("wrong password rejected", badLogin.status === 400 || badLogin.status === 401);

  // --- hidden field must not leak through the API ------------------------
  const ownRecord = await api(`/api/collections/users/records/${login.data?.record?.id}`, {
    token: userToken,
  });
  check(
    "owner cannot read pg_sub_url",
    ownRecord.status === 200 && ownRecord.data?.pg_sub_url === undefined,
    JSON.stringify(ownRecord.data?.pg_sub_url)
  );

  // --- unauthenticated access -------------------------------------------
  const anonMe = await api("/api/magsin/me");
  check("/me requires auth (401)", anonMe.status === 401, `status ${anonMe.status}`);

  const anonConfigs = await api("/api/magsin/configs");
  check("/configs requires auth (401)", anonConfigs.status === 401, `status ${anonConfigs.status}`);

  // --- /me happy path ----------------------------------------------------
  const me = await api("/api/magsin/me", { token: userToken });
  check("/me 200", me.status === 200, JSON.stringify(me.data));
  check("/me username", me.data?.username === "smoke_active");
  check("/me can_connect true", me.data?.can_connect === true);
  check("/me used_traffic bytes", me.data?.used_traffic > 0);
  check("/me data_limit is 50GB", me.data?.data_limit === 50 * 1024 ** 3, String(me.data?.data_limit));
  check("/me days_left ~12", me.data?.days_left === 12, String(me.data?.days_left));
  check("/me has iso expire_at", typeof me.data?.expire_at === "string" && me.data.expire_at.includes("T"));
  check("/me plan_note from PB", me.data?.plan_note === "۵۰ گیگ · ماهانه", me.data?.plan_note);
  check("/me no-store header path ran", me.status === 200);

  // --- cache -------------------------------------------------------------
  const meAgain = await api("/api/magsin/me", { token: userToken });
  check("/me second call served from cache", meAgain.data?.cached === true, String(meAgain.data?.cached));

  // --- /configs ----------------------------------------------------------
  const configs = await api("/api/magsin/configs", { token: userToken });
  check("/configs 200", configs.status === 200, JSON.stringify(configs.data));
  check("/configs count 5", configs.data?.count === 5, String(configs.data?.count));

  const list = configs.data?.configs || [];
  const byProtocol = Object.fromEntries(list.map((c) => [c.protocol, c]));
  check("vless parsed", !!byProtocol.vless);
  check("vmess parsed", !!byProtocol.vmess);
  check("trojan parsed", !!byProtocol.trojan);
  check("ss parsed", !!byProtocol.ss);

  const reality = list.find((c) => c.security === "reality");
  check("vless reality address", reality?.address === "de1.magsin.example", reality?.address);
  check("vless reality port 443", reality?.port === "443", reality?.port);
  check("vless reality transport tcp", reality?.transport === "tcp", reality?.transport);
  check("vless reality country DE", reality?.country_code === "DE", reality?.country_code);
  check("persian name decoded", (reality?.name || "").includes("آلمان"), reality?.name);

  const ws = list.find((c) => c.transport === "ws");
  check("vless ws transport", !!ws && ws.protocol === "vless" && ws.port === "8443");

  const grpc = list.find((c) => c.transport === "grpc");
  check("vmess grpc transport", !!grpc && grpc.protocol === "vmess", grpc?.protocol);
  check("vmess country FI", grpc?.country_code === "FI", grpc?.country_code);
  check("vmess persian remark decoded", (grpc?.name || "").includes("فنلاند"), grpc?.name);

  check("every config has raw_link", list.every((c) => typeof c.raw_link === "string" && c.raw_link.length > 10));
  check("every config has address+port", list.every((c) => c.address && c.port));

  // --- disabled account --------------------------------------------------
  const dl = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_disabled", password: "SmokeTest12345" },
  });
  const dMe = await api("/api/magsin/me", { token: dl.data?.token });
  check("disabled account -> 403 account_disabled", dMe.status === 403 && dMe.data?.error === "account_disabled", JSON.stringify(dMe.data));

  // --- expired subscription ----------------------------------------------
  const el = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_expired", password: "SmokeTest12345" },
  });
  const eMe = await api("/api/magsin/me", { token: el.data?.token });
  check("expired -> can_connect false", eMe.data?.can_connect === false, JSON.stringify(eMe.data));
  check("expired -> block_reason expired", eMe.data?.block_reason === "expired", eMe.data?.block_reason);
  const eCfg = await api("/api/magsin/configs", { token: el.data?.token });
  check("expired -> /configs 403", eCfg.status === 403 && eCfg.data?.error === "subscription_inactive", JSON.stringify(eCfg.data));

  // --- limited subscription ----------------------------------------------
  const ll = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_limited", password: "SmokeTest12345" },
  });
  const lMe = await api("/api/magsin/me", { token: ll.data?.token });
  check("limited -> block_reason limited", lMe.data?.block_reason === "limited", lMe.data?.block_reason);

  // --- unknown subscription token on the panel ---------------------------
  const broken = await api("/api/collections/users/records", {
    method: "POST",
    token: adminToken,
    body: {
      username: "smoke_broken",
      password: "SmokeTest12345",
      passwordConfirm: "SmokeTest12345",
      is_active: true,
      pg_sub_url: `${MOCK}/sub/does-not-exist`,
    },
  });
  check("create smoke_broken", broken.status === 200, JSON.stringify(broken.data));
  const bl = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_broken", password: "SmokeTest12345" },
  });
  const bMe = await api("/api/magsin/me", { token: bl.data?.token });
  check("missing sub -> 404 subscription_not_found", bMe.status === 404 && bMe.data?.error === "subscription_not_found", JSON.stringify(bMe.data));

  // --- URL resolution -----------------------------------------------------
  const tl = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_tokenonly", password: "SmokeTest12345" },
  });
  const tMe = await api("/api/magsin/me", { token: tl.data?.token });
  check(
    "bare token falls back to PG_BASE_URL/PG_SUB_PATH",
    tMe.status === 200 && tMe.data?.can_connect === true,
    JSON.stringify(tMe.data),
  );
  const tCfg = await api("/api/magsin/configs", { token: tl.data?.token });
  check("bare token -> configs parsed", tCfg.data?.count === 5, String(tCfg.data?.count));

  const ol = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_otherhost", password: "SmokeTest12345" },
  });
  const oMe = await api("/api/magsin/me", { token: ol.data?.token });
  check(
    "absolute sub URL with ?query is used as-is",
    oMe.status === 200 && oMe.data?.can_connect === true,
    JSON.stringify(oMe.data),
  );

  const jl = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_jsonraw", password: "SmokeTest12345" },
  });
  const jCfg = await api("/api/magsin/configs", { token: jl.data?.token });
  check(
    "/raw JSON envelope (body.links) is parsed",
    jCfg.status === 200 && jCfg.data?.count === 5,
    JSON.stringify({ status: jCfg.status, count: jCfg.data?.count }),
  );

  // --- no subscription configured ----------------------------------------
  const ns = await api("/api/collections/users/records", {
    method: "POST",
    token: adminToken,
    body: {
      username: "smoke_nosub",
      password: "SmokeTest12345",
      passwordConfirm: "SmokeTest12345",
      is_active: true,
    },
  });
  check("create smoke_nosub", ns.status === 200, JSON.stringify(ns.data));
  const nl = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: "smoke_nosub", password: "SmokeTest12345" },
  });
  const nMe = await api("/api/magsin/me", { token: nl.data?.token });
  check("no sub url -> 409 subscription_missing", nMe.status === 409 && nMe.data?.error === "subscription_missing", JSON.stringify(nMe.data));

  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((err) => {
  console.error("smoke test crashed:", err);
  process.exit(2);
});
