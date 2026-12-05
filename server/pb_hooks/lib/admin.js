/// <reference path="../../pb_data/types.d.ts" />

/**
 * Web admin panel API (superuser only).
 *
 *   GET    /api/magsin/admin/meta          panel groups + config status
 *   POST   /api/magsin/admin/ping          verify panel credentials
 *   GET    /api/magsin/admin/stats         dashboard counters + 14 day series
 *   POST   /api/magsin/admin/users         create a PasarGuard user + app login
 *   POST   /api/magsin/admin/users/bulk    create up to 50 users in one call
 *   GET    /api/magsin/admin/users         list users created here
 *   GET    /api/magsin/admin/users/{id}    one user + its live panel groups
 *   PATCH  /api/magsin/admin/users/{id}    edit quota/expiry/group/note/password/lock
 *   POST   /api/magsin/admin/users/{id}/revoke-sub  new subscription token
 *   DELETE /api/magsin/admin/users/{id}    delete panel user + app login
 *
 * Creating a user is one operation across two systems: the PasarGuard user
 * (name, quota, expiry) and the PocketBase login the Android app uses
 * (`pg_sub_url` holds the panel's subscription link, hidden from the client).
 * If the second half fails, the panel user is rolled back.
 */

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");
var $pgAdmin = require(__hooks + "/lib/pgadmin.js");
var $pg = require(__hooks + "/lib/pasarguard.js");
var $auth = require(__hooks + "/lib/adminauth.js");
var $ops = require(__hooks + "/lib/ops.js");

var MagsinError = $errors.MagsinError;

var GB = 1024 * 1024 * 1024;
// Usernames are plain alphanumeric: no dots, dashes or underscores. They are
// also used verbatim as the PasarGuard username, where punctuation causes
// trouble in subscription URLs and in the panel's own filters.
var USERNAME_PATTERN = /^[a-z0-9]{1,32}$/;
var PASSWORD_MIN = 8;
var PASSWORD_MAX = 72;

var USERNAME_ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";
var DEFAULT_USERNAME_LENGTH = 6;
var MAX_USERNAME_LENGTH = 16;
var PASSWORD_ALPHABET =
    "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*";

// --- helpers --------------------------------------------------------------

function noStore(e) {
    e.response.header().set("Cache-Control", "no-store, max-age=0");
    e.response.header().set("Pragma", "no-cache");
}

function fail(e, err) {
    noStore(e);
    if ($errors.isMagsinError(err)) {
        // Superuser-only routes: the transport detail is what tells an operator
        // why the panel is unreachable (DNS vs refused vs timeout).
        if (err.detail) console.error("magsin-admin: " + err.code + " - " + err.detail);
        return e.json(err.status, {
            error: err.code,
            message: err.message,
            detail: err.detail || "",
        });
    }
    console.error("magsin-admin: " + (err && err.message ? err.message : String(err)));
    return e.json(500, {
        error: "internal_error",
        message: "خطای داخلی سرور. لطفاً بعداً تلاش کنید.",
    });
}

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

function randomString(alphabet, length) {
    var out = "";
    // $security.randomStringWithAlphabet is available in PB 0.23+; fall back to
    // Math.random only if it is missing (never used for crypto material).
    try {
        return $security.randomStringWithAlphabet(length, alphabet);
    } catch (err) {
        for (var i = 0; i < length; i++) {
            out += alphabet.charAt(Math.floor(Math.random() * alphabet.length));
        }
        return out;
    }
}

function normaliseUsernameLength(raw) {
    var length = toFiniteNumber(raw);
    if (length === null) return DEFAULT_USERNAME_LENGTH;
    length = Math.round(length);
    if (length < 1) length = 1;
    if (length > MAX_USERNAME_LENGTH) length = MAX_USERNAME_LENGTH;
    return length;
}

/** Random alphanumeric username of the requested length. */
function generateUsername(e, length) {
    var size = normaliseUsernameLength(length);
    for (var attempt = 0; attempt < 8; attempt++) {
        var candidate = randomString(USERNAME_ALPHABET, size);
        if (!usernameTaken(e, candidate)) return candidate;
    }
    throw new MagsinError(500, "username_generation_failed", "تولید نام کاربری یکتا ناموفق بود.");
}

function usernameTaken(e, username) {
    try {
        var record = e.app.findFirstRecordByData("users", "username", username);
        if (record) return true;
    } catch (err) {
        // not found
    }
    try {
        return !!$pgAdmin.findPanelUser(username);
    } catch (err) {
        // A panel hiccup must not block creation; the panel itself will reject
        // true duplicates with 409.
        return false;
    }
}

function normaliseUsername(raw) {
    var value = String(raw || "").trim().toLowerCase();
    if (!value) return "";
    if (!USERNAME_PATTERN.test(value)) {
        throw new MagsinError(
            422,
            "invalid_username",
            "نام کاربری باید ۱ تا ۳۲ کاراکتر و فقط شامل حروف انگلیسی و عدد باشد (بدون نماد)."
        );
    }
    return value;
}

function normalisePassword(raw) {
    var value = String(raw || "");
    if (!value) return "";
    if (value.length < PASSWORD_MIN || value.length > PASSWORD_MAX) {
        throw new MagsinError(
            422,
            "invalid_password",
            "رمز عبور باید بین " + PASSWORD_MIN + " تا " + PASSWORD_MAX + " کاراکتر باشد."
        );
    }
    return value;
}

function toFiniteNumber(value) {
    if (value === null || value === undefined || value === "") return null;
    var n = Number(String(value).replace(/,/g, ".").trim());
    return isNaN(n) ? null : n;
}

