import { readFileSync, readdirSync } from "node:fs";

const folder = new URL("../../main/assets/web/runtime/", import.meta.url);
const files = readdirSync(folder).sort().map((name) => readFileSync(new URL(name, folder), "utf8"));

export const runtime = `"use strict";\n(() => {\n${files.join("")}})();\n`;
