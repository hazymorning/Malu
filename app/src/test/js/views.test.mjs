import { test } from "node:test";
import assert from "node:assert/strict";
import { dashboard, light, native, settle } from "./page.mjs";

const desk = { entity_id: "light.desk", state: "off", attributes: {} };
const modules = [
  `<nav class="menu-bar"><a id="to-home" href="#home" data-view-link="home">Home</a>
    <a id="to-lights" href="#lights" data-view-link="lights">Lights</a><span id="in-lights" data-in="lights">Lights only</span></nav>`,
  `<section data-view="home"><p id="home">{{ light.kitchen }}</p></section>`,
  `<section data-view="lights"><p id="level">{{ light.kitchen.brightness }}</p><button id="desk" data-entity="light.desk">Desk</button></section>`,
  `<section data-view="lights home"><p id="both">Both</p></section>`,
];

// A page whose idle time comes only when a test gives it, and which notes what the runtime tells its scripts.
function watched(told) {
  return (window) => {
    told.idle = [];
    told.batches = [];
    told.views = [];
    window.requestIdleCallback = (callback) => told.idle.push(callback);
    window.addEventListener("malu-modules", (event) => told.batches.push(Array.from(event.detail.modules, (section) => section.id)));
    window.addEventListener("malu-view", (event) => told.views.push({ ...event.detail, level: window.document.querySelector("#level")?.textContent }));
  };
}

test("the modules of the view in sight go into the page at once, the others when the page is idle, each batch announced", async () => {
  const told = {};
  const page = await dashboard(modules, { states: { "light.kitchen": light("on", 100), "light.desk": desk }, stub: watched(told) });
  const html = page.document.documentElement;
  assert.equal(html.dataset.view, "home");
  assert.ok(html.classList.contains("at-start"));
  assert.equal(page.$("#home").textContent, "on");
  assert.ok(page.$("#both"));
  assert.equal(page.$("#level"), null, "a module of another view is not in the page yet");
  assert.ok(page.$("#module-m2").hidden);
  assert.deepEqual(page.needed().sort(), ["light.desk", "light.kitchen"], "the page asks for the entities of all its modules at once");
  assert.deepEqual(told.batches, [["module-m0", "module-m1", "module-m3"]]);
  assert.ok(page.$("#in-lights").hidden);
  assert.equal(page.$("#to-home").getAttribute("aria-current"), "page");
  assert.equal(page.$("#to-lights").getAttribute("aria-current"), null);

  told.idle.shift()({ didTimeout: false, timeRemaining: () => 50 });
  assert.deepEqual(told.batches.at(-1), ["module-m2"]);
  assert.equal(page.$("#level").textContent, "100", "bound as it goes in");
  assert.equal(page.$("#desk").getAttribute("data-state"), "off", "and hooked before it is announced");
  assert.ok(page.$("#module-m2").hidden, "it waits hidden for its view");
  assert.deepEqual(told.idle, [], "the page is whole");
  assert.deepEqual(told.views, [], "no view changed");
});

test("opening a view puts its modules in at once and then tells scripts the view and the one before", async () => {
  const told = {};
  const page = await dashboard(modules, { states: { "light.kitchen": light("on", 100), "light.desk": desk }, stub: watched(told) });
  const { window } = page;
  const html = page.document.documentElement;
  let transitions = 0;
  const transition = page.document.startViewTransition;
  page.document.startViewTransition = (update) => {
    transitions += 1;
    return transition(update);
  };

  window.location.hash = "#lights";
  await settle();
  assert.deepEqual(told.views, [{ view: "lights", previous: "home", level: "100" }], "the view's modules are in and bound when it is told");
  assert.deepEqual(told.batches.at(-1), ["module-m2"]);
  assert.equal(transitions, 1, "the switch runs inside a view transition");
  assert.equal(html.dataset.view, "lights");
  assert.ok(!html.classList.contains("at-start"));
  assert.deepEqual(["#module-m1", "#module-m2", "#module-m3"].map((id) => page.$(id).hidden), [true, false, false]);
  assert.ok(!page.$("#in-lights").hidden);
  assert.equal(page.$("#to-lights").getAttribute("aria-current"), "page");
  assert.equal(page.$("#to-home").getAttribute("aria-current"), null);
  assert.equal(page.sent.filter((message) => message.t === "view").at(-1).away, true);

  window.location.hash = "#nowhere";
  await settle();
  assert.equal(told.views.at(-1).view, "home", "an unknown name leads to the first view");
  assert.ok(html.classList.contains("at-start"));
  window.location.hash = "#";
  await settle();
  assert.equal(told.views.length, 2, "the view in sight is told once");

  native(page, { t: "editing", on: true });
  window.location.hash = "#lights";
  await settle();
  assert.equal(transitions, 2, "while the dashboard is edited, the view switches without a transition");
  assert.equal(told.views.at(-1).view, "lights");
  assert.deepEqual(told.idle.length, 1, "the idle insertion has nothing left to do");
});

test("a page opened at a view shows it at once, and tells no change of view", async () => {
  const told = {};
  const page = await dashboard(modules, {
    states: { "light.kitchen": light("on", 100), "light.desk": desk },
    stub(window) {
      window.history.replaceState(null, "", "#lights");
      watched(told)(window);
    },
  });
  const html = page.document.documentElement;
  assert.equal(html.dataset.view, "lights");
  assert.equal(page.$("#level").textContent, "100");
  assert.equal(page.$("#home"), null);
  assert.equal(page.sent.find((message) => message.t === "ready").away, true);
  assert.deepEqual(told.views, []);
});