/** Body -> { dataLimit (bytes), expire (unix seconds), planNote }. */
function normalisePlan(body) {
    var gb = toFiniteNumber(body.data_limit_gb);
    if (gb === null) gb = 0;
    if (gb < 0 || gb > 100000) {
        throw new MagsinError(422, "invalid_data_limit", "حجم باید بین ۰ تا ۱۰۰۰۰۰ گیگابایت باشد.");
    }
    var dataLimit = Math.round(gb * GB);

    var expire = 0;
    if (body.expire_date) {
        var parsed = Date.parse(String(body.expire_date).trim() + "T23:59:59Z");
        if (isNaN(parsed)) {
            throw new MagsinError(422, "invalid_expire_date", "تاریخ انقضا معتبر نیست.");
        }
        expire = Math.floor(parsed / 1000);
    } else {
        var days = toFiniteNumber(body.expire_days);
        if (days !== null && days > 0) {
            if (days > 3650) {
                throw new MagsinError(422, "invalid_expire_date", "تعداد روز نباید بیشتر از ۳۶۵۰ باشد.");
            }
            expire = Math.floor(Date.now() / 1000) + Math.round(days * 86400);
        }
    }

    // The app shows `plan_note` as the plan name, so it always describes the
    // quota and expiry. A free-text admin note goes to the panel instead of
    // replacing that summary.
    var adminNote = String(body.note || "").trim().slice(0, 200);
    var summary = planNote(gb, expire);

    return {
        dataLimit: dataLimit,
        expire: expire,
        planNote: summary,
        panelNote: adminNote ? adminNote + " · " + summary : summary,
    };
}

function planNote(gb, expire) {
    var parts = [];
    parts.push(gb > 0 ? formatGb(gb) + " GB" : "Unlimited");
    if (expire > 0) {
        var days = Math.max(0, Math.ceil((expire * 1000 - Date.now()) / 86400000));
        parts.push(days + "d");
    } else {
        parts.push("no expiry");
    }
    return parts.join(" · ");
}

function formatGb(gb) {
    return gb % 1 === 0 ? String(gb) : gb.toFixed(2).replace(/0+$/, "").replace(/\.$/, "");
}

function resolveGroupIds(body, available) {
    var requested = body.group_ids;
    var ids = [];

    if (requested && requested.length !== undefined && requested.length > 0) {
        for (var i = 0; i < requested.length; i++) {
            var value = requested[i];
            // Accept ids or names so the UI can post either.
            var match = null;
            for (var j = 0; j < available.length; j++) {
                if (String(available[j].id) === String(value) || available[j].name === String(value)) {
                    match = available[j];
                    break;
                }
            }
            ids.push(match ? match.id : value);
        }
        return ids;
    }

    var fallback = $config.pgDefaultGroup();
    if (fallback) {
        for (var k = 0; k < available.length; k++) {
            if (String(available[k].id) === fallback || available[k].name === fallback) {
                return [available[k].id];
            }
        }
        return [fallback];
    }

    if (available.length > 0) return [available[0].id];
    return [];
}

function publicUser(record) {
    var expire = record.getString("expire_at");
    var limit = record.get("data_limit_bytes");
    return {
        id: record.id,
        username: record.getString("username"),
        plan_note: record.getString("plan_note"),
        is_active: record.getBool("is_active"),
        is_locked: record.getBool("is_locked"),
        panel_state: record.getString("panel_state"),
        panel_checked_at: record.getString("panel_checked_at"),
        data_limit_bytes: limit === null || limit === undefined ? 0 : Number(limit),
        // PocketBase stores "YYYY-MM-DD HH:mm:ss.sssZ"; send proper ISO to the
        // browser so every Date parser accepts it.
        expire_at: expire ? String(expire).replace(" ", "T") : null,
        created: record.getString("created"),
        provision_source: record.getString("provision_source"),
        // Superuser-only endpoint: the panel needs the link for copy/export.
        subscription_url: record.getString("pg_sub_url"),
    };
}

// --- handlers -------------------------------------------------------------

