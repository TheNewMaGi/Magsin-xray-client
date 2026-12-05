/// <reference path="../../pb_data/types.d.ts" />

/**
 * Panel operations that are not part of the original user CRUD: the audit
 * trail, the payment ledger, plan presets, panel/user reconciliation, the
 * support telemetry summary and CSV export.
 */

var $pg = require(__hooks + "/lib/pasarguard.js");

var DAY_MS = 86400000;

function isoNow() {
    return new Date().toISOString();
}

/** Escapes a value for a PocketBase filter string literal. */
function quote(value) {
    return '"' + String(value).replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
}

function safeFind(collection, filter, sort, limit, offset) {
    try {
        return $app.findRecordsByFilter(collection, filter || "", sort || "", limit || 50, offset || 0);
    } catch (err) {
        return [];
    }
}

// --- audit ----------------------------------------------------------------

/**
 * Records one admin action. Never throws: an audit failure must not undo or
 * block the action it describes (the caller logs it instead).
 */
function audit(e, admin, action, target, targetId, detail) {
    try {
        var collection = $app.findCollectionByNameOrId("admin_audit");
        var record = new Record(collection);
        record.set("admin_id", admin ? String(admin.admin_id || "") : "");
        record.set("admin_email", admin ? String(admin.email || "") : "");
        record.set("action", String(action).slice(0, 40));
        record.set("target", String(target || "").slice(0, 40));
        record.set("target_id", String(targetId || "").slice(0, 64));
        record.set("detail", typeof detail === "string" ? detail.slice(0, 1000) : JSON.stringify(detail || {}).slice(0, 1000));
        record.set("ip", admin ? String(admin.ip || "") : "");
        record.set("created", isoNow());
        $app.save(record);
    } catch (err) {
        console.error("magsin-audit: could not write " + action + ": " + (err && err.message ? err.message : err));
    }
}

function publicAudit(record) {
    return {
        id: record.id,
        action: record.getString("action"),
        target: record.getString("target"),
        target_id: record.getString("target_id"),
        detail: record.getString("detail"),
        admin_email: record.getString("admin_email"),
        ip: record.getString("ip"),
        created: record.getString("created"),
    };
}

function listAudit(options) {
    options = options || {};
    var filters = [];
    if (options.targetId) filters.push("target_id = " + quote(options.targetId));
    var limit = Math.min(200, Math.max(1, options.limit || 50));
    var rows = safeFind("admin_audit", filters.join(" && "), "-created", limit, 0);
    var out = [];
    for (var i = 0; i < rows.length; i++) out.push(publicAudit(rows[i]));
    return out;
}

// --- payments -------------------------------------------------------------

function publicPayment(record) {
    return {
        id: record.id,
        user: record.getString("user"),
        username: record.getString("username"),
        amount: Number(record.get("amount") || 0),
        currency: record.getString("currency") || "IRR",
        method: record.getString("method"),
        note: record.getString("note"),
        paid_at: record.getString("paid_at"),
        period_days: Number(record.get("period_days") || 0),
    };
}

function listPayments(userId, limit) {
    var rows = safeFind("payments", "user = " + quote(userId), "-paid_at", Math.min(100, limit || 30), 0);
    var out = [];
    for (var i = 0; i < rows.length; i++) out.push(publicPayment(rows[i]));
    return out;
}

function createPayment(userRecord, body) {
    var amount = Number(String(body.amount || "").replace(/,/g, "."));
    if (isNaN(amount) || amount < 0) {
        throw new Error("invalid_amount");
    }
    var paidAt = String(body.paid_at || "").trim();
    if (!paidAt) paidAt = isoNow();
    else {
        var parsed = Date.parse(paidAt.length <= 10 ? paidAt + "T12:00:00Z" : paidAt);
        if (isNaN(parsed)) throw new Error("invalid_paid_at");
        paidAt = new Date(parsed).toISOString();
    }

    var collection = $app.findCollectionByNameOrId("payments");
    var record = new Record(collection);
    record.set("user", userRecord.id);
    record.set("username", userRecord.getString("username"));
    record.set("amount", Math.round(amount));
    record.set("currency", String(body.currency || "IRR").slice(0, 8));
    record.set("method", String(body.method || "").slice(0, 40));
    record.set("note", String(body.note || "").slice(0, 200));
    record.set("paid_at", paidAt);
    record.set("period_days", Math.max(0, Math.round(Number(body.period_days || 0)) || 0));
    $app.save(record);
    return record;
}

function revenueSummary() {
    var since = new Date(Date.now() - 30 * DAY_MS).toISOString();
    var rows = safeFind("payments", "paid_at >= " + quote(since), "-paid_at", 500, 0);
    var total = 0;
    for (var i = 0; i < rows.length; i++) total += Number(rows[i].get("amount") || 0);
    return { total_30d: total, count_30d: rows.length };
}

// --- plan presets ---------------------------------------------------------

function publicPreset(record) {
    return {
        id: record.id,
        name: record.getString("name"),
        gb: Number(record.get("gb") || 0),
        days: Number(record.get("days") || 0),
    };
}

