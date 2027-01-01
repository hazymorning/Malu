import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { dashboard, light, native, plain, respond, settle } from "./page.mjs";

const refuse = (page, id, code, error) => native(page, { t: "result", id, ok: false, code, error });

test("an action aimed at another entity than its element's switches that one, however the parameters name it", async () => {
  const card = (id, params) => `<button id="${id}" data-entity="light.kitchen" data-action="light.toggle" data-params='${params}'>Hall</button>`;
  const page = await dashboard(
    [card("data", `{"entity_id": "light.hall"}`), card("target", `{"target": {"entity_id": "light.hall"}, "transition": 2}`),
      card("gone", `{"target": {"entity_id": "light.porch"}}`), `<i id="hall" data-entity="light.hall"></i>`],
    { states: { "light.kitchen": light("on", 255), "light.hall": light("off", 0), "light.porch": light("unavailable") } },
  );
  const shown = () => [page.$("#data").dataset.state, page.$("#hall").dataset.state];
  page.$("#data").click();
  assert.deepEqual(shown(), ["on", "on"], "the hall goes on and the kitchen stays as it is");
  page.$("#target").click();
  assert.deepEqual(shown(), ["on", "off"]);
  page.window.ha.call("light.turn_on", { target: { entity_id: "light.hall" } });
  assert.deepEqual(shown(), ["on", "on"], "a script may name it in the data as well");
  assert.deepEqual(page.calls().map(({ data, target }) => [data, target]), [
    [{ entity_id: "light.hall" }, null], [{ transition: 2 }, { entity_id: "light.hall" }], [{}, { entity_id: "light.hall" }],
  ]);

  page.$("#gone").click();
  assert.deepEqual(page.problems().map(({ code, detail }) => [code, detail]), [["unavailable", "light.porch"]]);
  page.window.ha.call("notify.chat", { message: "Hello", target: ["Sam"] });
  assert.deepEqual(page.calls().at(-1).data, { message: "Hello", target: ["Sam"] }, "a target that is no entity's is data");
  assert.equal(page.calls().at(-1).target, null);
});

test("a tap calls the action for data-entity with data-params", async () => {
  const page = await dashboard(
    [`<button id="toggle" data-entity="light.kitchen" data-action="light.toggle" data-params='{"transition": 2}'>Toggle</button>`],
    { states: { "light.kitchen": light("off", null) } },
  );
  page.$("#toggle").click();
  assert.deepEqual(page.calls(), [
    { t: "call", id: 1, action: "light.toggle", data: { transition: 2 }, target: { entity_id: "light.kitchen" }, load: 1 },
  ]);
  assert.ok(page.$("#toggle").hasAttribute("data-pending"), "feedback before the server answers");
  assert.equal(page.$("#toggle").getAttribute("data-state"), "on", "the expected state shows at once");
  assert.ok(page.$("#toggle").hasAttribute("data-active"));
});

test("Enter and the space bar tap what is no button of its own, a room in a drawn floor plan too", async () => {
  const action = `data-entity="light.kitchen" data-action="light.toggle"`;
  const page = await dashboard(
    [`<div id="tile" ${action}></div><svg><g id="room" ${action}></g></svg><button id="button" ${action}></button>`],
    { states: { "light.kitchen": light("on", 100) } },
  );
  const press = (selector, key) =>
    page.$(selector).dispatchEvent(new page.window.KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }));
  assert.deepEqual(["#tile", "#room", "#button"].map((id) => page.$(id).getAttribute("tabindex")), ["0", "0", null]);
  assert.equal(press("#tile", "Enter"), false, "the space bar would scroll the page as well");
  press("#room", " ");
  assert.deepEqual(page.calls().map(({ action, target }) => [action, target.entity_id]), Array(2).fill(["light.toggle", "light.kitchen"]));
  press("#tile", "a");
  press("#button", "Enter");
  assert.equal(page.calls().length, 2, "the browser itself taps a button");
});

