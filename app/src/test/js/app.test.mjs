import { test } from "node:test";
import assert from "node:assert/strict";
import { dashboard, light, settle, wait } from "./page.mjs";

test("an element of the page's own opens the settings, and the app hears whether the page has one", async () => {
  const page = await dashboard([`<nav><a id="dots" class="malu-settings" href="#more">More</a></nav>`, `<div id="later"></div>`]);
  const told = () => page.told("settings");
  assert.equal(page.told("ready")[0].settings, true);

  page.$("#dots").click();
  await settle();
  assert.deepEqual(told(), [{ t: "settings", open: true, load: 1 }]);
  assert.equal(page.window.location.hash, "", "the element itself leads nowhere");

  page.$("#dots").remove();
  await settle();
  assert.deepEqual(told().at(-1), { t: "settings", own: false, load: 1 });
  const own = page.document.createElement("button");
  own.id = "malu-settings";
  page.$("#later").append(own);
  await settle();
  assert.deepEqual(told().at(-1), { t: "settings", own: true, load: 1 });
});

test("a page without an element of its own for the settings says so, and the page's colors come only with its look", async () => {
  const page = await dashboard([`<p>Home</p>`]);
  assert.deepEqual(page.told("ready")[0], { t: "ready", away: false, view: "", settings: false, load: 1 });
});

test("an element for the settings in a module still to come counts from the start", async () => {
  const idle = [];
  const page = await dashboard([`<a href="#home" data-view-link="home">Home</a>`, `<nav data-view="more"><a class="malu-settings" href="#">More</a></nav>`], {
    stub(window) {
      window.requestIdleCallback = (callback) => idle.push(callback);
    },
  });
  assert.equal(page.$(".malu-settings"), null);
  assert.equal(page.told("ready")[0].settings, true);
  idle.shift()({ didTimeout: false, timeRemaining: () => 50 });
  await settle();
  assert.ok(page.$(".malu-settings"));
  assert.deepEqual(page.told("settings"), [], "nothing changed for the app");
});

test("the app hears whenever the page gains or loses its own element for the settings", async () => {
  const page = await dashboard([`<nav><button id="gear">Gear</button><p id="clock">8:00</p></nav>`, `<div id="later"></div>`]);
  const told = () => page.told("settings").map((message) => message.own);
  const tick = async (time) => {
    page.$("#clock").textContent = time;
    await settle();
  };

  await tick("8:01");
  assert.deepEqual(told(), [], "a change that brings none tells nothing");
  page.$("#gear").classList.add("malu-settings");
  await settle();
  assert.deepEqual(told(), [true], "a class makes an element one");
  await tick("8:02");
  assert.deepEqual(told(), [true], "a change elsewhere tells nothing");

  const holder = page.document.createElement("div");
  holder.innerHTML = `<span><a id="malu-settings" href="#">More</a></span>`;
  page.$("#later").append(holder);
  page.$("#gear").classList.remove("malu-settings");
  await settle();
  assert.deepEqual(told(), [true], "with another one, the page still has one");
  holder.remove();
  await settle();
  assert.deepEqual(told(), [true, false]);
  page.$("#later").append(holder);
  await settle();
  assert.deepEqual(told(), [true, false, true], "one inside what a script adds counts");
  page.$("#malu-settings").id = "more";
  await settle();
  assert.deepEqual(told(), [true, false, true, false], "an ID that changes takes it away");
});