function listPresets() {
    var rows = safeFind("plan_presets", "", "sort", 50, 0);
    var out = [];
    for (var i = 0; i < rows.length; i++) out.push(publicPreset(rows[i]));
    return out;
}

function createPreset(body) {
    var name = String(body.name || "").trim().slice(0, 60);
    var gb = Number(body.gb);
    var days = Number(body.days);
    if (!name) throw new Error("invalid_name");
    if (isNaN(gb) || gb < 0 || gb > 100000) throw new Error("invalid_gb");
    if (isNaN(days) || days < 0 || days > 3650) throw new Error("invalid_days");

    var collection = $app.findCollectionByNameOrId("plan_presets");
    var record = new Record(collection);
    record.set("name", name);
    record.set("gb", Math.round(gb));
    record.set("days", Math.round(days));
    record.set("sort", 100 + Math.floor(Date.now() / 1000) % 10000);
    $app.save(record);
    return record;
}

// --- reconciliation -------------------------------------------------------

/** Panel state per user, refreshed by the nightly job or on demand. */
function setPanelState(record, state) {
    try {
        record.set("panel_state", state);
        record.set("panel_checked_at", isoNow());
        $app.save(record);
    } catch (err) {
        console.error("magsin-ops: could not store panel state for " + record.id);
    }
}

/**
 * Compares every local account with its PasarGuard subscription.
 *
 * Catches the two silent failures: a PB login whose panel user was deleted by
 * hand (login works, no configs) and a subscription that exists but is
 * expired/limited without the local record knowing.
 */
function reconcile(limit) {
    var max = Math.min(500, Math.max(1, limit || 500));
    var records = safeFind("users", "", "-created", max, 0);
    var result = { checked: 0, ok: 0, missing: 0, error: 0, paused: 0, issues: [] };

    for (var i = 0; i < records.length; i++) {
        var record = records[i];
        result.checked++;
        var subUrl = record.getString("pg_sub_url");
        if (!subUrl) {
            result.missing++;
            setPanelState(record, "missing");
            result.issues.push({ id: record.id, username: record.getString("username"), state: "missing" });
            continue;
        }
        try {
            var info = $pg.getSubscriptionInfo(subUrl);
            var state = info.can_connect ? "ok" : (info.block_reason || "blocked");
            if (state === "ok") result.ok++;
            else if (state === "expired" || state === "limited") result.paused++;
            else result.error++;
            setPanelState(record, String(state).slice(0, 20));
            if (state !== "ok") {
                result.issues.push({
                    id: record.id,
                    username: record.getString("username"),
                    state: state,
                });
            }
        } catch (err) {
            result.error++;
            setPanelState(record, "error");
            result.issues.push({ id: record.id, username: record.getString("username"), state: "error" });
        }
    }

    result.issues = result.issues.slice(0, 50);
    return result;
}

// --- telemetry / support --------------------------------------------------

/** Counts of each app event type over the last 24h / 7d. */
function telemetrySummary() {
    var rows = safeFind("magsin_events", "", "-last_at", 2000, 0);
    var now = Date.now();
    var types = {};
    var recent = [];
    for (var i = 0; i < rows.length; i++) {
        var row = rows[i];
        var type = row.getString("type");
        var last = Date.parse(String(row.getString("last_at") || "").replace(" ", "T"));
        if (isNaN(last)) last = 0;
        var entry = types[type] || (types[type] = { type: type, users: 0, count: 0, users_24h: 0 });
        entry.users++;
        entry.count += row.getInt("count");
        if (now - last <= DAY_MS) entry.users_24h++;
        if (
            (type === "connect_failed" || type === "handshake_failed" || type === "configs_failed") &&
            now - last <= DAY_MS
        ) {
            recent.push({
                username: row.getString("username"),
                type: type,
                detail: row.getString("detail"),
                at: row.getString("last_at"),
                count: row.getInt("count"),
            });
        }
    }

    recent.sort(function (a, b) {
        return String(b.at).localeCompare(String(a.at));
    });

    var list = [];
    for (var key in types) {
        if (Object.prototype.hasOwnProperty.call(types, key)) list.push(types[key]);
    }
    list.sort(function (a, b) {
        return b.users_24h - a.users_24h;
    });

    return { types: list, recent_failures: recent.slice(0, 20) };
}

function supportMessages(limit) {
    var rows = safeFind("magsin_events", "type = 'support_report'", "-last_at", Math.min(100, limit || 30), 0);
    var out = [];
    for (var i = 0; i < rows.length; i++) {
        out.push({
            id: rows[i].id,
            username: rows[i].getString("username"),
            text: rows[i].getString("text") || rows[i].getString("detail"),
            device: rows[i].getString("device"),
            app_version: rows[i].getString("app_version"),
            at: rows[i].getString("last_at"),
        });
    }
    return out;
}

// --- health ---------------------------------------------------------------

