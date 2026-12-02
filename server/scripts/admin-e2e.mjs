#!/usr/bin/env node
/**
 * End-to-end test for the web admin panel API.
 *
 * Needs a running PocketBase (with these hooks + migrations) and the mock
 * PasarGuard panel (which implements the admin API used for provisioning).
 *
 *   PB_URL=http://127.0.0.1:8090 \
 *   PB_ADMIN_EMAIL=admin@magsin.local PB_ADMIN_PASS=... \
 *   node server/scripts/admin-e2e.mjs
 *
 * It creates real users and deletes them again at the end.
 */

const PB = (process.env.PB_URL || "http://127.0.0.1:8090").replace(/\/+$/, "");
const ADMIN_EMAIL = process.env.PB_ADMIN_EMAIL || "admin@magsin.local";
const ADMIN_PASS = process.env.PB_ADMIN_PASS || "MagsinAdmin12345";
const MOCK = (process.env.MOCK_URL || "http://127.0.0.1:8080").replace(/\/+$/, "");

let passed = 0;
let failed = 0;

function check(name, condition, detail) {
  if (condition) {
    passed++;
    console.log("  ok   " + name);
  } else {
    failed++;
    console.error("  FAIL " + name + (detail ? " -> " + JSON.stringify(detail) : ""));
  }
}