test("the page tells the app the look it declares for the app's own screens, and again when it changes", async () => {
  const scheme = Object.assign(new EventTarget(), { matches: false });
  const page = await dashboard([`<p>Home</p>`], {
    styles: `:root { --page: #f7f5f1; --malu-page: var(--page); --malu-surface: oklch(0.94 0.01 80);
      --malu-raised: color-mix(in srgb, #efe9e1 50%, white); --malu-ink: hsl(36 9% 11%);
      --malu-ink-muted: color(srgb 0.4 0.38 0.353); --malu-radius: calc(1rem + 8px); }
      :root.calm { --malu-surface: #ece7de; }`,
    painted: { "oklch(0.94 0.01 80)": [239, 234, 226, 255] },
    stub(window) {
      window.matchMedia = () => scheme;
    },
  });
  const looks = () => page.told("look");
  const ready = page.sent.findIndex((message) => message.t === "ready");
  assert.equal(page.sent[ready + 1]?.t, "look", "the look comes right after the page is ready");
  assert.deepEqual(looks(), [{
    t: "look",
    dark: false,
    look: {
      page: "#f7f5f1",
      surface: "#efeae2",
      raised: "#f7f4f0",
      ink: "#1f1d1a",
      inkMuted: "#66615a",
      radius: 24,
    },
    load: 1,
  }]);

  page.$("style").textContent = `:root { --malu-page: #1a1918; --malu-surface: #252422; --malu-raised: dimgray;
    --malu-ink: #e4dfd8; --malu-ink-muted: lab(60% 2 5 / 0.5) nonsense; --malu-radius: -4px; }
    :root.calm { --malu-surface: #2e2c29; }`;
  scheme.matches = true;
  scheme.dispatchEvent(new Event("change"));
  assert.deepEqual(looks().at(-1), {
    t: "look",
    dark: true,
    look: { page: "#1a1918", surface: "#252422", raised: "#696969", ink: "#e4dfd8" },
    load: 1,
  });
  scheme.dispatchEvent(new Event("change"));
  await wait(300);
  assert.equal(looks().length, 2, "the same look is told once");

  page.document.documentElement.classList.add("calm");
  await wait(300);
  assert.equal(looks().length, 3);
  assert.equal(looks().at(-1).look.surface, "#2e2c29");
});

test("an ink that lets the page show through is left out, while a translucent surface shows over the page", async () => {
  const looks = (page) => page.told("look").map((message) => message.look);
  const clear = await dashboard([`<p>Home</p>`], {
    styles: `:root { --malu-page: #f7f5f1; --malu-surface: rgb(255 255 255 / 0.5); --malu-raised: #fff;
      --malu-ink: transparent; --malu-ink-muted: rgb(0 0 0 / 0.5); }`,
  });
  assert.deepEqual(looks(clear), [{ page: "#f7f5f1", surface: "#fbfaf8", raised: "#ffffff" }]);
  const nearly = await dashboard([`<p>Home</p>`], {
    styles: `:root { --malu-page: #f7f5f1; --malu-surface: #efeae2; --malu-ink: rgb(31 29 26 / 0.98);
      --malu-ink-muted: rgb(102 97 90 / 99.5%); }`,
  });
  assert.deepEqual(looks(nearly), [{ page: "#f7f5f1", surface: "#efeae2", inkMuted: "#66615a" }]);
});

test("a radius that the page's engine writes in exponent notation still reaches the app", async () => {
  const page = await dashboard([`<p>Home</p>`], {
    styles: ":root { --malu-page: #f7f5f1; --malu-surface: #efeae2; --malu-ink: #1f1d1a; --malu-radius: 1e6px; }",
    stub(window) {
      const computed = window.getComputedStyle.bind(window);
      window.getComputedStyle = (element) => {
        const style = computed(element);
        return element.localName === "malu-probe" ? { color: style.color, width: style.width.replace(/^1000000px$/, "1e+06px") } : style;
      };
    },
  });
  assert.deepEqual(page.told("look").map((message) => message.look.radius), [1000000]);
});

test("a page that keeps changing its root still has its look read while it does", async () => {
  const page = await dashboard([`<p>Home</p>`], {
    styles: `:root { --malu-page: #f7f5f1; --malu-surface: #efeae2; --malu-ink: #1f1d1a; }
      :root.night { --malu-page: #1a1918; --malu-surface: #252422; --malu-ink: #e4dfd8; }`,
  });
  const root = page.document.documentElement;
  let tick = 0;
  const clock = setInterval(() => root.style.setProperty("--tick", String(tick++)), 50);
  try {
    await wait(120);
    root.classList.add("night");
    await wait(500);
    const pages = page.told("look").map((message) => message.look.page);
    assert.deepEqual(pages, ["#f7f5f1", "#1a1918"]);
  } finally {
    clearInterval(clock);
  }
});

