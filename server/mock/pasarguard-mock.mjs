/**
 * Local PasarGuard stand-in for testing the Magsin hooks without a real panel.
 *
 * Subscription routes (verified against PasarGuard v5.6.0):
 *   GET /sub/:token        auto format
 *   GET /sub/:token/info   SubscriptionUserResponse JSON
 *   GET /sub/:token/raw    newline separated share links
 *   GET /sub/:token/:fmt
 *
 * Admin routes (used by the web admin panel):
 *   POST   /api/admin/token      form {username,password} -> {access_token}
 *   GET    /api/system
 *   GET    /api/groups
 *   GET    /api/users?username=
 *   POST   /api/user             creates a user, returns subscription_url
 *   DELETE /api/user/:username
 *
 * Run:  bun server/mock/pasarguard-mock.mjs  (or node, Bun-compatible only)
 */

const PORT = Number(process.env.MOCK_PORT || 8080);
const SUB_PATH = (process.env.MOCK_SUB_PATH || "sub").replace(/^\/+|\/+$/g, "");

const ADMIN_USER = process.env.MOCK_ADMIN_USER || "admin";
const ADMIN_PASS = process.env.MOCK_ADMIN_PASS || "mockpass";
const ADMIN_TOKEN = process.env.MOCK_ADMIN_TOKEN || "mock-admin-token";

const GB = 1024 ** 3;

const USERS = {
  "tok-active": {
    id: 1042,
    username: "user_1042",
    status: "active",
    used_traffic: Math.round(18.4 * GB),
    lifetime_used_traffic: Math.round(41 * GB),
    data_limit: 50 * GB,
    expire: new Date(Date.now() + 12 * 86400000).toISOString(),
    online_at: new Date().toISOString(),
    group_names: ["Premium"],
  },
  "tok-expired": {
    id: 1043,
    username: "user_1043",
    status: "expired",
    used_traffic: 5 * GB,
    lifetime_used_traffic: 5 * GB,
    data_limit: 30 * GB,
    expire: new Date(Date.now() - 3 * 86400000).toISOString(),
    online_at: null,
    group_names: ["Basic"],
  },
  "tok-limited": {
    id: 1044,
    username: "user_1044",
    status: "limited",
    used_traffic: 20 * GB,
    lifetime_used_traffic: 20 * GB,
    data_limit: 20 * GB,
    expire: new Date(Date.now() + 20 * 86400000).toISOString(),
    online_at: null,
    group_names: ["Basic"],
  },
};

const LINKS = [
  "vless://8f3a1c2e-4b7d-4c1a-9f2e-1d3b5a7c9e01@de1.magsin.example:443?type=tcp&security=reality&pbk=xR1s2Jc3&fp=chrome&sni=www.microsoft.com&sid=6ba7&flow=xtls-rprx-vision#%F0%9F%87%A9%F0%9F%87%AA%20%D8%A2%D9%84%D9%85%D8%A7%D9%86%20%C2%B7%20%D9%81%D8%B1%D8%A7%D9%86%DA%A9%D9%81%D9%88%D8%B1%D8%AA",
  "vless://8f3a1c2e-4b7d-4c1a-9f2e-1d3b5a7c9e01@nl1.magsin.example:8443?type=ws&security=tls&sni=nl1.magsin.example&path=%2Fws&host=nl1.magsin.example#%F0%9F%87%B3%F0%9F%87%B1%20%D9%87%D9%84%D9%86%D8%AF%20%C2%B7%20%D8%A2%D9%85%D8%B3%D8%AA%D8%B1%D8%AF%D8%A7%D9%85",
  "trojan://Tr0j4nP4ss@tr1.magsin.example:443?type=tcp&security=tls&sni=tr1.magsin.example#%F0%9F%87%B9%F0%9F%87%B7%20%D8%AA%D8%B1%DA%A9%DB%8C%D9%87%20%C2%B7%20%D8%A7%D8%B3%D8%AA%D8%A7%D9%86%D8%A8%D9%88%D9%84",
  "vmess://" +
    Buffer.from(
      JSON.stringify({
        v: "2",
        ps: "🇫🇮 فنلاند · هلسینکی",
        add: "fi1.magsin.example",
        port: "2053",
        id: "8f3a1c2e-4b7d-4c1a-9f2e-1d3b5a7c9e01",
        aid: "0",
        net: "grpc",
        type: "none",
        host: "",
        path: "grpcsvc",
        tls: "tls",
        sni: "fi1.magsin.example",
      })
    ).toString("base64"),
  "ss://" +
    Buffer.from("aes-256-gcm:Sh4d0wP4ss").toString("base64url") +
    "@se1.magsin.example:8388#%F0%9F%87%B8%F0%9F%87%AA%20%D8%B3%D9%88%D8%A6%D8%AF",
];

