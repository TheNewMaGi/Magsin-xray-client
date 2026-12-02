#!/usr/bin/env node
/**
 * Applies production-ish PocketBase settings that live outside migrations:
 * app metadata and the built-in rate limiter.
 *
 * Rate limits (verified defaults from PocketBase docs: rules use the label
 * `<route>:<action>` or a path prefix, plus a duration in seconds):
 *   *:auth     -> brute-force protection on auth-with-password
 *   *:create   -> throttles any record creation
 *   /api/      -> global ceiling
 *
 * Run: PB_URL=... PB_ADMIN_EMAIL=... PB_ADMIN_PASS=... node server/scripts/configure.mjs
 */

const PB = process.env.PB_URL || "http://127.0.0.1:8090";
const EMAIL = process.env.PB_ADMIN_EMAIL || "admin@magsin.local";
const PASS = process.env.PB_ADMIN_PASS || "MagsinAdmin12345";
const APP_NAME = process.env.MAGSIN_APP_NAME || "Magsin VPN";
// Set to "false" for a local dev instance where the smoke test logs in many
// times in a row. Production should keep this on.
const RATE_LIMIT_ENABLED = (process.env.RATE_LIMIT_ENABLED ?? "true") !== "false";

async function main() {
  const authRes = await fetch(`${PB}/api/collections/_superusers/auth-with-password`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ identity: EMAIL, password: PASS }),
  });
  if (!authRes.ok) throw new Error(`superuser login failed (${authRes.status})`);
  const { token } = await authRes.json();

  const current = await fetch(`${PB}/api/settings`, {
    headers: { Authorization: token },
  }).then((r) => r.json());

  const settings = {
    meta: {
      ...current.meta,
      appName: APP_NAME,
      hideControls: false,
    },
    // Behind Caddy every request would otherwise look like it came from the
    // proxy's loopback address, which would either disable the rate limiter or
    // let one client exhaust the shared budget for everybody.
    trustedProxy: {
      headers: ["X-Real-IP"],
      useLeftmostIP: false,
    },
    rateLimits: {
      enabled: RATE_LIMIT_ENABLED,
      excludedIPs: current.rateLimits?.excludedIPs || [],
      rules: [
        // 10 login attempts per 60s per IP: stops credential stuffing while
        // staying invisible to a normal user who mistypes a password.
        { label: "*:auth", audience: "", duration: 60, maxRequests: 10 },
        // 20 record creations per 60s (admin-only anyway).
        { label: "*:create", audience: "", duration: 60, maxRequests: 20 },
        // Generous global ceiling; the app polls /me and /configs at most
        // every 60s thanks to the server-side cache.
        { label: "/api/", audience: "", duration: 10, maxRequests: 120 },
      ],
    },
  };

  const res = await fetch(`${PB}/api/settings`, {
    method: "PATCH",
    headers: { "Content-Type": "application/json", Authorization: token },
    body: JSON.stringify(settings),
  });

  if (!res.ok) {
    throw new Error(`settings update failed (${res.status}): ${await res.text()}`);
  }

  const updated = await res.json();
  console.log(`appName            : ${updated.meta?.appName}`);
  console.log(`trusted proxy      : ${(updated.trustedProxy?.headers || []).join(", ") || "none"}`);
  console.log(`rate limiter       : ${updated.rateLimits?.enabled ? "enabled" : "disabled"}`);
  for (const rule of updated.rateLimits?.rules || []) {
    console.log(`  ${rule.label.padEnd(12)} ${rule.maxRequests}/request per ${rule.duration}s`);
  }
}

main().catch((err) => {
  console.error(err.message);
  process.exit(1);
});
