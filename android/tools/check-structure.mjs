#!/usr/bin/env node
/**
 * Lightweight static check for the Kotlin sources, used because this machine
 * has no Android SDK to run a real compile.
 *
 * Verifies:
 *   - every file's `package` matches its directory
 *   - braces and parentheses balance outside strings/comments
 *   - no duplicated top-level type names
 *   - every internal `com.magsin.vpn.*` import resolves to a declared symbol
 *
 * It is NOT a compiler; it only catches structural mistakes.
 */

import fs from "node:fs";
import path from "node:path";

const ROOT = "android/app/src/main/java";

/** Generated at build time, so they cannot be resolved from source. */
const GENERATED = [/^com\.magsin\.vpn\.R(\.|$)/, /^com\.magsin\.vpn\.BuildConfig$/];

function walk(dir, acc = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(p, acc);
    else if (entry.name.endsWith(".kt")) acc.push(p);
  }
  return acc;
}

/**
 * Removes comments and literals. Strings are consumed atomically, so a `//`
 * inside a URL literal is not mistaken for a comment.
 */
function strip(src) {
  let out = "";
  let i = 0;
  const n = src.length;

  while (i < n) {
    const c = src[i];
    const next = src[i + 1];

    if (c === "/" && next === "/") {
      while (i < n && src[i] !== "\n") i++;
      continue;
    }

    if (c === "/" && next === "*") {
      i += 2;
      while (i < n && !(src[i] === "*" && src[i + 1] === "/")) i++;
      i += 2;
      continue;
    }

    // Raw string
    if (c === '"' && next === '"' && src[i + 2] === '"') {
      i += 3;
      while (i < n && src.slice(i, i + 3) !== '"""') i++;
      i += 3;
      out += '@STR@';
      continue;
    }

    // Regular string (templates with nested quotes are rare here)
    if (c === '"') {
      i++;
      while (i < n) {
        if (src[i] === "\\") { i += 2; continue; }
        if (src[i] === '"') { i++; break; }
        i++;
      }
      out += '@STR@';
      continue;
    }

    // Char literal
    if (c === "'") {
      i++;
      while (i < n) {
        if (src[i] === "\\") { i += 2; continue; }
        if (src[i] === "'") { i++; break; }
        i++;
      }
      out += '@CHR@';
      continue;
    }

    out += c;
    i++;
  }

  return out;
}

function packageOf(file) {
  return path
    .relative(ROOT, file)
    .split(path.sep)
    .join("/")
    .replace(/\.kt$/, "")
    .split("/")
    .slice(0, -1)
    .join(".");
}

const files = walk(ROOT);
let problems = 0;
const error = (...args) => {
  problems++;
  console.log(...args);
};

const declared = new Set();

// Pass 1: structure + declarations
for (const file of files) {
  const src = fs.readFileSync(file, "utf8");
  const rel = path.relative(ROOT, file).split(path.sep).join("/").replace(/\.kt$/, "");
  const expected = rel.split("/").slice(0, -1).join(".");
  const actual = (src.match(/^package\s+([\w.]+)/m) || [])[1];

  if (actual !== expected) error("PKG MISMATCH", rel, "got", actual, "expected", expected);

  const stripped = strip(src);

  const braces = (stripped.match(/{/g) || []).length - (stripped.match(/}/g) || []).length;
  if (braces !== 0) error("BRACE IMBALANCE", rel, braces);

  const parens = (stripped.match(/\(/g) || []).length - (stripped.match(/\)/g) || []).length;
  if (parens !== 0) error("PAREN IMBALANCE", rel, parens);

  for (const m of src.matchAll(
    /^(?:@\w+(?:\([^)]*\))?\s+)*(?:data\s+|sealed\s+|abstract\s+|enum\s+|open\s+|annotation\s+)*(?:class|interface|object)\s+(\w+)/gm,
  )) {
    declared.add(`${expected}.${m[1]}`);
  }

  for (const m of src.matchAll(/^(?:const\s+)?val\s+(\w+)/gm)) {
    declared.add(`${expected}.${m[1]}`);
  }

  // Top-level functions (usually preceded by an annotation line), including
  // extension functions such as `fun ServerEntity.toDomain()`.
  for (const m of src.matchAll(/^fun\s+(?:<[^>]*>\s*)?(?:[\w.<>,\s]+\.\s*)?(\w+)\s*\(/gm)) {
    declared.add(`${expected}.${m[1]}`);
  }
}

// Pass 2: imports resolve
for (const file of files) {
  const src = fs.readFileSync(file, "utf8");

  for (const m of src.matchAll(/^import\s+(com\.magsin\.vpn\.[\w.]+)/gm)) {
    const imported = m[1];
    if (GENERATED.some((re) => re.test(imported))) continue;

    const ok =
      declared.has(imported) ||
      [...declared].some((symbol) => symbol.startsWith(`${imported}.`));

    if (!ok) error("UNRESOLVED IMPORT", imported, "in", path.basename(file));
  }
}

// Pass 3: duplicate type names across files
const byName = new Map();
for (const symbol of declared) {
  const name = symbol.split(".").pop();
  if (!/^[A-Z]/.test(name)) continue;
  if (byName.has(name) && byName.get(name) !== symbol) {
    error("DUPLICATE TYPE NAME", name, byName.get(name), symbol);
  }
  byName.set(name, symbol);
}

console.log(`\n${files.length} Kotlin files, ${declared.size} symbols, ${problems} problem(s)`);
process.exit(problems === 0 ? 0 : 1);
