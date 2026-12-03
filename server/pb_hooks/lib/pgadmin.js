/// <reference path="../../pb_data/types.d.ts" />

/**
 * PasarGuard admin client: creates/deletes panel users and returns the
 * subscription link that is stored (hidden) on the PocketBase user record.
 *
 * Verified against the live panel: `POST /api/admin/token`, `POST /api/user`,
 * `GET /api/users`, `GET /api/groups`, `DELETE /api/user/{username}`.
 *
 * PasarGuard descends from Marzban, so two shapes exist in the wild for user
 * creation: group-based (PasarGuard, `group_ids`) and inbound-based (Marzban,
 * `proxies` + `inbounds`). The client tries the shapes in order and only
 * reports failure once all of them were rejected.
 */

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");

var MagsinError = $errors.MagsinError;

var TOKEN = { value: "", expiresAt: 0 };

function panelError(status, code, message) {
    return new MagsinError(status, code, message);
}

/** Extracts a human-readable message from a PasarGuard error body. */
function detailText(payload, fallback) {
    if (!payload) return fallback;
    if (typeof payload === "string") return payload || fallback;

    var detail = payload.detail;
    if (typeof detail === "string" && detail) return detail;

    if (detail && detail.length !== undefined) {
        var parts = [];
        for (var i = 0; i < detail.length; i++) {
            var item = detail[i];
            if (!item) continue;
            var loc = item.loc ? item.loc.join(".") : "";
            var msg = item.msg || "";
            parts.push(loc ? loc + ": " + msg : msg);
        }
        if (parts.length > 0) return parts.join(" | ");
    }

    if (payload.message) return String(payload.message);
    return fallback;
}

function bodyToString(res) {
    var body = res.body;
    if (body === null || body === undefined) return "";
    if (typeof body === "string") return body;
    if (typeof body.length === "number") {
        var out = "";
        for (var i = 0; i < body.length; i++) out += String.fromCharCode(body[i] & 0xff);
        return out;
    }
    return String(body);
}

function encodeForm(data) {
    var parts = [];
    for (var key in data) {
        if (!Object.prototype.hasOwnProperty.call(data, key)) continue;
        parts.push(encodeURIComponent(key) + "=" + encodeURIComponent(data[key]));
    }
    return parts.join("&");
}

/** Raw request. Returns { status, json, text }. Never throws for HTTP codes. */
function request(method, path, options) {
    options = options || {};

    var headers = options.headers || {};
    headers.Accept = "application/json";

    var body;
    if (options.form) {
        headers["Content-Type"] = "application/x-www-form-urlencoded";
        body = encodeForm(options.form);
    } else if (options.json !== undefined) {
        headers["Content-Type"] = "application/json";
        body = JSON.stringify(options.json);
    }

    var url = $config.pgBaseUrl().replace(/\/+$/, "") + path;
    var res;
    try {
        res = $http.send({
            url: url,
            method: method,
            headers: headers,
            body: body,
            timeout: $config.pgTimeoutMs(),
        });
    } catch (err) {
        // Keep the transport detail on the server: "dial tcp ... i/o timeout"
        // and "no such host" need completely different fixes.
        var reason = err && err.message ? err.message : String(err);
        console.error("magsin: panel request failed " + method + " " + url + ": " + reason);
        throw new MagsinError(
            504,
            "panel_unreachable",
            "پنل مدیریت در دسترس نیست. اتصال سرور به پنل را بررسی کنید.",
            reason
        );
    }

    var text = bodyToString(res);
    var parsed = null;
    if (text) {
        try {
            parsed = JSON.parse(text);
        } catch (err) {
            parsed = null;
        }
    }

    return { status: res.statusCode || 0, json: parsed, text: text };
}

function assertOk(res, fallbackMessage) {
    if (res.status >= 200 && res.status < 300) return res;

    if (res.status === 401 || res.status === 403) {
        throw panelError(
            502,
            "panel_auth_error",
            "ورود به پنل مدیریت انجام نشد. نام کاربری/رمز ادمین پنل را بررسی کنید."
        );
    }
    if (res.status === 429) {
        throw panelError(429, "panel_rate_limited", "پنل مدیریت درخواست‌ها را محدود کرده است. کمی بعد تلاش کنید.");
    }
    if (res.status === 409) {
        throw panelError(409, "panel_conflict", detailText(res.json, "این نام کاربری در پنل وجود دارد."));
    }
    if (res.status === 422 || res.status === 400) {
        throw panelError(422, "panel_rejected", detailText(res.json, fallbackMessage));
    }
    throw panelError(502, "panel_error", detailText(res.json, fallbackMessage));
}

// --- Authentication -------------------------------------------------------

