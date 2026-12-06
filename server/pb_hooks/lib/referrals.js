/// <reference path="../../pb_data/types.d.ts" />

/**
 * Referral program (server side).
 *
 * Each account owns one personal code. A new account redeems a code exactly
 * once; the server adds the configured bonus GB to the inviter's and the
 * invitee's PasarGuard subscriptions and records the pair in `referrals`.
 *
 * Codes are shared as "CODE" plus a link. The link is MAGSIN_INVITE_URL when
 * configured, otherwise the app download URL with `?ref=CODE`; either way the
 * code is the part that matters, because redeeming happens inside the app.
 */

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");
var $pg = require(__hooks + "/lib/pasarguard.js");
var $pgAdmin = require(__hooks + "/lib/pgadmin.js");

var MagsinError = $errors.MagsinError;

// No 0/O/1/I: codes get retyped from screenshots and chats.
var ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
var CODE_LENGTH = 6;

function isoNow() {
    return new Date().toISOString();
}

function quote(value) {
    return '"' + String(value).replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
}

/** Uppercases and strips separators so "abc-123" and "ABC123" are equal. */
function normaliseCode(raw) {
    return String(raw || "")
        .toUpperCase()
        .replace(/[^A-Z0-9]/g, "")
        .slice(0, 16);
}

function randomCode() {
    var out = "";
    for (var i = 0; i < CODE_LENGTH; i++) {
        out += ALPHABET.charAt(Math.floor(Math.random() * ALPHABET.length));
    }
    return out;
}

function findByCode(e, code) {
    try {
        return e.app.findFirstRecordByData("users", "ref_code", code);
    } catch (err) {
        return null;
    }
}

/** Returns the account's code, creating and storing one on first use. */
function ensureCode(e, record) {
    var existing = record.getString("ref_code");
    if (existing) return existing;

    for (var attempt = 0; attempt < 10; attempt++) {
        var candidate = randomCode();
        var clash = findByCode(e, candidate);
        if (clash && clash.id !== record.id) continue;
        record.set("ref_code", candidate);
        e.app.save(record);
        return candidate;
    }
    throw new MagsinError(
        503,
        "invite_code_failed",
        "ساخت کد دعوت ممکن نشد. کمی بعد دوباره تلاش کنید."
    );
}

/**
 * Public origin of this server, taken from MAGSIN_PUBLIC_URL when set and
 * otherwise from the request (a reverse proxy forwards the public host).
 */
function requestOrigin(e) {
    var configured = $config.publicUrl();
    if (configured) return configured;
    if (!e || !e.request) return "";

    var header = e.request.header;
    var host = "";
    var proto = "";
    if (header) {
        // A proxy that keeps the backend Host is common; trust its own header
        // first, then fall back to Host.
        host = String(header.get("X-Forwarded-Host") || "");
        proto = String(header.get("X-Forwarded-Proto") || "");
    }
    if (!host) {
        try {
            host = String(e.request.host || "");
        } catch (err) {
            host = "";
        }
    }
    host = host.split(",")[0].replace(/\s+/g, "");
    if (!host) return "";

    proto = proto.split(",")[0].replace(/\s+/g, "").toLowerCase();
    if (proto !== "http" && proto !== "https") {
        proto = /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?$/i.test(host) ? "http" : "https";
    }
    return proto + "://" + host;
}

/**
 * Share link: an explicit template, else this server's own landing page (which
 * opens the app or offers the download), else the APK with `?ref=`. The code is
 * what redeems, so a code-only share still works.
 */
function inviteLink(code, e) {
    var template = $config.referralLinkTemplate();
    if (template) return template.replace("{code}", encodeURIComponent(code));

    var origin = requestOrigin(e);
    if (origin) return origin + "/i/" + encodeURIComponent(code);

    var apk = $config.appApkUrl();
    if (!apk) return "";
    return apk + (apk.indexOf("?") >= 0 ? "&" : "?") + "ref=" + encodeURIComponent(code);
}

function countInvites(inviterId) {
    var rows = [];
    try {
        rows = $app.findRecordsByFilter(
            "referrals",
            "inviter = " + quote(inviterId) + " && status = 'applied'",
            "",
            500,
            0
        );
    } catch (err) {
        rows = [];
    }
    return rows.length;
}

/** What the app shows on the invite screen. */
function summary(e, record) {
    var code = ensureCode(e, record);
    return {
        code: code,
        link: inviteLink(code, e),
        bonus_gb: $config.referralBonusGb(),
        invites: countInvites(record.id),
        earned_gb: Number(record.get("ref_bonus_gb") || 0),
        redeemed: record.getBool("ref_redeemed"),
    };
}

function panelUsername(record) {
    return record.getString("pg_username") || record.getString("username");
}

/**
 * Applies one side of the bonus and keeps the local quota/expiry columns in
 * step, so the panel's user list shows the same numbers PasarGuard does.
 */
function grantSide(record, gb) {
    var result = $pgAdmin.grantBonus(panelUsername(record), gb, $config.referralRenewDays());
    try {
        if (result.after > 0) record.set("data_limit_bytes", result.after);
        if (result.expire) record.set("expire_at", result.expire);
        if (result.after > 0 || result.expire) $app.save(record);
    } catch (err) {
        console.error("magsin-referral: could not store local quota for " + record.id);
    }
    return result;
}

/**
 * Undoes one side after the other half failed: the panel fields are restored
 * from the snapshot and the local record follows. Never throws - the original
 * failure is what the caller reports.
 */
