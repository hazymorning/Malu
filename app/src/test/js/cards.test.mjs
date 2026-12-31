import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, entity, malu } from "./malu.mjs";
import { plain, respond } from "./page.mjs";
import { NOW, board, calls } from "./parts.mjs";

const parts = SCRIPTS.map(malu);
const since = (minutes) => new Date(NOW - minutes * 60000).toISOString();
const known = (id, state, attributes, minutes = 90) => ({ ...entity(id, state, attributes), last_changed: since(minutes), last_updated: since(minutes) });
const HOME = Object.fromEntries([
  known("light.desk", "on", { friendly_name: "Desk lamp", brightness: 128, supported_color_modes: ["brightness"] }),
  known("light.hall", "off", { friendly_name: "Hall", supported_color_modes: ["onoff"] }),
  known("binary_sensor.window", "on", { friendly_name: "Window", device_class: "window" }, 20),
  known("climate.den", "heat", { friendly_name: "Heater", hvac_action: "idle", current_temperature: 19.5, temperature: 21, preset_mode: "eco" }),
  known("media_player.den", "playing", { friendly_name: "Speaker", volume_level: 0.4 }),
  known("sensor.warmth", "19.456", { friendly_name: "Warmth", device_class: "temperature", unit_of_measurement: "°C", state_class: "measurement" }),
  known("sensor.oven", "Run", { friendly_name: "Oven" }),
  known("sensor.done", new Date(NOW + 100 * 60000).toISOString(), { friendly_name: "Done", device_class: "timestamp" }),
  known("select.mode", "eco", { friendly_name: "Mode", options: ["eco", "fast"] }),
  known("scene.movie", since(300), { friendly_name: "Movie" }),
].map((each) => [each.entity_id, each]));
const text = (element) => element.textContent.replace(/\s+/g, " ").trim();

test("a tile knows by its device its symbol, its name, what it says, and what a tap and a finger do", async (t) => {
  const page = await board(t, [`<card title="Den">
    <tile entity="light.desk"/><tile entity="light.hall">Way out</tile><tile entity="binary_sensor.window"/><tile entity="climate.den"/>
    <tile entity="media_player.den" slider>Volume</tile><tile entity="scene.movie" icon="tv"/><tile entity="sensor.warmth" bar max="40"/>
    <tile entity="light.desk" tap="light.turn_off" info="sensor.warmth" wide>Off<small>{{ sensor.warmth }}</small></tile></card>`], { parts, states: HOME });
  const tiles = [...page.document.querySelectorAll("card > tile")];
  assert.equal(page.$("card > .section-head > h2").textContent, "Den");
  const last = `Last ${new Intl.DateTimeFormat("en", { hour: "2-digit", minute: "2-digit" }).format(NOW - 300 * 60000)}`;
  assert.deepEqual(tiles.map((tile) => [text(tile.querySelector(".name")), text(tile.querySelector(".status")), tile.querySelector("use").getAttribute("href")]), [
    ["Desk lamp", "50 %", "#bulb"], ["Way out", "Off", "#bulb"], ["Window", "Open · 20 min", "#window"], ["Heater", "19.5° → 21°", "#heat"],
    ["Volume", "40 %", "#speaker"], ["Movie", last, "#tv"], ["Warmth", "19.5°", "#heat"], ["Off", "19.5°", "#bulb"],
  ]);
  assert.deepEqual(tiles.map((tile) => tile.dataset.action ?? null), ["light.toggle", "light.toggle", null, null, null, "scene.turn_on", null, "light.turn_off"]);
  assert.deepEqual(tiles.map((tile) => tile.dataset.info ?? null), [null, null, "", "", "", null, "", "sensor.warmth"], "what does nothing else opens its details");
  assert.deepEqual(tiles.map((tile) => tile.dataset.drag ?? null), ["light", null, null, null, "volume", null, null, "light"]);
  assert.deepEqual(tiles.map((tile) => tile.classList.contains("on")), [true, false, true, false, true, false, false, true], "a heater at rest is not lit");
  assert.deepEqual(tiles.map((tile) => tile.classList.contains("wide")), [false, false, false, false, false, false, false, true]);
  assert.deepEqual(tiles.map((tile) => tile.getAttribute("role")), ["button", "button", "button", "button", "slider", "button", "button", "button"]);
  assert.match(tiles[6].querySelector(".fill").getAttribute("style"), /--level: 19\.456; --max: 40/);
  tiles[0].click();
  assert.deepEqual(calls(page).map(([action, , id]) => [action, id]), [["light.toggle", "light.desk"]]);
  assert.deepEqual(page.errors(), []);
});