test("the look is read again as a module's stylesheets come or load, and as the root's or the body's classes or style change", async () => {
  const sheets = {
    "/day.css": [200, ":root { --malu-page: #f7f5f1; --malu-surface: #efeae2; --malu-ink: #1f1d1a; }"],
    "/raised.css": [700, ":root { --malu-raised: #ffffff; }"],
  };
  const idle = [];
  const page = await dashboard(
    [`<a href="#home" data-view-link="home">Home</a><link rel="stylesheet" href="/day.css">`,
      `<style>@import url(/raised.css);</style><p>Lights</p>`,
      `<section data-view="away"><style>:root { --malu-ink-muted: #66615a; }</style><p>Away</p></section>`],
    {
      styles: ":root:has(body.night) { --malu-page: #1a1918; --malu-surface: #252422; --malu-ink: #e4dfd8; }",
      serve: async (request) => {
        const [delay, css] = sheets[new URL(request.url).pathname] || [0, null];
        await wait(delay);
        return css === null ? new Response("", { status: 404 }) : new Response(css, { headers: { "Content-Type": "text/css" } });
      },
      stub(window) {
        window.requestIdleCallback = (callback) => idle.push(callback);
      },
    },
  );
  const looks = () => page.told("look").map((message) => message.look);
  const day = { page: "#f7f5f1", surface: "#efeae2", ink: "#1f1d1a" };
  const night = { page: "#1a1918", surface: "#252422", ink: "#e4dfd8" };
  assert.deepEqual(looks(), [null]);
  await wait(600);
  assert.deepEqual(looks().at(-1), day);
  await wait(650);
  assert.deepEqual(looks().at(-1), { ...day, raised: "#ffffff" });

  page.document.body.classList.add("night");
  await wait(400);
  assert.deepEqual(looks().at(-1), { ...night, raised: "#ffffff" });

  page.$("head style").sheet.cssRules[0].style.setProperty("--malu-raised", "#312e2a");
  page.document.body.style.setProperty("--mood", "calm");
  await wait(400);
  assert.deepEqual(looks().at(-1), { ...night, raised: "#312e2a" });

  idle.shift()({ didTimeout: false, timeRemaining: () => 50 });
  await wait(400);
  assert.deepEqual(looks().at(-1), { ...night, raised: "#312e2a", inkMuted: "#66615a" }, "a module that comes later brings its style");
  assert.equal(looks().length, 6, "each change is told once");
});

test("a page that declares no look says so, which clears an earlier one", async () => {
  const page = await dashboard([`<p>Home</p>`]);
  assert.deepEqual(page.told("look"), [{ t: "look", dark: false, look: null, load: 1 }]);
});

const transitions = (finished) => (window) => {
  window.CSSTransition = class {
    constructor(target) {
      this.effect = { target };
    }

    finish() {
      finished.push(this.effect.target.id || this.effect.target.localName);
    }
  };
  window.document.getAnimations = () => [...window.document.querySelectorAll("main, #card")].map((target) => new window.CSSTransition(target));
};

test("the page appears with the states the app answers its hello with: they stand still, while the board fades in", async () => {
  const finished = [];
  const page = await dashboard([`<p id="card">{{ light.kitchen }}</p>`], {
    states: { "light.kitchen": light("off", 0) },
    answer: null,
    hidden: true,
    stub: transitions(finished),
  });
  await wait(30);
  assert.ok(!appeared(page), "the page waits for the app");

  page.push({ changed: { "light.kitchen": light("on", 255) } });
  await settle();
  assert.ok(appeared(page));
  assert.equal(page.$("#card").textContent, "on");
  assert.ok(finished.includes("card"));
  assert.ok(!finished.includes("main"), "the board's fade plays on");

  await wait(50);
  finished.length = 0;
  page.push({ changed: { "light.kitchen": light("off", 0) } });
  await wait(50);
  assert.deepEqual(finished, [], "what comes later glides into place");
});

test("the page the app opens with appears whole and at once: its board does not fade in", async () => {
  const finished = [];
  await dashboard([`<p id="card">{{ light.kitchen }}</p>`], {
    states: { "light.kitchen": light("off", 0) },
    opening: true,
    stub: transitions(finished),
  });
  await wait(50);
  assert.ok(finished.includes("card"));
  assert.ok(finished.includes("main"), "the system's start screen uncovers the page, so its first frame is the whole of it");
});

