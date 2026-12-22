import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const styles = ["style-basics.css", "style-parts.css", "style-views.css", "style-music.css"].map(malu).join("\n");

// The most elements whose style the engine looks up anew at once, while act runs on a page at rest and it shows what it did.
async function restyled(board, act) {
  await board.page.waitForFunction(() => !document.getAnimations().length);
  const cdp = await board.page.context().newCDPSession(board.page);
  const events = [];
  cdp.on("Tracing.dataCollected", ({ value }) => events.push(...value));
  await cdp.send("Tracing.start", { transferMode: "ReportEvents", traceConfig: { includedCategories: ["devtools.timeline"] } });
  await act();
  await board.frames(3);
  const complete = new Promise((resolve) => cdp.once("Tracing.tracingComplete", resolve));
  await cdp.send("Tracing.end");
  await complete;
  return Math.max(0, ...events.filter(({ name }) => name === "UpdateLayoutTree").map(({ args }) => args.elementCount ?? 0));
}

test("a new value has the engine look up the style of its own element, not of the page, and a count that stays none", async () => {
  const sensor = (state) => ({ entity_id: "sensor.hall", state, attributes: { unit_of_measurement: "°C" } });
  const lamp = (brightness) => ({ entity_id: "light.hall", state: "on", attributes: { brightness } });
  const tile = `<button class="tile life"><svg class="icon"></svg><span class="text"><span class="name">Tile</span><span class="status">Status</span></span></button>`;
  const board = await dashboard([
    `<div class="grid"><div class="tile"><span class="status"><span id="value" data-show="sensor.hall temp"></span></span></div>${tile.repeat(60)}</div>
      <nav class="menu-bar"><a href="#lights" aria-label="Lights"><span class="badge" id="count" data-count="light.hall"></span></a></nav>`,
  ], { states: { "sensor.hall": sensor("20"), "light.hall": lamp(100) }, styles, parts: SCRIPTS.map(malu) });
  const change = (entity) => restyled(board, () => board.native({ t: "states", changed: { [entity.entity_id]: entity } }));
  assert.deepEqual([await board.page.textContent("#value"), await board.page.textContent("#count")], ["20°", "1"]);

  const value = await change(sensor("21"));
  assert.equal(await board.page.textContent("#value"), "21°");
  assert.ok(value <= 1, `${value} elements were styled anew for a value`);
  const count = await change(lamp(180));
  assert.ok(count <= 1, `${count} elements were styled anew for a lamp that only got brighter, whose count says the same`);
});

test("going back twice in a hurry skips the first way there, which is no error", async () => {
  const lamp = (id) => ({ entity_id: id, state: "on", attributes: { friendly_name: id, brightness: 100, supported_color_modes: ["brightness"] } });
  const ids = ["light.a", "light.b", "light.c"];
  const board = await dashboard([
    `<a href="#" data-view-link="home">Home</a>`,
    `<section class="info" data-view="info"><header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div></section>`,
  ], { states: Object.fromEntries(ids.map((id) => [id, lamp(id)])), styles, parts: SCRIPTS.map(malu) });
  await board.page.evaluate((stack) => {
    sessionStorage.setItem("malu.info", JSON.stringify({ from: "", ids: stack[2], stack: stack.slice(0, 2) }));
    location.hash = "info";
  }, ids.map((id) => [id]));
  await board.page.waitForFunction(() => document.querySelector(".info-name").textContent === "light.c" && !document.getAnimations().length);
  await board.native({ t: "back" });
  await board.native({ t: "back" });
  await board.page.waitForFunction(() => document.querySelector(".info-name").textContent === "light.a" && !document.getAnimations().length);
  assert.deepEqual(await board.told("error"), []);
});

test("no text of the dashboard can be selected but in a field, and where a style of one's own allows it", async () => {
  const board = await dashboard([`<p id="calm">Living room</p>`, `<p id="open" style="user-select: text">Living room</p>`, `<input value="Living room">`],
    { styles, parts: SCRIPTS.map(malu), touch: false });
  const { mouse } = board.page;
  const selected = async (selector) => {
    const { x, y, width, height } = await board.page.locator(selector).boundingBox();
    await mouse.move(x + 1, y + height / 2);
    await mouse.down();
    await mouse.move(x + width - 1, y + height / 2, { steps: 4 });
    await mouse.up();
    return board.page.evaluate(() => getSelection().toString());
  };
  assert.deepEqual([await selected("#calm"), await selected("#open"), await selected("input")], ["", "Living room", "Living room"]);
});
