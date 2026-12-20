import { test } from "node:test";
import assert from "node:assert/strict";
import { dashboard } from "./page.mjs";

const kitchen = { "light.kitchen": { entity_id: "light.kitchen", state: "on", attributes: { brightness: 100 } } };
const modules = [
  `<nav><a id="to-home" href="#home" data-view-link="home">Home</a><a id="to-lights" href="#lights" data-view-link="lights">Lights</a>
    <span id="in-lights" data-in="lights">Lights only</span></nav>`,
  `<section data-view="home"><p id="home">{{ light.kitchen }}</p></section>`,
  `<section data-view="lights"><p id="level">{{ light.kitchen.brightness }}</p></section>`,
];

// Notes each batch of modules and each change of view, as a script of the page would hear them.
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

test("the modules of the view in sight are in the page as it appears, the others come once it is idle, each batch told", async () => {
  const board = await dashboard(modules, { states: kitchen, script: listen });
  await board.page.waitForFunction(() => document.getElementById("level"));
  const told = await board.page.evaluate(() => window.told);
  assert.deepEqual(told.batches, [
    { modules: ["module-m0", "module-m1"], appeared: false },
    { modules: ["module-m2"], appeared: true },
  ]);
  assert.equal(await board.page.evaluate(() => document.documentElement.dataset.view), "home");
  assert.equal(await board.page.textContent("#level"), "100", "bound as it came in");
  assert.ok(!(await board.page.isVisible("#level")), "and hidden until its view is shown");
  assert.deepEqual(told.views, []);
});

test("a module of another view that a script asks for is in the page as it appears, bound and still hidden", async () => {
  const asks = `dispatchEvent(new CustomEvent("malu-place", { detail: { selector: "#level" } }));`;
  const board = await dashboard(modules, { states: kitchen, script: listen, parts: [asks] });
  const told = await board.page.evaluate(() => window.told);
  assert.deepEqual(told.batches, [
    { modules: ["module-m0", "module-m1"], appeared: false },
    { modules: ["module-m2"], appeared: false },
  ]);
  assert.equal(await board.page.textContent("#level"), "100");
  assert.ok(!(await board.page.isVisible("#level")));
});

test("a card's preview shows the card alone in its view, drawing on the icons of a card it hides", async () => {
  const icons = `<svg width="0" height="0" style="position: absolute"><symbol id="dot" viewBox="0 0 24 24"><circle cx="12" cy="12" r="8"/></symbol></svg>`;
  const card = `<section data-view="lights"><svg id="icon" width="24" height="24"><use href="#dot"/></svg></section>`;
  const board = await dashboard([icons, ...modules, card], { states: kitchen, focus: 4 });
  const seen = await board.page.evaluate(() => ({
    view: document.documentElement.dataset.view,
    hash: location.hash,
    shown: Array.from(document.querySelectorAll("[data-module]")).filter((section) => section.checkVisibility()).map((section) => section.id),
    icon: document.querySelector("#icon use").getBBox().width,
  }));
  assert.deepEqual(seen, { view: "lights", hash: "#lights", shown: ["module-m4"], icon: 16 });
});

test("a view opens inside a view transition, with its modules in and bound when scripts hear of it", async () => {
  const board = await dashboard(modules, { states: kitchen, script: listen });
  await board.page.evaluate(() => (location.hash = "#lights"));
  await board.page.waitForFunction(() => window.told.views.length);
  const told = await board.page.evaluate(() => window.told.views);
  assert.deepEqual(told, [{ view: "lights", previous: "home", level: "100", shown: true, transition: true }]);
  const marks = await board.page.evaluate(() => ({
    atStart: document.documentElement.classList.contains("at-start"),
    inLights: !document.getElementById("in-lights").hidden,
    current: document.getElementById("to-lights").getAttribute("aria-current"),
    home: document.getElementById("to-home").getAttribute("aria-current"),
  }));
  assert.deepEqual(marks, { atStart: false, inLights: true, current: "page", home: null });
  assert.equal((await board.told("view")).at(-1).away, true);
});

test("with reduced motion, a view opens without a transition", async () => {
  const board = await dashboard(modules, { states: kitchen, script: listen, reducedMotion: "reduce" });
  await board.page.evaluate(() => (location.hash = "#lights"));
  await board.page.waitForFunction(() => window.told.views.length);
  assert.equal(await board.page.evaluate(() => window.told.views[0].transition), false);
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