/** GET /api/magsin/admin/meta */
function handleMeta(e, admin) {
    try {
        var groups = [];
        var panelOk = false;
        var panelError = null;

        try {
            groups = $pgAdmin.listGroups();
            panelOk = true;
        } catch (err) {
            panelError = err && err.message ? err.message : String(err);
            if ($errors.isMagsinError(err) && err.status === 503) throw err;
        }

        noStore(e);
        return e.json(200, {
            panel_ok: panelOk,
            panel_error: panelError,
            groups: groups,
            defaults: {
                group_id: $config.pgDefaultGroup() || (groups.length > 0 ? groups[0].id : null),
                sub_path: $config.pgSubPath(),
            },
            configured: {
                admin_token: !!$config.pgAdminToken(),
                admin_credentials: !!($config.pgAdminUser() && $config.pgAdminPass()),
                sub_template: !!$config.pgSubUrlTemplate(),
            },
            // Read-only view of the non-secret settings, for the panel's
            // settings tab. Never expose tokens, passwords or the panel URL.
            admin: {
                email: admin ? admin.email : "",
            },
            security: securityState(admin),
            presets: $ops.listPresets(),
            runtime: {
                timeout_ms: $config.pgTimeoutMs(),
                cache_ttl: $config.cacheTtl(),
                support_url: $config.supportUrl(),
                fallback_count: $config.pgFallbackBaseUrls().length,
                app: {
                    version_code: $config.appVersionCode(),
                    version_name: $config.appVersionName(),
                    apk_url: $config.appApkUrl(),
                    notes: $config.appNotes(),
                },
            },
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/ping */
function handlePing(e) {
    try {
        var result = $pgAdmin.ping();
        noStore(e);
        return e.json(200, {
            ok: true,
            groups: result.groups || [],
            system: result.system ? { version: result.system.version || null } : null,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** Panel group resolution shared by single and bulk creation. */
function groupContext(body) {
    var groups = [];
    try {
        groups = $pgAdmin.listGroups();
    } catch (err) {
        if ($errors.isMagsinError(err) && (err.status === 502 || err.status === 503)) throw err;
    }
    var groupIds = resolveGroupIds(body, groups);
    return {
        groupIds: groupIds,
        // Marzban-style panels accept inbounds instead of groups.
        inboundTags: groupIds.length === 0 ? $pgAdmin.listInboundTags() : [],
    };
}

/**
 * Creates the panel user and the PocketBase login for one username/password.
 * Throws MagsinError("username_taken", 409) when either side says no.
 * If the app login cannot be stored, the panel user is deleted again.
 */
function createProvisionedUser(e, options) {
    var username = options.username;
    var plan = options.plan;

    // 1) PasarGuard user (name, quota, expiry, group).
    var panel = $pgAdmin.createUser({
        username: username,
        dataLimit: plan.dataLimit,
        expire: plan.expire,
        note: plan.panelNote,
        groupIds: options.groupIds,
        inboundTags: options.inboundTags,
    });
    var panelUsername = panel.username || username;

    // 2) PocketBase login for the Android app.
    var collection = e.app.findCollectionByNameOrId("users");
    var record = new Record(collection);
    record.set("username", username);
    record.setPassword(options.password);
    record.set("is_active", true);
    record.set("plan_note", plan.planNote);
    record.set("pg_sub_url", panel.subscription_url);
    record.set("pg_username", panelUsername);
    record.set("data_limit_bytes", plan.dataLimit);
    record.set("provision_source", options.source || "admin_panel");
    if (plan.expire > 0) {
        record.set("expire_at", new Date(plan.expire * 1000).toISOString());
    }

    try {
        e.app.save(record);
    } catch (saveErr) {
        // A panel user without an app login would be useless and invisible here.
        try {
            $pgAdmin.deleteUser(panelUsername);
        } catch (rollbackErr) {
            console.error("magsin-admin: rollback failed for " + panelUsername);
        }
        var message = saveErr && saveErr.message ? String(saveErr.message) : "";
        if (/unique|already|exist/i.test(message)) {
            throw new MagsinError(409, "username_taken", "این نام کاربری قبلاً استفاده شده است.");
        }
        throw new MagsinError(
            500,
            "user_save_failed",
            "ذخیره کاربر در برنامه ناموفق بود. " + message
        );
    }

    return { record: record, panel: panel, panelUsername: panelUsername };
}

/** POST /api/magsin/admin/users */
function handleCreateUser(e, admin) {
    try {
        var body = readBody(e);

        var username = normaliseUsername(body.username);
        var generatedUsername = false;
        if (!username) {
            username = generateUsername(e, body.username_length);
            generatedUsername = true;
        }

        var password = normalisePassword(body.password);
        var generatedPassword = false;
        if (!password) {
            password = randomString(PASSWORD_ALPHABET, 14);
            generatedPassword = true;
        }

        if (usernameTaken(e, username)) {
            throw new MagsinError(409, "username_taken", "این نام کاربری قبلاً استفاده شده است.");
        }

        var plan = normalisePlan(body);
        var groups = groupContext(body);
        var result = createProvisionedUser(e, {
            username: username,
            password: password,
            plan: plan,
            groupIds: groups.groupIds,
            inboundTags: groups.inboundTags,
        });

        $ops.audit(e, admin, "create_user", username, result.record.id, {
            plan: result.record.getString("plan_note"),
        });

        noStore(e);
        return e.json(201, {
            user: publicUser(result.record),
            panel: {
                username: result.panel.username,
                subscription_url: result.panel.subscription_url,
            },
            generated: {
                username: generatedUsername,
                password: generatedPassword,
            },
            credentials: {
                username: username,
                password: password,
            },
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/users/bulk */
function handleBulkCreate(e, admin) {
    try {
        var body = readBody(e);
        var count = Math.round(toFiniteNumber(body.count) || 0);
        if (count < 1 || count > 50) {
            throw new MagsinError(422, "invalid_count", "تعداد باید بین ۱ تا ۵۰ باشد.");
        }

        var plan = normalisePlan(body);
        var groups = groupContext(body);
        var length = normaliseUsernameLength(body.username_length);

        var created = [];
        var errors = [];
        for (var i = 0; i < count; i++) {
            var done = false;
            for (var attempt = 1; attempt <= 4 && !done; attempt++) {
                var username = generateUsername(e, length);
                var password = randomString(PASSWORD_ALPHABET, 14);
                try {
                    var result = createProvisionedUser(e, {
                        username: username,
                        password: password,
                        plan: plan,
                        groupIds: groups.groupIds,
                        inboundTags: groups.inboundTags,
                        source: "admin_panel_bulk",
                    });
                    created.push({
                        user: publicUser(result.record),
                        credentials: { username: username, password: password },
                        panel: { subscription_url: result.panel.subscription_url },
                    });
                    done = true;
                } catch (err) {
                    // A name collision is worth one more random name; anything
                    // else is reported and the batch keeps going.
                    if ($errors.isMagsinError(err) && err.code === "username_taken" && attempt < 4) {
                        continue;
                    }
                    errors.push({
                        index: i + 1,
                        error: $errors.isMagsinError(err) ? err.code : "internal_error",
                        message: err && err.message ? err.message : String(err),
                    });
                    done = true;
                }
            }
        }

        $ops.audit(e, admin, "bulk_create", "users", "", {
            requested: count,
            created: created.length,
            failed: errors.length,
        });

        noStore(e);
        return e.json(created.length > 0 ? 201 : 422, {
            requested: count,
            created: created,
            errors: errors,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** GET /api/magsin/admin/stats */
function handleStats(e) {
    try {
        var now = Date.now();
        var dayMs = 86400000;
        // The dashboard aggregates in JS; a few thousand records is plenty for
        // an operator-run panel and keeps the SQL portable.
        var records = e.app.findRecordsByFilter("users", "", "-created", 2000, 0);

        var totals = {
            users: records.length,
            active: 0,
            paused: 0,
            without_subscription: 0,
            expiring_7d: 0,
            expiring_3d: 0,
            expired: 0,
            quota_bytes: 0,
            created_7d: 0,
            created_30d: 0,
            unlimited: 0,
        };

        var series = [];
        var buckets = {};
        var midnight = new Date();
        midnight.setUTCHours(0, 0, 0, 0);
        for (var d = 13; d >= 0; d--) {
            var key = new Date(midnight.getTime() - d * dayMs).toISOString().slice(0, 10);
            buckets[key] = 0;
            series.push({ date: key, count: 0 });
        }

        for (var i = 0; i < records.length; i++) {
            var record = records[i];
            if (record.getBool("is_active")) totals.active++;
            else totals.paused++;

            if (!record.getString("pg_sub_url")) totals.without_subscription++;

            var limit = record.get("data_limit_bytes");
            if (limit === null || limit === undefined || Number(limit) <= 0) totals.unlimited++;
            else totals.quota_bytes += Number(limit);

            var expireRaw = record.getString("expire_at");
            if (expireRaw) {
                var expireAt = Date.parse(String(expireRaw).replace(" ", "T"));
                if (!isNaN(expireAt)) {
                    if (expireAt < now) totals.expired++;
                    else {
                        if (expireAt - now <= 7 * dayMs) totals.expiring_7d++;
                        if (expireAt - now <= 3 * dayMs) totals.expiring_3d++;
                    }
                }
            }

            var createdRaw = String(record.getString("created") || "").replace(" ", "T");
            var created = Date.parse(createdRaw);
            if (!isNaN(created)) {
                if (created >= now - 7 * dayMs) totals.created_7d++;
                if (created >= now - 30 * dayMs) totals.created_30d++;
                var dayKey = new Date(created).toISOString().slice(0, 10);
                if (buckets[dayKey] !== undefined) buckets[dayKey]++; 
            }
        }

        for (var s = 0; s < series.length; s++) {
            series[s].count = buckets[series[s].date] || 0;
        }

        var panel = { ok: false, groups: 0, version: null };
        try {
            var ping = $pgAdmin.ping();
            panel.ok = true;
            panel.groups = (ping.groups || []).length;
            panel.version = ping.system ? ping.system.version || null : null;
        } catch (err) {
            panel.error = err && err.message ? err.message : String(err);
        }

        noStore(e);
        return e.json(200, {
            totals: totals,
            series: series,
            panel: panel,
            revenue: $ops.revenueSummary(),
            telemetry: $ops.telemetrySummary(),
            support: $ops.supportMessages(20),
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** PocketBase stores text dates as `YYYY-MM-DD HH:mm:ss.sssZ`. */
function pbDate(ms) {
    return new Date(ms).toISOString().replace("T", " ");
}

/** Builds the users filter shared by the list, the export and bulk actions. */
function userFilter(query) {
    var filters = [];
    var q = String(query.q || "").trim().slice(0, 60);
    if (q) {
        var like = $ops.quote(q);
        filters.push("(username ~ " + like + " || plan_note ~ " + like + ")");
    }

    var now = Date.now();
    var status = String(query.status || "").trim();
    if (status === "expiring") {
        var days = Math.min(30, Math.max(1, parseInt(query.days || "3", 10) || 3));
        filters.push("expire_at != \"\" && expire_at >= " + $ops.quote(pbDate(now)));
        filters.push("expire_at <= " + $ops.quote(pbDate(now + days * 86400000)));
    } else if (status === "expired") {
        filters.push("expire_at != \"\" && expire_at < " + $ops.quote(pbDate(now)));
    } else if (status === "locked") {
        filters.push("is_locked = true");
    } else if (status === "nosub") {
        filters.push("pg_sub_url = \"\"");
    } else if (status === "active") {
        filters.push("is_active = true && is_locked = false");
    }

    // limit without a search is passed as `?limit=0`.
    return filters.join(" && ");
}

/**
 * GET /api/magsin/admin/users?page=1&perPage=25&live=1&q=&status=expiring&days=3
 *
 * Server-side search/filter is intentional: the client used to filter only the
 * page it had loaded, which hid users once there were more than one page.
 */
function handleListUsers(e) {
    try {
        var info = e.requestInfo();
        var query = info ? info.query : {};
        var page = Math.max(1, parseInt(query.page || "1", 10) || 1);
        var perPage = Math.min(100, Math.max(1, parseInt(query.perPage || "25", 10) || 25));
        var live = String(query.live || "") === "1";
        var filter = userFilter(query);

        var result = e.app.findRecordsByFilter(
            "users",
            filter,
            "-created",
            perPage,
            (page - 1) * perPage
        );

        var users = [];
        for (var i = 0; i < result.length; i++) {
            var record = result[i];
            var item = publicUser(record);

            if (live) {
                try {
                    var subUrl = record.getString("pg_sub_url");
                    if (!subUrl) {
                        // A user without a subscription link can never connect;
                        // surface it as a warning instead of "active".
                        item.live = { error: "no_subscription" };
                    } else {
                        var state = $pg.getSubscriptionInfo(subUrl);
                        item.live = {
                            status: state.status,
                            used_traffic: state.used_traffic,
                            data_limit: state.data_limit,
                            days_left: state.days_left,
                            can_connect: state.can_connect,
                        };
                    }
                } catch (err) {
                    item.live = { error: "panel_unreachable" };
                }
            }
            users.push(item);
        }

        var total = 0;
        try {
            total = e.app.countRecords("users", filter);
        } catch (err) {
            total = users.length;
        }

        noStore(e);
        return e.json(200, {
            page: page,
            perPage: perPage,
            totalItems: total,
            items: users,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** GET /api/magsin/admin/export.csv - the same filter as the list, no secrets. */
function handleExportUsers(e) {
    try {
        var info = e.requestInfo();
        var query = info ? info.query : {};
        var filter = userFilter(query);
        var records = e.app.findRecordsByFilter("users", filter, "-created", 2000, 0);
        var csv = $ops.usersCsv(records);

        e.response.header().set("Content-Type", "text/csv; charset=utf-8");
        e.response.header().set("Content-Disposition", "attachment; filename=magsin-users.csv");
        e.response.header().set("Cache-Control", "no-store, max-age=0");
        return e.string(200, csv);
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * GET /api/magsin/admin/user-status?username=abc
 *
 * Answers "this user says it does not work" in one call: the app login, the
 * last support events (connect / configs) and the live panel state.
 */
function handleUserStatus(e) {
    try {
        var info = e.requestInfo();
        var query = info ? info.query : {};
        var username = String(query.username || "").trim().toLowerCase();
        if (!username) {
            throw new MagsinError(422, "username_required", "نام کاربری را وارد کنید.");
        }

        var record;
        try {
            record = e.app.findFirstRecordByData("users", "username", username);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        var events = [];
        try {
            var rows = e.app.findRecordsByFilter(
                "magsin_events",
                "user = '" + record.id + "'",
                "-last_at",
                10,
                0
            );
            for (var i = 0; i < rows.length; i++) {
                events.push({
                    type: rows[i].getString("type"),
                    last_at: rows[i].getString("last_at"),
                    app_version: rows[i].getString("app_version"),
                    device: rows[i].getString("device"),
                    detail: rows[i].getString("detail"),
                    count: rows[i].getInt("count"),
                });
            }
        } catch (err) {
            events = [];
        }

        var live = null;
        try {
            var subUrl = record.getString("pg_sub_url");
            if (!subUrl) {
                live = { error: "no_subscription" };
            } else {
                var state = $pg.getSubscriptionInfo(subUrl);
                live = {
                    status: state.status,
                    used_traffic: state.used_traffic,
                    data_limit: state.data_limit,
                    days_left: state.days_left,
                    can_connect: state.can_connect,
                };
            }
        } catch (err) {
            live = { error: "panel_unreachable" };
        }

        noStore(e);
        return e.json(200, {
            user: publicUser(record),
            events: events,
            live: live,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** DELETE /api/magsin/admin/users/{id} */
function handleDeleteUser(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("users", id);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        var panelUsername = record.getString("pg_username") || record.getString("username");

        // Panel first: if it fails, keep the app login so the admin can retry.
        try {
            $pgAdmin.deleteUser(panelUsername);
        } catch (err) {
            console.error("magsin-admin: panel delete failed for " + panelUsername);
        }

        e.app.delete(record);

        $ops.audit(e, admin, "delete_user", record.getString("username"), id, {
            username: record.getString("username"),
        });

        noStore(e);
        return e.json(200, { ok: true });
    } catch (err) {
        return fail(e, err);
    }
}

// --- edit / revoke --------------------------------------------------------

/** Cached quota of a local record, in GB (0 = unlimited). */
function recordGb(record) {
    var limit = Number(record.get("data_limit_bytes") || 0);
    return limit > 0 ? limit / GB : 0;
}

/** Cached expiry of a local record, as unix seconds (0 = never). */
function recordExpire(record) {
    var raw = record.getString("expire_at");
    if (!raw) return 0;
    var parsed = Date.parse(String(raw).replace(" ", "T"));
    return isNaN(parsed) ? 0 : Math.floor(parsed / 1000);
}

/** Group ids of a panel user payload, whatever shape the build returns. */
function panelGroupIds(raw) {
    var ids = [];
    if (!raw) return ids;
    var list = raw.group_ids;
    if ((!list || list.length === undefined) && raw.groups) list = raw.groups;
    if (!list || list.length === undefined) return ids;
    for (var i = 0; i < list.length; i++) {
        var item = list[i];
        if (item === null || item === undefined) continue;
        ids.push(typeof item === "object" ? item.id : item);
    }
    return ids;
}

/** GET /api/magsin/admin/users/{id} */
function handleGetUser(e) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("users", id);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        var panel = null;
        try {
            var panelUsername = record.getString("pg_username") || record.getString("username");
            var raw = $pgAdmin.findPanelUser(panelUsername);
            if (raw) {
                panel = {
                    group_ids: panelGroupIds(raw),
                    status: raw.status || null,
                    expire: raw.expire !== undefined ? raw.expire : null,
                    data_limit: raw.data_limit !== undefined ? raw.data_limit : null,
                    note: raw.note || "",
                };
            }
        } catch (err) {
            // The local record is still editable (password, lock) without it.
            panel = null;
        }

        noStore(e);
        return e.json(200, { user: publicUser(record), panel: panel });
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * PATCH /api/magsin/admin/users/{id}
 *
 * Body (all optional):
 *   data_limit_gb   0 = unlimited
 *   expire_days     validity counted from now
 *   expire_date     exact date (YYYY-MM-DD)
 *   expire_never    true = no expiry
 *   group_ids       [id] — the PasarGuard group
 *   note            panel note, appended to the plan summary
 *   password        new app password (8-72 chars)
 *   is_active       pause the account in the app
 *   is_locked       block the login entirely
 *
 * Panel fields are only sent when they changed, so a password/lock-only edit
 * still works while the panel is down.
 */
function handleUpdateUser(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("users", id);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        var body = readBody(e);
        var changes = {};
        var panelTouched = false;
        var before = {
            gb: recordGb(record),
            expire: recordExpire(record),
            is_locked: record.getBool("is_locked"),
            is_active: record.getBool("is_active"),
        };

        if (body.data_limit_gb !== undefined && body.data_limit_gb !== null && body.data_limit_gb !== "") {
            var gb = toFiniteNumber(body.data_limit_gb);
            if (gb === null || gb < 0 || gb > 100000) {
                throw new MagsinError(422, "invalid_data_limit", "حجم باید بین ۰ تا ۱۰۰۰۰۰ گیگابایت باشد.");
            }
            changes.dataLimit = Math.round(gb * GB);
            changes.gb = gb;
            panelTouched = true;
        }

        var expireTouched = false;
        var expire = 0;
        if (body.expire_never === true) {
            expire = 0;
            expireTouched = true;
        } else if (body.expire_date) {
            var parsed = Date.parse(String(body.expire_date).trim() + "T23:59:59Z");
            if (isNaN(parsed)) {
                throw new MagsinError(422, "invalid_expire_date", "تاریخ انقضا معتبر نیست.");
            }
            expire = Math.floor(parsed / 1000);
            expireTouched = true;
        } else if (body.expire_days !== undefined && body.expire_days !== null && body.expire_days !== "") {
            var days = toFiniteNumber(body.expire_days);
            if (days === null || days <= 0 || days > 3650) {
                throw new MagsinError(422, "invalid_expire_date", "تعداد روز باید بین ۱ تا ۳۶۵۰ باشد.");
            }
            expire = Math.floor(Date.now() / 1000) + Math.round(days * 86400);
            expireTouched = true;
        }
        if (expireTouched) {
            changes.expire = expire;
            panelTouched = true;
        }

        if (body.group_ids && body.group_ids.length !== undefined && body.group_ids.length > 0) {
            var groups = $pgAdmin.listGroups();
            changes.groupIds = resolveGroupIds({ group_ids: body.group_ids }, groups);
            panelTouched = true;
        }

        var gbFinal = changes.gb !== undefined ? changes.gb : recordGb(record);
        var expireFinal = expireTouched ? expire : recordExpire(record);

        var note = String(body.note === undefined || body.note === null ? "" : body.note).trim().slice(0, 200);
        if (note) {
            changes.note = note + " · " + planNote(gbFinal, expireFinal);
            panelTouched = true;
        }

        var panelResult = null;
        if (panelTouched) {
            var panelUsername = record.getString("pg_username") || record.getString("username");
            panelResult = $pgAdmin.updateUser(panelUsername, changes);
        }

        if (panelTouched) {
            record.set("plan_note", planNote(gbFinal, expireFinal));
            if (changes.dataLimit !== undefined) record.set("data_limit_bytes", changes.dataLimit);
            if (expireTouched) {
                if (expire > 0) record.set("expire_at", new Date(expire * 1000).toISOString());
                else record.set("expire_at", null);
            }
            if (panelResult && panelResult.subscription_url) {
                record.set("pg_sub_url", panelResult.subscription_url);
            }
        }

        if (body.password !== undefined && body.password !== null && String(body.password) !== "") {
            record.setPassword(normalisePassword(body.password));
        }
        if (body.is_locked !== undefined) record.set("is_locked", body.is_locked === true);
        if (body.is_active !== undefined) record.set("is_active", body.is_active === true);

        try {
            e.app.save(record);
        } catch (saveErr) {
            throw new MagsinError(
                500,
                "user_save_failed",
                "ذخیره تغییرات ناموفق بود. " + (saveErr && saveErr.message ? saveErr.message : "")
            );
        }

        $ops.audit(e, admin, "update_user", record.getString("username"), record.id, {
            before: before,
            after: {
                gb: recordGb(record),
                expire: recordExpire(record),
                is_locked: record.getBool("is_locked"),
                is_active: record.getBool("is_active"),
            },
            password: !!(body.password && String(body.password) !== ""),
        });

        noStore(e);
        return e.json(200, {
            user: publicUser(record),
            panel: panelResult ? { subscription_url: panelResult.subscription_url } : null,
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/users/{id}/revoke-sub */
function handleRevokeSubscription(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("users", id);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        var panelUsername = record.getString("pg_username") || record.getString("username");
        var result = $pgAdmin.revokeSubscription(panelUsername);

        record.set("pg_sub_url", result.subscription_url);
        try {
            e.app.save(record);
        } catch (saveErr) {
            console.error("magsin-admin: could not store the revoked link for " + panelUsername);
        }

        $ops.audit(e, admin, "revoke_sub", record.getString("username"), record.id, {
            subscription_url_changed: true,
        });

        noStore(e);
        return e.json(200, { subscription_url: result.subscription_url });
    } catch (err) {
        return fail(e, err);
    }
}

// --- sessions, 2FA and security settings ---------------------------------

function adminEmail(record) {
    try {
        return String(record.email());
    } catch (err) {
        return String(record.get("email") || "");
    }
}

function securityState(admin) {
    var settings = admin ? $auth.ensureSettings(admin.admin_id) : null;
    return {
        totp_enabled: settings ? settings.getBool("totp_enabled") : false,
        auto_lock_expired: settings ? settings.getBool("auto_lock_expired") : false,
        session_hours: Math.round($auth.SESSION_TTL_SECONDS / 3600),
        idle_minutes: Math.round($auth.IDLE_SECONDS / 60),
        email: admin ? admin.email : "",
    };
}

/**
 * POST /api/magsin/admin/session
 *
 * The only route behind PocketBase's superuser auth. Exchanges the password
 * token for a panel session, asking for the TOTP code when it is enabled.
 */
function handleCreateSession(e) {
    try {
        var body = readBody(e);
        var adminId = e.auth.id;
        var email = adminEmail(e.auth);
        var settings = $auth.ensureSettings(adminId);
        $auth.assertNotLocked(settings);

        var enabled = settings.getBool("totp_enabled");
        if (enabled) {
            var code = String(body.totp || "").trim();
            if (!code) {
                noStore(e);
                return e.json(401, {
                    error: "totp_required",
                    message: "کد تأیید دو مرحله‌ای را وارد کنید.",
                    totp_required: true,
                });
            }
            if (!$auth.verifyTotp(settings.getString("totp_secret"), code)) {
                $auth.registerFailure(settings);
            }
            $auth.resetFailures(settings);
        }

        var session = $auth.createSession(e, adminId, email);
        $ops.audit(e, { admin_id: adminId, email: email, ip: $auth.clientIp(e) }, "login", "panel", "", {
            totp: enabled,
            ip: $auth.clientIp(e),
        });

        noStore(e);
        return e.json(200, {
            token: session.token,
            expires_at: session.expires_at,
            idle_seconds: session.idle_seconds,
            totp_enabled: enabled,
            admin: { id: adminId, email: email },
            security: securityState({ admin_id: adminId, email: email }),
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/logout */
function handleLogout(e, admin) {
    $auth.deleteSession(e);
    $ops.audit(e, admin, "logout", "panel", "", {});
    noStore(e);
    return e.json(200, { ok: true });
}

/** GET /api/magsin/admin/security */
function handleSecurity(e, admin) {
    noStore(e);
    return e.json(200, securityState(admin));
}

/** PATCH /api/magsin/admin/security - auto-pause expired accounts. */
function handleUpdateSecurity(e, admin) {
    try {
        var body = readBody(e);
        var settings = $auth.ensureSettings(admin.admin_id);
        if (body.auto_lock_expired !== undefined) {
            settings.set("auto_lock_expired", body.auto_lock_expired === true);
            $app.save(settings);
            $ops.audit(e, admin, "security_setting", "panel", admin.admin_id, {
                auto_lock_expired: settings.getBool("auto_lock_expired"),
            });
        }
        noStore(e);
        return e.json(200, securityState(admin));
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/2fa/setup - generates a secret, not yet enabled. */
function handle2faSetup(e, admin) {
    try {
        var settings = $auth.ensureSettings(admin.admin_id);
        if (settings.getBool("totp_enabled")) {
            throw new MagsinError(409, "totp_already_enabled", "ورود دو مرحله‌ای فعال است. اول غیرفعالش کنید.");
        }
        var secret = $auth.newSecret();
        settings.set("totp_secret", secret);
        settings.set("totp_enabled", false);
        $app.save(settings);

        noStore(e);
        return e.json(200, {
            secret: secret,
            uri: $auth.otpauthUri(admin.email, secret),
        });
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/2fa/enable { code } */
function handle2faEnable(e, admin) {
    try {
        var settings = $auth.ensureSettings(admin.admin_id);
        var secret = settings.getString("totp_secret");
        if (!secret) {
            throw new MagsinError(422, "totp_not_started", "اول کلید دو مرحله‌ای را بسازید.");
        }
        var code = String(readBody(e).code || "").trim();
        if (!$auth.verifyTotp(secret, code)) {
            throw new MagsinError(422, "totp_invalid", "کد واردشده درست نیست. کد فعلی برنامه را وارد کنید.");
        }
        settings.set("totp_enabled", true);
        $app.save(settings);
        $ops.audit(e, admin, "2fa_enabled", "panel", admin.admin_id, {});

        noStore(e);
        return e.json(200, securityState(admin));
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/2fa/disable { code } */
function handle2faDisable(e, admin) {
    try {
        var settings = $auth.ensureSettings(admin.admin_id);
        if (!settings.getBool("totp_enabled")) {
            noStore(e);
            return e.json(200, securityState(admin));
        }
        var code = String(readBody(e).code || "").trim();
        if (!$auth.verifyTotp(settings.getString("totp_secret"), code)) {
            throw new MagsinError(422, "totp_invalid", "کد واردشده درست نیست.");
        }
        settings.set("totp_enabled", false);
        settings.set("totp_secret", "");
        $app.save(settings);
        $ops.audit(e, admin, "2fa_disabled", "panel", admin.admin_id, {});

        noStore(e);
        return e.json(200, securityState(admin));
    } catch (err) {
        return fail(e, err);
    }
}

// --- bulk renew -----------------------------------------------------------

/**
 * POST /api/magsin/admin/renew { ids, days, gb?, mode }
 *
 * Renews many subscriptions at once. `mode=extend` adds the days to the
 * current expiry when it is still in the future (never losing paid time),
 * `mode=now` starts from today. Also re-activates paused accounts.
 */
function handleBulkRenew(e, admin) {
    try {
        var body = readBody(e);
        var ids = body.ids && body.ids.length !== undefined ? body.ids : [];
        if (ids.length < 1 || ids.length > 100) {
            throw new MagsinError(422, "invalid_ids", "بین ۱ تا ۱۰۰ کاربر را انتخاب کنید.");
        }
        var days = toFiniteNumber(body.days);
        if (days === null || days <= 0 || days > 3650) {
            throw new MagsinError(422, "invalid_expire_date", "تعداد روز باید بین ۱ تا ۳۶۵۰ باشد.");
        }
        var gb = body.data_limit_gb === undefined || body.data_limit_gb === "" ? null : toFiniteNumber(body.data_limit_gb);
        if (gb !== null && (gb < 0 || gb > 100000)) {
            throw new MagsinError(422, "invalid_data_limit", "حجم معتبر نیست.");
        }
        var mode = String(body.mode || "extend") === "now" ? "now" : "extend";
        var now = Math.floor(Date.now() / 1000);

        var renewed = [];
        var errors = [];
        for (var i = 0; i < ids.length; i++) {
            var record;
            try {
                record = e.app.findRecordById("users", String(ids[i]));
            } catch (err) {
                errors.push({ id: ids[i], error: "not_found" });
                continue;
            }

            var current = recordExpire(record);
            var base = mode === "extend" && current > now ? current : now;
            var expire = base + Math.round(days * 86400);
            var changes = { expire: expire };
            var gbFinal = recordGb(record);
            if (gb !== null) {
                changes.gb = gb;
                changes.dataLimit = Math.round(gb * GB);
                gbFinal = gb;
            }

            try {
                var panelUsername = record.getString("pg_username") || record.getString("username");
                var panelResult = $pgAdmin.updateUser(panelUsername, changes);

                record.set("expire_at", new Date(expire * 1000).toISOString());
                record.set("plan_note", planNote(gbFinal, expire));
                if (changes.dataLimit !== undefined) record.set("data_limit_bytes", changes.dataLimit);
                record.set("is_active", true);
                if (panelResult && panelResult.subscription_url) record.set("pg_sub_url", panelResult.subscription_url);
                e.app.save(record);

                $ops.audit(e, admin, "renew", record.getString("username"), record.id, {
                    days: days,
                    mode: mode,
                    gb: changes.gb !== undefined ? changes.gb : null,
                    expire: expire,
                });
                renewed.push(publicUser(record));
            } catch (err) {
                errors.push({
                    id: ids[i],
                    username: record.getString("username"),
                    error: $errors.isMagsinError(err) ? err.code : "internal_error",
                    message: err && err.message ? err.message : String(err),
                });
            }
        }

        noStore(e);
        return e.json(200, { renewed: renewed, errors: errors });
    } catch (err) {
        return fail(e, err);
    }
}

// --- payments -------------------------------------------------------------

/** GET/POST /api/magsin/admin/users/{id}/payments */
function handlePayments(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("users", id);
        } catch (err) {
            throw new MagsinError(404, "user_not_found", "کاربر یافت نشد.");
        }

        if (String(e.request.method || "").toUpperCase() === "POST") {
            try {
                $ops.createPayment(record, readBody(e));
            } catch (err) {
                if (err && err.message === "invalid_amount") {
                    throw new MagsinError(422, "invalid_amount", "مبلغ معتبر نیست.");
                }
                if (err && err.message === "invalid_paid_at") {
                    throw new MagsinError(422, "invalid_paid_at", "تاریخ پرداخت معتبر نیست.");
                }
                throw err;
            }
            $ops.audit(e, admin, "payment_added", record.getString("username"), record.id, readBody(e));
        }

        var items = $ops.listPayments(id, 50);
        var total = 0;
        for (var i = 0; i < items.length; i++) total += Number(items[i].amount || 0);

        noStore(e);
        return e.json(200, { items: items, total: total, currency: items.length > 0 ? items[0].currency : "IRR" });
    } catch (err) {
        return fail(e, err);
    }
}

/** DELETE /api/magsin/admin/payments/{id} */
function handleDeletePayment(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("payments", id);
        } catch (err) {
            throw new MagsinError(404, "payment_not_found", "پرداخت یافت نشد.");
        }
        $ops.audit(e, admin, "payment_deleted", record.getString("username"), record.getString("user"), {
            amount: record.get("amount"),
            paid_at: record.getString("paid_at"),
        });
        e.app.delete(record);

        noStore(e);
        return e.json(200, { ok: true });
    } catch (err) {
        return fail(e, err);
    }
}

// --- plan presets ---------------------------------------------------------

function handlePresets(e) {
    try {
        noStore(e);
        return e.json(200, { items: $ops.listPresets() });
    } catch (err) {
        return fail(e, err);
    }
}

function handleCreatePreset(e, admin) {
    try {
        try {
            var record = $ops.createPreset(readBody(e));
            $ops.audit(e, admin, "preset_created", record.getString("name"), record.id, readBody(e));
        } catch (err) {
            if (err && /^invalid_/.test(String(err.message))) {
                throw new MagsinError(422, "invalid_preset", "نام، حجم یا روزهای قالب معتبر نیست.");
            }
            throw err;
        }
        noStore(e);
        return e.json(201, { items: $ops.listPresets() });
    } catch (err) {
        return fail(e, err);
    }
}

function handleDeletePreset(e, admin) {
    try {
        var id = e.request.pathValue("id");
        var record;
        try {
            record = e.app.findRecordById("plan_presets", id);
        } catch (err) {
            throw new MagsinError(404, "preset_not_found", "قالب پیدا نشد.");
        }
        $ops.audit(e, admin, "preset_deleted", record.getString("name"), id, {});
        e.app.delete(record);
        noStore(e);
        return e.json(200, { items: $ops.listPresets() });
    } catch (err) {
        return fail(e, err);
    }
}

// --- audit / support / health / reconcile ---------------------------------

function handleAudit(e) {
    try {
        var query = e.requestInfo().query || {};
        noStore(e);
        return e.json(200, {
            items: $ops.listAudit({
                targetId: String(query.user_id || ""),
                limit: parseInt(query.limit || "50", 10) || 50,
            }),
        });
    } catch (err) {
        return fail(e, err);
    }
}

function handleSupportMessages(e) {
    try {
        noStore(e);
        return e.json(200, { items: $ops.supportMessages(50) });
    } catch (err) {
        return fail(e, err);
    }
}

function handleTelemetry(e) {
    try {
        noStore(e);
        return e.json(200, $ops.telemetrySummary());
    } catch (err) {
        return fail(e, err);
    }
}

function handleHealth(e) {
    try {
        noStore(e);
        return e.json(200, $ops.health());
    } catch (err) {
        return fail(e, err);
    }
}

/** POST /api/magsin/admin/reconcile { limit? } */
function handleReconcile(e, admin) {
    try {
        var body = readBody(e);
        var limit = parseInt(body.limit || "500", 10) || 500;
        var result = $ops.reconcile(limit);
        $ops.audit(e, admin, "reconcile", "users", "", {
            checked: result.checked,
            missing: result.missing,
            error: result.error,
        });
        noStore(e);
        return e.json(200, result);
    } catch (err) {
        return fail(e, err);
    }
}

/**
 * GET /api/magsin/admin/referrals
 *
 * Totals for the settings tab plus the latest pairs. Read-only: rewards are
 * applied by the app, never by the panel.
 */
function handleReferrals(e) {
    try {
        var rows = $ops.safeFind("referrals", "", "-created", 200, 0);
        var totalGb = 0;
        var recent = [];
        for (var i = 0; i < rows.length; i++) {
            var row = rows[i];
            totalGb += Number(row.get("gb") || 0);
            if (recent.length < 10) {
                recent.push({
                    inviter: row.getString("inviter_username"),
                    invitee: row.getString("invitee_username"),
                    gb: Number(row.get("gb") || 0),
                    created: row.getString("created"),
                });
            }
        }

        noStore(e);
        return e.json(200, {
            bonus_gb: $config.referralBonusGb(),
            total: rows.length,
            total_gb: totalGb,
            capped: rows.length >= 200,
            recent: recent,
        });
    } catch (err) {
        return fail(e, err);
    }
}

// --- dispatch -------------------------------------------------------------

/** Routes reachable after the session check (the admin is their second arg). */
var HANDLERS = {
    handleMeta: handleMeta,
    handlePing: handlePing,
    handleStats: handleStats,
    handleCreateUser: handleCreateUser,
    handleBulkCreate: handleBulkCreate,
    handleListUsers: handleListUsers,
    handleExportUsers: handleExportUsers,
    handleUserStatus: handleUserStatus,
    handleGetUser: handleGetUser,
    handleUpdateUser: handleUpdateUser,
    handleRevokeSubscription: handleRevokeSubscription,
    handleDeleteUser: handleDeleteUser,
    handleBulkRenew: handleBulkRenew,
    handlePayments: handlePayments,
    handleDeletePayment: handleDeletePayment,
    handlePresets: handlePresets,
    handleCreatePreset: handleCreatePreset,
    handleDeletePreset: handleDeletePreset,
    handleAudit: handleAudit,
    handleSupportMessages: handleSupportMessages,
    handleTelemetry: handleTelemetry,
    handleHealth: handleHealth,
    handleReferrals: handleReferrals,
    handleReconcile: handleReconcile,
    handleSecurity: handleSecurity,
    handleUpdateSecurity: handleUpdateSecurity,
    handle2faSetup: handle2faSetup,
    handle2faEnable: handle2faEnable,
    handle2faDisable: handle2faDisable,
    handleLogout: handleLogout,
};

/** Entry point for every superuser route: validates the panel session first. */
function dispatch(e, name) {
    var admin;
    try {
        admin = $auth.requireSession(e);
    } catch (err) {
        return fail(e, err);
    }
    var handler = HANDLERS[name];
    if (!handler) return fail(e, new MagsinError(404, "not_found", "مسیر پیدا نشد."));
    try {
        return handler(e, admin);
    } catch (err) {
        return fail(e, err);
    }
}

module.exports = {
    dispatch: dispatch,
    handleCreateSession: handleCreateSession,
};