test("$value stands for the current value of an input element", async () => {
  const page = await dashboard(
    [
      `<input id="slider" type="range" min="0" max="255" value="{{ light.kitchen.brightness }}"
              data-entity="light.kitchen" data-action="light.turn_on" data-params='{"brightness": $value}'>`,
      `<select id="mode" data-entity="input_select.mode" data-action="input_select.select_option"
               data-params='{"option": $value}'><option>Day</option><option>Movie</option></select>`,
      `<input id="switch" type="checkbox" data-entity="input_boolean.guest" data-action="input_boolean.turn_on"
              data-params='{"wanted": $value, "note": "now $value"}'>`,
    ],
    {
      states: {
        "light.kitchen": light("on", 100),
        "input_select.mode": entity("input_select.mode", "Day"),
        "input_boolean.guest": entity("input_boolean.guest", "off"),
      },
    },
  );
  const { window } = page;
  assert.equal(page.$("#slider").value, "100", "the slider shows the current brightness");
  page.$("#slider").value = "200";
  page.$("#slider").dispatchEvent(new window.Event("change", { bubbles: true }));
  page.$("#mode").value = "Movie";
  page.$("#mode").dispatchEvent(new window.Event("change", { bubbles: true }));
  page.$("#switch").checked = true;
  page.$("#switch").dispatchEvent(new window.Event("change", { bubbles: true }));

  const calls = page.calls();
  assert.deepEqual(calls.map((call) => call.data), [
    { brightness: 200 },
    { option: "Movie" },
    { wanted: true, note: "now true" },
  ]);
  assert.deepEqual(calls.map((call) => call.target), [
    { entity_id: "light.kitchen" },
    { entity_id: "input_select.mode" },
    { entity_id: "input_boolean.guest" },
  ]);
});

test("broken data-params are refused visibly and nothing is called", async () => {
  const page = await dashboard(
    [
      `<button id="json" data-entity="light.kitchen" data-action="light.turn_on" data-params='{brightness: 10}'>On</button>`,
      `<button id="list" data-entity="light.kitchen" data-action="light.turn_on" data-params='[10]'>On</button>`,
      `<span id="value" data-entity="light.kitchen" data-action="light.turn_on" data-params='{"brightness": $value}'>On</span>`,
    ],
    { states: { "light.kitchen": light("off", null) } },
  );
  for (const id of ["#json", "#list", "#value"]) page.$(id).click();
  assert.equal(page.calls().length, 0);
  assert.deepEqual(page.problems().map((problem) => [problem.code, problem.detail]), [
    ["params_json", "light.turn_on"],
    ["params_object", "light.turn_on"],
    ["params_value", "light.turn_on"],
  ]);
  assert.equal(page.$("#json").getAttribute("data-error"), "params_json");
});

test("an unknown entity is marked where it is used and cannot be switched", async () => {
  const page = await dashboard(
    [
      `<p id="text">{{ sensor.ghost }} / {{ sensor.ghost.unit_of_measurement }}</p>`,
      `<button id="ghost" data-entity="switch.ghost" data-action="switch.toggle" title="{{ switch.ghost }}">Ghost</button>`,
      `<p id="malformed">{{ sensor.temp_ }}</p><button id="upper" data-entity="Switch.Hall" data-action="switch.toggle">Hall</button>`,
    ],
    { missing: ["sensor.ghost", "switch.ghost"] },
  );
  assert.equal(page.$("#text").textContent, "⚠ sensor.ghost / ⚠ sensor.ghost.unit_of_measurement");
  assert.equal(page.$("#ghost").getAttribute("title"), "⚠ switch.ghost");
  assert.equal(page.$("#ghost").getAttribute("data-state"), "missing");
  page.$("#ghost").click();
  assert.equal(page.calls().length, 0);
  assert.deepEqual(page.problems().map((problem) => [problem.code, problem.detail]), [["entity", "switch.ghost"]]);

  assert.equal(page.$("#malformed").textContent, "⚠ sensor.temp_");
  assert.equal(page.$("#upper").getAttribute("data-state"), "missing");
  assert.deepEqual(page.needed().sort(), ["sensor.ghost", "switch.ghost"]);
});

test("a script stops a tap with preventDefault and acts on it later with ha.act, exactly as the tap would", async () => {
  const page = await dashboard(
    [`<a id="lamp" href="#" data-entity="light.kitchen" data-action="light.turn_on" data-params='{"brightness_pct": 40}'>Lamp</a>`],
    { states: { "light.kitchen": light("off", null) } },
  );
  const { window } = page;
  const lamp = page.$("#lamp");
  let held = true;
  lamp.addEventListener("click", (event) => {
    if (held) event.preventDefault();
  });
  lamp.click();
  await settle();
  assert.deepEqual(page.calls(), [], "a tap a script stops does nothing");
  assert.deepEqual(page.told("tap"), []);

  window.ha.act(lamp);
  assert.deepEqual(page.calls().map(({ action, data, target }) => [action, data, target]),
    [["light.turn_on", { brightness_pct: 40 }, { entity_id: "light.kitchen" }]]);
  assert.equal(page.told("tap").length, 1, "it ticks like a tap");
  assert.equal(lamp.getAttribute("data-state"), "on", "and shows what it expects");

  held = false;
  lamp.click();
  assert.equal(page.calls().length, 2, "a tap that no script stops acts");
  assert.equal(window.location.hash, "", "a link that acts leads nowhere");

  native(page, { t: "editing", on: true });
  window.ha.act(lamp);
  assert.equal(page.calls().length, 2, "nothing acts while the dashboard is edited");
});

