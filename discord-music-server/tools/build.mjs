// Builds bot/worker.js (the one file you paste into Cloudflare) from bot/src/*.js, bot/commands.json and the font data
// Run from the discord-music-server folder:  node tools/build.mjs
// Add --test to also write a test copy with everything exported (not for Cloudflare).
import { readFileSync, writeFileSync, readdirSync } from "node:fs";
import { join, dirname } from "node:path";
import { createHash } from "node:crypto";
import { fileURLToPath } from "node:url";
const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const src = join(root, "bot", "src");
const parts = readdirSync(src).filter((f) => f.endsWith(".js")).sort();
let out = "";
for (const f of parts) out += `// ----- ${f} -----\n` + readFileSync(join(src, f), "utf8").trimEnd() + "\n\n";
const cmds = JSON.parse(readFileSync(join(root, "bot", "commands.json"), "utf8"));
const cmdJson = JSON.stringify(cmds);
out += `// ----- slash commands (from bot/commands.json) -----\nconst COMMANDS_VERSION = "${createHash("sha1").update(cmdJson).digest("hex").slice(0, 8)}";\nconst COMMANDS = ${cmdJson};\n\n`;
const font = readFileSync(join(root, "tools", "font.b64"), "utf8").trim();
out += `// ----- font data (Inter, SIL Open Font License 1.1, see tools/OFL.txt) -----\nconst FONT_DATA = "${font}";\n`;
writeFileSync(join(root, "bot", "worker.js"), out);
console.log(`bot/worker.js: ${(out.length / 1024).toFixed(1)} KB from ${parts.length} parts`);
if (process.argv.includes("--test")) {
  const names = [...out.matchAll(/^(?:async\s+)?(?:function\*?|const|let|class)\s+([A-Za-z_$][\w$]*)/gm)].map((m) => m[1]);
  const test = out.replace(/^export default\s*\{/m, "const WORKER = {") + `\nexport { WORKER, ${[...new Set(names)].join(", ")} };\n`;
  writeFileSync("/tmp/worker-test.mjs", test);
  console.log("test copy: /tmp/worker-test.mjs");
}
