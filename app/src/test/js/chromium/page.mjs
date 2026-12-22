import { after } from "node:test";
import { existsSync, readFileSync } from "node:fs";
import { chromium } from "playwright-core";

const ORIGIN = "https://malu.localhost";
const web = (name) => readFileSync(new URL(`../../../main/assets/web/${name}`, import.meta.url), "utf8");
const assets = {
  "/_malu/runtime.js": ["text/javascript", web("runtime.js")],
  "/_malu/base.css": ["text/css", web("base.css")],
};

// The Chromium that MALU_CHROMIUM names, else the one of this machine, else the runner's Chrome.
const engine = process.env.MALU_CHROMIUM ? { executablePath: process.env.MALU_CHROMIUM }
  : existsSync("/opt/pw-browsers/chromium") ? { executablePath: "/opt/pw-browsers/chromium" } : { channel: "chrome" };

let browser = null;
after(() => browser?.close());

export const insetsCss = ({ top = 0, bottom = 0 }) =>
  `:root{--malu-inset-top:${top}px;--malu-inset-right:0px;--malu-inset-bottom:${bottom}px;--malu-inset-left:0px}`;

// The page as the app builds it, with the scripts of its parts deferred after the runtime, an app that notes what the
// page tells it and answers the page's hello with the states in answer, and a script of the page's own that runs first.
// Nothing leaves the machine.
export async function dashboard(
  modules,
  { states = {}, styles = "", parts = [], files = {}, insets = {}, hash = "", touch = true, scale = 1, reducedMotion = "no-preference",
    script = () => {}, focus, answer = {}, answersAfter = 0 } = {},
) {
  browser ??= await chromium.launch(engine);
  const context = await browser.newContext({ viewport: { width: 400, height: 800 }, deviceScaleFactor: scale, hasTouch: touch, isMobile: touch, reducedMotion });
  const page = await context.newPage();
  const boot = JSON.stringify({ states, missing: [], modules, focus }).replaceAll("<", "\\u003c");
  const scripts = Object.fromEntries(parts.map((part, index) => [`/_malu/script/${index}.js`, ["text/javascript", part]]));
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="malu-load" content="1">` +
    `<meta name="viewport" content="width=device-width, initial-scale=1"><style id="malu-insets">${insetsCss(insets)}</style>` +
    `<link rel="stylesheet" href="/_malu/base.css"><style>${styles}</style>` +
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
  }, [JSON.stringify({ t: "states", ...answer }), answersAfter]);
  await page.addInitScript(script);
  await page.route("**/*", (route) => {
    const url = new URL(route.request().url());
    if (url.origin !== ORIGIN) return route.abort();
    if (url.pathname === "/") return route.fulfill({ contentType: "text/html", body: html });
    const [type, body, delay = 0] = assets[url.pathname] ?? scripts[url.pathname] ?? files[url.pathname] ?? [];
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

// A finger that stays on the screen between its steps.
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
  };
}

export const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