async function call(path, { method = "GET", token, body } = {}) {
  const headers = { Accept: "application/json" };
  if (token) headers.Authorization = "Bearer " + token;
  if (body !== undefined) headers["Content-Type"] = "application/json";

  const res = await fetch(PB + path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch (err) {
    json = { raw: text };
  }
  return { status: res.status, json, text };
}

function randomSuffix() {
  return Math.random().toString(36).slice(2, 8);
}

async function main() {
  console.log("admin panel e2e → " + PB);

  // --- panel page is served --------------------------------------------
  const page = await fetch(PB + "/panel/");
  const pageText = await page.text();
  check("GET /panel/ serves the admin page", page.status === 200 && /Magsin/.test(pageText), {
    status: page.status,
  });

  // --- superuser login ---------------------------------------------------
  const login = await call("/api/collections/_superusers/auth-with-password", {
    method: "POST",
    body: { identity: ADMIN_EMAIL, password: ADMIN_PASS },
  });
  check("superuser login", login.status === 200 && !!login.json?.token, login.json);
  const token = login.json?.token;
  if (!token) throw new Error("cannot continue without a superuser token");

  // --- auth is required --------------------------------------------------
  const anon = await call("/api/magsin/admin/meta");
  check("admin API rejects anonymous calls", anon.status === 401 || anon.status === 403, {
    status: anon.status,
  });

  // --- panel connectivity ------------------------------------------------
  const ping = await call("/api/magsin/admin/ping", { method: "POST", token });
  check("panel ping works", ping.status === 200 && ping.json?.ok === true, ping.json);

  const meta = await call("/api/magsin/admin/meta", { token });
  check(
    "meta reports the panel and its groups",
    meta.status === 200 && meta.json?.panel_ok === true && meta.json?.groups?.length >= 1,
    meta.json
  );
  const groupId = meta.json?.groups?.[0]?.id;

  // --- create with manual credentials ------------------------------------
  const username = "e2e" + randomSuffix();
  const password = "ManualPass!" + randomSuffix();

  const created = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: {
      username,
      password,
      data_limit_gb: 25,
      expire_days: 30,
      note: "e2e",
      group_ids: groupId === undefined ? undefined : [groupId],
    },
  });

  check("create returns 201", created.status === 201, created.json);
  const subUrl = created.json?.panel?.subscription_url;
  check("subscription link is returned", typeof subUrl === "string" && subUrl.startsWith(MOCK), {
    subUrl,
  });
  check("credentials are echoed back", created.json?.credentials?.username === username, created.json?.credentials);
  check("plan note mentions the quota", /25 GB/.test(created.json?.user?.plan_note || ""), created.json?.user);

  // --- the app can log in and read its subscription ----------------------
  const userLogin = await call("/api/collections/users/auth-with-password", {
    method: "POST",
    body: { identity: username, password },
  });
  check("created user can sign in to the app", userLogin.status === 200 && !!userLogin.json?.token, userLogin.json);
  const userToken = userLogin.json?.token;

  if (userToken) {
    const me = await call("/api/magsin/me", { token: userToken });
    check(
      "/api/magsin/me returns the provisioned plan",
      me.status === 200 &&
        me.json?.username === username &&
        me.json?.data_limit === 25 * 1024 ** 3 &&
        me.json?.can_connect === true,
      me.json
    );
    check("days_left is about 30", Math.abs((me.json?.days_left ?? 0) - 30) <= 1, me.json?.days_left);

    const configs = await call("/api/magsin/configs", { token: userToken });
    check("configs are served from the panel subscription", configs.status === 200 && configs.json?.count > 0, {
      status: configs.status,
      count: configs.json?.count,
    });
    check(
      "config transports look right",
      Array.isArray(configs.json?.configs) &&
        configs.json.configs.every((c) => c.address && c.protocol && c.transport),
      configs.json?.configs?.[0]
    );
  }

  // --- duplicate is refused ---------------------------------------------
  const duplicate = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: { username, password: "AnotherPass!1", data_limit_gb: 5, expire_days: 5 },
  });
  check("duplicate username is refused", duplicate.status === 409, duplicate.json);

  // --- invalid input -----------------------------------------------------
  const badUsername = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: { username: "a b", password: "whatever1", data_limit_gb: 5 },
  });
  check("invalid username is rejected", badUsername.status === 422, badUsername.json);

  const specialChars = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: { username: "bad_name!", password: "whatever1", data_limit_gb: 5 },
  });
  check(
    "special characters in username are rejected",
    specialChars.status === 422,
    specialChars.json
  );

  // Usernames may be as short as one character now.
  const shortName = "q";
  const shortUser = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: { username: shortName, password: "ShortPass1", data_limit_gb: 1, expire_days: 5 },
  });
  check(
    "a one character username is accepted",
    shortUser.status === 201 || shortUser.status === 409,
    shortUser.json
  );

  // --- random credentials -----------------------------------------------
  const generated = await call("/api/magsin/admin/users", {
    method: "POST",
    token,
    body: { data_limit_gb: 0, expire_days: 0 },
  });
  check("random creation succeeds", generated.status === 201, generated.json);
  check(
    "random username/password are flagged as generated",
    generated.json?.generated?.username === true && generated.json?.generated?.password === true,
    generated.json?.generated
  );

  const genUsername = generated.json?.credentials?.username;
  const genPassword = generated.json?.credentials?.password;
  check(
    "generated username is short and alphanumeric",
    typeof genUsername === "string" &&
      /^[a-z0-9]{6}$/.test(genUsername) &&
      typeof genPassword === "string" &&
      genPassword.length >= 12,
    { genUsername, genPasswordLength: genPassword?.length }
  );

  if (genUsername) {
    const genLogin = await call("/api/collections/users/auth-with-password", {
      method: "POST",
      body: { identity: genUsername, password: genPassword },
    });
    check("generated credentials can sign in", genLogin.status === 200, genLogin.json);
  }

  // --- bulk creation -----------------------------------------------------
  const bulk = await call("/api/magsin/admin/users/bulk", {
    method: "POST",
    token,
    body: {
      count: 3,
      username_length: 4,
      data_limit_gb: 5,
      expire_days: 30,
      note: "e2e-bulk",
      group_ids: groupId === undefined ? undefined : [groupId],
    },
  });
  check("bulk create returns 201", bulk.status === 201, bulk.json);

  const bulkCreated = bulk.json?.created || [];
  check("bulk created the requested number", bulkCreated.length === 3, {
    got: bulkCreated.length,
    errors: bulk.json?.errors,
  });
  check(
    "bulk usernames are short and alphanumeric",
    bulkCreated.length === 3 &&
      bulkCreated.every((item) => /^[a-z0-9]{4}$/.test(item.credentials.username)),
    bulkCreated.map((item) => item.credentials.username)
  );
  check(
    "bulk users carry their subscription link",
    bulkCreated.length === 3 &&
      bulkCreated.every(
        (item) =>
          typeof item.panel?.subscription_url === "string" &&
          item.panel.subscription_url.startsWith(MOCK)
      ),
    bulkCreated[0]?.panel
  );
  check(
    "bulk users are marked as bulk in the app",
    bulkCreated.every((item) => item.user.provision_source === "admin_panel_bulk"),
    bulkCreated[0]?.user?.provision_source
  );

  if (bulkCreated[0]) {
    const bulkLogin = await call("/api/collections/users/auth-with-password", {
      method: "POST",
      body: {
        identity: bulkCreated[0].credentials.username,
        password: bulkCreated[0].credentials.password,
      },
    });
    check("a bulk created user can sign in", bulkLogin.status === 200, bulkLogin.json);
  }

  const bulkTooMany = await call("/api/magsin/admin/users/bulk", {
    method: "POST",
    token,
    body: { count: 0, data_limit_gb: 1, expire_days: 5 },
  });
  check("bulk rejects an out of range count", bulkTooMany.status === 422, bulkTooMany.json);

  // --- statistics --------------------------------------------------------
  const stats = await call("/api/magsin/admin/stats", { token });
  check(
    "stats returns a 14 day series",
    stats.status === 200 && Array.isArray(stats.json?.series) && stats.json.series.length === 14,
    { status: stats.status, points: stats.json?.series?.length }
  );

  const unlimited = await call("/api/magsin/admin/users?perPage=50", { token });
  check(
    "stats counts match the user list",
    stats.json?.totals?.users === unlimited.json?.totalItems,
    { stats: stats.json?.totals?.users, list: unlimited.json?.totalItems }
  );
  check(
    "stats count the recent creations",
    (stats.json?.totals?.created_7d || 0) >= 5 &&
      (stats.json?.totals?.active || 0) >= 5 &&
      (stats.json?.totals?.quota_bytes || 0) > 0,
    stats.json?.totals
  );
  check(
    "stats report the panel state",
    stats.json?.panel?.ok === true && (stats.json?.panel?.groups || 0) >= 1,
    stats.json?.panel
  );
  check(
    "stats series sums to the last two weeks of creations",
    (stats.json?.series || []).reduce((sum, point) => sum + point.count, 0) >= 5,
    stats.json?.series
  );
  check(
    "list includes the created users",
    unlimited.status === 200 &&
      (unlimited.json?.items || []).some((u) => u.username === username) &&
      (unlimited.json?.items || []).some((u) => u.username === genUsername),
    { total: unlimited.json?.totalItems }
  );

  // --- delete removes both sides ----------------------------------------
  const targetId = created.json?.user?.id;
  if (targetId) {
    const removed = await call("/api/magsin/admin/users/" + targetId, { method: "DELETE", token });
    check("delete succeeds", removed.status === 200, removed.json);

    const afterDelete = await call("/api/collections/users/auth-with-password", {
      method: "POST",
      body: { identity: username, password },
    });
    check("deleted user can no longer sign in", afterDelete.status === 400 || afterDelete.status === 401, {
      status: afterDelete.status,
    });

    const panelUsers = await fetch(
      MOCK + "/api/users?username=" + encodeURIComponent(username),
      { headers: { Authorization: "Bearer mock-admin-token" } }
    ).then((r) => r.json());
    check("panel user was removed too", (panelUsers.users || []).length === 0, panelUsers);
  }

  // --- cleanup -----------------------------------------------------------
  const generatedId = generated.json?.user?.id;
  if (generatedId) {
    await call("/api/magsin/admin/users/" + generatedId, { method: "DELETE", token });
  }

  let bulkDeleted = 0;
  for (const item of bulkCreated) {
    if (!item.user?.id) continue;
    const removed = await call("/api/magsin/admin/users/" + item.user.id, { method: "DELETE", token });
    if (removed.status === 200) bulkDeleted++;
  }
  check("bulk users can be deleted again", bulkDeleted === bulkCreated.length, {
    deleted: bulkDeleted,
    created: bulkCreated.length,
  });

  if (shortUser.json?.user?.id) {
    await call("/api/magsin/admin/users/" + shortUser.json.user.id, { method: "DELETE", token });
  }

  console.log("\n" + passed + " passed, " + failed + " failed");
  if (failed > 0) process.exit(1);
}

main().catch((err) => {
  console.error("e2e crashed:", err);
  process.exit(1);
});