test("a tile takes from a device that the page hears of later what it could not know before", async (t) => {
  const page = await board(t, [`<card><tile entity="binary_sensor.window"/><tile entity="light.hall"/><tile entity="climate.den"/><chart entity="sensor.oven">Oven</chart></card>`], { parts });
  const [window, light, heater] = page.document.querySelectorAll("tile");
  assert.deepEqual([window, light].map((tile) => tile.querySelector("use").getAttribute("href")), ["#dots", "#bulb"]);
  assert.equal(light.dataset.drag, "light", "a light may dim until it is known not to");
  assert.equal(page.$("chart").dataset.chart, undefined, "a chart waits for what it draws");
  page.push({ changed: HOME });
  await page.tick(32);
  assert.equal(window.querySelector("use").getAttribute("href"), "#window");
  assert.equal(text(window), "WindowOpen · 20 min");
  assert.equal(light.dataset.drag, undefined);
  assert.equal(light.querySelector(".fill"), null);
  assert.ok(heater.dataset.match.includes("hvac_action"));
  assert.deepEqual([page.$("chart").dataset.chart, page.$("chart").dataset.kind], ["sensor.oven", "band"], "what has no number is drawn as a band");
  assert.equal(page.$("chart").previousElementSibling.outerHTML, "<h3>Oven</h3>");
  assert.deepEqual(page.errors(), []);
});

test("a value reads as Malu says it, in the way a text asks for, and as the plain value in an attribute", async (t) => {
  const say = (inner) => `<p>{{ ${inner} }}</p>`;
  const page = await board(t, [`<card><box>${["sensor.warmth", "sensor.warmth | round", "sensor.warmth | round(1)", "sensor.warmth | float", "light.desk", "light.desk.brightness",
    "states('sensor.warmth') | round(1)", "state_attr('climate.den', 'temperature')", "states.light.desk.state", "sensor.oven", "sensor.done | left", "binary_sensor.window | since",
    "binary_sensor.window | ago", "climate.den.preset_mode", "sensor.warmth | number", "light.desk | number", "sensor.nowhere"].map(say).join("")}
    <p id="among">It is {{ sensor.warmth }} here</p><i id="plain" style="--now: {{ sensor.warmth | round(1) }}" title="{{ light.desk }}"></i></box></card>`],
    { parts, states: HOME, missing: ["sensor.nowhere"] });
  assert.deepEqual([...page.document.querySelectorAll("box > p:not([id])")].map(text), [
    "19.5°", "19°", "19.5°", "19.5°", "On", "128", "19.5°", "21°", "On", "Running", "1:40 h left", "for 20 min", "20 min ago", "eco", "19.5", "On", "⚠ sensor.nowhere",
  ]);
  assert.equal(text(page.$("#among")), "It is 19.5° here");
  assert.deepEqual([page.$("#plain").getAttribute("style"), page.$("#plain").title], ["--now: 19.456", "on"]);
  page.push({ changed: { "sensor.warmth": known("sensor.warmth", "22", HOME["sensor.warmth"].attributes, 0) } });
  await page.tick(32);
  assert.equal(text(page.$("#among")), "It is 22° here");
  assert.equal(page.$("#plain").getAttribute("style"), "--now: 22");
  assert.deepEqual(page.errors(), []);
});

test("what shows, lights up or warns follows its conditions, of the element's own device and of others", async (t) => {
  const page = await board(t, [`<card><box id="oven" entity="sensor.oven" on="=Run|Ready" alert="sensor.warmth>21">
      <p when="=Run">a</p><p when="!=Run">b</p><p when="sensor.warmth >= 19 and light.desk">c</p><p when="light.desk=on, light.hall=on">d</p>
      <p when="climate.den.preset_mode=eco">e</p><p when="!light.hall">f</p><p when="sensor.nowhere>3">g</p></box>
    <box id="lamp" entity="light.desk"></box><box id="calm" entity="light.desk" on="light.hall"></box></card>
    <card when="light.hall"><p>h</p></card>`], { parts, states: HOME, missing: ["sensor.nowhere"] });
  const shown = () => [...page.document.querySelectorAll("p")].filter((p) => !p.closest("[hidden]")).map(text).join("");
  assert.equal(shown(), "acef");
  const lit = () => ["oven", "lamp", "calm"].map((id) => page.$(`#${id}`).className);
  assert.deepEqual(lit(), ["box on", "box on", "box"]);
  page.push({ changed: {
    "sensor.warmth": known("sensor.warmth", "22.1", HOME["sensor.warmth"].attributes, 0), "sensor.oven": known("sensor.oven", "Off", {}, 0), "light.hall": known("light.hall", "on", {}, 0),
  } });
  await page.tick(32);
  assert.equal(shown(), "bcdeh");
  assert.deepEqual(lit(), ["box alert", "box on", "box on"]);
  assert.deepEqual(page.errors(), []);
});

