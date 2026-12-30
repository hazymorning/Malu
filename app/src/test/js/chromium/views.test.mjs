import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "../malu.mjs";
import { dashboard, insetsCss } from "./page.mjs";

const kitchen = { "light.kitchen": entity("light.kitchen", "on", { brightness: 100 }) };
const modules = [
  `<nav><a href="#home" data-view-link="home">Home</a><a href="#lights" data-view-link="lights">Lights</a></nav>`,
  `<section data-view="home"><p id="home">{{ light.kitchen }}</p></section>`,
  `<section data-view="lights"><p id="level">{{ light.kitchen.brightness }}</p></section>`,
];

function listen() {
  window.told = { batches: [], views: [] };
  addEventListener("malu-modules", (event) => window.told.batches.push({
    modules: Array.from(event.detail.modules, (section) => section.id),
    appeared: window.maluNative.sent.some((message) => message.t === "ready"),
  }));
  addEventListener("malu-view", (event) => window.told.views.push({
    ...event.detail,
    level: document.getElementById("level")?.textContent,
    shown: !document.getElementById("module-m2").hidden,
    transition: document.documentElement.matches(":active-view-transition"),
  }));
}

test("the modules of the view in sight and one that a script asks for are in the page as it appears, the others come once it is idle", async () => {
  const asks = `dispatchEvent(new CustomEvent("malu-place", { detail: { selector: "#level" } }));`;
  const board = await dashboard([...modules, `<section data-view="music" id="music">Music</section>`], { states: kitchen, script: listen, parts: [asks] });
  await board.page.waitForFunction(() => document.getElementById("music"));
  assert.deepEqual(await board.page.evaluate(() => window.told.batches), [
    { modules: ["module-m0", "module-m1"], appeared: false },
    { modules: ["module-m2"], appeared: false },
    { modules: ["module-m3"], appeared: true },
  ]);
  assert.equal(await board.page.textContent("#level"), "100", "bound as it came in");
  assert.ok(!(await board.page.isVisible("#level")), "and hidden until its view is shown");
});

test("a card's preview shows the card alone in its view, drawing on the icons of a card it hides", async () => {
  const icons = `<svg width="0" height="0" style="position: absolute"><symbol id="dot" viewBox="0 0 24 24"><circle cx="12" cy="12" r="8"/></symbol></svg>`;
  const card = `<section data-view="lights"><svg id="icon" width="24" height="24"><use href="#dot"/></svg></section>`;
  const board = await dashboard([icons, ...modules, card], { states: kitchen, focus: 4 });
  const seen = await board.page.evaluate(() => ({
    shown: Array.from(document.querySelectorAll("[data-module]")).filter((section) => section.checkVisibility()).map((section) => section.id),
    icon: document.querySelector("#icon use").getBBox().width,
  }));
  assert.deepEqual(seen, { shown: ["module-m4"], icon: 16 });
});

test("a view opens inside a view transition, with its modules in and bound when scripts hear of it", async () => {
  const board = await dashboard(modules, { states: kitchen, script: listen });
  await board.page.evaluate(() => (location.hash = "#lights"));
  await board.page.waitForFunction(() => window.told.views.length);
  const told = await board.page.evaluate(() => window.told.views);
  assert.deepEqual(told, [{ view: "lights", previous: "home", level: "100", shown: true, transition: true }]);
});

test("whoever taps on before a view has opened gets the next one, and nothing counts as an error", async () => {
  const board = await dashboard([...modules, `<section data-view="music">Music</section>`], { states: kitchen });
  await board.page.evaluate(() => {
    location.hash = "lights";
    location.hash = "music";
  });
  await board.page.waitForFunction(() => document.documentElement.dataset.view === "music" && !document.getAnimations().length);
  assert.deepEqual(await board.told("error"), []);
});

test("with reduced motion, or while the dashboard is edited, a view opens without a transition", async () => {
  for (const [reducedMotion, on] of [["reduce", false], ["no-preference", true]]) {
    const board = await dashboard(modules, { states: kitchen, script: listen, reducedMotion });
    await board.native({ t: "editing", on });
    await board.page.evaluate(() => (location.hash = "#lights"));
    await board.page.waitForFunction(() => window.told.views.length);
    assert.equal(await board.page.evaluate(() => window.told.views[0].transition), false);
  }
});

test("the app hears whether a row in sight is scrolled from its start, which a new load would not show", async () => {
  const row = `<section data-view="home"><div id="row" style="display: flex; width: 200px; overflow-x: auto">
    ${'<span style="flex: none; width: 150px">Room</span>'.repeat(4)}</div></section>`;
  const board = await dashboard([modules[0], row, modules[2]], { states: kitchen });
  const told = async (count) => {
    await board.page.waitForFunction((least) => window.maluNative.sent.filter((message) => message.t === "scrolled").length >= least, count);
    return (await board.told("scrolled")).map((message) => message.on);
  };
  const scroll = (left) => board.page.evaluate((to) => (document.getElementById("row").scrollLeft = to), left);
  assert.deepEqual(await board.told("scrolled"), [], "nothing is scrolled as the page appears");
  await scroll(120);
  assert.deepEqual(await told(1), [true]);
  await scroll(0);
  assert.deepEqual(await told(2), [true, false], "back at its start");
  await scroll(120);
  await board.page.evaluate(() => (location.hash = "#lights"));
  assert.deepEqual(await told(4), [true, false, true, false], "a row out of sight counts for nothing");
  await board.page.evaluate(() => (location.hash = "#home"));
  assert.deepEqual(await told(5), [true, false, true, false, true], "and counts again where it was as its view shows");
  assert.equal(await board.page.evaluate(() => document.getElementById("row").scrollLeft), 120);
});

