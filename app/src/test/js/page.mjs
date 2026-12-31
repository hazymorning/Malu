import { after } from "node:test";
import { JSDOM, requestInterceptor } from "jsdom";
import { SCRIPTS, entity, malu } from "./malu.mjs";
import { runtime } from "./runtime.mjs";

export const style = SCRIPTS.filter((name) => name !== "script-music.js").map(malu).join("\n");

export const light = (state, brightness) => entity("light.kitchen", state, { brightness, friendly_name: "Kitchen" });

// What the app's WebView has and jsdom lacks: idle time, view transitions, animations, visibility, resize observers and
// a canvas that paints a color. Like the WebView, XPath takes no fragment as its context.
function engine(window, painted) {
  const evaluate = window.document.evaluate.bind(window.document);
  window.document.evaluate = (expression, context, ...rest) => {
    if (context.nodeType === window.Node.DOCUMENT_FRAGMENT_NODE) throw new window.DOMException("Not a valid context node type.", "NotSupportedError");
    return evaluate(expression, context, ...rest);
  };
  window.requestIdleCallback = (callback) => window.setTimeout(() => callback({ didTimeout: false, timeRemaining: () => 50 }));
  window.document.startViewTransition = (update) => {
    const done = window.Promise.resolve().then(update);
    return { updateCallbackDone: done, ready: done, finished: done, skipTransition() {} };
  };
  window.document.getAnimations = () => [];
  window.document.elementFromPoint = () => null;
  window.Element.prototype.checkVisibility = function () {
    return !this.closest("[hidden]");
  };
  window.ResizeObserver = class {
    observe() {}

    disconnect() {}
  };
  window.HTMLCanvasElement.prototype.getContext = () => {
    let style = "#000000";
    let pixel = [0, 0, 0, 0];
    return {
      get fillStyle() {
        return style;
      },
      set fillStyle(value) {
        if (paint(value, painted)) style = value;
      },
      clearRect() {
        pixel = [0, 0, 0, 0];
      },
      fillRect() {
        pixel = paint(style, painted);
      },
      getImageData: () => ({ data: Uint8ClampedArray.from(pixel) }),
    };
  };
}

// A color as jsdom computes it, or as a test paints one that jsdom keeps in its own color space.
function paint(color, painted) {
  if (color in painted) return painted[color];
  const hex = /^#([\da-f]{2})([\da-f]{2})([\da-f]{2})$/i.exec(color);
  if (hex) return [...hex.slice(1).map((part) => parseInt(part, 16)), 255];
  const rgb = /^rgba?\((\d+), (\d+), (\d+)(?:, ([\d.]+))?\)$/.exec(color);
  if (rgb) return [Number(rgb[1]), Number(rgb[2]), Number(rgb[3]), 255 * Number(rgb[4] ?? 1)];
  const srgb = /^color\(srgb ([\d.]+) ([\d.]+) ([\d.]+)\)$/.exec(color);
  return srgb ? [...srgb.slice(1).map((part) => 255 * Number(part)), 255] : null;
}

export async function dashboard(
  modules,
  { states = {}, missing = [], styles = "", stub = () => {}, serve = null, opening = false, preview = false, hidden = false, painted = {}, focus, shows, favorites, answer = {}, lang = "" } = {},
) {
  const boot = JSON.stringify({ states, missing, modules, favorites, focus, shows }).replaceAll("<", "\\u003c");
  const sent = [];
  const push = (message) => window.maluNative.onmessage({ data: JSON.stringify({ t: "states", ...message }) });
  const postMessage = (message) => {
    sent.push(JSON.parse(message));
    if (sent.at(-1).t === "hello" && answer) setTimeout(push, 0, { live: true, ...answer });
  };
  const { window } = new JSDOM(
    `<!doctype html><html lang="${lang}"><head><meta name="malu-load" content="1"${opening ? " data-opening" : ""}${preview ? " data-preview" : ""}>` +
      (styles ? `<style>${styles}</style>` : "") +
      `<script id="malu-boot" type="application/json">${boot}</script>` +
      `<script>${runtime}</script></head><body><main class="board" data-malu-root>` +
      modules.map((_, index) => `<section class="module" id="module-m${index}" data-module="Module ${index}"></section>`).join("") +
      `</main></body></html>`,
    {
      url: "https://malu.localhost/",
      runScripts: "dangerously",
      pretendToBeVisual: true,
      ...(serve && { resources: { interceptors: [requestInterceptor(serve)] } }),
      beforeParse(window) {
        window.maluNative = { postMessage, onmessage: null };
        engine(window, painted);
        stub(window);
      },
    },
  );
  opened.push(window);
  const told = (type) => sent.filter((message) => message.t === type);
  while (!hidden && !told("ready").length) await settle();
  return {
    window,
    document: window.document,
    sent,
    told,
    calls: () => told("call"),
    problems: () => told("problem"),
    reads: (what) => told("read").filter((message) => message.what === what),
    needed: () => sent.filter((message) => message.t === "hello" || message.t === "need").flatMap((message) => message.ids),
    push,
    $: (selector) => window.document.querySelector(selector),
  };
}

export const settle = () => new Promise((resolve) => setTimeout(resolve, 0));
export const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const opened = [];
after(() => opened.forEach((window) => window.close()));
export const native = (page, message) => page.window.maluNative.onmessage({ data: JSON.stringify(message) });
export const respond = (page, { id }, response) => native(page, { t: "result", id, ok: true, response });
export const plain = (value) => JSON.parse(JSON.stringify(value));
