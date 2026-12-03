/// <reference path="../../pb_data/types.d.ts" />

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");
var $links = require(__hooks + "/lib/links.js");

var MagsinError = $errors.MagsinError;

var CACHE = {}; // key -> { expiresAt: ms, value: any }

function cacheGet(key) {
    var entry = CACHE[key];
    if (!entry) return null;
    if (Date.now() > entry.expiresAt) {
        delete CACHE[key];
        return null;
    }
    return entry.value;
}

function cacheSet(key, value, ttlSeconds) {
    if (ttlSeconds <= 0) return value;
    CACHE[key] = { expiresAt: Date.now() + ttlSeconds * 1000, value: value };
    return value;
}

/**
 * Accepts a subscription URL or a bare token and returns just the token.
 */
function extractToken(subUrl) {
    var raw = String(subUrl || "").trim();
    if (!raw) return "";

    // Strip query string (?token=...) and fragment, then trailing slashes.
    raw = raw.split("#")[0].split("?")[0].replace(/\/+$/, "");
    if (raw.indexOf("/") === -1) return raw;

    var parts = raw.split("/");
    return parts[parts.length - 1];
}

/**
 * Works out the /info and /raw URLs for a subscription.
 *
 * If `pg_sub_url` holds an absolute subscription URL (what the panel shows the
 * admin), its own origin and path are used - so it does not matter where
 * PasarGuard actually serves subscriptions, or whether that differs from the
 * panel host. If only a bare token was stored, `PG_BASE_URL` + `PG_SUB_PATH`
 * are used as a fallback.
 *
 * This matters in practice: panels often serve `/sub/...` on a different
 * host/port than the dashboard (or behind a separate `url_prefix`).
 */
function resolveUrls(subUrl) {
    var raw = String(subUrl || "").trim();
    if (!raw) return null;

    var withoutFragment = raw.split("#")[0];
    var isAbsolute = /^https?:\/\//i.test(withoutFragment);
    var base = withoutFragment.split("?")[0].replace(/\/+$/, "");

    if (isAbsolute) {
        var token = extractToken(base);
        if (!token) return null;
        return {
            token: token,
            info: base + "/info",
            links: base + "/links",
            raw: base + "/raw",
        };
    }

    var bareToken = extractToken(base);
    if (!bareToken) return null;

    var prefix =
        $config.pgBaseUrl().replace(/\/+$/, "") +
        "/" +
        $config.pgSubPath() +
        "/" +
        encodeURIComponent(bareToken);

    return {
        token: bareToken,
        info: prefix + "/info",
        links: prefix + "/links",
        raw: prefix + "/raw",
    };
}

/**
 * Calls the panel and maps transport/status problems onto clean MagsinErrors
 * instead of leaking panel internals to the app.
 */
function fetchPanel(url) {
    var res;
    try {
        res = $http.send({
            url: url,
            method: "GET",
            timeout: $config.pgTimeoutMs(),
            headers: {
                // Ask for machine-readable output, never the HTML page.
                Accept: "application/json, text/plain",
                "User-Agent": "MagsinVPN/1.0 (Android)",
            },
        });
    } catch (err) {
        // The app only sees a clean 504, so the real reason (DNS lookup,
        // connection refused, TLS, timeout) has to go to the server log here.
        var reason = err && err.message ? err.message : String(err);
        console.error("magsin: panel fetch failed " + url + ": " + reason);
        throw new MagsinError(
            504,
            "panel_unreachable",
            "سرویس اشتراک در دسترس نیست. لطفاً بعداً تلاش کنید.",
            reason
        );
    }

    var status = res.statusCode || 0;
    if (status < 0) status = 0;

    if (status === 401 || status === 403) {
        throw new MagsinError(
            502,
            "panel_auth_error",
            "خطای پیکربندی سرویس اشتراک. با پشتیبانی تماس بگیرید."
        );
    }
    if (status === 404) {
        throw new MagsinError(
            404,
            "subscription_not_found",
            "اشتراک شما در پنل یافت نشد. با پشتیبانی تماس بگیرید."
        );
    }
    if (status === 406) {
        throw new MagsinError(
            403,
            "subscription_blocked",
            "دسترسی این اشتراک مسدود شده است. با پشتیبانی تماس بگیرید."
        );
    }
    if (status === 429) {
        throw new MagsinError(
            429,
            "panel_rate_limited",
            "درخواست‌های بیش از حد. چند لحظه صبر کنید."
        );
    }
    if (status < 200 || status >= 300) {
        throw new MagsinError(
            502,
            "panel_error",
            "سرویس اشتراک پاسخ معتبری نداد. لطفاً بعداً تلاش کنید."
        );
    }

    return res;
}

