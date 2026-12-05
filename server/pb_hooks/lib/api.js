/// <reference path="../../pb_data/types.d.ts" />

/**
 * Request handlers for the Magsin API.
 *
 * Kept in a required module (not inline in main.pb.js) because PocketBase's
 * JSVM does not expose a `.pb.js` file's top-level declarations to the route
 * handlers registered from it.
 */

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");
var $pg = require(__hooks + "/lib/pasarguard.js");
var $pgAdmin = require(__hooks + "/lib/pgadmin.js");
var $links = require(__hooks + "/lib/links.js");
var $referrals = require(__hooks + "/lib/referrals.js");

var MagsinError = $errors.MagsinError;

/** Event types the app may report (anything else is rejected). */
var EVENT_TYPES = {
    connected: true,
    configs_ok: true,
    connect_failed: true,
    handshake_failed: true,
    configs_failed: true,
    support_report: true,
};

function noStore(e) {
    e.response.header().set("Cache-Control", "no-store, max-age=0");
    e.response.header().set("Pragma", "no-cache");
}

/** Reads a JSON body from a request, tolerating PocketBase's wrappers. */
function readBody(e) {
    var info;
    try {
        info = e.requestInfo();
    } catch (err) {
        info = null;
    }
    var body = info ? info.body : null;
    if (!body) return {};
    if (typeof body === "string") {
        try {
            return JSON.parse(body);
        } catch (err) {
            return {};
        }
    }
    return body;
}

function fail(e, err) {
    noStore(e);
    if ($errors.isMagsinError(err)) {
        // Also logged: an account that cannot load its subscription must leave
        // a trace in `docker logs`, otherwise the app's blank screen is the
        // only symptom the operator ever sees.
        console.error(
            "magsin: " +
                err.status +
                " " +
                err.code +
                " (" +
                (e.auth ? e.auth.id : "anon") +
                ")" +
                (err.detail ? " - " + err.detail : "")
        );
        return e.json(err.status, { error: err.code, message: err.message });
    }
    // Never leak internals to the client; the detail goes to the PB log.
    console.error("magsin: " + (err && err.message ? err.message : String(err)));
    return e.json(500, {
        error: "internal_error",
        message: "خطای داخلی سرور. لطفاً بعداً تلاش کنید.",
    });
}

/** Loads the caller's own record (server-side reads include hidden fields). */
function currentUser(e) {
    if (!e.auth) {
        throw new MagsinError(401, "unauthorized", "ابتدا وارد حساب خود شوید.");
    }
    var record;
    try {
        record = e.app.findRecordById("users", e.auth.id);
    } catch (err) {
        throw new MagsinError(401, "unauthorized", "حساب کاربری یافت نشد.");
    }
    return record;
}

function requireActive(record) {
    if (record.getBool("is_locked")) {
        throw new MagsinError(
            403,
            "account_locked",
            "حساب شما توسط مدیر قفل شده است. برای پیگیری با پشتیبانی تماس بگیرید."
        );
    }
    if (!record.getBool("is_active")) {
        throw new MagsinError(
            403,
            "account_disabled",
            "حساب شما غیرفعال است. با پشتیبانی Magsin تماس بگیرید."
        );
    }
}

/**
 * The stored subscription value: either the full subscription URL the panel
 * shows the admin, or just its token. Resolution to /info and /raw happens in
 * the PasarGuard client.
 *
 * Accounts created by hand (or imported) can exist in the panel without the
 * hidden link ever being stored here, so it is resolved once from the panel
 * and written back. Only server-side code can read `pg_sub_url`.
 */