const shown = (page) => Array.from(page.document.querySelectorAll("[data-module]")).filter((section) => !section.hidden).map((section) => section.id);

test("a card's preview shows the card alone, in its view as if the dashboard went there, whatever view comes next", async () => {
  const told = {};
  const page = await dashboard(modules, { states: { "light.kitchen": light("on", 100), "light.desk": desk }, stub: watched(told), focus: 2 });
  const html = page.document.documentElement;
  assert.equal(page.window.location.hash, "#lights");
  assert.equal(html.dataset.view, "lights");
  assert.ok(!html.classList.contains("at-start"));
  assert.equal(page.$("#level").textContent, "100");
  assert.ok(!page.$("#in-lights").hidden, "the other cards are in the page with the marks of the view");
  assert.deepEqual(shown(page), ["module-m2"]);
  assert.equal(page.sent.find((message) => message.t === "ready").away, true);
  assert.deepEqual(told.views, []);

  native(page, { t: "back" });
  await settle();
  assert.equal(html.dataset.view, "home");
  assert.deepEqual(shown(page), ["module-m2"]);
});

test("the preview of a card of the start view or of every view opens at the start, as the dashboard does", async () => {
  for (const focus of [0, 1]) {
    const page = await dashboard(modules, { states: { "light.kitchen": light("on", 100) }, focus });
    assert.equal(page.window.location.hash, "");
    assert.equal(page.document.documentElement.dataset.view, "home");
    assert.deepEqual(shown(page), [`module-m${focus}`]);
  }
});

test("the page starts with the view of the link to #, wherever its card lies, and that view counts as the start under its name too", async () => {
  const menu = `<nav><a href="#music" data-view-link="music">Music</a></nav>`;
  const start = `<section data-view="music lights"><a href="#" data-view-link="home">Back</a></section>`;
  for (const cards of [[menu, start], [start, menu]]) {
    const page = await dashboard([...cards, `<section data-view="home">Home</section>`]);
    const html = page.document.documentElement;
    const away = () => page.sent.filter((message) => message.t === "view").at(-1).away;
    assert.equal(html.dataset.view, "home");
    assert.equal(page.window.ha.startView(), "home");
    page.window.location.hash = "#music";
    await settle();
    assert.ok(!html.classList.contains("at-start") && away());
    page.window.location.hash = "#home";
    await settle();
    assert.ok(html.classList.contains("at-start") && !away(), "back has nothing to return from");
  }
});

test("a view that only its card names opens as well", async () => {
  const page = await dashboard([`<a href="#home" data-view-link="home">Home</a>`, `<section data-view="info"><p id="info">Info</p></section>`]);
  assert.equal(page.window.ha.startView(), "home");
  page.window.location.hash = "#info";
  await settle();
  assert.equal(page.document.documentElement.dataset.view, "info");
  assert.ok(page.$("#info") && !page.$("#module-m1").hidden);
});

test("a page without views shows all its modules and counts as at its start", async () => {
  const page = await dashboard([`<p id="one">One</p>`, `<section><p id="two">Two</p></section>`]);
  const html = page.document.documentElement;
  assert.equal(html.dataset.view, undefined);
  assert.ok(html.classList.contains("at-start"));
  assert.ok(page.$("#one") && page.$("#two") && !page.$("#module-m1").hidden);
});

test("cards that the app moves, renames or takes away do so in the page as it stands", async () => {
  const told = {};
  const page = await dashboard(modules, { states: { "light.kitchen": light("on", 100), "light.desk": desk }, stub: watched(told) });
  const both = page.$("#both");
  const lie = () => Array.from(page.document.querySelectorAll("main > *"), (section) => [section.id, section.dataset.module]);
  native(page, { t: "cards", cards: [["m3", "Both"], ["m0", "Menu"], ["m2", "Module 2"], ["m9", "New"]] });
  assert.deepEqual(lie(), [["module-m3", "Both"], ["module-m0", "Menu"], ["module-m2", "Module 2"]], "a card the page does not have waits for a load");
  assert.equal(page.$("#both"), both, "what stays is not built anew");
  assert.deepEqual(told.batches.at(-1), [], "scripts hear that the cards changed, and that none is new");

  page.window.location.hash = "#lights";
  await settle();
  assert.equal(page.$("#level").textContent, "100", "a card still to come has kept its place");
  native(page, { t: "cards", cards: [["m3", "Both"]] });
  assert.deepEqual(lie(), [["module-m3", "Both"]]);
  assert.equal(page.document.documentElement.dataset.view, "lights", "its view stays while a card names it");
  page.push({ changed: { "light.kitchen": light("off", 0) } });
  assert.equal(page.window.ha.state("light.kitchen"), "off");
  assert.deepEqual(page.sent.filter((message) => message.t === "error"), []);
});

test("the app's back key returns to the start, unless the page takes it itself", async () => {
  const page = await dashboard([`<a href="#lights" data-view-link="lights">Lights</a>`]);
  page.window.location.hash = "#lights";
  await settle();
  native(page, { t: "back" });
  await settle();
  assert.equal(page.window.location.hash, "");

  page.window.location.hash = "#lights";
  await settle();
  page.window.addEventListener("malu-back", (event) => event.preventDefault());
  native(page, { t: "back" });
  await settle();
  assert.equal(page.window.location.hash, "#lights");
});
