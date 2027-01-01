import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, entity, malu, styles } from "../malu.mjs";
import { dashboard, finger } from "./page.mjs";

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
  const lamp = (brightness) => (entity("light.hall", "on", { brightness }));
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

test("a device out of reach leaves no gap, with its title and its module, and is there while the dashboard is edited and as a new card", async () => {
  const card = (id) => `<section><div class="section-head"><h2>${id}</h2></div><div class="grid"><button class="tile" data-entity="${id}"></button></div></section>`;
  const ids = ["light.desk", "fan.attic", "light.hall"];
  const states = Object.fromEntries(ids.map((id) => [id, entity(id, "on")]));
  states["fan.attic"] = { ...entity("fan.attic", "unavailable"), last_changed: "2026-01-01T00:00:00Z" };
  const opened = (options) => dashboard(ids.map(card), { states, styles, parts: SCRIPTS.map(malu), ...options });
  const boxes = (board) => board.page.evaluate(() => Array.from(document.querySelectorAll("[data-module]"), (module) => {
    const { top, height } = module.getBoundingClientRect();
    return { top, height };
  }));
  const [board, preview] = await Promise.all([opened(), opened({ shows: 1 })]);
  const [first, away, next] = await boxes(board);
  assert.equal(away.height, 0);
  const shown = await boxes(preview);
  assert.equal(shown[1].height, first.height, "a new card shows whatever its device does");
  assert.equal(next.top - first.top, shown[1].top - shown[0].top, "the next one stands where it would without it");
  await board.native({ t: "editing", on: true });
  assert.ok((await boxes(board))[1].height > 0, "what is edited is all there");
  await board.native({ t: "editing", on: false });
  await board.frames(2);
  assert.equal((await boxes(board))[1].height, 0);
});