test("an action without data-entity is checked against the entities its parameters name", async () => {
  const page = await dashboard(
    [`<button id="ghost" data-action="light.turn_off" data-params='{"entity_id": "light.ghost"}'>Ghost</button>
      <button id="gone" data-action="light.turn_off" data-params='{"entity_id": ["light.kitchen", "light.porch"]}'>Both</button>
      <button id="both" data-action="light.turn_off" data-params='{"entity_id": ["light.kitchen", "light.hall"]}'>Both</button>
      <button id="all" data-action="light.turn_off" data-params='{"entity_id": "all"}'>All</button>`],
    {
      states: {
        "light.kitchen": light("on", 100),
        "light.hall": entity("light.hall", "on", { brightness: 50 }),
        "light.porch": entity("light.porch", "unavailable"),
      },
      missing: ["light.ghost"],
    },
  );
  page.$("#ghost").click();
  page.$("#gone").click();
  assert.deepEqual(page.calls(), [], "nothing is sent for a missing or unavailable entity");
  assert.deepEqual(page.problems().map((problem) => [problem.code, problem.detail]), [["entity", "light.ghost"], ["unavailable", "light.porch"]]);
  assert.equal(page.$("#gone").getAttribute("data-error"), "unavailable");

  page.$("#both").click();
  assert.deepEqual(page.calls().map((call) => [call.data, call.target]), [[{ entity_id: ["light.kitchen", "light.hall"] }, null]]);
  assert.deepEqual([page.window.ha.state("light.kitchen"), page.window.ha.state("light.hall")], ["off", "off"], "both show off at once");
  page.$("#all").click();
  assert.equal(page.calls().length, 2, "Home Assistant's own words for every entity pass");
});

test("a speaker shows shuffle, repeat and mute at once, and what it was once Home Assistant refuses", async () => {
  const tv = entity("media_player.tv", "playing", { shuffle: false, repeat: "off", is_volume_muted: false, volume_level: 0.3 });
  const page = await dashboard(
    [`<button id="shuffle" data-entity="media_player.tv" data-action="media_player.shuffle_set" data-params='{"shuffle": true}'>Shuffle</button>
      <button id="repeat" data-entity="media_player.tv" data-action="media_player.repeat_set" data-params='{"repeat": "all"}'>Repeat</button>
      <button id="mute" data-entity="media_player.tv" data-action="media_player.volume_mute" data-params='{"is_volume_muted": true}'>Mute</button>`],
    { states: { "media_player.tv": tv } },
  );
  const { ha } = page.window;
  const shown = () => ["shuffle", "repeat", "is_volume_muted"].map((name) => ha.attr("media_player.tv", name));
  const heard = [];
  ha.on("media_player.tv", (entity) => heard.push(entity.attributes.repeat));
  page.$("#shuffle").click();
  page.$("#repeat").click();
  page.$("#mute").click();
  assert.deepEqual(shown(), [true, "all", true]);
  assert.deepEqual(heard, ["off", "all", "all"], "scripts hear each expected state");

  refuse(page, page.calls()[2].id, "touch", "Runs only right after a touch");
  await settle();
  assert.deepEqual(shown(), [false, "off", false], "a refusal shows what Home Assistant last reported");
  page.push({ changed: { "media_player.tv": { ...tv, attributes: { ...tv.attributes, shuffle: true, repeat: "all" } } } });
  await settle();
  assert.deepEqual(shown(), [true, "all", false], "and the others come with its next report");

  ha.call("script.volume_mute", { is_volume_muted: true }, { entity_id: "media_player.tv" });
  assert.deepEqual(shown(), [true, "all", false], "what a script of the user's own does stays open");
});