/**
 * $http.send().body is a byte slice in Go, which the JSVM may surface either as
 * a string or as an array of byte values. Normalise both to a string.
 */
function bodyToString(res) {
    var body = res.body;
    if (body === null || body === undefined) return "";
    if (typeof body === "string") return body;
    if (typeof body.length === "number") {
        var out = "";
        for (var i = 0; i < body.length; i++) {
            out += String.fromCharCode(body[i] & 0xff);
        }
        return out;
    }
    return String(body);
}

function toNumberOrNull(value) {
    if (value === null || value === undefined || value === "") return null;
    var n = Number(value);
    return isNaN(n) ? null : n;
}

/** PasarGuard serialises `expire` as an aware ISO datetime, or null. */
function parseExpire(value) {
    if (value === null || value === undefined) return null;
    if (typeof value === "number") return value > 0 ? value : null;

    var s = String(value).trim();
    if (!s || s === "0") return null;
    var ms = Date.parse(s);
    if (isNaN(ms)) return null;
    return Math.floor(ms / 1000);
}

function daysUntil(epochSeconds) {
    if (!epochSeconds) return null;
    var diff = epochSeconds * 1000 - Date.now();
    if (diff <= 0) return 0;
    return Math.ceil(diff / 86400000);
}

var STATUS_BLOCK_REASON = {
    expired: "expired",
    limited: "limited",
    disabled: "disabled",
    on_hold: "on_hold",
};

/**
 * GET {sub}/info -> SubscriptionUserResponse
 * Fields used: username, status, used_traffic, lifetime_used_traffic,
 * data_limit, expire, online_at, group_names.
 */
function getSubscriptionInfo(subUrl, options) {
    options = options || {};
    var urls = resolveUrls(subUrl);
    if (!urls) {
        throw new MagsinError(
            409,
            "subscription_missing",
            "لینک اشتراک شما نامعتبر است. با پشتیبانی تماس بگیرید."
        );
    }

    var cacheKey = "info:" + urls.info;
    if (!options.bypassCache) {
        var cached = cacheGet(cacheKey);
        if (cached) {
            var copy = JSON.parse(JSON.stringify(cached));
            copy.cached = true;
            return copy;
        }
    }

    var res = fetchPanel(urls.info);
    var payload = res.json;

    if (!payload || typeof payload !== "object") {
        throw new MagsinError(
            502,
            "panel_bad_payload",
            "پاسخ سرویس اشتراک قابل خواندن نبود. لطفاً بعداً تلاش کنید."
        );
    }

    var used = toNumberOrNull(payload.used_traffic) || 0;
    var dataLimit = toNumberOrNull(payload.data_limit);
    if (dataLimit !== null && dataLimit <= 0) dataLimit = null; // 0 == unlimited
    var expireAt = parseExpire(payload.expire);
    var status = String(payload.status || "unknown");

    var blockReason = STATUS_BLOCK_REASON[status] || null;
    // Belt and braces: also derive state from the numbers.
    if (!blockReason && expireAt && expireAt * 1000 <= Date.now()) {
        blockReason = "expired";
    }
    if (!blockReason && dataLimit !== null && used >= dataLimit) {
        blockReason = "limited";
    }

    var info = {
        username: String(payload.username || ""),
        status: status,
        used_traffic: used,
        lifetime_used_traffic: toNumberOrNull(payload.lifetime_used_traffic) || used,
        data_limit: dataLimit,
        expire_at: expireAt ? new Date(expireAt * 1000).toISOString() : null,
        expire_timestamp: expireAt,
        days_left: daysUntil(expireAt),
        online_at: payload.online_at || null,
        group_names: payload.group_names || [],
        can_connect: blockReason === null,
        block_reason: blockReason,
        cached: false,
    };

    cacheSet(cacheKey, info, $config.cacheTtl());
    return info;
}

