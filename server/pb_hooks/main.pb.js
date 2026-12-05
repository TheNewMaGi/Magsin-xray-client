/// <reference path="../pb_data/types.d.ts" />

/**
 * Magsin custom API
 *
 * --- Android app (user token) ---
 *   GET /api/magsin/me        subscription state for the logged-in user
 *   GET /api/magsin/configs   structured list of the user's configs
 *   POST /api/magsin/password  change the user's own password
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

// Public: the app compares the code with its own and offers the download link.
routerAdd("GET", "/api/magsin/app-version", (e) =>
    require(__hooks + "/lib/api.js").handleAppVersion(e)
);

routerAdd("GET", "/api/magsin/status", (e) =>
    e.json(200, { ok: true, service: "magsin-api" })
);

// --- admin panel ----------------------------------------------------------
// Gated on a PocketBase superuser token: the web panel logs in with the same
// credentials as the PocketBase dashboard.

routerAdd(
    "GET",
    "/api/magsin/admin/meta",
    (e) => require(__hooks + "/lib/admin.js").handleMeta(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "POST",
    "/api/magsin/admin/ping",
    (e) => require(__hooks + "/lib/admin.js").handlePing(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users",
    (e) => require(__hooks + "/lib/admin.js").handleCreateUser(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users/bulk",
    (e) => require(__hooks + "/lib/admin.js").handleBulkCreate(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/stats",
    (e) => require(__hooks + "/lib/admin.js").handleStats(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/users",
    (e) => require(__hooks + "/lib/admin.js").handleListUsers(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").handleGetUser(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "PATCH",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").handleUpdateUser(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "POST",
    "/api/magsin/admin/users/{id}/revoke-sub",
    (e) => require(__hooks + "/lib/admin.js").handleRevokeSubscription(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "GET",
    "/api/magsin/admin/user-status",
    (e) => require(__hooks + "/lib/admin.js").handleUserStatus(e),
    $apis.requireAuth("_superusers")
);

routerAdd(
    "DELETE",
    "/api/magsin/admin/users/{id}",
    (e) => require(__hooks + "/lib/admin.js").handleDeleteUser(e),
    $apis.requireAuth("_superusers")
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