test("a report with the value from before an action keeps the expected one; a brightness a step off or a whole mired off ends it", async () => {
  const hall = entity("climate.hall", "heat", { temperature: 20 });
  const tv = entity("media_player.tv", "playing", { volume_level: 0.6 });
  const kitchen = entity("light.kitchen", "on", { brightness: 100, color_temp_kelvin: 2700 });
  const page = await dashboard([""], { states: { "climate.hall": hall, "media_player.tv": tv, "light.kitchen": kitchen } });
  const { ha } = page.window;
  const report = (entity, attributes) => page.push({ changed: { [entity.entity_id]: { ...entity, attributes: { ...entity.attributes, ...attributes } } } });
  ha.call("climate.set_temperature", { temperature: 21 }, { entity_id: "climate.hall" });
  ha.call("media_player.volume_set", { volume_level: 0.61 }, { entity_id: "media_player.tv" });
  report(hall, {});
  report(tv, {});
  await settle();
  assert.equal(ha.attr("climate.hall", "temperature"), 21, "a whole degree below is the target from before");
  assert.equal(ha.attr("media_player.tv", "volume_level"), 0.61, "a percent below is the volume from before");

  ha.call("light.turn_on", { brightness_pct: 50, color_temp_kelvin: 4000 }, { entity_id: "light.kitchen" });
  assert.deepEqual([ha.attr("light.kitchen", "brightness"), ha.attr("light.kitchen", "color_temp_kelvin")], [127, 4000]);
  report(kitchen, { brightness: 128, color_temp_kelvin: 4016 });
  await settle();
  report(kitchen, { brightness: 90, color_temp_kelvin: 3000 });
  await settle();
  assert.deepEqual([ha.attr("light.kitchen", "brightness"), ha.attr("light.kitchen", "color_temp_kelvin")], [90, 3000],
    "Home Assistant's 128 for 50 % and the lamp's 249 mireds for 4000 K agreed, so a later change shows at once");
});

test("a lamp is expected in the mode of the white or the color it is sent, in whichever of its modes it shows that color", async () => {
  const lamp = (more) => entity("light.kitchen", "on", { brightness: 100, color_mode: "color_temp", color_temp_kelvin: 2700, hs_color: [28, 66], ...more });
  const page = await dashboard([`<p>{{ light.kitchen }}</p>`], { states: { "light.kitchen": lamp() } });
  const { ha } = page.window;
  const mode = () => ha.attr("light.kitchen", "color_mode");
  const report = (more) => page.push({ changed: { "light.kitchen": lamp(more) } });
  ha.call("light.turn_on", { hs_color: [215, 80] }, { entity_id: "light.kitchen" });
  assert.equal(mode(), "hs");
  report();
  assert.equal(mode(), "hs", "a report from before the color changes nothing");
  report({ color_mode: "xy", hs_color: [215, 80] });
  report({ color_mode: "xy", hs_color: [20, 50] });
  assert.deepEqual([mode(), ha.attr("light.kitchen", "hs_color")[0]], ["xy", 20], "a color in another of its modes has ended the wait");
  ha.call("light.turn_on", { color_temp_kelvin: 4000 }, { entity_id: "light.kitchen" });
  assert.equal(mode(), "color_temp");
  ha.call("light.turn_on", { brightness_pct: 50 }, { entity_id: "light.kitchen" });
  assert.equal(mode(), "color_temp", "a brightness leaves the mode as it is");
});