function splitLines(text) {
    return String(text || "")
        .replace(/^\uFEFF/, "")
        .split(/\r?\n/)
        .map(function (line) {
            return line.trim();
        })
        .filter(function (line) {
            return line.length > 0;
        });
}

function isShareLink(value) {
    return typeof value === "string" && value.indexOf("://") > 0;
}

/**
 * Extracts share links from whatever the panel returned.
 *
 * A real PasarGuard deployment can answer in three different shapes, so this
 * must not assume plain text:
 *   - `/links`  -> text/plain, one link per line
 *   - `/raw`    -> application/json: { body: { user, links: [...] } }
 *   - `/`       -> a single base64 line wrapping the links
 */
function extractLinks(body) {
    var text = String(body || "").replace(/^\uFEFF/, "").trim();
    if (!text) return [];

    var first = text.charAt(0);
    if (first === "{" || first === "[") {
        var parsed = null;
        try {
            parsed = JSON.parse(text);
        } catch (err) {
            parsed = null;
        }

        if (parsed) {
            var candidates = [];
            if (Array.isArray(parsed)) candidates = parsed;
            else if (parsed.body && Array.isArray(parsed.body.links)) candidates = parsed.body.links;
            else if (Array.isArray(parsed.links)) candidates = parsed.links;

            var fromJson = candidates.filter(isShareLink);
            if (fromJson.length > 0) return fromJson;
        }
    }

    var lines = splitLines(text);

    // A single line without any scheme is almost certainly base64-wrapped links.
    if (lines.length === 1 && !isShareLink(lines[0])) {
        var decoded = $links.base64Decode(lines[0]);
        var decodedLines = splitLines(decoded).filter(isShareLink);
        if (decodedLines.length > 0) return decodedLines;
    }

    return lines.filter(isShareLink);
}

/**
 * Fetches the user's share links.
 *
 * `/links` is preferred: it is plain text and carries the `Subscription-Userinfo`
 * header. `/raw` is only a fallback for panels that do not expose `/links`
 * (there it may be a JSON envelope, which extractLinks() handles).
 */
function getSubscriptionLinks(subUrl, options) {
    options = options || {};
    var urls = resolveUrls(subUrl);
    if (!urls) {
        throw new MagsinError(
            409,
            "subscription_missing",
            "لینک اشتراک شما نامعتبر است. با پشتیبانی تماس بگیرید."
        );
    }

    var cacheKey = "links:" + urls.links;
    var cached = options.bypassCache ? null : cacheGet(cacheKey);
    if (cached) return cached;

    var body = null;
    var firstError = null;
    var candidates = [urls.links, urls.raw];

    for (var i = 0; i < candidates.length; i++) {
        try {
            body = bodyToString(fetchPanel(candidates[i]));
            break;
        } catch (err) {
            if (!firstError) firstError = err;
        }
    }

    if (body === null) {
        throw firstError ||
            new MagsinError(
                502,
                "panel_error",
                "سرویس اشتراک پاسخ معتبری نداد. لطفاً بعداً تلاش کنید."
            );
    }

    var raw = extractLinks(body);
    cacheSet(cacheKey, raw, $config.cacheTtl());
    return raw;
}

/** Turns raw share links into the structured list the Servers screen needs. */
function parseLinks(rawLinks) {
    var out = [];
    for (var i = 0; i < rawLinks.length; i++) {
        var parsed = null;
        try {
            parsed = $links.parse(rawLinks[i]);
        } catch (err) {
            parsed = null;
        }
        if (!parsed) continue;
        parsed.id = "cfg_" + i;
        out.push(parsed);
    }
    return out;
}

module.exports = {
    MagsinError: MagsinError,
    bodyToString: bodyToString,
    extractLinks: extractLinks,
    extractToken: extractToken,
    resolveUrls: resolveUrls,
    getSubscriptionInfo: getSubscriptionInfo,
    getSubscriptionLinks: getSubscriptionLinks,
    parseLinks: parseLinks,
};
