import { after } from "node:test";
import { readFileSync } from "node:fs";
import { JSDOM, requestInterceptor } from "jsdom";

const runtime = readFileSync(new URL("../../main/assets/web/runtime.js", import.meta.url), "utf8");
export const scriptPart = (part) => readFileSync(new URL(`../../main/resources/malu/${part}`, import.meta.url), "utf8");
export const style = ["script-core.js", "script-views.js"].map(scriptPart).join("\n");

export function light(state, brightness) {
  return { entity_id: "light.kitchen", state, attributes: { brightness, friendly_name: "Kitchen" } };
}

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
  { states = {}, missing = [], styles = "", stub = () => {}, serve = null, opening = false, hidden = false, painted = {}, focus } = {},
) {
  const boot = JSON.stringify({ states, missing, modules, focus }).replaceAll("<", "\\u003c");
  const sent = [];
  const dom = new JSDOM(
    `<!doctype html><html><head><meta name="malu-load" content="1"${opening ? " data-opening" : ""}>` +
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
        window.maluNative = { postMessage: (message) => sent.push(JSON.parse(message)), onmessage: null };
        engine(window, painted);
        stub(window);
      },
    },
  );
  const window = dom.window;
  opened.push(window);
  while (!hidden && !sent.some((message) => message.t === "ready")) await settle();
  return {
    window,
    document: window.document,
    sent,
    calls: () => sent.filter((message) => message.t === "call"),
    problems: () => sent.filter((message) => message.t === "problem"),
    needed: () => sent.filter((message) => message.t === "need").flatMap((message) => message.ids),
    push: (message) => window.maluNative.onmessage({ data: JSON.stringify({ t: "states", ...message }) }),
    $: (selector) => window.document.querySelector(selector),
  };
}

export const settle = () => new Promise((resolve) => setTimeout(resolve, 0));
export const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const opened = [];
after(() => opened.forEach((window) => window.close()));
export const native = (page, message) => page.window.maluNative.onmessage({ data: JSON.stringify(message) });
export const plain = (value) => JSON.parse(JSON.stringify(value));
