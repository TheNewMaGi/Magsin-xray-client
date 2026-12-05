/// <reference path="../../pb_data/types.d.ts" />

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");
var $links = require(__hooks + "/lib/links.js");
var $panel = require(__hooks + "/lib/panelhttp.js");

var MagsinError = $errors.MagsinError;

var CACHE = {}; // key -> { expiresAt: ms, value: any }

/** Panel wording for "this account is already connected elsewhere". */
var DEVICE_LIMIT = /(device|concurrent|too many connection|ip limit|connection limit)/i;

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
            // Every panel version serves the subscription itself; it is the
            // fallback when /info is missing or answers with an error.
            base: base,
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
        base: prefix,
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
    // $panel.send() owns the timeout unit and the origin failover; it throws a
    // 504 MagsinError (with the per-origin transport reasons in `detail`) when
    // no candidate origin answers at all.
    var res = $panel.send(url, {
        method: "GET",
        headers: {
            // Ask for machine-readable output, never the HTML page.
            Accept: "application/json, text/plain",
            "User-Agent": "MagsinVPN/1.0 (Android)",
        },
    });

    var status = res.statusCode || 0;
    if (status < 0) status = 0;

    if (status >= 200 && status < 300) return res;

    // Keep the status and a short body excerpt: "502 panel_error" alone cannot
    // be acted on, while "status 404 ... body={"detail":"Not Found"}" points
    // straight at the wrong subscription path on the panel.
    var snippet = bodyToString(res).replace(/\s+/g, " ").replace(/^\s+|\s+$/g, "").slice(0, 200);
    var detail = "status " + status + " for " + url + (snippet ? " body: " + snippet : "");
    console.error("magsin: panel answered " + detail);

    if (status === 401 || status === 403) {
        throw new MagsinError(
            502,
            "panel_auth_error",
            "خطای پیکربندی سرویس اشتراک. با پشتیبانی تماس بگیرید.",
            detail
        );
    }
    if (status === 404) {
        throw new MagsinError(
            404,
            "subscription_not_found",
            "اشتراک شما در پنل یافت نشد. با پشتیبانی تماس بگیرید.",
            detail
        );
    }
    if (status === 406) {
        throw new MagsinError(
            403,
            "subscription_blocked",
            "دسترسی این اشتراک مسدود شده است. با پشتیبانی تماس بگیرید.",
            detail
        );
    }
    if (status === 429) {
        throw new MagsinError(
            429,
            "panel_rate_limited",
            "درخواست‌های بیش از حد. چند لحظه صبر کنید.",
            detail
        );
    }

    // A rejected second simultaneous connection is not a panel outage: the
    // account is open on another device. Without this mapping the user got the
    // generic "could not connect" and assumed the config was broken.
    if (status >= 400 && status < 500 && DEVICE_LIMIT.test(snippet)) {
        throw new MagsinError(
            409,
            "device_limit",
            "این حساب روی دستگاه دیگری متصل است. اتصال دیگر را قطع کنید یا با پشتیبانی تماس بگیرید.",
            detail
        );
    }

    throw new MagsinError(
        502,
        "panel_error",
        "سرویس اشتراک پاسخ معتبری نداد. لطفاً بعداً تلاش کنید.",
        detail
    );
}

/** Reads one response header that the JSVM exposes as {name: [values]}. */
function headerValue(res, name) {
    var headers = res && res.headers;
    if (!headers) return "";
    var wanted = String(name).toLowerCase();
    for (var key in headers) {
        if (!Object.prototype.hasOwnProperty.call(headers, key)) continue;
        if (String(key).toLowerCase() !== wanted) continue;
        var value = headers[key];
        if (value === null || value === undefined) return "";
        if (typeof value.length === "number") return value.length > 0 ? String(value[0]) : "";
        return String(value);
    }
    return "";
}

/**
 * Parses the `Subscription-Userinfo` header panels send with the subscription
 * itself: `upload=0; download=1024; total=2048; expire=1700000000`.
 */
function parseUserInfoHeader(text) {
    var out = { seen: false, upload: null, download: null, total: null, expire: null };
    var parts = String(text || "").split(";");
    for (var i = 0; i < parts.length; i++) {
        var pair = parts[i].split("=");
        if (pair.length < 2) continue;
        var key = pair[0].replace(/^\s+|\s+$/g, "").toLowerCase();
        var value = toNumberOrNull(pair[1].replace(/^\s+|\s+$/g, ""));
        if (value === null) continue;
        if (key === "upload") out.upload = value;
        else if (key === "download") out.download = value;
        else if (key === "total") out.total = value;
        else if (key === "expire") out.expire = value;
        else continue;
        out.seen = true;
    }
    return out;
}