test("a key acts on the device that it lies in, and one that picks something is lit while that is chosen", async (t) => {
  const page = await board(t, [`<card><box entity="climate.den">
      <button id="eco" tap="climate.set_preset_mode" data='{"preset_mode":"eco"}'>Eco</button>
      <button id="warm" tap="climate.set_temperature" data='{"temperature":23}'>23</button>
      <button id="lights" tap="light.turn_off">All off</button></box>
    <button id="fast" entity="select.mode" tap="select.select_option" data='{"option":"fast"}'>Fast</button>
    <button id="off" entity="light.desk" tap="light.turn_off">Off</button><button id="toggle" entity="light.desk" tap="light.toggle">Desk</button></card>`], { parts, states: HOME });
  assert.deepEqual(["eco", "warm", "fast", "off", "toggle"].map((id) => page.$(`#${id}`).classList.contains("on")), [true, false, false, false, true]);
  assert.equal(page.$("#lights").dataset.entity, undefined, "an action for lights is none for the heater");
  page.$("#warm").click();
  page.$("#fast").click();
  assert.deepEqual(calls(page).map(([action, data, id]) => [action, plain(data), id]),
    [["climate.set_temperature", { temperature: 23 }, "climate.den"], ["select.select_option", { option: "fast" }, "select.mode"]]);
  page.push({ changed: { "select.mode": known("select.mode", "fast", HOME["select.mode"].attributes, 0) } });
  await page.tick(32);
  assert.equal(page.$("#fast").classList.contains("on"), true);
  assert.deepEqual(page.errors(), []);
});

test("rings, icons, photos and loose words take their form, in nested cards and in templates as well", async (t) => {
  const page = await board(t, [`<page bare title="Own"><card title="Inside"><ring value="{{ sensor.warmth }}" max="30"><big>19</big></ring><icon name="sun"/>
      <img of="media_player.den"><box>It is {{ sensor.warmth }} <b>now</b><hr><strong>Title</strong></box><box id="drawn" class="x">Mine</box></card>
      <svg><text>{{ sensor.warmth }}</text></svg><a>{{ light.desk }}, {{ sensor.warmth }}</a>
      <template><tile entity="light.desk">Later</tile></template></page>`], { parts, states: HOME });
  assert.equal(page.$("page").className, "own bare page");
  assert.equal(page.$("page > .section-head"), null, "a page of its own has no title but its own");
  assert.equal(page.$("page > card > .section-head").textContent, "Inside");
  assert.match(page.$("ring").getAttribute("style"), /--value: 19\.456; --max: 30/);
  assert.equal(page.$("ring > svg + div > big").textContent, "19");
  assert.equal(page.$("icon use").getAttribute("href"), "#sun");
  assert.equal(text(page.$("box > p")), "It is 19.5° now");
  assert.equal(page.$("box > strong").textContent, "Title");
  assert.equal(page.$("#drawn > p"), null, "a box that the card draws stays as it is written");
  const inDrawing = page.$("svg > text").firstElementChild;
  assert.deepEqual([inDrawing.localName, inDrawing.namespaceURI, text(inDrawing)], ["tspan", "http://www.w3.org/2000/svg", "19.5°"]);
  assert.deepEqual([page.$("a").childNodes.length, text(page.$("a"))], [1, "On, 19.5°"], "words and values of one text stay one line");
  assert.equal(page.$("template").content.querySelector("tile > .text > .name").textContent, "Later");
  assert.deepEqual(page.errors(), []);
});

test("a card's script draws at once and again with what it read, asks the same only once in a while, and may write short markup", async (t) => {
  const page = await board(t, [`<card><p id="line"></p><div id="list"></div><script>
      let drawn = 0;
      draw(async () => {
        drawn += 1;
        card.querySelector("#line").textContent = ha.state("sensor.warmth") + " " + drawn;
        const answer = await ha.call("todo.get_items", {}, { entity: "todo.list", response: true });
        card.querySelector("#list").innerHTML = answer["todo.list"].items.map((item) => "<tile entity='light.desk'>" + item + "</tile>").join("");
      });
    </script></card>`], { parts, states: { ...HOME, "todo.list": known("todo.list", "1", {}) } });
  const line = () => page.$("#line").textContent;
  assert.equal(line(), "19.456 1");
  page.push({ changed: { "light.hall": known("light.hall", "on", {}, 0) } });
  await page.tick(32);
  assert.equal(line(), "19.456 1", "what it did not read does not draw it again");
  page.push({ changed: { "sensor.warmth": known("sensor.warmth", "20", {}, 0) } });
  await page.tick(32);
  assert.equal(line(), "20 2");
  assert.equal(page.calls().length, 1, "the same question goes out once");
  respond(page, page.calls()[0], { "todo.list": { items: ["Milk"] } });
  await page.tick(32);
  assert.equal(text(page.$("#list > tile.tile .name")), "Milk", "what the script writes is a tile, too");
  await page.tick(61000);
  assert.equal(page.calls().length, 2, "and again after a minute");
  assert.deepEqual(page.errors(), []);
});