function login() {
    var token = $config.pgAdminToken();
    if (token) {
        TOKEN.value = token;
        TOKEN.expiresAt = Date.now() + 3600 * 1000;
        return token;
    }

    var user = $config.pgAdminUser();
    var pass = $config.pgAdminPass();
    if (!user || !pass) {
        throw panelError(
            503,
            "panel_credentials_missing",
            "اطلاعات ورود پنل مدیریت تنظیم نشده است (PG_ADMIN_USER / PG_ADMIN_PASS)."
        );
    }

    var res = request("POST", "/api/admin/token", {
        form: { username: user, password: pass, grant_type: "password" },
    });

    if (res.status < 200 || res.status >= 300) {
        throw panelError(
            502,
            "panel_auth_error",
            "ورود به پنل مدیریت ناموفق بود. نام کاربری/رمز ادمین پنل را بررسی کنید."
        );
    }

    var access = (res.json && (res.json.access_token || res.json.token)) || "";
    if (!access) {
        throw panelError(502, "panel_auth_error", "پنل مدیریت توکن معتبری برنگرداند.");
    }

    TOKEN.value = access;
    // Tokens are long-lived; refresh hourly to stay safe.
    TOKEN.expiresAt = Date.now() + 3600 * 1000;
    return access;
}

function authToken(force) {
    if (!force && TOKEN.value && Date.now() < TOKEN.expiresAt) return TOKEN.value;
    return login();
}

/** Authenticated request with a single retry after a token refresh. */
function authed(method, path, options) {
    options = options || {};
    var token = authToken(false);
    options.headers = options.headers || {};
    options.headers.Authorization = "Bearer " + token;

    var res = request(method, path, options);
    if (res.status === 401 || res.status === 403) {
        // Expired/revoked token: log in again once.
        TOKEN.value = "";
        options.headers.Authorization = "Bearer " + authToken(true);
        res = request(method, path, options);
    }
    return res;
}

// --- Groups / inbounds ----------------------------------------------------

/** Normalises whatever the panel calls a group into { id, name }. */
function normaliseGroups(payload) {
    var list = payload;
    if (list && list.groups && list.groups.length !== undefined) list = list.groups;
    if (!list || list.length === undefined) return [];

    var out = [];
    for (var i = 0; i < list.length; i++) {
        var item = list[i] || {};
        var id = item.id !== undefined && item.id !== null ? item.id : item.name;
        if (id === undefined || id === null) continue;
        out.push({
            id: id,
            name: String(item.name || item.id || ""),
            is_disabled: item.is_disabled === true,
        });
    }
    return out;
}

/**
 * Lists the panel's groups. Older Marzban-style panels only expose inbounds,
 * which the caller uses as a fallback payload shape.
 */
function listGroups() {
    var res = authed("GET", "/api/groups");
    if (res.status >= 200 && res.status < 300) return normaliseGroups(res.json);

    var inbounds = authed("GET", "/api/inbounds");
    if (inbounds.status >= 200 && inbounds.status < 300) return [];
    return [];
}

function listInboundTags() {
    var res = authed("GET", "/api/inbounds");
    if (res.status < 200 || res.status >= 300 || !res.json) return [];

    var tags = [];
    var protocols = res.json;
    for (var protocol in protocols) {
        if (!Object.prototype.hasOwnProperty.call(protocols, protocol)) continue;
        var items = protocols[protocol] || [];
        for (var i = 0; i < items.length; i++) {
            var tag = items[i] && items[i].tag;
            if (tag) tags.push({ protocol: protocol, tag: tag });
        }
    }
    return tags;
}

// --- Users ----------------------------------------------------------------

function findPanelUser(username) {
    var res = authed(
        "GET",
        "/api/users?username=" + encodeURIComponent(username) + "&limit=50"
    );
    if (res.status < 200 || res.status >= 300) return null;

    var payload = res.json;
    var list = payload;
    if (payload && payload.users && payload.users.length !== undefined) list = payload.users;
    if (!list || list.length === undefined) return null;

    for (var i = 0; i < list.length; i++) {
        if (list[i] && String(list[i].username) === String(username)) return list[i];
    }
    return null;
}

/** Pulls the subscription link out of a PasarGuard user payload. */
function subscriptionUrlOf(user, token) {
    if (!user) return "";

    if (typeof user.subscription_url === "string" && user.subscription_url) {
        return withSubTemplate(user.subscription_url, token);
    }

    var urls = user.subscription_urls;
    if (urls && urls.length !== undefined) {
        for (var i = 0; i < urls.length; i++) {
            var item = urls[i];
            if (typeof item === "string" && item) return withSubTemplate(item, token);
            if (item && typeof item.url === "string" && item.url) return withSubTemplate(item.url, token);
        }
    }

    var subToken = token || user.sub_token || user.token || "";
    if (subToken) return withSubTemplate(pgSubFallback(subToken), subToken);

    return "";
}

function pgSubFallback(token) {
    return (
        $config.pgBaseUrl().replace(/\/+$/, "") +
        "/" +
        $config.pgSubPath() +
        "/" +
        encodeURIComponent(token)
    );
}

/**
 * Applies PG_SUB_URL_TEMPLATE when configured. The template wins over the
 * panel's own URL because the panel sometimes advertises an internal host.
 */
