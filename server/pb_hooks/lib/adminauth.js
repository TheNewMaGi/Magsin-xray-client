/// <reference path="../../pb_data/types.d.ts" />

/**
 * Panel session + TOTP second factor.
 *
 * PocketBase still verifies the admin password (the browser posts to
 * `/_superusers/auth-with-password`), but that token is used for exactly one
 * call: exchanging it for a short-lived panel session. Every /api/magsin/admin
 * route checks the session instead, so the panel can enforce:
 *
 *   - a TOTP code when the admin enabled it,
 *   - an absolute expiry (12h) and an idle timeout (60 min),
 *   - a hard lock after repeated wrong codes,
 *   - instant logout / logout-all by deleting the rows.
 *
 * The PB token itself is never stored by the panel; it expires on its own and
 * is only kept in memory for the second step.
 *
 * TOTP is implemented here (SHA-1, 30s, 6 digits) instead of using
 * $security.hs256 because hs256 hashes the secret as UTF-8 text, while
 * authenticator apps base32-decode it to raw bytes; the two would never match.
 */

var $errors = require(__hooks + "/lib/errors.js");
var MagsinError = $errors.MagsinError;

var SESSION_TTL_SECONDS = 12 * 60 * 60;
var IDLE_SECONDS = 60 * 60;
var MAX_FAILURES = 5;
var FAILURE_WINDOW_SECONDS = 10 * 60;
var LOCK_SECONDS = 15 * 60;
var BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

// --- base32 / TOTP --------------------------------------------------------

function base32Decode(input) {
    var clean = String(input || "").toUpperCase().replace(/=+$/, "").replace(/[^A-Z2-7]/g, "");
    var bits = 0;
    var value = 0;
    var out = [];
    for (var i = 0; i < clean.length; i++) {
        var idx = BASE32.indexOf(clean.charAt(i));
        if (idx === -1) continue;
        value = (value << 5) | idx;
        bits += 5;
        if (bits >= 8) {
            bits -= 8;
            out.push((value >>> bits) & 0xff);
        }
    }
    return out;
}

function bytesToWords(bytes) {
    var words = [];
    for (var i = 0; i < bytes.length; i++) {
        words[i >> 2] = (words[i >> 2] || 0) | (bytes[i] << (24 - (i % 4) * 8));
    }
    return words;
}

/** SHA-1 of a byte array, returned as a 20 byte array. */
function sha1(bytes) {
    var h = [0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0];
    var msg = bytes.slice();
    var bitLen = msg.length * 8;
    msg.push(0x80);
    while (msg.length % 64 !== 56) msg.push(0);
    // 64-bit length, big-endian (only the low 32 bits can be non-zero here).
    msg.push(0, 0, 0, 0);
    msg.push((bitLen >>> 24) & 0xff, (bitLen >>> 16) & 0xff, (bitLen >>> 8) & 0xff, bitLen & 0xff);

    var w = [];
    for (var block = 0; block < msg.length; block += 64) {
        for (var i = 0; i < 16; i++) {
            w[i] =
                (msg[block + i * 4] << 24) |
                (msg[block + i * 4 + 1] << 16) |
                (msg[block + i * 4 + 2] << 8) |
                msg[block + i * 4 + 3];
        }
        for (var j = 16; j < 80; j++) {
            var n = w[j - 3] ^ w[j - 8] ^ w[j - 14] ^ w[j - 16];
            w[j] = (n << 1) | (n >>> 31);
        }

        var a = h[0], b = h[1], c = h[2], d = h[3], e = h[4];
        for (var k = 0; k < 80; k++) {
            var f, kk;
            if (k < 20) {
                f = (b & c) | (~b & d);
                kk = 0x5a827999;
            } else if (k < 40) {
                f = b ^ c ^ d;
                kk = 0x6ed9eba1;
            } else if (k < 60) {
                f = (b & c) | (b & d) | (c & d);
                kk = 0x8f1bbcdc;
            } else {
                f = b ^ c ^ d;
                kk = 0xca62c1d6;
            }
            var tmp = (((a << 5) | (a >>> 27)) + f + e + kk + w[k]) | 0;
            e = d;
            d = c;
            c = (b << 30) | (b >>> 2);
            b = a;
            a = tmp;
        }
        h[0] = (h[0] + a) | 0;
        h[1] = (h[1] + b) | 0;
        h[2] = (h[2] + c) | 0;
        h[3] = (h[3] + d) | 0;
        h[4] = (h[4] + e) | 0;
    }

    var out = [];
    for (var x = 0; x < 5; x++) {
        out.push((h[x] >>> 24) & 0xff, (h[x] >>> 16) & 0xff, (h[x] >>> 8) & 0xff, h[x] & 0xff);
    }
    return out;
}

