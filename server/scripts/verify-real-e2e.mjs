#!/usr/bin/env node
/**
 * End-to-end check of the Magsin API against a REAL PasarGuard subscription.
 *
 * Creates a temporary PocketBase user whose `pg_sub_url` is the real link,
 * calls /api/magsin/me and /api/magsin/configs exactly as the Android app does,
 * prints a masked summary and removes the user again.
 *
 * Usage: SUB_URL='https://panel/sub/token' node server/scripts/verify-real-e2e.mjs
 */

const PB = process.env.PB_URL || "http://127.0.0.1:8090";
const ADMIN_EMAIL = process.env.PB_ADMIN_EMAIL || "admin@magsin.local";
const ADMIN_PASS = process.env.PB_ADMIN_PASS || "MagsinAdmin12345";
const SUB_URL = process.env.SUB_URL;
const USERNAME = "real_panel_check";
const PASSWORD = "RealPanelCheck12345";

if (!SUB_URL) {
  console.error("set SUB_URL");
  process.exit(2);
}

const mask = (s) => {
  const v = String(s ?? "");
  return v.length <= 8 ? v : `${v.slice(0, 4)}…${v.slice(-4)}`;
};

async function api(path, { method = "GET", token, body } = {}) {
  const res = await fetch(PB + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: token } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  return { status: res.status, data };
}

let failures = 0;
const check = (name, ok, detail) => {
  console.log(`  ${ok ? "PASS" : "FAIL"}  ${name}${!ok && detail ? ` -> ${detail}` : ""}`);
  if (!ok) failures++;
};

async function main() {
  const admin = await api("/api/collections/_superusers/auth-with-password", {
    method: "POST",
    body: { identity: ADMIN_EMAIL, password: ADMIN_PASS },
  });
  const adminToken = admin.data?.token;
  if (!adminToken) throw new Error("superuser login failed");

  // Clean up a previous run.
  const existing = await api(
    `/api/collections/users/records?filter=${encodeURIComponent(`username='${USERNAME}'`)}`,
    { token: adminToken },
  );
  for (const item of existing.data?.items || []) {
    await api(`/api/collections/users/records/${item.id}`, { method: "DELETE", token: adminToken });
  }

  const created = await api("/api/collections/users/records", {
    method: "POST",
    token: adminToken,
    body: {
      username: USERNAME,
      password: PASSWORD,
      passwordConfirm: PASSWORD,
      is_active: true,
      pg_sub_url: SUB_URL,
      plan_note: "تست پنل واقعی",
    },
  });
  check("create temp user with real sub url", created.status === 200, JSON.stringify(created.data));

  const login = await api("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: USERNAME, password: PASSWORD },
  });
  check("login as the customer", login.status === 200);
  const token = login.data?.token;

  console.log("\n--- GET /api/magsin/me ---");
  const me = await api("/api/magsin/me", { token });
  console.log("status:", me.status);
  if (me.status === 200) {
    const d = me.data;
    console.log(
      JSON.stringify(
        {
          username: mask(d.username),
          status: d.status,
          is_active: d.is_active,
          can_connect: d.can_connect,
          block_reason: d.block_reason,
          used_traffic_gib: +(d.used_traffic / 1024 ** 3).toFixed(2),
          data_limit_gib: d.data_limit ? +(d.data_limit / 1024 ** 3).toFixed(2) : null,
          expire_at: d.expire_at,
          days_left: d.days_left,
          plan_note: d.plan_note,
          cached: d.cached,
        },
        null,
        2,
      ),
    );
  } else {
    console.log(JSON.stringify(me.data));
  }

  check("/me returns 200", me.status === 200, JSON.stringify(me.data));
  check("/me can_connect", me.data?.can_connect === true);
  check("/me reports a real data limit", (me.data?.data_limit ?? 0) > 0);
  check("/me reports real usage", (me.data?.used_traffic ?? 0) > 0);
  check("/me has no provider leak", !("proxy_settings" in (me.data || {})));
  check("/me has no subscription url", !("subscription_url" in (me.data || {})));
  check("/me support url present", typeof me.data?.support_url === "string");

  console.log("\n--- GET /api/magsin/configs ---");
  const cfg = await api("/api/magsin/configs", { token });
  console.log("status:", cfg.status, "count:", cfg.data?.count);

  const list = cfg.data?.configs || [];
  for (const c of list) {
    console.log(
      `  - ${c.protocol.toUpperCase()} · ${c.security}/${c.transport} · ${mask(c.address)}:${c.port} · cc=${c.country_code || "-"} · "${c.name}"`,
    );
  }

  // Transport parameters matter: without path/host the WS outbound cannot work.
  console.log("\n--- transport parameters of each raw link ---");
  for (const c of list) {
    let params = [];
    try {
      const u = new URL(c.raw_link);
      params = [...u.searchParams.keys()];
      const interesting = ["type", "security", "path", "sni", "fp", "alpn", "flow"];
      const shown = interesting
        .filter((k) => u.searchParams.has(k))
        .map((k) => `${k}=${k === "sni" ? mask(u.searchParams.get(k)) : u.searchParams.get(k)}`);
      const host = u.searchParams.get("host");
      console.log(`  ${c.name.slice(0, 28)} -> ${shown.join(" ")}${host ? ` host=${mask(host)}` : " host=<none>"}`);
      console.log(`      all params: ${params.join(", ")}`);
    } catch {
      console.log(`  ${c.name} -> raw_link is not a URL (vmess?)`);
    }
  }

  check("/configs returns 200", cfg.status === 200, JSON.stringify(cfg.data));
  check("/configs has entries", list.length > 0, String(list.length));
  check("every config has a raw link", list.every((c) => (c.raw_link || "").includes("://")));
  check("every config has an address", list.every((c) => !!c.address));
  check("every config has a port", list.every((c) => Number(c.port) > 0));
  check("no duplicate ids", new Set(list.map((c) => c.id)).size === list.length);
  check(
    "no bogus country codes from size units",
    list.every((c) => c.country_code !== "GB" || /\bGB\b\s*-/.test(c.name)),
    list.map((c) => `${c.name}=${c.country_code}`).join(" | "),
  );

  // Cache should serve the second call.
  const again = await api("/api/magsin/me", { token });
  check("second /me served from cache", again.data?.cached === true);

  // Clean up.
  const del = await api(`/api/collections/users/records/${created.data?.id}`, {
    method: "DELETE",
    token: adminToken,
  });
  check("temp user removed", del.status === 204, String(del.status));

  console.log(failures === 0 ? "\nALL REAL-PANEL CHECKS PASSED" : `\n${failures} FAILURE(S)`);
  process.exit(failures === 0 ? 0 : 1);
}

main().catch((err) => {
  console.error("failed:", err.message);
  process.exit(2);
});
