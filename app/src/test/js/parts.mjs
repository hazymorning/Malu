import { dashboard, style } from "./page.mjs";

// What the WebView has and jsdom lacks, as far as the parts of the Malu script use it: popovers, a clock the test moves,
// size observers, fonts, animations and scrolling. Light dismiss of popovers is not modelled.
function engine(window) {
  const { document } = window;
  const now = () => globalThis.Date.now();
  const Native = window.Date;
  window.Date = class extends Native {
    constructor(...args) {
      super(...(args.length ? args : [now()]));
    }

    static now() {
      return now();
    }
  };
  const origin = now();
  Object.defineProperty(window.performance, "now", { value: () => now() - origin });

  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
  Object.defineProperty(document, "fonts", { value: new window.EventTarget() });
  window.Element.prototype.animate = function () {
    const animation = { effect: { target: this }, cancel() {}, finish() {}, play() {}, pause() {} };
    animation.finished = window.Promise.resolve(animation);
    return animation;
  };
  window.Element.prototype.getAnimations = () => [];
  window.Element.prototype.setPointerCapture = () => {};
  // Pictures come at once, unless a test holds them back.
  window.HTMLImageElement.prototype.decode = () => window.Promise.resolve();
  const scrolls = [];
  window.scrollTo = (options) => scrolls.push(options);

  const open = new Set();
  const queued = new Map();
  const toggled = (element, oldState, newState) => {
    if (!element.dispatchEvent(new window.ToggleEvent("beforetoggle", { cancelable: newState === "open", oldState, newState }))) return false;
    if (newState === "open") open.add(element);
    else open.delete(element);
    // As in the engine, toggle events that pile up before they fire come as one, from the first old state.
    if (queued.has(element)) {
      queued.get(element).newState = newState;
      return true;
    }
    const state = { oldState, newState };
    queued.set(element, state);
    window.queueMicrotask(() => {
      queued.delete(element);
      if (state.oldState !== state.newState) element.dispatchEvent(new window.ToggleEvent("toggle", state));
    });
    return true;
  };
  const popover = (element) => {
    const value = element.getAttribute("popover");
    if (value === null) throw new window.DOMException("Not a popover.", "NotSupportedError");
    return value === "manual" ? "manual" : "auto";
  };
  Object.defineProperties(window.HTMLElement.prototype, {
    popover: {
      get() {
        return this.hasAttribute("popover") ? popover(this) : null;
      },
      set(value) {
        if (value === null) this.removeAttribute("popover");
        else this.setAttribute("popover", value);
      },
    },
    showPopover: {
      value() {
        const kind = popover(this);
        if (open.has(this)) return;
        if (kind === "auto") for (const other of [...open]) if (popover(other) === "auto" && !other.contains(this)) other.hidePopover();
        toggled(this, "closed", "open");
      },
    },
    hidePopover: {
      value() {
        popover(this);
        if (open.has(this)) toggled(this, "open", "closed");
      },
    },
    togglePopover: {
      value(force) {
        const showing = force ?? !open.has(this);
        if (showing) this.showPopover();
        else this.hidePopover();
        return showing;
      },
    },
  });
  const OPEN = ":popover-open";
  const checked = (selector) => {
    if (selector !== OPEN && String(selector).includes(OPEN)) throw new Error(`The engine stand-in knows ${OPEN} only alone: ${selector}`);
    return selector === OPEN;
  };
  const within = (root) => [...open].filter((element) => root !== element && root.contains(element));
  for (const Owner of [window.Element, window.Document]) {
    const { querySelector, querySelectorAll } = Owner.prototype;
    Owner.prototype.querySelectorAll = function (selector) {
      return checked(selector) ? within(this) : querySelectorAll.call(this, selector);
    };
    Owner.prototype.querySelector = function (selector) {
      return checked(selector) ? within(this)[0] ?? null : querySelector.call(this, selector);
    };
  }
  const { matches, closest } = window.Element.prototype;
  window.Element.prototype.matches = function (selector) {
    return checked(selector) ? open.has(this) : matches.call(this, selector);
  };
  window.Element.prototype.closest = function (selector) {
    if (!checked(selector)) return closest.call(this, selector);
    let element = this;
    while (element && !open.has(element)) element = element.parentElement;
    return element;
  };
  const invokers = new WeakMap();
  for (const Invoker of [window.HTMLButtonElement, window.HTMLInputElement]) {
    Object.defineProperty(Invoker.prototype, "popoverTargetElement", {
      get() {
        return invokers.get(this) ?? document.getElementById(this.getAttribute("popovertarget") ?? "");
      },
      set(element) {
        invokers.set(this, element);
      },
    });
  }
  window.addEventListener("click", (event) => {
    const invoker = event.target.closest?.("button[popovertarget], input[popovertarget]");
    const target = invoker?.popoverTargetElement;
    if (!target || invoker.disabled || event.defaultPrevented) return;
    const action = invoker.getAttribute("popovertargetaction") || "toggle";
    if (action === "show") target.showPopover();
    else if (action === "hide") target.hidePopover();
    else target.togglePopover();
  });
  return scrolls;
}