function hmacSha1(keyBytes, msgBytes) {
    var key = keyBytes.slice();
    if (key.length > 64) key = sha1(key);
    while (key.length < 64) key.push(0);

    var ipad = [];
    var opad = [];
    for (var i = 0; i < 64; i++) {
        ipad.push(key[i] ^ 0x36);
        opad.push(key[i] ^ 0x5c);
    }
    return sha1(opad.concat(sha1(ipad.concat(msgBytes))));
}

function counterBytes(counter) {
    var out = [];
    for (var i = 7; i >= 0; i--) out.push(Math.floor(counter / Math.pow(2, i * 8)) & 0xff);
    return out;
}

/** 6 digit code for a base32 secret at a unix time (seconds). */
function totpCode(secret, atSeconds) {
    var key = base32Decode(secret);
    var counter = Math.floor(atSeconds / 30);
    var digest = hmacSha1(key, counterBytes(counter));
    var offset = digest[digest.length - 1] & 0x0f;
    var binary =
        ((digest[offset] & 0x7f) << 24) |
        (digest[offset + 1] << 16) |
        (digest[offset + 2] << 8) |
        digest[offset + 3];
    var code = String(binary % 1000000);
    while (code.length < 6) code = "0" + code;
    return code;
}

/** Accepts the current 30s step and one step either side (clock drift). */
function verifyTotp(secret, code) {
    var value = String(code || "").replace(/\s+/g, "");
    if (!/^[0-9]{6}$/.test(value)) return false;
    var now = Math.floor(Date.now() / 1000);
    for (var drift = -1; drift <= 1; drift++) {
        if (totpCode(secret, now + drift * 30) === value) return true;
    }
    return false;
}

function newSecret() {
    // 32 base32 chars = 160 bits, the usual TOTP secret size.
    return $security.randomStringWithAlphabet(32, BASE32);
}

function otpauthUri(email, secret) {
    var label = "Magsin%20Panel:" + encodeURIComponent(String(email || "admin"));
    return (
        "otpauth://totp/" +
        label +
        "?secret=" +
        secret +
        "&issuer=Magsin&algorithm=SHA1&digits=6&period=30"
    );
}

// --- settings -------------------------------------------------------------

function findSettings(adminId) {
    try {
        return $app.findFirstRecordByData("admin_settings", "admin_id", String(adminId));
    } catch (err) {
        return null;
    }
}

function ensureSettings(adminId) {
    var record = findSettings(adminId);
    if (record) return record;
    var collection = $app.findCollectionByNameOrId("admin_settings");
    record = new Record(collection);
    record.set("admin_id", String(adminId));
    record.set("totp_enabled", false);
    record.set("failures", 0);
    record.set("window_start", 0);
    record.set("locked_until", 0);
    record.set("auto_lock_expired", false);
    $app.save(record);
    return record;
}

// --- sessions -------------------------------------------------------------

function nowIso() {
    return new Date().toISOString();
}

function clientIp(e) {
    try {
        var forwarded = e.request.header.get("X-Forwarded-For");
        if (forwarded) return String(forwarded).split(",")[0].trim().slice(0, 64);
        return String(e.request.remoteAddr || "").slice(0, 64);
    } catch (err) {
        return "";
    }
}

/** Creates a session row and returns the raw token (shown once). */
function createSession(e, adminId, email) {
    var token = $security.randomString(48);
    var collection = $app.findCollectionByNameOrId("admin_sessions");
    var record = new Record(collection);
    record.set("token_hash", $security.sha256(token));
    record.set("admin_id", String(adminId));
    record.set("email", String(email || "").slice(0, 200));
    record.set("ip", clientIp(e));
    try {
        record.set("user_agent", String(e.request.header.get("User-Agent") || "").slice(0, 200));
    } catch (err) {
        // header access is best effort
    }
    record.set("created", nowIso());
    record.set("last_seen", nowIso());
    record.set("expires_at", Math.floor(Date.now() / 1000) + SESSION_TTL_SECONDS);
    $app.save(record);

    return {
        token: token,
        expires_at: record.getInt("expires_at"),
        idle_seconds: IDLE_SECONDS,
    };
}

function sessionToken(e) {
    try {
        return String(e.request.header.get("X-Magsin-Session") || "").trim();
    } catch (err) {
        return "";
    }
}