/** True when another panel endpoint could still answer this request. */
function isRecoverable(err) {
    if (!$errors.isMagsinError(err)) return false;
    return (
        err.code === "panel_error" ||
        err.code === "subscription_not_found" ||
        err.code === "panel_bad_payload"
    );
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
 * Builds the single subscription shape the API returns, from either the /info
 * payload (used_traffic + data_limit) or the `Subscription-Userinfo` header
 * values (upload + download + total). One place, so both paths agree on the
 * remaining-quota and expiry maths.
 */
function makeInfo(payload, fallbackUsername) {
    var used = toNumberOrNull(payload.used_traffic);
    if (used === null) {
        used =
            (toNumberOrNull(payload.upload) || 0) +
            (toNumberOrNull(payload.download) || 0);
    }

    var dataLimit = toNumberOrNull(payload.data_limit);
    if (dataLimit === null) dataLimit = toNumberOrNull(payload.total);
    if (dataLimit !== null && dataLimit <= 0) dataLimit = null; // 0 == unlimited

    var expireAt = parseExpire(payload.expire);
    var status = String(payload.status || "active");

    var blockReason = STATUS_BLOCK_REASON[status] || null;
    // Belt and braces: also derive state from the numbers.
    if (!blockReason && expireAt && expireAt * 1000 <= Date.now()) {
        blockReason = "expired";
    }
    if (!blockReason && dataLimit !== null && used >= dataLimit) {
        blockReason = "limited";
    }

    return {
        username: String(payload.username || fallbackUsername || ""),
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
}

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

    var infoError = null;
    var payload = null;

    try {
        payload = fetchPanel(urls.info).json;
        if (!payload || typeof payload !== "object") payload = null;
    } catch (err) {
        infoError = err;
    }

    if (payload) {
        var info = makeInfo(payload, urls.token);
        cacheSet(cacheKey, info, $config.cacheTtl());
        return info;
    }

    if (!infoError) {
        infoError = new MagsinError(
            502,
            "panel_bad_payload",
            "پاسخ سرویس اشتراک قابل خواندن نبود. لطفاً بعداً تلاش کنید."
        );
    }

    // Some panel builds do not mount /info (or answer it with an error). The
    // subscription URL itself is served by every version and carries the quota
    // in the `Subscription-Userinfo` header, so it is tried before giving up.
    if (isRecoverable(infoError)) {
        try {
            var baseRes = fetchPanel(urls.base);
            var headerText = headerValue(baseRes, "Subscription-Userinfo");
            var fromHeader = headerText ? parseUserInfoHeader(headerText) : null;

            if (fromHeader && fromHeader.seen) {
                var headerInfo = makeInfo(
                    {
                        username: urls.token,
                        used_traffic:
                            (fromHeader.upload || 0) + (fromHeader.download || 0),
                        data_limit: fromHeader.total,
                        expire: fromHeader.expire,
                    },
                    urls.token
                );
                cacheSet(cacheKey, headerInfo, $config.cacheTtl());
                return headerInfo;
            }

            var baseJson = baseRes.json;
            if (
                baseJson &&
                typeof baseJson === "object" &&
                (baseJson.status !== undefined ||
                    baseJson.data_limit !== undefined ||
                    baseJson.expire !== undefined)
            ) {
                var jsonInfo = makeInfo(baseJson, urls.token);
                cacheSet(cacheKey, jsonInfo, $config.cacheTtl());
                return jsonInfo;
            }
        } catch (err) {
            console.error(
                "magsin: subscription fallback failed for " +
                    urls.base +
                    ": " +
                    (err && err.message ? err.message : String(err))
            );
        }
    }

    throw infoError;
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
    // /links and /raw are Marzban-era routes; the bare subscription URL is the
    // one route every panel version serves, and extractLinks() already handles
    // its base64/plain/JSON shapes.
    var candidates = [urls.links, urls.raw, urls.base];

    for (var i = 0; i < candidates.length; i++) {
        try {
            body = bodyToString(fetchPanel(candidates[i]));
            break;
        } catch (err) {
            // A 404 on /links is expected on some builds, so it must not hide a
            // more useful error when every endpoint fails.
            if (
                !firstError ||
                (firstError.code === "subscription_not_found" &&
                    err.code !== "subscription_not_found")
            ) {
                firstError = err;
            }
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

/** Drops every cached subscription lookup (after a quota or plan change). */
function clearCache() {
    for (var key in CACHE) {
        if (Object.prototype.hasOwnProperty.call(CACHE, key)) delete CACHE[key];
    }
}

module.exports = {
    MagsinError: MagsinError,
    clearCache: clearCache,
    bodyToString: bodyToString,
    extractLinks: extractLinks,
    extractToken: extractToken,
    resolveUrls: resolveUrls,
    getSubscriptionInfo: getSubscriptionInfo,
    getSubscriptionLinks: getSubscriptionLinks,
    parseLinks: parseLinks,
};
