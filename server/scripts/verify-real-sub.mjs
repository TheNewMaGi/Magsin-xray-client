#!/usr/bin/env node
/**
 * Read-only verification against a REAL PasarGuard subscription link.
 *
 * Prints the shape of /info and a masked summary of the parsed /raw links.
 * Credentials (uuid, password, token) are never printed.
 *
 * Usage: SUB_URL='https://panel/sub/token' node server/scripts/verify-real-sub.mjs
 */

const SUB_URL = process.env.SUB_URL;
if (!SUB_URL) {
  console.error("set SUB_URL");
  process.exit(2);
}

const base = SUB_URL.split("#")[0].split("?")[0].replace(/\/+$/, "");

function mask(value) {
  const str = String(value ?? "");
  if (str.length <= 4) return "***";
  return `${str.slice(0, 2)}***${str.slice(-2)}`;
}

async function main() {
  console.log("== GET /info ==");
  const infoRes = await fetch(`${base}/info`, {
    headers: { Accept: "application/json", "User-Agent": "MagsinVPN/1.0 (Android)" },
  });
  console.log("status:", infoRes.status, infoRes.headers.get("content-type"));

  const info = await infoRes.json().catch(() => null);
  if (info) {
    console.log("keys:", Object.keys(info).join(", "));
    const view = { ...info };
    if (view.username) view.username = mask(view.username);
    if (view.subscription_url) view.subscription_url = "<excluded>";
    console.log("values:", JSON.stringify(view, null, 2));
  }

  console.log("\n== GET /raw ==");
  const rawRes = await fetch(`${base}/raw`, {
    headers: { Accept: "text/plain", "User-Agent": "MagsinVPN/1.0 (Android)" },
  });
  console.log("status:", rawRes.status, rawRes.headers.get("content-type"));
  const userinfo = rawRes.headers.get("Subscription-Userinfo");
  console.log("Subscription-Userinfo:", userinfo);

  const body = (await rawRes.text()).trim();
  const lines = body.split(/\r?\n/).filter((l) => l.trim().length > 0);
  console.log("lines:", lines.length);
  if (lines.length > 0) {
    // Show the structure of the first lines with credentials masked.
    console.log("first line shape:", describe(lines[0]));
  }

  console.log("\n== parsed links (masked) ==");
  const { parse } = await import("../../server/pb_hooks/lib/links.js").catch(() => ({}));
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    const scheme = line.split("://")[0];
    const summary = describe(line);
    console.log(`${String(i + 1).padStart(2)}. [${scheme}] ${summary}`);
  }

  function describe(link) {
    const scheme = link.split("://")[0];
    try {
      if (scheme === "vmess") {
        const json = JSON.parse(
          Buffer.from(link.slice(8).trim(), "base64").toString("utf8"),
        );
        return `add=${mask(json.add)} port=${json.port} net=${json.net} tls=${json.tls} ps=${json.ps}`;
      }
      const url = new URL(link);
      const q = url.searchParams;
      const name = decodeURIComponent(url.hash.replace(/^#/, ""));
      return [
        `host=${mask(url.hostname)}`,
        `port=${url.port}`,
        `type=${q.get("type") || "-"}`,
        `security=${q.get("security") || "-"}`,
        `name="${name}"`,
      ].join(" ");
    } catch (e) {
      return "(unparseable)";
    }
  }
}

main().catch((err) => {
  console.error("failed:", err.message);
  process.exit(1);
});