/**
 * Resolves the request's session or throws 401. Refreshes last_seen at most
 * once a minute to keep writes low.
 */
function requireSession(e) {
    var token = sessionToken(e);
    if (!token) {
        throw new MagsinError(401, "session_required", "برای این عملیات دوباره وارد پنل شوید.");
    }

    var record;
    try {
        record = $app.findFirstRecordByData("admin_sessions", "token_hash", $security.sha256(token));
    } catch (err) {
        throw new MagsinError(401, "session_expired", "نشست منقضی شده است. دوباره وارد شوید.");
    }

    var now = Math.floor(Date.now() / 1000);
    var lastSeen = Date.parse(String(record.getString("last_seen") || "").replace(" ", "T"));
    if (isNaN(lastSeen)) lastSeen = now * 1000;
    var idleAgo = now - Math.floor(lastSeen / 1000);

    if (now >= record.getInt("expires_at") || idleAgo > IDLE_SECONDS) {
        try {
            $app.delete(record);
        } catch (err) {
            // nothing to do
        }
        throw new MagsinError(401, "session_expired", "نشست منقضی شده است. دوباره وارد شوید.");
    }

    if (idleAgo > 60) {
        record.set("last_seen", nowIso());
        $app.save(record);
    }

    return {
        admin_id: record.getString("admin_id"),
        email: record.getString("email"),
        ip: record.getString("ip"),
        token_hash: record.getString("token_hash"),
    };
}

function deleteSession(e) {
    var token = sessionToken(e);
    if (!token) return;
    try {
        var record = $app.findFirstRecordByData("admin_sessions", "token_hash", $security.sha256(token));
        $app.delete(record);
    } catch (err) {
        // already gone
    }
}

function deleteOtherSessions(adminId, keepHash) {
    var rows = $app.findRecordsByFilter(
        "admin_sessions",
        "admin_id = '" + String(adminId).replace(/'/g, "") + "'",
        "",
        200,
        0
    );
    for (var i = 0; i < rows.length; i++) {
        if (keepHash && rows[i].getString("token_hash") === keepHash) continue;
        try {
            $app.delete(rows[i]);
        } catch (err) {
            // best effort
        }
    }
}

// --- lockout --------------------------------------------------------------

/** Throws 429 while locked, otherwise records the failure. */
function registerFailure(settings) {
    var now = Math.floor(Date.now() / 1000);
    var windowStart = settings.getInt("window_start");
    var failures = settings.getInt("failures");
    if (!windowStart || now - windowStart > FAILURE_WINDOW_SECONDS) {
        windowStart = now;
        failures = 0;
    }
    failures++;

    settings.set("window_start", windowStart);
    settings.set("failures", failures);
    if (failures >= MAX_FAILURES) {
        settings.set("locked_until", now + LOCK_SECONDS);
        settings.set("failures", 0);
        settings.set("window_start", 0);
        $app.save(settings);
        throw new MagsinError(
            429,
            "totp_locked",
            "تلاش‌های ناموفق زیاد بود. ۱۵ دقیقه بعد دوباره وارد شوید."
        );
    }
    $app.save(settings);
    throw new MagsinError(401, "totp_invalid", "کد تأیید دو مرحله‌ای درست نیست.");
}

function assertNotLocked(settings) {
    var until = settings.getInt("locked_until");
    var now = Math.floor(Date.now() / 1000);
    if (until && until > now) {
        var minutes = Math.ceil((until - now) / 60);
        throw new MagsinError(
            429,
            "totp_locked",
            "ورود موقتاً قفل است. " + minutes + " دقیقه دیگر تلاش کنید."
        );
    }
}

function resetFailures(settings) {
    if (settings.getInt("failures") !== 0 || settings.getInt("locked_until") !== 0) {
        settings.set("failures", 0);
        settings.set("window_start", 0);
        settings.set("locked_until", 0);
        $app.save(settings);
    }
}

module.exports = {
    SESSION_TTL_SECONDS: SESSION_TTL_SECONDS,
    IDLE_SECONDS: IDLE_SECONDS,
    findSettings: findSettings,
    ensureSettings: ensureSettings,
    createSession: createSession,
    requireSession: requireSession,
    deleteSession: deleteSession,
    deleteOtherSessions: deleteOtherSessions,
    verifyTotp: verifyTotp,
    totpCode: totpCode,
    newSecret: newSecret,
    otpauthUri: otpauthUri,
    registerFailure: registerFailure,
    assertNotLocked: assertNotLocked,
    resetFailures: resetFailures,
    clientIp: clientIp,
};
