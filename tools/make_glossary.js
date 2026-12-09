// Copies the plain-English dictionaries out of assets/obd/dashboard.html into assets/glossary.json,
// so the native screens explain values with the same words as the web dashboard.
// Run after changing dashboard.html:  node tools/make_glossary.js
const fs = require("fs"), path = require("path");
const root = path.join(__dirname, "..", "app", "src", "main", "assets");
const html = fs.readFileSync(path.join(root, "obd", "dashboard.html"), "utf8");

function objectLiteral(name) {
  const start = html.indexOf("const " + name + " = {");
  if (start < 0) throw new Error("not found: " + name);
  let i = html.indexOf("{", start), depth = 0, q = null;
  for (let j = i; j < html.length; j++) {
    const c = html[j];
    if (q) { if (c === "\\") j++; else if (c === q) q = null; continue; }
    if (c === '"' || c === "'" || c === "`") q = c;
    else if (c === "{") depth++;
    else if (c === "}" && --depth === 0) return html.slice(i, j + 1);
  }
  throw new Error("unterminated: " + name);
}

const out = {};
for (const name of ["F", "DERIVED", "INFO", "READY", "MON", "MODNAME", "REF"])
  out[name] = Function('"use strict";return (' + objectLiteral(name) + ")")();
fs.writeFileSync(path.join(root, "glossary.json"), JSON.stringify(out, null, 1) + "\n");
console.log("wrote glossary.json:", Object.keys(out).map(k => k + "=" + Object.keys(out[k]).length).join(" "));