function watchFrames() {
  window.shown = [];
  const look = () => {
    requestAnimationFrame(look);
    if (!document.documentElement.classList.contains("malu-ready")) return;
    window.shown.push([Number(getComputedStyle(document.getElementById("card")).opacity), Math.round(scrollY)]);
  };
  requestAnimationFrame(look);
}

const desk = (value) => ({ "light.desk": { entity_id: "light.desk", state: value, attributes: {}, last_changed: "2026-01-01T00:00:00Z" } });
const lit = "#card { height: 1500px; opacity: 0.2; transition: opacity 10s; } #card[data-active] { opacity: 1; }";

test("the first frame that shows the page has the states the app answered with, and what comes later glides into place", async () => {
  const board = await dashboard([`<div id="card" data-entity="light.desk">Desk</div>`], {
    states: desk("off"), answer: { changed: desk("on") }, answersAfter: 100, styles: lit, script: watchFrames,
  });
  await board.frames(5);
  const opacities = await board.page.evaluate(() => window.shown.map(([opacity]) => opacity));
  assert.ok(opacities.length >= 5);
  assert.deepEqual([...new Set(opacities)], [1], "no frame shows the card unlit, or on its way");

  await board.native({ t: "states", changed: desk("off") });
  await board.frames(2);
  const gliding = await board.page.evaluate(() => window.shown.at(-1)[0]);
  assert.ok(gliding > 0.5 && gliding < 1, `the card jumped to ${gliding}`);
});

test("a page the user comes back to shows at once how things are by now", async () => {
  const board = await dashboard([`<div id="card" data-entity="light.desk">Desk</div>`], { states: desk("off"), styles: lit });
  const opacity = () => board.page.evaluate(() => Number(getComputedStyle(document.getElementById("card")).opacity));
  await board.native({ t: "states", changed: desk("on") });
  assert.ok((await opacity()) < 1, "a change in sight glides");
  await board.page.evaluate(() => document.dispatchEvent(new Event("visibilitychange", { bubbles: true })));
  assert.equal(await opacity(), 1);
  await board.native({ t: "states", changed: desk("off") });
  assert.equal(await opacity(), 0.2, "also what the app hears of right after");
});

test("a view stands still as it opens, also where a script draws in it only then", async () => {
  const draws = `addEventListener("malu-view", () => {
    const card = document.getElementById("card");
    card.toggleAttribute("data-active", card.getBoundingClientRect().height > 0);
  });`;
  const board = await dashboard([...modules, `<section data-view="music"><div id="card">Desk</div></section>`], { states: kitchen, styles: lit, parts: [draws] });
  await board.page.evaluate(() => (location.hash = "#music"));
  await board.page.waitForFunction(() => document.getElementById("card")?.hasAttribute("data-active"));
  await board.frames(1);
  assert.equal(await board.page.evaluate(() => getComputedStyle(document.getElementById("card")).opacity), "1");
});

test("a page that is loaded anew shows where it was scrolled to from its first frame on", async () => {
  const board = await dashboard([`<div id="card">Desk</div>`], { styles: lit, script: watchFrames });
  await board.page.evaluate(() => scrollTo({ top: 420, behavior: "instant" }));
  await board.frames(2);
  await board.reload();
  await board.frames(5);
  assert.deepEqual([...new Set(await board.page.evaluate(() => window.shown.map(([, top]) => top)))], [420]);
});

test("the page takes over the window's insets as the app tells them, and whether the keyboard is up", async () => {
  const board = await dashboard([`<div id="card">Desk</div>`]);
  const top = () => board.page.evaluate(() => [parseFloat(getComputedStyle(document.body).paddingTop), document.documentElement.className]);
  assert.deepEqual(await top(), [0, "at-start malu-ready"]);
  await board.native({ t: "insets", css: insetsCss({ top: 48 }), keyboard: true });
  assert.deepEqual(await top(), [48, "at-start malu-ready keyboard"]);
  await board.native({ t: "insets", css: insetsCss({ top: 0 }), keyboard: false });
  assert.deepEqual(await top(), [0, "at-start malu-ready"]);
});

test("an error in what a script does with a state, or later on, reaches the app with its script and line", async () => {
  const part = `// 1\nha.on("light.kitchen", () => {\n  nowhere();\n});\n(async () => {\n  await null;\n  neither();\n})();`;
  const board = await dashboard([`<p>Desk</p>`], { parts: [part] });
  await board.native({ t: "states", changed: kitchen });
  const told = (await board.told("error")).map(({ source, line, message }) => [source, line, message.split(" ")[0]]);
  const script = "https://malu.localhost/_malu/script/0.js";
  assert.deepEqual(told, [[script, 7, "neither"], [script, 3, "nowhere"]]);
});
