#!/usr/bin/env node
/**
 * Inspects the concrete response shape of each PasarGuard subscription format
 * so the hooks can be written against reality instead of assumptions.
 * Credentials are masked.
 */

const SUB_URL = process.env.SUB_URL;
if (!SUB_URL) {
  console.error("set SUB_URL");
  process.exit(2);
}

const base = SUB_URL.split("#")[0].split("?")[0].replace(/\/+$/, "");

const mask = (s) => {
  const v = String(s ?? "");
  return v.length <= 6 ? "***" : `${v.slice(0, 3)}***${v.slice(-3)}`;
};

function shape(value, depth = 0) {
  if (value === null) return "null";
  if (Array.isArray(value)) {
    return `Array(${value.length})` + (value.length ? ` of ${shape(value[0], depth + 1)}` : "");
  }
  if (typeof value === "object") {
    return (
      "{" +
      Object.entries(value)
        .map(([k, v]) => `${k}: ${depth > 1 ? typeof v : shape(v, depth + 1)}`)
        .join(", ") +
      "}"
    );
  }
  return `${typeof value}(${String(value).slice(0, 24)})`;
}

async function probe(path, headers = {}) {
  const url = `${base}${path}`;
  const res = await fetch(url, { headers: { "User-Agent": "MagsinVPN/1.0", ...headers } });
  const text = await res.text();

  console.log(`\n### GET ${path}  ->  ${res.status}  ${res.headers.get("content-type")}`);
  console.log("    Subscription-Userinfo:", res.headers.get("Subscription-Userinfo"));
  console.log("    length:", text.length);

  const trimmed = text.trim();
  if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
    try {
      const json = JSON.parse(trimmed);
      console.log("    JSON shape:", shape(json).slice(0, 700));

      const links =
        (Array.isArray(json.links) && json.links) ||
        (json.body && Array.isArray(json.body.links) && json.body.links) ||
        null;

      if (links) {
        console.log(`    links found: ${links.length}`);
        for (const link of links.slice(0, 8)) {
          const scheme = String(link).split("://")[0];
          const q = (() => {
            try {
              return new URL(link).searchParams;
            } catch {
              return new URLSearchParams();
            }
          })();
          const host = (() => {
            try {
              return mask(new URL(link).hostname);
            } catch {
              return "?";
            }
          })();
          const name = (() => {
            try {
              return decodeURIComponent(new URL(link).hash.replace(/^#/, ""));
            } catch {
              return "";
            }
          })();
          console.log(
            `      - ${scheme} host=${host} type=${q.get("type") || "-"} sec=${q.get("security") || "-"} name="${name}"`,
          );
        }
      }
    } catch (e) {
      console.log("    (looks like JSON but failed to parse)", e.message);
    }
  } else {
    const lines = trimmed.split(/\r?\n/).filter(Boolean);
    console.log("    plain/text, lines:", lines.length);
    console.log("    first 60 chars:", trimmed.slice(0, 60).replace(/[A-Za-z0-9_-]{20,}/g, "***"));
  }
}

await probe("/raw");
await probe("/links");
await probe("", { Accept: "text/plain" });
await probe("/clash");
