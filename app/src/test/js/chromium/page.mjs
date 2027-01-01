import { after } from "node:test";
import { readFileSync } from "node:fs";
import { chromium } from "playwright-core";
import { runtime } from "../runtime.mjs";

const ORIGIN = "https://malu.localhost";
const assets = {
  "/_malu/runtime.js": ["text/javascript", runtime],
  "/_malu/base.css": ["text/css", readFileSync(new URL("../../../main/assets/web/base.css", import.meta.url), "utf8")],
};

// The Chromium that MALU_CHROMIUM names, else the Chrome of this machine.
const engine = process.env.MALU_CHROMIUM ? { executablePath: process.env.MALU_CHROMIUM } : { channel: "chrome" };

let browser = null;
after(() => browser?.close());

const layered = (css) => (css.includes("@layer own ") ? css : `@layer malu {\n${css}\n}`);
export const insetsCss = ({ top = 0, bottom = 0 }) =>
  layered(`:root{--malu-inset-top:${top}px;--malu-inset-right:0px;--malu-inset-bottom:${bottom}px;--malu-inset-left:0px}`);

// As the app builds it: the styles lie in the layer of the dashboard, but for one from an answer, the scripts of the parts are
// deferred after the runtime, and one of the page's own runs first. Nothing leaves the machine.
export async function dashboard(
  modules,
  { states = {}, styles = "", ownStyle = "", parts = [], files = {}, insets = {}, hash = "", touch = true, scale = 1, reducedMotion = "no-preference", colorScheme = "light",
    script = () => {}, focus, shows, answer = {}, answersAfter = 0 } = {},
) {
  browser ??= await chromium.launch(engine);
  const context = await browser.newContext({ viewport: { width: 400, height: 800 }, deviceScaleFactor: scale, hasTouch: touch, isMobile: touch, reducedMotion, colorScheme });
  const page = await context.newPage();
  const boot = JSON.stringify({ states, missing: [], modules, focus, shows }).replaceAll("<", "\\u003c");
  const finds = /\bdocument\.(?=(?:getElementById|querySelector(?:All)?)\b)/g;
  const scripts = Object.fromEntries(parts.map((part, index) =>
    [`/_malu/script/${index}.js`, ["text/javascript", part.includes("ha.script(") ? part.replace(finds, "ha.page().") : part]]));
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="malu-load" content="1">` +
    `<meta name="viewport" content="width=device-width, initial-scale=1"><link rel="stylesheet" href="/_malu/base.css">` +
    `<style id="malu-insets">${insetsCss(insets)}</style>` +
    `<style data-stylesheet="Malu"${styles.includes("Malu style:") ? " data-malu" : ""}>${layered(styles)}</style>` +
    `<style data-stylesheet="Own">${layered(ownStyle)}</style>` +
    `<script id="malu-boot" type="application/json">${boot}</script><script src="/_malu/runtime.js"></script>` +
    Object.keys(scripts).map((path) => `<script defer blocking="render" src="${path}"></script>`).join("") +
    `</head><body><main class="board" data-malu-root>` +
    modules.map((_, index) => `<section class="module" id="module-m${index}" data-module="Module ${index}"></section>`).join("") +
    `</main></body></html>`;
  await page.addInitScript(([data, after]) => {
    window.maluNative = {
      sent: [],
      postMessage(message) {
        this.sent.push(JSON.parse(message));
        if (this.sent.at(-1).t === "hello") setTimeout(() => this.onmessage({ data }), after);
      },
      onmessage: null,
    };
  }, [JSON.stringify({ t: "states", live: true, ...answer }), answersAfter]);
  await page.addInitScript(script);
  await page.route("**/*", (route) => {
    const url = new URL(route.request().url());
    if (url.origin !== ORIGIN) return route.abort();
    if (url.pathname === "/") return route.fulfill({ contentType: "text/html", body: html });
    const file = assets[url.pathname] ?? scripts[url.pathname] ?? files[url.pathname];
    const [type, body, delay = 0] = (typeof file === "function" ? file(url) : file) ?? [];
    if (body === undefined) return route.fulfill({ status: 404, body: "" });
    return wait(delay).then(() => route.fulfill({ contentType: type, body }));
  });
  const ready = () => page.waitForFunction(() => window.maluNative.sent.some((message) => message.t === "ready"));
  await page.goto(`${ORIGIN}/${hash}`);
  await ready();
  const sent = () => page.evaluate(() => window.maluNative.sent);
  return {
    page,
    reload: () => page.reload().then(ready),
    sent,
    told: async (type) => (await sent()).filter((message) => message.t === type),
    native: (message) => page.evaluate((data) => window.maluNative.onmessage({ data }), JSON.stringify(message)),
    tap: async (x, y) => (touch ? page.touchscreen.tap(x, y) : page.mouse.click(x, y)),
    center: async (selector) => {
      const box = await page.locator(selector).boundingBox();
      return [box.x + box.width / 2, box.y + box.height / 2];
    },
    frames: (count = 2) => page.evaluate((left) => new Promise((resolve) => {
      const next = () => (left-- ? requestAnimationFrame(next) : resolve());
      next();
    }), count),
  };
}

export async function finger(page) {
  const cdp = await page.context().newCDPSession(page);
  const touch = (type, points) => cdp.send("Input.dispatchTouchEvent", { type, touchPoints: points });
  let at = null;
  return {
    down: (x, y) => {
      at = [x, y];
      return touch("touchStart", [{ x, y }]);
    },
    async move(x, y, steps = 8) {
      const [fromX, fromY] = at;
      for (let step = 1; step <= steps; step += 1) {
        await touch("touchMove", [{ x: fromX + ((x - fromX) * step) / steps, y: fromY + ((y - fromY) * step) / steps }]);
        await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(resolve)));
      }
      at = [x, y];
    },
    up: () => touch("touchEnd", []),
    /** Goes there and leaves before the page has drawn anything on the way. */
    flick: (x, y) => Promise.all([touch("touchMove", [{ x, y }]), touch("touchEnd", [])]),
  };
}

export const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
