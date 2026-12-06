/// <reference path="../pb_data/types.d.ts" />

/**
 * Magsin custom API
 *
 * --- Android app (user token) ---
 *   GET /api/magsin/me        subscription state for the logged-in user
 *   GET /api/magsin/configs   structured list of the user's configs
  *   POST   /api/magsin/password  change the user's own password
 *   GET    /api/magsin/invite    the user's referral code + invite count
 *   POST   /api/magsin/invite/redeem  redeem someone's code (bonus GB for both)
 *   GET /api/magsin/status    unauthenticated liveness probe
 *
 * --- Web admin panel (PocketBase superuser) ---
 *   GET    /api/magsin/admin/meta        panel groups + configuration status
 *   POST   /api/magsin/admin/ping        verify panel credentials
 *   GET    /api/magsin/admin/stats       dashboard counters + 14 day series
 *   POST   /api/magsin/admin/users       create app login + PasarGuard user
 *   POST   /api/magsin/admin/users/bulk  create up to 50 users at once
 *   GET    /api/magsin/admin/users       list users created from the panel
 *   GET    /api/magsin/admin/users/{id}  one user + its panel groups
 *   PATCH  /api/magsin/admin/users/{id}  edit plan, group, password or lock
 *   POST   /api/magsin/admin/users/{id}/revoke-sub  new subscription token
 *   DELETE /api/magsin/admin/users/{id}  remove both sides
 *
 * The app routes require a valid PocketBase auth token for the `users`
 * collection and read `pg_sub_url` (a hidden field) server-side only.
 *
 * Note: each handler is required *inside* its route. PocketBase's JSVM does
 * not keep this file's top-level variables in the route callbacks, and a
 * top-level `require` silently disappears (ReferenceError at request time).
 */

routerAdd(
    "GET",
    "/api/magsin/me",
    (e) => require(__hooks + "/lib/api.js").handleMe(e),
    $apis.requireAuth("users")
);

routerAdd(
    "GET",
    "/api/magsin/configs",
    (e) => require(__hooks + "/lib/api.js").handleConfigs(e),
    $apis.requireAuth("users")
);

routerAdd(
    "POST",
    "/api/magsin/password",
    (e) => require(__hooks + "/lib/api.js").handleChangePassword(e),
    $apis.requireAuth("users")
);

routerAdd(
    "POST",
    "/api/magsin/event",
    (e) => require(__hooks + "/lib/api.js").handleEvent(e),
    $apis.requireAuth("users")
);

routerAdd(
    "GET",
    "/api/magsin/invite",
    (e) => require(__hooks + "/lib/api.js").handleInvite(e),
    $apis.requireAuth("users")
);

routerAdd(
    "POST",
    "/api/magsin/invite/redeem",
    (e) => require(__hooks + "/lib/api.js").handleRedeemInvite(e),
    $apis.requireAuth("users")
);

// Public: the app compares the code with its own and offers the download link.
routerAdd("GET", "/api/magsin/app-version", (e) =>
    require(__hooks + "/lib/api.js").handleAppVersion(e)
);

// Public invite landing: opens the app with the code pre-filled, or offers the
// APK when the app is not installed yet. Shared links point here.
routerAdd("GET", "/i/{code}", (e) =>
    require(__hooks + "/lib/invite_page.js").handle(e)
);

routerAdd("GET", "/api/magsin/status", (e) =>
    e.json(200, { ok: true, service: "magsin-api" })
);

// --- admin panel ----------------------------------------------------------
// PocketBase verifies the password; that token is only accepted by
// /admin/session, which turns it into a short-lived panel session (and asks
// for the TOTP code when enabled). Every other route reads the session from
// the X-Magsin-Session header, so a stolen password token alone cannot drive
// the panel and sessions can be revoked instantly.

// Each handler name is inlined: PocketBase does not keep a .pb.js file's
// local variables inside route callbacks, so a helper closure would lose it.
routerAdd(
    "POST",
    "/api/magsin/admin/session",
    (e) => require(__hooks + "/lib/admin.js").handleCreateSession(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/meta",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleMeta")
);

routerAdd(
    "POST",
    "/api/magsin/admin/ping",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handlePing")
);

routerAdd(
    "POST",
    "/api/magsin/admin/logout",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleLogout")
);

routerAdd(
    "GET",
    "/api/magsin/admin/security",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleSecurity")
);

routerAdd(
    "PATCH",
    "/api/magsin/admin/security",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleUpdateSecurity")
);

routerAdd(
    "POST",
    "/api/magsin/admin/2fa/setup",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handle2faSetup")
);

routerAdd(
    "POST",
    "/api/magsin/admin/2fa/enable",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handle2faEnable")
);

routerAdd(
    "POST",
    "/api/magsin/admin/2fa/disable",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handle2faDisable")
);

routerAdd(
    "GET",
    "/api/magsin/admin/stats",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleStats")
);

routerAdd(
    "GET",
    "/api/magsin/admin/health",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleHealth")
);

routerAdd(
    "POST",
    "/api/magsin/admin/reconcile",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleReconcile")
);

routerAdd(
    "GET",
    "/api/magsin/admin/telemetry",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleTelemetry")
);

routerAdd(
    "GET",
    "/api/magsin/admin/support",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleSupportMessages")
);

routerAdd(
    "GET",
    "/api/magsin/admin/referrals",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleReferrals")
);

routerAdd(
    "GET",
    "/api/magsin/admin/audit",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleAudit")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleCreateUser")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users/bulk",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleBulkCreate")
);

routerAdd(
    "POST",
    "/api/magsin/admin/renew",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleBulkRenew")
);

routerAdd(
    "GET",
    "/api/magsin/admin/users",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleListUsers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/export.csv",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleExportUsers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/user-status",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleUserStatus")
);

routerAdd(
    "GET",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleGetUser")
);

routerAdd(
    "PATCH",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleUpdateUser")
);

routerAdd(
    "DELETE",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleDeleteUser")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users/{id}/revoke-sub",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleRevokeSubscription")
);

routerAdd(
    "GET",
    "/api/magsin/admin/users/{id}/payments",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handlePayments")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users/{id}/payments",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handlePayments")
);

routerAdd(
    "DELETE",
    "/api/magsin/admin/payments/{id}",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleDeletePayment")
);

routerAdd(
    "GET",
    "/api/magsin/admin/presets",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handlePresets")
);

routerAdd(
    "POST",
    "/api/magsin/admin/presets",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleCreatePreset")
);

routerAdd(
    "DELETE",
    "/api/magsin/admin/presets/{id}",
    (e) => require(__hooks + "/lib/admin.js").dispatch(e, "handleDeletePreset")
);



// A locked account must not be able to sign in at all. Checked here (not only
// in /me) because the app logs in straight against the users collection.
onRecordAuthRequest((e) => {
    if (e.record.getBool("is_locked")) {
        throw new ForbiddenError(
            "حساب شما توسط مدیر قفل شده است. برای پیگیری با پشتیبانی تماس بگیرید."
        );
    }
    e.next();
}, "users");