/** Users created through the admin API: token -> user object. */
const CREATED = {};
let nextId = 5000;

const GROUPS = [
  { id: 1, name: "Premium", is_disabled: false },
  { id: 2, name: "Basic", is_disabled: false },
];

function json(status, payload) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}

function findCreated(username) {
  for (const token of Object.keys(CREATED)) {
    if (CREATED[token].username === username) return { token, user: CREATED[token] };
  }
  return null;
}

async function handleAdmin(req, url, parts) {
  const path = "/" + parts.slice(1).join("/");

  if (req.method === "POST" && path === "/admin/token") {
    const text = await req.text();
    const params = new URLSearchParams(text);
    const user = params.get("username");
    const pass = params.get("password");
    if (user === ADMIN_USER && pass === ADMIN_PASS) {
      return json(200, { access_token: ADMIN_TOKEN, token_type: "bearer" });
    }
    return json(401, { detail: "Incorrect username or password" });
  }

  const auth = req.headers.get("authorization") || "";
  if (auth !== "Bearer " + ADMIN_TOKEN) {
    return json(401, { detail: "Not authenticated" });
  }

  if (path === "/system" && req.method === "GET") {
    return json(200, { version: "5.6.0-mock" });
  }

  if (path === "/groups" && req.method === "GET") return json(200, GROUPS);

  if (path === "/inbounds" && req.method === "GET") {
    return json(200, { vless: [{ tag: "VLESS TCP REALITY" }, { tag: "VLESS WS" }] });
  }

  if (path === "/users" && req.method === "GET") {
    const wanted = url.searchParams.get("username");
    const list = [];
    for (const token of Object.keys(CREATED)) {
      const user = CREATED[token];
      if (!wanted || user.username === wanted) list.push({ ...user, subscription_url: user.subscription_url });
    }
    for (const token of Object.keys(USERS)) {
      const user = USERS[token];
      if (!wanted || user.username === wanted) {
        list.push({ ...user, subscription_url: `${url.origin}/${SUB_PATH}/${token}` });
      }
    }
    return json(200, { users: list, total: list.length });
  }

  if (path === "/user" && req.method === "POST") {
    const body = await req.json().catch(() => null);
    if (!body || !body.username) return json(422, { detail: [{ loc: ["body", "username"], msg: "required" }] });

    if (findCreated(body.username) || Object.values(USERS).some((u) => u.username === body.username)) {
      return json(409, { detail: "User already exists" });
    }

    // A group-based payload is what PasarGuard expects; reject anything else
    // so the client's fallback chain is exercised.
    if (!Array.isArray(body.group_ids) && !body.proxies) {
      return json(422, { detail: [{ loc: ["body"], msg: "group_ids or proxies required" }] });
    }

    const token = "tok_" + Math.random().toString(36).slice(2, 12);
    const expire =
      typeof body.expire === "number" && body.expire > 0
        ? new Date(body.expire * 1000).toISOString()
        : null;

    const user = {
      id: nextId++,
      username: body.username,
      status: body.status || "active",
      used_traffic: 0,
      lifetime_used_traffic: 0,
      data_limit: Number(body.data_limit || 0),
      expire,
      online_at: null,
      group_names: (body.group_ids || []).map(
        (id) => (GROUPS.find((g) => String(g.id) === String(id)) || { name: String(id) }).name
      ),
      note: body.note || "",
      group_ids: Array.isArray(body.group_ids) ? body.group_ids : [],
      subscription_url: `${url.origin}/${SUB_PATH}/${token}`,
    };

    CREATED[token] = user;
    return json(200, user);
  }

  const deleteMatch = path.match(/^\/user\/(.+)$/);
  if (deleteMatch && req.method === "DELETE") {
    const username = decodeURIComponent(deleteMatch[1]);
    const found = findCreated(username);
    if (!found) return json(404, { detail: "User not found" });
    delete CREATED[found.token];
    return json(200, { ok: true });
  }

  // Admin edits (quota / expiry / group / note) and subscription revoke, so
  // the panel's edit dialog can be exercised without a real PasarGuard.
  const updateMatch = path.match(/^\/user\/([^/]+)$/);
  if (updateMatch && (req.method === "PATCH" || req.method === "PUT")) {
    const username = decodeURIComponent(updateMatch[1]);
    const found = findCreated(username);
    if (!found) return json(404, { detail: "User not found" });

    const body = (await req.json().catch(() => null)) || {};
    const user = CREATED[found.token];
    if (body.data_limit !== undefined) user.data_limit = Number(body.data_limit || 0);
    if (body.expire !== undefined) {
      // The panel accepts a datetime; unix seconds are accepted as a courtesy.
      const numeric = Number(body.expire);
      const parsed =
        !body.expire
          ? null
          : Number.isFinite(numeric) && numeric > 0
            ? new Date(numeric * 1000)
            : new Date(body.expire);
      user.expire = parsed && !Number.isNaN(parsed.getTime()) ? parsed.toISOString() : null;
    }
    if (Array.isArray(body.group_ids)) {
      user.group_ids = body.group_ids;
      user.group_names = body.group_ids.map(
        (id) => (GROUPS.find((g) => String(g.id) === String(id)) || { name: String(id) }).name
      );
    }
    if (body.note !== undefined) user.note = body.note;
    if (body.status) user.status = body.status;
    return json(200, user);
  }

  const revokeMatch = path.match(/^\/user\/([^/]+)\/revoke_sub$/);
  if (revokeMatch && req.method === "POST") {
    const username = decodeURIComponent(revokeMatch[1]);
    const found = findCreated(username);
    if (!found) return json(404, { detail: "User not found" });

    const user = CREATED[found.token];
    delete CREATED[found.token];
    const token = "tok_" + Math.random().toString(36).slice(2, 12);
    user.subscription_url = `${url.origin}/${SUB_PATH}/${token}`;
    CREATED[token] = user;
    return json(200, user);
  }

  return json(404, { detail: "Not Found" });
}