function subscriptionUrl(e, record) {
    var subUrl = record.getString("pg_sub_url");
    if (subUrl) return subUrl;

    var panelUsername = record.getString("pg_username") || record.getString("username");
    var resolved = "";
    try {
        resolved = $pgAdmin.subscriptionUrlOf($pgAdmin.findPanelUser(panelUsername), "");
    } catch (err) {
        // No admin credentials configured, or the panel is down: fall through
        // to the explicit error below (the detail stays in the server log).
        console.error(
            "magsin: panel link lookup failed for " +
                panelUsername +
                ": " +
                (err && err.message ? err.message : String(err))
        );
    }

    if (resolved) {
        try {
            record.set("pg_sub_url", resolved);
            e.app.save(record);
        } catch (err) {
            console.error("magsin: could not store the resolved subscription link");
        }
        return resolved;
    }

    throw new MagsinError(
        409,
        "subscription_missing",
        "برای حساب شما اشتراکی ثبت نشده است. با پشتیبانی تماس بگیرید."
    );
}

/** GET /api/magsin/me */
function handleMe(e) {
    try {
        var record = currentUser(e);
        requireActive(record);
        var subUrl = subscriptionUrl(e, record);
        var info = $pg.getSubscriptionInfo(subUrl);

        noStore(e);
        return e.json(200, {
            username: record.getString("username"),
            is_active: true,
            plan_note: record.getString("plan_note"),
            status: info.status,
            used_traffic: info.used_traffic,
            lifetime_used_traffic: info.lifetime_used_traffic,
            data_limit: info.data_limit,
            expire_at: info.expire_at,
            expire_timestamp: info.expire_timestamp,
            days_left: info.days_left,
            online_at: info.online_at,
            group_names: info.group_names,
            can_connect: info.can_connect,
            block_reason: info.block_reason,
            cached: info.cached,
            support_url: $config.supportUrl(),
            fetched_at: new Date().toISOString(),
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** GET /api/magsin/configs */
function handleConfigs(e) {
    try {
        var record = currentUser(e);
        requireActive(record);
        var subUrl = subscriptionUrl(e, record);

        // Don't hand out configs for a dead subscription, but still answer with
        // the reason so the app can show a proper screen.
        var info = $pg.getSubscriptionInfo(subUrl);
        if (!info.can_connect) {
            throw new MagsinError(
                403,
                info.block_reason === "limited"
                    ? "subscription_exhausted"
                    : "subscription_inactive",
                info.block_reason === "limited"
                    ? "حجم اشتراک شما به پایان رسیده است."
                    : "اشتراک شما فعال نیست. با پشتیبانی Magsin تماس بگیرید."
            );
        }

        var all = $pg.parseLinks($pg.getSubscriptionLinks(subUrl));
        // The panel may prepend an account-info entry (username + remaining
        // quota in its remark). It is a share link but not a server.
        var username = record.getString("username");
        var configs = all.filter(function (config) {
            return !$links.isInfoEntry(config, username);
        });

        // Support signal: this account successfully reached its configs.
        try {
            recordEvent(e, record, "configs_ok", String(configs.length));
        } catch (eventErr) {
            // never let telemetry fail the request
        }

        noStore(e);
        return e.json(200, {
            count: configs.length,
            updated_at: new Date().toISOString(),
            configs: configs,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * Writes the latest support signal for one user and type.
 *
 * One row per (user, type), updated in place: the operator needs "when did
 * this account last connect / last load its configs", not an access log.
 * No address, link or credential is stored.
 */
function recordEvent(e, record, type, detail) {
    var key = record.id + ":" + type;
    var existing = null;
    try {
        existing = e.app.findFirstRecordByData("magsin_events", "key", key);
    } catch (err) {
        existing = null;
    }

    var collection = e.app.findCollectionByNameOrId("magsin_events");
    var event = existing || new Record(collection);
    event.set("key", key);
    event.set("user", record.id);
    event.set("username", record.getString("username"));
    event.set("type", String(type));
    event.set("detail", String(detail || "").slice(0, 80));
    event.set("app_version", String(e.request.header.get("X-Magsin-App") || "").slice(0, 40));
    event.set("last_at", new Date().toISOString());
    event.set("count", (existing ? existing.getInt("count") : 0) + 1);
    e.app.save(event);
    return event;
}

/**
 * POST /api/magsin/event
 *
 * The app reports that a tunnel came up (type=connected, detail=protocol).
 * Kept to one row per type, so the collection cannot grow per connection.
 */
function handleEvent(e) {
    try {
        var record = currentUser(e);
        requireActive(record);
        var body = readBody(e);
        var type = String(body.type || "").trim().toLowerCase();

        if (!EVENT_TYPES[type]) {
            throw new MagsinError(422, "invalid_event", "نوع رویداد نامعتبر است.");
        }

        var key = record.id + ":" + type;
        var existing = null;
        try {
            existing = e.app.findFirstRecordByData("magsin_events", "key", key);
        } catch (err) {
            existing = null;
        }

        var collection = e.app.findCollectionByNameOrId("magsin_events");
        var event = existing || new Record(collection);
        event.set("key", key);
        event.set("user", record.id);
        event.set("username", record.getString("username"));
        event.set("type", type);
        event.set("app_version", String(body.app_version || "").slice(0, 40));
        event.set("device", String(body.device || "").slice(0, 60));
        event.set("detail", String(body.detail || "").slice(0, 80));
        // Support messages need more room than the one-line failure reason.
        event.set("text", String(body.message || body.text || "").slice(0, 500));
        event.set("last_at", new Date().toISOString());
        event.set("count", (existing ? existing.getInt("count") : 0) + 1);
        e.app.save(event);

        noStore(e);
        return e.json(200, { ok: true });
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * GET /api/magsin/invite
 *
 * The caller's own invite code plus how many people used it. Codes are created
 * on first request, so an account that never opens this screen has none.
 */
function handleInvite(e) {
    try {
        var record = currentUser(e);
        requireActive(record);
        var data = $referrals.summary(e, record);
        noStore(e);
        return e.json(200, data);
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * POST /api/magsin/invite/redeem  { code }
 *
 * Adds the configured bonus GB to both subscriptions, once per new account.
 */
function handleRedeemInvite(e) {
    try {
        var record = currentUser(e);
        requireActive(record);
        var body = readBody(e);
        var data = $referrals.redeem(e, record, body.code);
        noStore(e);
        return e.json(200, data);
    } catch (err) {
        return fail(e, err);
    }
}

/** GET /api/magsin/app-version - public, no credentials in the response. */
function handleAppVersion(e) {
    noStore(e);
    return e.json(200, {
        version_code: $config.appVersionCode(),
        version_name: $config.appVersionName(),
        url: $config.appApkUrl(),
        notes: $config.appNotes(),
    });
}

/**
 * POST /api/magsin/password
 *
 * The users collection is not writable by its owner (updateRule is null), so
 * this narrow route is the only way an app user can change their own
 * password. The current password is verified server-side before the hash is
 * replaced; setPassword() also rotates the token key, which signs out every
 * other session of the account.
 */
function handleChangePassword(e) {
    try {
        var record = currentUser(e);
        var body = readBody(e);
        var currentPassword = String(body.current_password || "");
        var newPassword = String(body.new_password || "");

        if (!currentPassword) {
            throw new MagsinError(422, "password_required", "رمز فعلی را وارد کنید.");
        }
        if (newPassword.length < 8) {
            throw new MagsinError(
                422,
                "password_too_short",
                "رمز جدید باید حداقل ۸ کاراکتر باشد."
            );
        }
        if (newPassword === currentPassword) {
            throw new MagsinError(
                422,
                "password_same",
                "رمز جدید باید با رمز فعلی متفاوت باشد."
            );
        }
        if (!record.validatePassword(currentPassword)) {
            throw new MagsinError(403, "invalid_password", "رمز فعلی درست نیست.");
        }

        record.setPassword(newPassword);
        e.app.save(record);

        noStore(e);
        return e.json(200, { ok: true });
    } catch (err) {
        return fail(e, err);
    }
}

module.exports = {
    handleMe: handleMe,
    handleConfigs: handleConfigs,
    handleChangePassword: handleChangePassword,
    handleEvent: handleEvent,
    handleInvite: handleInvite,
    handleRedeemInvite: handleRedeemInvite,
    handleAppVersion: handleAppVersion,
};

