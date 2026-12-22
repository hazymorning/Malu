import { readFileSync } from "node:fs";

const main = (path) => readFileSync(new URL(`../../main/${path}`, import.meta.url), "utf8");

// A part of the Malu style as the app ships it, and the names of its scripts in the order the app puts them into the page.
export const malu = (name) => main(`resources/malu/${name}`);
export const SCRIPTS = [...main("kotlin/io/github/hazymorning/malu/content/MaluStyle.kt").matchAll(/"(script-\w+\.js)"/g)].map(([, name]) => name);