function health() {
    var now = Date.now();
    var users = safeFind("users", "", "", 2000, 0);
    var expiring3 = 0;
    var expired = 0;
    var missing = 0;
    for (var i = 0; i < users.length; i++) {
        if (!users[i].getString("pg_sub_url")) missing++;
        var raw = users[i].getString("expire_at");
        if (!raw) continue;
        var at = Date.parse(String(raw).replace(" ", "T"));
        if (isNaN(at)) continue;
        if (at < now) expired++;
        else if (at - now <= 3 * DAY_MS) expiring3++;
    }

    var panel = { ok: false };
    var started = Date.now();
    try {
        var info = require(__hooks + "/lib/pgadmin.js").ping();
        panel.ok = true;
        panel.latency_ms = Date.now() - started;
        panel.version = info.system ? info.system.version : null;
    } catch (err) {
        panel.ok = false;
        panel.error = err && err.message ? err.message : String(err);
    }

    var events = safeFind("magsin_events", "", "", 2000, 0);
    var failures24h = 0;
    for (var e = 0; e < events.length; e++) {
        var type = events[e].getString("type");
        if (type !== "connect_failed" && type !== "handshake_failed" && type !== "configs_failed") continue;
        var at = Date.parse(String(events[e].getString("last_at") || "").replace(" ", "T"));
        if (!isNaN(at) && now - at <= DAY_MS) failures24h++;
    }

    return {
        users: users.length,
        missing_subscription: missing,
        expiring_3d: expiring3,
        expired: expired,
        failures_24h: failures24h,
        panel: panel,
        checked_at: isoNow(),
    };
}

// --- scheduled jobs -------------------------------------------------------

/** Removes sessions that expired more than a day ago. */
function cleanupSessions() {
    var cutoff = Math.floor(Date.now() / 1000) - 86400;
    var rows = safeFind("admin_sessions", "", "-expires_at", 200, 0);
    var removed = 0;
    for (var i = 0; i < rows.length; i++) {
        if (rows[i].getInt("expires_at") >= cutoff) continue;
        try {
            $app.delete(rows[i]);
            removed++;
        } catch (err) {
            // best effort
        }
    }
    return removed;
}

/**
 * Pauses accounts whose expiry has passed, but only when an admin turned the
 * setting on. Pausing (is_active=false) is reversible by renewing; locking
 * would need a manual unlock and is left to the operator.
 */
function autoPauseIfEnabled() {
    var settingsRows = safeFind("admin_settings", "auto_lock_expired = true", "", 10, 0);
    if (settingsRows.length === 0) return { paused: 0, skipped: true };

    var rows = safeFind("users", "is_active = true && expire_at != \"\"", "-created", 2000, 0);
    var now = Date.now();
    var paused = 0;
    for (var i = 0; i < rows.length; i++) {
        var raw = rows[i].getString("expire_at");
        var at = Date.parse(String(raw).replace(" ", "T"));
        if (isNaN(at) || at >= now) continue;
        try {
            rows[i].set("is_active", false);
            $app.save(rows[i]);
            audit(null, { admin_id: "system", email: "system" }, "auto_pause", rows[i].getString("username"), rows[i].id, {
                expire_at: raw,
            });
            paused++;
        } catch (err) {
            console.error("magsin-ops: auto pause failed for " + rows[i].id);
        }
    }
    return { paused: paused, skipped: false };
}

// --- CSV ------------------------------------------------------------------

function csvCell(value) {
    var text = String(value === null || value === undefined ? "" : value);
    if (/[",\n]/.test(text)) return '"' + text.replace(/"/g, '""') + '"';
    return text;
}

function usersCsv(records) {
    var rows = [["username", "plan_note", "data_limit_gb", "expire_at", "is_active", "is_locked", "panel_state", "created"]];
    for (var i = 0; i < records.length; i++) {
        var record = records[i];
        var limit = Number(record.get("data_limit_bytes") || 0);
        rows.push([
            record.getString("username"),
            record.getString("plan_note"),
            limit > 0 ? (limit / (1024 * 1024 * 1024)).toFixed(2) : "0",
            String(record.getString("expire_at") || "").replace(" ", "T"),
            record.getBool("is_active") ? "1" : "0",
            record.getBool("is_locked") ? "1" : "0",
            record.getString("panel_state"),
            record.getString("created"),
        ]);
    }
    var out = [];
    for (var r = 0; r < rows.length; r++) {
        var cells = [];
        for (var c = 0; c < rows[r].length; c++) cells.push(csvCell(rows[r][c]));
        out.push(cells.join(","));
    }
    return out.join("\n") + "\n";
}

module.exports = {
    audit: audit,
    listAudit: listAudit,
    publicPayment: publicPayment,
    listPayments: listPayments,
    createPayment: createPayment,
    revenueSummary: revenueSummary,
    listPresets: listPresets,
    publicPreset: publicPreset,
    createPreset: createPreset,
    reconcile: reconcile,
    telemetrySummary: telemetrySummary,
    supportMessages: supportMessages,
    health: health,
    usersCsv: usersCsv,
    cleanupSessions: cleanupSessions,
    autoPauseIfEnabled: autoPauseIfEnabled,
    quote: quote,
    safeFind: safeFind,
    isoNow: isoNow,
};