test("going back twice in a hurry skips the first way there, which is no error", async () => {
  const lamp = (id) => (entity(id, "on", { friendly_name: id, brightness: 100, supported_color_modes: ["brightness"] }));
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

test("the drawing of a room keeps its openings apart and its words clear of each other and within the card, and its height as they come", async () => {
  const [MINUTE, HOUR] = [6e4, 36e5];
  const now = Date.now();
  const past = (steps) => steps.map(([s, ago]) => ({ s, lu: (now - ago) / 1000 }));
  // A window that somebody opens and closes all the time, just now as well, in a room that cools and warms up again.
  const ways = [23.9, 23.8, 9, 8.9, 8.8, 8.7, 8.65, 8.6, 4, 3.9, 0.2, 0.1].map((ago) => ago * HOUR);
  const pasts = {
    "binary_sensor.den": past([["off", 24 * HOUR], ...ways.flatMap((ago) => [["on", ago], ["off", ago - 2 * MINUTE]]), ["on", MINUTE]]),
    "sensor.den": past(Array.from({ length: 97 }, (_, i) => [(20 + 1.5 * Math.sin(i / 9)).toFixed(1), (24 - i / 4) * HOUR])),
    "climate.den": past([["idle", 24 * HOUR], ["heating", 6 * HOUR], ["idle", 5.99 * HOUR], ["heating", 2 * HOUR]]),
  };
  const states = {
    "binary_sensor.den": { ...entity("binary_sensor.den", "on", { friendly_name: "Window", device_class: "window" }), last_changed: new Date(now - MINUTE).toISOString() },
    "sensor.den": entity("sensor.den", "19.1", { device_class: "temperature", unit_of_measurement: "°C" }),
    "climate.den": entity("climate.den", "heat", { friendly_name: "Den", hvac_action: "heating", hvac_modes: ["heat", "off"], current_temperature: 19.1, temperature: 21 }),
  };
  const info = `<section class="info" data-view="info"><header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div></section>`;
  for (const ids of [["climate.den", "sensor.den", "binary_sensor.den"], ["binary_sensor.den", "sensor.den"]]) {
    const board = await dashboard([`<a href="#" data-view-link="home">Home</a>`, info], { states, styles, parts: SCRIPTS.map(malu) });
    await board.page.evaluate((ids) => {
      sessionStorage.setItem("malu.info", JSON.stringify({ from: "", ids }));
      location.hash = "info";
    }, ids);
    await board.page.waitForFunction((count) => window.maluNative.sent.filter(({ what }) => what === "history").length === count, ids.length);
    const height = () => board.page.evaluate(() => document.querySelector(".room-chart").offsetHeight);
    const before = await height();
    for (const { id, ids: [each] } of (await board.told("read")).filter(({ what }) => what === "history")) await board.native({ t: "result", id, ok: true, response: { [each]: pasts[each] } });
    await board.page.waitForFunction(() => document.querySelector(".room-chart .said > p").textContent.trim());
    if (ids.length === 3) assert.equal(await height(), before, "a heater's drawing is as tall before its past comes");

    for (const width of [320, 412]) {
      await board.page.setViewportSize({ width, height: 800 });
      await board.frames(3);
      const { strokes, words, inner, line } = await board.page.evaluate(() => {
        const box = (element) => (({ left, right, top, bottom }) => ({ left, right, top, bottom }))(element.getBoundingClientRect());
        const said = (element) => {
          const range = document.createRange();
          range.selectNodeContents(element);
          return { ...box(range), text: element.textContent };
        };
        const chart = document.querySelector(".room-chart");
        const [frame, inset] = [box(chart), parseFloat(getComputedStyle(chart).paddingLeft)];
        return {
          strokes: [...chart.querySelectorAll(".openings i, .strokes > button")].map(box),
          words: [...chart.querySelectorAll(".label, .hours > span, .head > :not(.scrub), .said > p")].filter((each) => each.textContent.trim() && !each.classList.contains("covered")).map(said),
          inner: { left: frame.left + inset, right: frame.right - inset, top: frame.top + inset, bottom: frame.bottom - inset },
          line: box(chart.querySelector(".course path")),
        };
      });
      const where = `${ids[0]} at ${width}`;
      assert.equal(strokes.length, ways.length + 1, where);
      strokes.slice(1).forEach((stroke, i) => assert.ok(stroke.left - strokes[i].right > 3.9, `${where}: ${stroke.left - strokes[i].right} between two openings`));
      const within = ({ left, right, top, bottom }) => left > inner.left - 0.6 && right < inner.right + 0.6 && top > inner.top - 0.6 && bottom < inner.bottom + 0.6;
      for (const each of [...strokes, ...words]) assert.ok(within(each), `${where}: ${JSON.stringify(each)} leaves ${JSON.stringify(inner)}`);
      assert.ok(Math.abs(line.left - inner.left) < 1 && Math.abs(line.right - inner.right) < 1, `${where}: the line runs from ${line.left} to ${line.right} within ${JSON.stringify(inner)}`);
      words.forEach((one, i) => words.slice(i + 1).forEach((other) => {
        const over = Math.min(one.right, other.right) - Math.max(one.left, other.left) > 0.5 && Math.min(one.bottom, other.bottom) - Math.max(one.top, other.top) > 0.5;
        assert.ok(!over, `${where}: "${one.text}" lies over "${other.text}"`);
      }));
    }

    await board.page.evaluate(() => document.querySelector(".room-chart .course").scrollIntoView({ block: "center", behavior: "instant" }));
    await board.frames(3);
    const { x, y, width, height: tall } = await board.page.locator(".room-chart .course").boundingBox();
    if (ids.length === 3) {
      const touch = await finger(board.page);
      await touch.down(x + 10, y + tall / 2);
      await touch.move(x + width / 2, y + tall / 2);
      const [value, at] = await board.page.evaluate(() => [".at-value", ".at-time"].map((part) => document.querySelector(`.room-chart.scrubbing ${part}`)?.textContent));
      assert.match(`${value} ${at}`, /^\d\d(\.\d)?° .*\d\d:\d\d/, "a finger on it reads the temperature and the time");
      await touch.up();
    } else {
      const presses = (at) => board.page.waitForFunction((at) => [...document.querySelectorAll(".strokes > button")]
        .findIndex((stroke) => stroke.getAttribute("aria-pressed") === "true") === at, at, { timeout: 3000 });
      const near = await board.page.evaluate(() => document.querySelectorAll(".strokes > button")[8].getBoundingClientRect().toJSON());
      // A tap beside a stroke picks it, and one elsewhere lets go of it.
      await board.tap(near.left - 8, near.bottom + 6);
      await presses(8);
      await board.tap(x + width / 5, y + tall - 4);
      await presses(-1);
    }
    assert.deepEqual(await board.told("error"), []);
  }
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