test("a failed call carries the app's code, to the element, to the app and to the script", async () => {
  const page = await dashboard(
    [`<button id="lamp" data-entity="light.kitchen" data-action="light.toggle">Lamp</button>`],
    { states: { "light.kitchen": light("off", null) } },
  );
  const { window } = page;
  page.$("#lamp").click();
  refuse(page, page.calls().at(-1).id, "touch", "Runs only right after a touch");
  await settle();
  assert.equal(page.$("#lamp").getAttribute("data-error"), "touch");
  assert.deepEqual(page.problems().at(-1), { t: "problem", code: "touch", detail: "light.toggle", message: "Runs only right after a touch", load: 1 });
  assert.equal(page.$("#lamp").getAttribute("data-state"), "off", "what was expected goes");

  const handled = window.ha.call("light.turn_on", {}, { entity_id: "light.kitchen" });
  refuse(page, page.calls().at(-1).id, "not_connected", "No connection");
  await assert.rejects(handled, (error) => error.code === "not_connected");
  await settle();
  assert.equal(page.problems().length, 1, "a refusal the script handles is its own");

  const left = window.ha.call("light.turn_on", {}, { entity_id: "light.kitchen" });
  refuse(page, page.calls().at(-1).id, "preview", "Runs in the preview only after a tap");
  const unhandled = new window.Event("unhandledrejection");
  unhandled.reason = await left.catch((error) => error);
  window.dispatchEvent(unhandled);
  assert.deepEqual(page.problems().at(-1), { t: "problem", code: "preview", detail: "light.turn_on", message: "Runs in the preview only after a tap", load: 1 },
    "one it leaves unhandled reaches the app with its code");
  assert.deepEqual(page.told("error"), [], "and is no error of the script");

  assert.throws(() => window.ha.state("Light.Kitchen"), (error) => error.code === "entity_id");
  const thrown = new window.Event("error");
  try {
    window.ha.entity("light");
  } catch (error) {
    thrown.error = error;
  }
  window.dispatchEvent(thrown);
  assert.deepEqual(page.problems().at(-1), { t: "problem", code: "entity_id", detail: "light", message: "", load: 1 });
  await assert.rejects(window.ha.call("turn on"), (error) => error.code === "action");
  assert.equal(page.calls().length, 3, "neither reaches the app");
});

test("entities handed to scripts are frozen, and follow each new and each expected state", async () => {
  const page = await dashboard(
    [`<button id="lamp" data-entity="light.kitchen" data-action="light.toggle">Lamp</button>`],
    { states: { "light.kitchen": { ...light("on", 100), attributes: { brightness: 100, friendly_name: "Kitchen", rgb_color: [255, 160, 80] } } } },
  );
  const { ha } = page.window;
  const mine = ha.entity("light.kitchen");
  assert.throws(() => {
    mine.state = "off";
  }, TypeError);
  assert.throws(() => ha.attr("light.kitchen", "rgb_color").push(0), { name: "TypeError" }, "also what lies within");
  assert.equal(ha.entity("light.kitchen"), mine, "every script reads the same entity");

  const heard = [];
  ha.on("light.kitchen", (entity, previous) => {
    heard.push([entity.state, previous.state]);
    assert.ok(Object.isFrozen(entity) && Object.isFrozen(previous.attributes));
  });
  page.push({ changed: { "light.kitchen": light("off", null) } });
  assert.deepEqual(heard, [["off", "on"]]);
  assert.equal(ha.entity("light.kitchen").state, "off");

  page.$("#lamp").click();
  assert.equal(ha.entity("light.kitchen").state, "on", "the expected state");
  assert.ok(Object.isFrozen(ha.entity("light.kitchen").attributes));
  const data = { brightness: 50 };
  ha.call("light.turn_on", data, { entity_id: "light.kitchen" });
  assert.ok(!Object.isFrozen(data), "what a script sends stays its own");
  refuse(page, page.calls()[0].id, "failed", "refused");
  await settle();
  assert.deepEqual(heard.at(-1), ["on", "on"]);
});

test("a script learns which entities a drawing of its own reads", async () => {
  const page = await dashboard([`<p>Home</p>`], { states: { "light.kitchen": light("on", 100) } });
  const { ha } = page.window;
  const read = ha.reads(() => {
    ha.state("light.kitchen");
    ha.attr("sensor.hall", "unit_of_measurement");
    ha.entity("light.kitchen");
  });
  assert.deepEqual([...read], ["light.kitchen", "sensor.hall"]);
  assert.throws(() => ha.reads(() => { throw new Error("broken"); }), /broken/);
  ha.state("light.late");
  assert.deepEqual([...read], ["light.kitchen", "sensor.hall"], "what it reads otherwise does not count");
});

