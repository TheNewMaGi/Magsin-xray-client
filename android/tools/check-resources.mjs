#!/usr/bin/env node
/**
 * Verifies that every @drawable/@mipmap/@style/@color/@string/@xml/@font
 * reference used by the manifest or the Kotlin sources exists in res/.
 */

import fs from "node:fs";
import path from "node:path";

const RES = "android/app/src/main/res";
const SRC_DIRS = ["android/app/src/main/java", "android/app/src/main/res"];
const MANIFEST = "android/app/src/main/AndroidManifest.xml";

function walk(dir, acc = []) {
  if (!fs.existsSync(dir)) return acc;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(p, acc);
    else acc.push(p);
  }
  return acc;
}

// name -> type
const available = new Map();
for (const file of walk(RES)) {
  const rel = path.relative(RES, file).split(path.sep).join("/");
  const parts = rel.split("/");
  const folder = parts[0].split("-")[0]; // values, drawable, mipmap, font, xml
  const base = parts[parts.length - 1].replace(/\.[^.]+$/, "");

  let type = folder;
  if (folder === "values") {
    const src = fs.readFileSync(file, "utf8");
    for (const m of src.matchAll(/<(string|color|style|bool|dimen|integer)\s+name="([\w.]+)"/g)) {
      available.set(`${m[1]}/${m[2]}`, file);
    }
    continue;
  }
  available.set(`${type}/${base}`, file);
}

const references = new Map();
function collect(file) {
  const src = fs.readFileSync(file, "utf8");
  for (const m of src.matchAll(/@(drawable|mipmap|style|color|string|xml|font)\/([\w.]+)/g)) {
    references.set(`${m[1]}/${m[2]}`, file);
  }
  // R.drawable.x / R.mipmap.x / R.font.x in Kotlin
  if (file.endsWith(".kt")) {
    for (const m of src.matchAll(/R\.(drawable|mipmap|font|string|color|xml)\.(\w+)/g)) {
      references.set(`${m[1]}/${m[2]}`, file);
    }
  }
}

collect(MANIFEST);
for (const dir of SRC_DIRS) {
  for (const file of walk(dir)) {
    if (file.endsWith(".xml") || file.endsWith(".kt")) collect(file);
  }
}

let missing = 0;
for (const [ref, file] of references) {
  if (!available.has(ref)) {
    console.log(`MISSING ${ref}  (used in ${path.relative(process.cwd(), file)})`);
    missing++;
  }
}

console.log(`\n${references.size} references checked against ${available.size} resources, ${missing} missing`);
process.exit(missing === 0 ? 0 : 1);