export const NOW = Date.UTC(2026, 11, 15, 9, 30);

export const INFO = `<a href="#home" data-view-link="home">Home</a>
  <section class="info" data-view="info"><a href="#info" data-view-link="info" hidden></a>
    <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div>
  </section>`;

export async function showInfo(page, ids, kept = {}) {
  if (page.window.location.hash === "#info") {
    page.window.location.hash = "#home";
    await page.tick(40);
  }
  page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids, ...kept }));
  page.window.location.hash = "#info";
  await page.tick(40);
}

export const calls = (page) => page.calls().map(({ action, data, target }) => [action, data, target?.entity_id]);
export const flush = () => new Promise((resolve) => setImmediate(resolve));
const clocked = new WeakSet();

// As the app loads them, the parts come after the start view's modules and before the page appears. The clock stands
// still until the test moves it; tick moves it in frames, so that frames and timers come in their order.
export async function board(t, modules, { parts = [style], now = NOW, ...options } = {}) {
  if (!clocked.has(t)) t.mock.timers.enable({ apis: ["setTimeout", "setInterval", "Date"], now });
  clocked.add(t);
  let scrolls = null;
  const loaded = await dashboard(modules, {
    ...options,
    hidden: true,
    stub(window) {
      scrolls = engine(window);
      options.stub?.(window);
      // As deferred scripts do, the parts run before any listener of the document hears that it is ready.
      window.addEventListener("DOMContentLoaded", () => parts.forEach((part) => window.eval(part)), { capture: true, once: true });
    },
  });
  const tick = async (ms = 0, frame = 16) => {
    await flush();
    for (let left = ms; left > 0; left -= frame) {
      t.mock.timers.tick(Math.min(frame, left));
      await flush();
    }
  };
  for (let frames = 0; frames < 50 && !loaded.told("ready").length; frames++) await tick(16);
  await tick(64);
  return {
    ...loaded,
    tick,
    scrolls,
    errors: () => loaded.told("error"),
    finger: (type, target, x, y = 100, more = {}) => target.dispatchEvent(new loaded.window.PointerEvent(type, {
      bubbles: true, cancelable: true, isPrimary: true, pointerId: 1, button: 0, clientX: x, clientY: y, ...more,
    })),
    // jsdom has no Touch to put in a TouchEvent; the parts read only where each finger is.
    touch: (type, target, x, y) => {
      const event = new loaded.window.Event(type, { bubbles: true, cancelable: true });
      const touches = type === "touchend" || type === "touchcancel" ? [] : [{ clientX: x, clientY: y }];
      Object.defineProperty(event, "touches", { value: touches });
      return target.dispatchEvent(event);
    },
  };
}