function withSubTemplate(panelUrl, token) {
    var template = $config.pgSubUrlTemplate();
    if (!template) return panelUrl;

    var derivedToken = token || "";
    if (!derivedToken) {
        var clean = String(panelUrl).split("?")[0].replace(/\/+$/, "");
        derivedToken = clean.split("/").pop() || "";
    }
    return template.replace("{token}", encodeURIComponent(derivedToken));
}

/** Shapes tried in order; the first one the panel accepts wins. */
function createPayloads(input) {
    var base = {
        username: input.username,
        status: "active",
        expire: input.expire,
        data_limit: input.dataLimit,
        data_limit_reset_strategy: "no_reset",
    };
    if (input.note) base.note = input.note;

    var payloads = [];

    if (input.groupIds && input.groupIds.length > 0) {
        payloads.push(merge(base, { group_ids: input.groupIds }));
        // Some PasarGuard builds also expect the proxy list alongside groups.
        payloads.push(
            merge(base, {
                group_ids: input.groupIds,
                proxies: { vless: {}, vmess: {}, trojan: {} },
            })
        );
    }

    // Marzban-style: explicit inbound tags per protocol.
    if (input.inboundTags && input.inboundTags.length > 0) {
        var inbounds = {};
        var proxies = {};
        for (var i = 0; i < input.inboundTags.length; i++) {
            var entry = input.inboundTags[i];
            if (!inbounds[entry.protocol]) {
                inbounds[entry.protocol] = [];
                proxies[entry.protocol] = {};
            }
            inbounds[entry.protocol].push(entry.tag);
        }
        payloads.push(merge(base, { proxies: proxies, inbounds: inbounds }));
    }

    // Last resort: let the panel apply its defaults.
    payloads.push(base);
    return payloads;
}

function merge(target, extra) {
    var out = {};
    for (var key in target) {
        if (Object.prototype.hasOwnProperty.call(target, key)) out[key] = target[key];
    }
    for (var key2 in extra) {
        if (Object.prototype.hasOwnProperty.call(extra, key2)) out[key2] = extra[key2];
    }
    return out;
}

/**
 * Creates a panel user.
 *
 * @param {object} input { username, dataLimit (bytes, 0=unlimited), expire
 *                         (unix seconds, 0=never), note, groupIds, inboundTags }
 * @returns {object} { username, subscription_url, raw }
 */
function createUser(input) {
    var payloads = createPayloads(input);
    var lastError = null;

    for (var i = 0; i < payloads.length; i++) {
        var res = authed("POST", "/api/user", { json: payloads[i] });

        if (res.status >= 200 && res.status < 300) {
            var user = res.json || {};
            var subUrl = subscriptionUrlOf(user, "");
            if (!subUrl) {
                // A few builds omit the link on create; read the user back.
                var fetched = findPanelUser(input.username);
                subUrl = subscriptionUrlOf(fetched, "");
            }
            if (!subUrl) {
                throw panelError(
                    502,
                    "panel_no_subscription",
                    "کاربر ساخته شد ولی لینک اشتراک آن از پنل دریافت نشد. لینک را دستی ثبت کنید."
                );
            }
            return { username: user.username || input.username, subscription_url: subUrl, raw: user };
        }

        // 422 means "payload shape rejected" - try the next shape. Anything
        // else (409 duplicate, 401 credentials, 5xx) is final.
        if (res.status !== 422 && res.status !== 400) {
            assertOk(res, "ساخت کاربر در پنل ناموفق بود.");
        }
        lastError = detailText(res.json, "پنل پیکربندی درخواست را نپذیرفت.");
    }

    throw panelError(
        422,
        "panel_rejected",
        "پنل هیچ‌کدام از شکل‌های درخواست را نپذیرفت" +
            (lastError ? ": " + lastError : ". گروه‌های پنل را بررسی کنید.")
    );
}

/** Best-effort rollback used when the PocketBase side fails. */
function deleteUser(username) {
    if (!username) return false;
    var res = authed("DELETE", "/api/user/" + encodeURIComponent(username));
    return res.status >= 200 && res.status < 300;
}

/** Connectivity/credentials probe for the admin panel's "test" button. */
function ping() {
    var res = authed("GET", "/api/system");
    if (res.status >= 200 && res.status < 300) {
        var groups = listGroups();
        return { ok: true, system: res.json || null, groups: groups };
    }

    // Older panels have no /api/system; fall back to a harmless list call.
    var users = authed("GET", "/api/users?limit=1");
    assertOk(users, "پنل مدیریت پاسخ معتبری نداد.");
    return { ok: true, system: null, groups: listGroups() };
}

module.exports = {
    createUser: createUser,
    deleteUser: deleteUser,
    findPanelUser: findPanelUser,
    listGroups: listGroups,
    listInboundTags: listInboundTags,
    subscriptionUrlOf: subscriptionUrlOf,
    ping: ping,
};
