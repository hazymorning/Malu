import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { native, style } from "./page.mjs";
import { INFO, NOW, board, showInfo } from "./parts.mjs";

const minute = 60000;
const since = (minutes) => ({ last_changed: new Date(NOW - minutes * minute).toISOString() });
const out = (id, minutes = 5, attributes = {}) => ({ ...entity(id, "unavailable", attributes), ...since(minutes) });
const on = (id, attributes = {}) => ({ ...entity(id, "on", attributes), ...since(0) });
const tile = (id, more = "") => `<button class="tile" data-entity="${id}" data-action="homeassistant.toggle"${more}><span class="text"><span class="name">${id}</span>
  <span class="status"><span data-show="${id}"></span></span></span></button>`;
const states = (...entities) => Object.fromEntries(entities.map((each) => [each.entity_id, each]));
const gone = (page) => [...page.document.querySelectorAll("[data-gone]")].map((element) => element.id || element.dataset.entity || element.className || element.localName);

test("a device out of reach gives way after two minutes, with all that held only it, and is there again at once", async (t) => {
  const page = await board(t, [
    `<section id="lamps"><div class="section-head"><h2>Lamps</h2></div><div class="grid">${tile("light.desk")}${tile("light.hall")}</div></section>`,
    `<section id="air"><div class="section-head"><h2>Air</h2></div><div class="grid">${tile("fan.attic")}</div><p class="hint">Since spring</p></section>`,
  ], { states: states(on("light.desk"), on("light.hall"), on("fan.attic")) });
  assert.deepEqual(gone(page), []);

  page.push({ changed: states({ ...entity("fan.attic", "unavailable"), ...since(0) }) });
  await page.tick(110000, 1000);
  assert.deepEqual(gone(page), [], "one that drops out for a moment stays where it is");
  await page.tick(40000, 1000);
  assert.ok(page.$("[data-entity='fan.attic']").hasAttribute("data-gone"), "without a report, as the clock goes on");
  assert.ok(page.$("#module-m1").hasAttribute("data-gone"), "and the module goes as nothing is left in it");
  assert.ok(!page.$("#module-m0").hasAttribute("data-gone"));

  // As Home Assistant starts again, nothing is known of it, and then it has only just become unavailable.
  for (const state of ["unknown", "unavailable"]) {
    page.push({ changed: states({ ...entity("fan.attic", state), ...since(-3) }) });
    await page.tick(40);
    assert.equal(page.$("#module-m1").hasAttribute("data-gone"), state === "unavailable", state);
  }
  page.push({ changed: states(on("fan.attic")) });
  await page.tick(40);
  assert.deepEqual(gone(page), [], "back, it shows with its title");
  assert.deepEqual(page.errors(), []);
});

test("a title goes with the last card under it, and so do a fold, a block and a row of keys; what else is there stays", async (t) => {
  const row = (id) => `<div class="level-row"><button class="step-key" data-step="-1"></button>${tile(id, ' data-drag="volume"')}<button class="step-key" data-step="1"></button></div>`;
  const page = await board(t, [
    `<section><div class="section-head"><h2 id="first">Rooms</h2></div>
      <h3 id="up">Upstairs</h3><div class="grid">${tile("fan.attic")}</div>
      <h3 id="down">Downstairs</h3><div class="grid">${tile("light.hall")}</div></section>`,
    `<section><div class="grid">${tile("light.desk")}</div><details class="more" id="fold"><summary>More</summary><div class="grid">${tile("fan.attic")}</div></details></section>`,
    `<section><div class="grid">${row("media_player.den")}${row("media_player.hall")}</div></section>`,
    `<section><p id="words">In summer a fan runs here.</p><div class="grid">${tile("fan.attic")}</div></section>`,
  ], { states: states(out("fan.attic"), on("light.hall"), on("light.desk"), out("media_player.den"), on("media_player.hall", { volume_level: 0.3 })) });
  const has = (selector) => page.$(selector).hasAttribute("data-gone");
  assert.deepEqual([has("#up"), has("#down")], [true, false], "a title over nothing but it");
  assert.ok(!page.$("#first").closest(".section-head").hasAttribute("data-gone"), "but not one over others as well");
  assert.ok(has("#fold"));
  const rows = [...page.document.querySelectorAll(".level-row")];
  assert.deepEqual(rows.map((each) => each.hasAttribute("data-gone")), [true, false], "a volume goes with its keys");
  assert.ok(!has("#module-m3"), "a module with words of its own keeps them");
  assert.deepEqual([...page.document.querySelectorAll("[data-module]")].map((module) => module.hasAttribute("data-gone")), [false, false, false, false]);
});