const server = Bun.serve({
  port: PORT,
  hostname: "127.0.0.1",
  async fetch(req) {
    const url = new URL(req.url);
    const parts = url.pathname.split("/").filter(Boolean);

    if (parts[0] === "healthcheck") return json(200, { ok: true });
    if (parts[0] === "api") return handleAdmin(req, url, parts);
    if (parts[0] !== SUB_PATH || !parts[1]) return json(404, { detail: "Not Found" });

    const token = parts[1];
    // tok-jsonraw shares the active user but only exposes the JSON /raw shape.
    const ALIASES = { "tok-jsonraw": "tok-active" };
    const user = CREATED[token] || USERS[token] || USERS[ALIASES[token]];
    if (!user) return json(404, { detail: "User not found" });

    const action = parts[2] || "";

    if (action === "info") {
      return json(200, {
        ...user,
        subscription_url: `${url.origin}/${SUB_PATH}/${token}`,
        created_at: new Date(Date.now() - 40 * 86400000).toISOString(),
        edit_at: null,
        ip: "127.0.0.1",
      });
    }

    const expireSeconds = user.expire ? Math.floor(new Date(user.expire).getTime() / 1000) : 0;
    const userinfoHeader = `upload=0; download=${user.used_traffic}; total=${user.data_limit}; expire=${expireSeconds}`;

    // Real panels serve /links as plain text with the userinfo header...
    if (action === "links") {
      if (token === "tok-jsonraw") return json(404, { detail: "Not Found" });
      return new Response(LINKS.join("\n"), {
        status: 200,
        headers: {
          "Content-Type": "text/plain; charset=utf-8",
          "Subscription-Userinfo": userinfoHeader,
        },
      });
    }

    // ...and /raw as a JSON envelope, without that header.
    if (action === "raw") {
      return json(200, {
        body: {
          user: { ...user, inbounds: ["VLESS TCP", "WS + CDN"] },
          links: LINKS,
          announce: "",
          announce_url: "",
          apps: [],
        },
      });
    }

    // Bare /{token} returns a single base64 line.
    if (action === "") {
      return new Response(Buffer.from(LINKS.join("\n")).toString("base64"), {
        status: 200,
        headers: {
          "Content-Type": "text/plain; charset=utf-8",
          "Subscription-Userinfo": userinfoHeader,
        },
      });
    }

    if (action === "block") return json(406, { detail: "blocked" });
    return json(404, { detail: "Not Found" });
  },
});

console.log(`mock PasarGuard on http://127.0.0.1:${server.port}/${SUB_PATH}/{token}`);
