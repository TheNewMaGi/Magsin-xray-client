/// <reference path="../pb_data/types.d.ts" />

/**
 * Nightly maintenance.
 *
 * PocketBase runs these inside the container clock (UTC by default):
 *   02:30  reconcile every local account with its PasarGuard subscription
 *   03:00  pause accounts whose expiry passed (only if an admin enabled it)
 *   04:15  delete expired panel sessions
 *
 * Each handler requires its module inside the callback: a top-level `require`
 * in a .pb.js file does not survive into the cron closure.
 */

cronAdd("magsin_reconcile", "30 2 * * *", () => {
    try {
        const ops = require(__hooks + "/lib/ops.js");
        const result = ops.reconcile(300);
        ops.audit(null, { admin_id: "system", email: "system" }, "reconcile_scheduled", "users", "", {
            checked: result.checked,
            missing: result.missing,
            error: result.error,
            paused: result.paused,
        });
        console.log(
            "magsin-cron: reconciled " +
                result.checked +
                " users (" +
                result.missing +
                " missing, " +
                result.error +
                " errors)"
        );
    } catch (err) {
        console.error("magsin-cron: reconcile failed: " + (err && err.message ? err.message : err));
    }
});

cronAdd("magsin_auto_pause", "0 3 * * *", () => {
    try {
        const result = require(__hooks + "/lib/ops.js").autoPauseIfEnabled();
        if (!result.skipped) console.log("magsin-cron: auto-paused " + result.paused + " expired users");
    } catch (err) {
        console.error("magsin-cron: auto pause failed: " + (err && err.message ? err.message : err));
    }
});

cronAdd("magsin_session_cleanup", "15 4 * * *", () => {
    try {
        const removed = require(__hooks + "/lib/ops.js").cleanupSessions();
        if (removed > 0) console.log("magsin-cron: removed " + removed + " expired sessions");
    } catch (err) {
        console.error("magsin-cron: session cleanup failed: " + (err && err.message ? err.message : err));
    }
});
