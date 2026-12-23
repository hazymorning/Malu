import { readFileSync } from "node:fs";

const main = (path) => readFileSync(new URL(`../../main/${path}`, import.meta.url), "utf8");

export const malu = (name) => main(`resources/malu/${name}`);
const named = (kind) => [...main("kotlin/io/github/hazymorning/malu/content/MaluStyle.kt").matchAll(new RegExp(`\\("(${kind}-\\w+)"`, "g"))].map(([, name]) => name);
export const SCRIPTS = named("script").map((name) => `${name}.js`);
export const styles = named("style").map((name) => malu(`${name}.css`)).join("\n");

export const entity = (id, state, attributes = {}) => ({ entity_id: id, state, attributes });
