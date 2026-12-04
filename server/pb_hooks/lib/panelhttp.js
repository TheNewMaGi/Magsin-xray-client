/// <reference path="../../pb_data/types.d.ts" />

/**
 * Every outbound call to PasarGuard goes through here.
 *
 * Two problems are solved in one place, because both look identical from the
 * app (`504 panel_unreachable`) and neither can be diagnosed from the app:
 *
 *  1. `$http.send({ timeout })` takes SECONDS, not milliseconds. Passing
 *     `PG_TIMEOUT_MS` (8000) straight through meant a hung connection was
 *     never abandoned, while the config claimed 8 seconds.
 *
 *  2. Inside the Docker container the panel hostname may not resolve, or the
 *     panel may listen only on the host's loopback. The panel then answers
 *     `curl` on the server shell and times out for the container, which is
 *     exactly the symptom this module removes: when an origin cannot be
 *     reached, the same request is retried against PG_BASE_URL, the operator's
 *     PG_BASE_URL_FALLBACK list and the Docker host gateway, and whichever
 *     origin answers is reused for the next few minutes.
 *
 *  3. A panel advertises its subscription link on whatever host it is
 *     configured with, and that host is often NOT the panel: a Cloudflare
 *     fronted name answers `502` with an HTML error page while the same path
 *     on the panel's own port (`PG_BASE_URL`, e.g. `:2083`) returns the real
 *     payload. A failed status therefore also moves on to the next origin
 *     instead of ending the request.
 */

var $config = require(__hooks + "/lib/config.js");
var $errors = require(__hooks + "/lib/errors.js");

var MagsinError = $errors.MagsinError;

/** Docker's alias for the machine running the container. */
var DOCKER_HOST = "host.docker.internal";
var WORKING_TTL_MS = 5 * 60 * 1000;

/** Requested authority (lowercase) -> { origin, at } that last answered. */
var WORKING = {};