test("a card whose tap does something else stays, and so does one the user looks at, edits or tries out", async (t) => {
  const modules = [INFO,
    `<div class="grid">${tile("sensor.desktop").replace("homeassistant.toggle", "script.wake")}</div>`,
    `<div class="grid">${tile("fan.attic")}</div>`];
  const fans = states(out("fan.attic", 5, { friendly_name: "Attic" }), out("sensor.desktop"));
  const page = await board(t, modules, { states: fans });
  assert.deepEqual(gone(page).filter((each) => each.includes(".")), ["fan.attic"], "a computer that is off can be woken");
  await showInfo(page, ["fan.attic"]);
  const card = page.$(".info-body [data-entity='fan.attic']");
  assert.ok(card && !card.closest("[data-gone]"), "its own view shows it, and that it is out of reach");

  const preview = await board(t, modules, { states: fans, shows: 2 });
  assert.ok(preview.$("#module-m2").classList.contains("malu-new"), "a new card shows before it is kept");
  assert.ok(!preview.$("#module-m1").classList.contains("malu-new"));
});

test("in a line of values one out of reach takes its point along, and the last one says what it is", async (t) => {
  const line = (...sources) => `<p class="line">${sources.map((source) => `<span data-show="${source}"></span>`).join(" · ")}</p>`;
  const page = await board(t, [line("sensor.a", "sensor.b", "sensor.c") + line("sensor.b", "sensor.c") + `<p class="line">Now <span data-show="sensor.b"></span></p>`],
    { states: states(...["a", "b", "c"].map((id, i) => entity(`sensor.${id}`, String(i + 1)))) });
  const said = () => [...page.document.querySelectorAll(".line")].map((element) => [...element.childNodes]
    .filter((node) => !node.hasAttribute?.("data-gone")).map((node) => node.textContent).join(""));
  const reach = async (...changed) => {
    page.push({ changed: states(...changed) });
    await page.tick(40);
    return said();
  };
  assert.deepEqual(said(), ["1 · 2 · 3", "2 · 3", "Now 2"]);
  assert.deepEqual(await reach(out("sensor.b")), ["1 · 3", "3", "Now Offline"]);
  assert.deepEqual(await reach(out("sensor.a")), ["3", "3", "Now Offline"]);
  assert.deepEqual(await reach(out("sensor.c")), ["Offline", "Offline", "Now Offline"]);
  assert.deepEqual(await reach(entity("sensor.b", "5")), ["5", "5", "Now 5"]);
  assert.deepEqual(await reach(entity("sensor.a", "4"), entity("sensor.c", "6")), ["4 · 5 · 6", "5 · 6", "Now 5"]);
});

test("a favorite out of reach gives its place to the next, and the sheet says why it does not show", async (t) => {
  const ids = [..."abcdefgh"].map((name) => `light.${name}`);
  const page = await board(t, [`<a href="#" data-view-link="start"></a><a href="#favorites" data-view-link="favorites"></a>
    <section data-view="start favorites"><p data-fav-count></p><button id="edit" popovertarget="sheet"></button>
    <div class="grid" data-favorites="${ids.join(" ")}"><template>${ids.map((id) => tile(id, ` data-fav="${id}" data-where="Hall"`)).join("")}</template></div>
    <div class="sheet" id="sheet" popover><div class="grid"></div></div></section>`],
  { states: states(...ids.map((id) => (id === "light.b" ? out(id) : on(id)))) });
  const shown = () => [...page.document.querySelectorAll("[data-favorites] > [data-fav]")].map((each) => each.dataset.fav.at(-1)).join("");
  assert.equal(shown(), "acdefg", "the start page is full all the same");
  assert.ok(!page.needed().includes("light.h"), "and asks the app for no other");

  page.$("#edit").click();
  await page.tick(20);
  const rows = [...page.document.querySelectorAll("#sheet .grid > *")].filter((each) => !each.hidden);
  assert.deepEqual(rows.map((row) => row.dataset.choice?.at(-1) ?? row.textContent), ["On the start page", ..."abcdefg", "Only in favorites", "h"]);
  assert.deepEqual(rows.slice(1, 4).map((row) => row.querySelector(".status").textContent), ["Hall", "Hall · Offline", "Hall"]);

  page.window.location.hash = "#favorites";
  await page.tick(40);
  assert.equal(shown(), "acdefgh");
  assert.equal(page.$("[data-fav-count]").textContent, "7 favorites · 7 on");
  page.push({ changed: states(on("light.b")) });
  await page.tick(40);
  assert.equal(shown(), "abcdefgh", "back in its place");
  assert.equal(page.$("[data-fav-count]").textContent, "8 favorites · 8 on");
  assert.deepEqual(page.errors(), []);
});