test("a function of one's own draws with the whole page and says a word that stays until a tap", async (t) => {
  const page = await board(t, [`<p>Home</p>`], { parts: [...parts,
    `ha.script((draw, ha) => { let was; draw(() => { const now = ha.state("sensor.oven"); if (was === "Run" && now !== "Run") ha.note("Done <b>baking</b>"); was = now; }); });`], states: HOME });
  assert.equal(page.$(".note"), null);
  page.push({ changed: { "sensor.oven": known("sensor.oven", "Off", {}, 0) } });
  await page.tick(32);
  assert.equal(page.$(".note").textContent, "Done <b>baking</b>");
  page.$(".note").click();
  assert.equal(page.$(".note"), null);
  assert.deepEqual(page.errors(), []);
});

test("a link and a script find a page by its address or by its title", async (t) => {
  const page = await board(t, [
    `<nav class="menu-bar"><a href="#Küche"><icon name="oven"></icon></a></nav><a href="#" data-view-link="home" hidden></a>`,
    `<card data-view="home"><a href="#kleines-bad">Bath</a><p id="room"></p><script>card.querySelector("#room").innerHTML = '<a href="#Küche">Kitchen</a>';</script></card>`,
    `<card data-view="kueche"><tile entity="light.desk"/></card>`, `<card data-view="kleines-bad"><tile entity="light.hall"/></card>`,
  ], { parts, states: HOME });
  await page.tick(32);
  const shown = () => [...page.document.querySelectorAll("[data-module]:not([hidden]) > [data-view]")].map((card) => card.dataset.view);
  assert.deepEqual([...page.document.querySelectorAll("a:not([hidden])")].map((link) => link.dataset.viewLink), ["kueche", "kleines-bad", "kueche"]);
  assert.ok(page.$(".menu-bar .icon use"), "a bar may be written in the short form, too");
  assert.deepEqual(shown(), ["home"], "no page's link is taken for the start");
  for (const [hash, view] of [["#Kleines Bad", "kleines-bad"], ["#k%C3%BCche", "kueche"], ["#Garage", "home"], ["#kleines-bad", "kleines-bad"], ["", "home"]]) {
    page.window.location.hash = hash;
    await page.tick(100);
    assert.deepEqual(shown(), [view], hash);
  }
  assert.deepEqual(page.errors(), []);
});

test("a card in the long form takes the attributes and the values of the short one as well", async (t) => {
  const page = await board(t, [`<section data-view="den"><div class="grid"><button class="tile" data-entity="light.desk" data-action="light.toggle">Desk</button>
    <button class="tile" entity="light.hall" tap="light.turn_on" when="off">Hall</button><tile entity="binary_sensor.window"></tile></div>
    <p class="note" when="climate.den.preset_mode=eco">{{ sensor.warmth | round(1) }} until {{ sensor.done | time }}</p></section>`,
  `<section data-view="den"><p id="plain">{{ sensor.warmth }}</p></section>`, `<a href="#" data-view-link="den">Den</a>`], { parts, states: HOME });
  const hall = page.$("[entity='light.hall']");
  assert.deepEqual([hall.dataset.entity, hall.dataset.action, hall.hidden], ["light.hall", "light.turn_on", false]);
  assert.equal(text(page.$("tile .status")), "Open · 20 min");
  const time = new Intl.DateTimeFormat("en", { hour: "2-digit", minute: "2-digit" }).format(NOW + 100 * 60000);
  assert.equal(text(page.$(".note")), `19.5° until ${time}`);
  assert.equal(text(page.$("#plain")), "19.456", "a card without any of it reads as before");
  page.push({ changed: { "light.hall": entity("light.hall", "on")[1] ?? entity("light.hall", "on") } });
  await page.tick(32);
  assert.equal(hall.hidden, true);
  assert.deepEqual(page.errors(), []);
});