function undoGrant(record, result) {
    try {
        $pgAdmin.restorePanelUser(panelUsername(record), result.snapshot);
    } catch (err) {
        console.error(
            "magsin-referral: panel rollback failed for " +
                record.getString("username") +
                ": " +
                (err && err.message ? err.message : err)
        );
    }
    try {
        record.set("data_limit_bytes", Number(result.snapshot.data_limit || 0));
        if (result.expire) record.set("expire_at", result.snapshot.expire || "");
        $app.save(record);
    } catch (err) {
        console.error("magsin-referral: local rollback failed for " + record.id);
    }
}

function writeLedger(inviter, invitee, code, gb, status) {
    try {
        var collection = $app.findCollectionByNameOrId("referrals");
        var record = new Record(collection);
        record.set("code", code);
        record.set("inviter", inviter.id);
        record.set("inviter_username", inviter.getString("username"));
        record.set("invitee", invitee.id);
        record.set("invitee_username", invitee.getString("username"));
        record.set("gb", gb);
        record.set("status", status);
        record.set("created", isoNow());
        $app.save(record);
    } catch (err) {
        console.error(
            "magsin-referral: could not write ledger row for " + invitee.id + ": " +
                (err && err.message ? err.message : err)
        );
    }
}

/**
 * POST /api/magsin/invite/redeem
 *
 * One reward per new account, and never your own code. The quota change is
 * attempted for both sides; if the second one fails the first is rolled back,
 * so a retry cannot double-pay.
 */
function redeem(e, invitee, rawCode) {
    var code = normaliseCode(rawCode);
    if (code.length < 4) {
        throw new MagsinError(422, "invite_code_required", "کد دعوت را وارد کنید.");
    }
    if (invitee.getBool("ref_redeemed")) {
        throw new MagsinError(
            409,
            "invite_already_used",
            "این حساب قبلاً کد دعوت استفاده کرده است."
        );
    }

    var inviter = findByCode(e, code);
    if (!inviter) {
        throw new MagsinError(404, "invite_code_invalid", "کد دعوت معتبر نیست.");
    }
    if (inviter.id === invitee.id) {
        throw new MagsinError(422, "invite_code_own", "کد دعوت خودتان را نمی‌توانید وارد کنید.");
    }
    if (inviter.getBool("is_locked")) {
        throw new MagsinError(404, "invite_code_invalid", "کد دعوت معتبر نیست.");
    }

    var gb = $config.referralBonusGb();
    if (gb <= 0) {
        throw new MagsinError(503, "invite_disabled", "برنامهٔ دعوت فعلاً غیرفعال است.");
    }

    var inviterResult;
    try {
        inviterResult = grantSide(inviter, gb);
    } catch (err) {
        console.error(
            "magsin-referral: inviter side failed for " + inviter.getString("username") + ": " +
                (err && err.message ? err.message : err)
        );
        throw new MagsinError(
            502,
            "invite_reward_failed",
            "افزودن هدیه به حساب دعوت‌کننده انجام نشد. کمی بعد دوباره تلاش کنید."
        );
    }

    var inviteeResult;
    try {
        inviteeResult = grantSide(invitee, gb);
    } catch (err) {
        // Undo the inviter's half (quota, expiry and status) so the pair stays
        // consistent and the invitee can retry later.
        undoGrant(inviter, inviterResult);
        console.error(
            "magsin-referral: invitee side failed for " + invitee.getString("username") + ": " +
                (err && err.message ? err.message : err)
        );
        throw new MagsinError(
            502,
            "invite_reward_failed",
            "افزودن هدیه به حساب شما انجام نشد. کمی بعد دوباره تلاش کنید."
        );
    }

    try {
        invitee.set("ref_by", inviter.id);
        invitee.set("ref_redeemed", true);
        e.app.save(invitee);

        inviter.set("ref_bonus_gb", Number(inviter.get("ref_bonus_gb") || 0) + gb);
        e.app.save(inviter);
    } catch (err) {
        // Paid in PasarGuard but not recorded: undo both halves, or a retry
        // would pay the pair twice.
        undoGrant(invitee, inviteeResult);
        undoGrant(inviter, inviterResult);
        try {
            invitee.set("ref_by", "");
            invitee.set("ref_redeemed", false);
            e.app.save(invitee);
        } catch (resetErr) {
            console.error("magsin-referral: could not reset the invitee record " + invitee.id);
        }
        console.error(
            "magsin-referral: could not record the pair for " +
                invitee.getString("username") +
                ": " +
                (err && err.message ? err.message : err)
        );
        throw new MagsinError(
            503,
            "invite_reward_failed",
            "ثبت کد انجام نشد. کمی بعد دوباره تلاش کنید."
        );
    }

    writeLedger(inviter, invitee, code, gb, "applied");

    // Both quotas changed: the cached /me and /configs lookups are stale now,
    // and the app refreshes right after redeeming.
    $pg.clearCache();

    // The app words its confirmation from these two flags: extra GB, a plan
    // that was revived, and the unlimited plan where no quota can be added.
    return {
        ok: true,
        bonus_gb: gb,
        invitee_unlimited: inviteeResult.unlimited,
        invitee_reactivated: inviteeResult.reactivated,
        invites: countInvites(inviter.id),
    };
}

module.exports = {
    summary: summary,
    redeem: redeem,
    normaliseCode: normaliseCode,
};