test("a page reads the areas, a past and a scene's settings through the app, which checks what it is asked", async () => {
  const scene = entity("scene.evening", "2026-01-01T18:00:00+00:00", { id: "1700" });
  const page = await dashboard([`<p>Home</p>`], { states: { "scene.evening": scene } });
  const reads = () => page.told("read");
  const answer = (id, response) => respond(page, { id }, response);

  const areas = page.window.ha.areas();
  assert.deepEqual(reads().at(-1), { t: "read", id: 1, what: "areas", load: 1 });
  answer(1, [{ area_id: "kitchen", name: "Kitchen", picture: "/api/image/serve/a1/512x512" }]);
  assert.deepEqual(plain(await areas), [{ area_id: "kitchen", name: "Kitchen", picture: "/api/image/serve/a1/512x512" }]);

  const past = page.window.ha.history("sensor.temperature", 6);
  assert.deepEqual(reads().at(-1), { t: "read", id: 2, what: "history", ids: ["sensor.temperature"], hours: 6, load: 1 });
  answer(2, { "sensor.temperature": [{ s: "21.5", lu: 1700000000.25 }, { s: "22", lu: 1700000600 }] });
  assert.deepEqual(plain(await past), {
    "sensor.temperature": [{ state: "21.5", at: 1700000000250 }, { state: "22", at: 1700000600000 }],
  });

  const heating = page.window.ha.history(["climate.bath"], 24, "hvac_action");
  assert.deepEqual(reads().at(-1), { t: "read", id: 3, what: "history", ids: ["climate.bath"], hours: 24, attribute: "hvac_action", load: 1 });
  answer(3, { "climate.bath": [{ s: "idle", lu: 1700000000 }, { s: "heating", lu: 1700000900 }] });
  assert.deepEqual(plain(await heating), {
    "climate.bath": [{ state: "idle", at: 1700000000000 }, { state: "heating", at: 1700000900000 }],
  });
  const odd = page.window.ha.history(["climate.bath"], 9000, "hvac_action\n");
  assert.deepEqual(reads().at(-1), { t: "read", id: 4, what: "history", ids: ["climate.bath"], hours: 9000, attribute: "hvac_action\n", load: 1 },
    "the app decides what it reads");
  native(page, { t: "result", id: 4, ok: false, code: "attribute", error: "Not an attribute" });
  await assert.rejects(odd, (error) => error.code === "attribute");

  const settings = page.window.ha.scene("scene.evening");
  assert.deepEqual(reads().at(-1), { t: "read", id: 5, what: "scene", scene: "scene.evening", load: 1 });
  answer(5, { "light.kitchen": { state: "on", rgb_color: [255, 160, 80] } });
  assert.deepEqual(plain(await settings), { "light.kitchen": { state: "on", rgb_color: [255, 160, 80] } });

  await assert.rejects(page.window.ha.scene("light.kitchen"), "only a scene has scene settings");
  const failed = page.window.ha.areas();
  native(page, { t: "result", id: reads().at(-1).id, ok: false, code: "not_connected", error: "not connected" });
  await assert.rejects(failed, (error) => error.code === "not_connected");
});

test("a script refuses as an action does, for as long, and goes back as the app's back key does", async (t) => {
  t.mock.timers.enable({ apis: ["setTimeout"] });
  const page = await dashboard([`<a href="#home" data-view-link="home">Home</a><a href="#hall" data-view-link="hall">Hall</a>
    <button id="key" data-entity="light.gone" data-action="light.toggle">Gone</button>`], { missing: ["light.gone"], hidden: true });
  const key = page.$("#key");
  key.click();
  assert.equal(key.dataset.error, "entity");
  t.mock.timers.tick(2000);
  page.window.ha.refuse(key);
  t.mock.timers.tick(2000);
  assert.equal(key.dataset.error, "failed", "the time of the first does not end the second");
  t.mock.timers.tick(600);
  assert.equal(key.dataset.error, undefined);

  let taken = 0;
  page.window.addEventListener("malu-back", (event) => {
    taken += 1;
    if (taken === 1) event.preventDefault();
  });
  page.window.location.hash = "#hall";
  page.window.ha.back();
  assert.equal(page.window.location.hash, "#hall", "a view that takes it stays");
  page.window.ha.back();
  assert.equal(page.window.location.hash, "");
  assert.deepEqual([page.window.ha.valid("light.kitchen"), page.window.ha.valid("Kitchen"), page.window.ha.valid(null)], [true, false, false]);
});

test("a button of the page's own script ticks under the finger like an action, except while the dashboard is edited", async () => {
  const page = await dashboard([`<button id="all-off">All off</button>`]);
  const ticks = () => page.told("tap").length;
  page.$("#all-off").addEventListener("click", () => page.window.ha.haptic());
  page.$("#all-off").click();
  assert.equal(ticks(), 1);
  assert.equal(page.calls().length, 0, "the tick switches nothing");

  native(page, { t: "editing", on: true });
  page.window.ha.haptic();
  assert.equal(ticks(), 1);
  native(page, { t: "editing", on: false });
  page.window.ha.haptic();
  assert.equal(ticks(), 2);
});