test("what changed while the user was away stands still as they come back, and what changes from then on glides", async () => {
  const finished = [];
  let hidden = false;
  const page = await dashboard([`<p id="card">{{ light.kitchen }}</p>`], {
    states: { "light.kitchen": light("on", 255) },
    stub: (window) => {
      transitions(finished)(window);
      Object.defineProperty(window.document, "hidden", { get: () => hidden });
    },
  });
  await wait(50);
  const turn = async (away) => {
    hidden = away;
    finished.length = 0;
    page.document.dispatchEvent(new page.window.Event("visibilitychange", { bubbles: true }));
    await wait(50);
  };
  await turn(true);
  assert.deepEqual(finished, []);
  await turn(false);
  assert.ok(finished.includes("card"), "what changed before");
  finished.length = 0;
  page.push({ changed: { "light.kitchen": light("off", 0) } });
  await wait(50);
  assert.ok(finished.includes("card"), "and what the app hears of right after");
  await wait(500);
  finished.length = 0;
  page.push({ changed: { "light.kitchen": light("on", 255) } });
  await wait(50);
  assert.deepEqual(finished, []);
});

const appeared = (page) => page.document.documentElement.classList.contains("malu-ready");

function pictures(window) {
  Object.defineProperty(window.HTMLImageElement.prototype, "complete", {
    get() {
      return !this.getAttribute("src") || this.dataset.arrived !== undefined;
    },
  });
  window.HTMLImageElement.prototype.getBoundingClientRect = function () {
    const [left, top, width, height] = (this.dataset.box || "0 0 0 0").split(" ").map(Number);
    return { left, top, width, height, right: left + width, bottom: top + height };
  };
}

function arrive(page, selector, type = "load") {
  const picture = page.$(selector);
  picture.dataset.arrived = "";
  picture.dispatchEvent(new page.window.Event(type));
}

test("a page appears with the pictures in sight, and does not wait for those out of sight or without an address", async () => {
  const page = await dashboard(
    [
      `<img id="room" src="/api/image/serve/room/512x512" data-box="24 290 156 104">
       <img id="face" src="/api/image/serve/face/512x512" data-box="310 72 48 48">
       <img id="below" src="/api/image/serve/below/512x512" data-box="24 4000 156 104">
       <img id="aside" src="/api/image/serve/aside/512x512" data-box="2000 290 156 104">
       <img id="unseen" src="/api/image/serve/unseen/512x512">
       <img id="drawing" data-box="24 500 156 104">`,
    ],
    { stub: pictures, hidden: true },
  );
  await wait(30);
  assert.ok(!appeared(page), "the page stays hidden while pictures in sight are on their way");
  assert.deepEqual(page.told("ready"), []);

  arrive(page, "#room");
  await settle();
  assert.ok(!appeared(page), "one of two has arrived");

  arrive(page, "#face", "error");
  await settle();
  assert.ok(appeared(page), "a picture that cannot be loaded holds the page no longer than one that can");
  assert.equal(page.told("ready").length, 1);

  await wait(200);
  assert.equal(page.told("ready").length, 1, "the page appears once");
});

test("a page does not wait long for a picture that does not come", async () => {
  const page = await dashboard([`<img id="room" src="/api/image/serve/room/512x512" data-box="24 290 156 104">`], {
    stub: pictures,
    hidden: true,
  });
  await wait(30);
  assert.ok(!appeared(page));
  await wait(200);
  assert.ok(appeared(page));
  assert.equal(page.told("ready").length, 1);

  arrive(page, "#room");
  await settle();
  assert.equal(page.told("ready").length, 1, "a late picture does not make it appear again");
});

test("a page whose pictures are there appears at once", async () => {
  const page = await dashboard([`<img id="room" src="/api/image/serve/room/512x512" data-box="24 290 156 104" data-arrived>`], {
    stub: pictures,
    hidden: true,
  });
  await wait(30);
  assert.ok(appeared(page));
});

test("a preview reads what the dashboard keeps on the phone and changes nothing of it, the dashboard itself does", async () => {
  for (const preview of [true, false]) {
    let kept = null;
    const page = await dashboard([`<p>Rooms</p>`], {
      preview,
      stub(window) {
        kept = window.localStorage;
        kept.setItem("malu.rooms", "[1]");
      },
    });
    const { localStorage } = page.window;
    assert.equal(localStorage.getItem("malu.rooms"), "[1]");
    localStorage.setItem("malu.rooms", "[2]");
    localStorage.setItem("other", "new");
    assert.deepEqual([localStorage.getItem("malu.rooms"), localStorage.length], ["[2]", 2], "the page finds its own changes");
    assert.deepEqual([kept.getItem("malu.rooms"), kept.length], preview ? ["[1]", 1] : ["[2]", 2]);
    localStorage.clear();
    assert.equal(kept.length, preview ? 1 : 0);
  }
});