/** Splits "https://host:2083/sub/x?y" into scheme / authority / the rest. */
function splitUrl(url) {
    var m = /^(https?):\/\/([^\/?#]+)([^#]*)$/i.exec(String(url || "").replace(/^\s+|\s+$/g, ""));
    if (!m) return null;
    return { scheme: m[1].toLowerCase(), authority: m[2], rest: m[3] || "" };
}

function originOf(url) {
    var parts = splitUrl(url);
    return parts ? parts.scheme + "://" + parts.authority : "";
}

function withOrigin(url, origin) {
    var parts = splitUrl(url);
    if (!parts || !origin) return url;
    return origin + parts.rest;
}

/** host.docker.internal:<same port>, or the host itself when it has no port. */
function dockerHostOf(authority) {
    var host = authority;
    var port = "";
    var colon = host.lastIndexOf(":");
    if (colon > -1 && /^\d+$/.test(host.slice(colon + 1))) {
        port = host.slice(colon + 1);
        host = host.slice(0, colon);
    }
    if (host === DOCKER_HOST || host === "127.0.0.1" || host === "localhost") {
        // Already a loopback/local alias: rewriting adds nothing.
        return authority;
    }
    return port ? DOCKER_HOST + ":" + port : DOCKER_HOST;
}

/**
 * Origins to try for one URL, most promising first, without duplicates.
 *
 * The requested URL always comes first (after the cached working origin), so
 * a healthy deployment behaves exactly as before and pays no extra latency.
 */
function candidates(url) {
    var list = [];
    var seen = {};

    function push(value) {
        if (!value) return;
        var key = String(value).toLowerCase();
        if (seen[key]) return;
        seen[key] = true;
        list.push(value);
    }

    var parts = splitUrl(url);
    if (!parts) {
        push(url);
        return list;
    }

    // 1. The origin that answered last time for this authority: no re-probing
    //    of an origin already known to be unsuitable.
    var cached = WORKING[String(parts.authority).toLowerCase()];
    if (cached && Date.now() - cached.at < WORKING_TTL_MS) {
        push(withOrigin(url, cached.origin));
    }

    // 2. Exactly what the caller asked for.
    push(url);

    // 3. The configured panel base plus operator-provided alternates.
    var bases = [$config.pgBaseUrl()].concat($config.pgFallbackBaseUrls());
    var origins = [];
    for (var i = 0; i < bases.length; i++) {
        var origin = originOf(bases[i]);
        if (!origin) continue;
        origins.push(origin);
        push(withOrigin(url, origin));
    }

    // 4. The Docker host gateway, keeping each port. A panel bound to the
    //    host's 127.0.0.1 is invisible to the container by name but answers
    //    here, which is the usual cause of "curl works, the app does not".
    var authorities = [parts.authority];
    for (var j = 0; j < bases.length; j++) {
        var baseParts = splitUrl(bases[j]);
        if (baseParts) authorities.push(baseParts.authority);
    }
    for (var k = 0; k < authorities.length; k++) {
        push(withOrigin(url, parts.scheme + "://" + dockerHostOf(authorities[k])));
    }

    return list;
}

function remember(requestUrl, origin) {
    var parts = splitUrl(requestUrl);
    if (!parts || !origin) return;
    WORKING[String(parts.authority).toLowerCase()] = { origin: origin, at: Date.now() };
}

/** 4xx ("this route does not exist here") is more informative than 5xx. */
function statusScore(res) {
    var status = (res && res.statusCode) || 0;
    return status >= 400 && status < 500 ? 2 : 1;
}

/**
 * `$http.send` with failover between origins.
 *
 * Throws a MagsinError(504, panel_unreachable) only when every candidate
 * failed; its `detail` lists every attempt with the Go transport reason, so
 * "no such host", "connection refused" and "i/o timeout" stay distinguishable
 * in `docker logs` and in the superuser-only admin responses.
 */
function send(url, options) {
    options = options || {};

    var list = candidates(url);
    var failures = [];
    var askedOrigin = originOf(url);
    // Best non-2xx answer, returned when no origin answers successfully.
    var fallbackResponse = null;

    for (var i = 0; i < list.length; i++) {
        var config = {};
        for (var key in options) {
            if (Object.prototype.hasOwnProperty.call(options, key)) config[key] = options[key];
        }
        config.url = list[i];
        // Seconds (PocketBase's documented unit). Probes after the first get a
        // short budget so a dead origin cannot stall a request that another
        // origin would answer immediately.
        config.timeout =
            i === 0
                ? $config.pgTimeoutSeconds()
                : Math.min($config.pgTimeoutSeconds(), 3);

        var res;
        try {
            res = $http.send(config);
        } catch (err) {
            var reason = err && err.message ? err.message : String(err);
            failures.push(list[i] + " -> " + reason);
            console.error("magsin: panel fetch failed " + list[i] + ": " + reason);
            continue;
        }

        var status = res.statusCode || 0;
        if (status < 0) status = 0;

        // Authoritative answers: every origin would say the same, so stop here.
        if (status === 401 || status === 403 || status === 406 || status === 429) {
            remember(url, originOf(list[i]));
            return res;
        }

        if (status >= 200 && status < 300) {
            remember(url, originOf(list[i]));
            if (originOf(list[i]) !== askedOrigin) {
                console.error(
                    "magsin: panel answered via " +
                        originOf(list[i]) +
                        " instead of " +
                        askedOrigin
                );
            }
            return res;
        }

        // A rejected status is not final: the Cloudflare-fronted host of a
        // subscription link answers 502 while the panel's own port serves the
        // same path. Keep the best answer so far and try the next origin.
        failures.push(list[i] + " -> status " + status);
        if (!fallbackResponse || statusScore(res) >= statusScore(fallbackResponse)) {
            fallbackResponse = res;
        }
    }

    if (fallbackResponse) {
        console.error(
            "magsin: no origin served " + url + " cleanly: " + failures.join(" | ")
        );
        return fallbackResponse;
    }

    throw new MagsinError(
        504,
        "panel_unreachable",
        "سرویس اشتراک در دسترس نیست. لطفاً بعداً تلاش کنید.",
        failures.join(" | ")
    );
}

module.exports = {
    DOCKER_HOST: DOCKER_HOST,
    candidates: candidates,
    originOf: originOf,
    send: send,
    /** Test/ops helper: forget the cached origin so the next call re-probes. */
    reset: function () {
        for (var key in WORKING) {
            if (Object.prototype.hasOwnProperty.call(WORKING, key)) delete WORKING[key];
        }
    },
};
