/// <reference path="../../pb_data/types.d.ts" />

/**
 * Server-side configuration, read from the container environment.
 * Nothing here is ever sent to the Android app.
 */

function env(name, fallback) {
    var value = $os.getenv(name);
    if (value === null || value === undefined || value === "") return fallback;
    return value;
}

function envInt(name, fallback) {
    var raw = env(name, "");
    if (raw === "") return fallback;
    var n = parseInt(raw, 10);
    return isNaN(n) ? fallback : n;
}

module.exports = {
    pgBaseUrl: function () {
        return env("PG_BASE_URL", "http://127.0.0.1:8080");
    },
    pgSubPath: function () {
        return env("PG_SUB_PATH", "sub").replace(/^\/+|\/+$/g, "");
    },
    pgTimeoutMs: function () {
        return envInt("PG_TIMEOUT_MS", 8000);
    },
    /**
     * The same budget in the unit `$http.send` expects. PocketBase documents
     * `timeout` in SECONDS, so the millisecond setting must be converted here
     * or an unreachable panel is waited on forever.
     */
    pgTimeoutSeconds: function () {
        return Math.max(1, Math.round(envInt("PG_TIMEOUT_MS", 8000) / 1000));
    },
    /**
     * Extra base URLs tried when the panel cannot be reached from inside the
     * container (comma separated), e.g. "http://172.17.0.1:2083".
     */
    pgFallbackBaseUrls: function () {
        var raw = env("PG_BASE_URL_FALLBACK", "");
        if (!raw) return [];
        var parts = raw.split(",");
        var out = [];
        for (var i = 0; i < parts.length; i++) {
            var value = parts[i].replace(/^\s+|\s+$/g, "");
            if (value) out.push(value);
        }
        return out;
    },
    pgAdminToken: function () {
        return env("PG_ADMIN_TOKEN", "");
    },
    /**
     * Panel dashboard credentials used by the admin panel to provision users.
     * Only the token derived from them is cached in memory; the password never
     * leaves the container.
     */
    pgAdminUser: function () {
        return env("PG_ADMIN_USER", "");
    },
    pgAdminPass: function () {
        return env("PG_ADMIN_PASS", "");
    },
    /** Group id/name applied to new users when the admin does not pick one. */
    pgDefaultGroup: function () {
        return env("PG_DEFAULT_GROUP", "");
    },
    /**
     * Optional template for the subscription link handed to the app, e.g.
     * "https://sub.example.com/sub/{token}". When empty, the panel's own
     * `subscription_url` is used.
     */
    pgSubUrlTemplate: function () {
        return env("PG_SUB_URL_TEMPLATE", "");
    },
    cacheTtl: function () {
        return envInt("MAGSIN_CACHE_TTL", 60);
    },
    supportUrl: function () {
        return env("MAGSIN_SUPPORT_URL", "https://t.me/magsin_support");
    },

    // --- referral program --------------------------------------------------
    /** GB added to BOTH sides when a new account redeems an invite code. */
    referralBonusGb: function () {
        var gb = envInt("MAGSIN_REFERRAL_BONUS_GB", 3);
        return gb > 0 ? gb : 0;
    },
    /**
     * Days a referral bonus revives an expired plan for, so the extra GB can
     * be used. At least 1: a gift the invitee cannot use is not a gift.
     */
    referralRenewDays: function () {
        var days = envInt("MAGSIN_REFERRAL_RENEW_DAYS", 7);
        return days > 0 ? days : 7;
    },
    /**
     * Optional invite landing template, e.g. "https://magsin.example/i/{code}".
     * When empty the built-in landing (this server at /i/{code}) is used, so
     * shares point at a page that opens the app or offers the download.
     */
    referralLinkTemplate: function () {
        return env("MAGSIN_INVITE_URL", "");
    },
    /**
     * Public origin of this PocketBase instance, e.g. "https://vpn.example.com".
     * Only needed when the Host header does not match the public address
     * (a reverse proxy usually forwards the right one).
     */
    publicUrl: function () {
        return env("MAGSIN_PUBLIC_URL", "").replace(/\/+$/, "");
    },
    /**
     * Deep link the landing page opens, e.g. "magsin://invite?code={code}".
     * `{code}` is replaced with the invite code.
     */
    inviteDeepLinkTemplate: function () {
        return env("MAGSIN_INVITE_DEEPLINK", "magsin://invite?code={code}");
    },

    // --- app update channel ------------------------------------------------
    // The Android app compares this code with its own and offers the download
    // link. Set these when a build is published; nothing secret is exposed.
    appVersionCode: function () {
        return envInt("MAGSIN_APP_VERSION_CODE", 0);
    },
    appVersionName: function () {
        return env("MAGSIN_APP_VERSION_NAME", "");
    },
    appApkUrl: function () {
        return env("MAGSIN_APP_APK_URL", "");
    },
    appNotes: function () {
        return env("MAGSIN_APP_NOTES", "");
    },
};
