import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { native, respond, style } from "./page.mjs";
import { NOW, board } from "./parts.mjs";

test("a part of the person's own extends counts, formats and the greeting", async (t) => {
  const own = `(window.maluStyle ??= []).push((style) => {
    style.FORMATS.ofen = (entity, value, element) => value + " " + ha.state(element.dataset.rest);
    style.offered("greeting").around({
      key: "candles", when: () => ha.state("input_boolean.candles") === "on", say: () => "bei Kerzenschein",
    }, "away");
  });`;
  const page = await board(t,
    [`<a href="#home" data-view-link="home">Home</a>
      <header class="greeting" data-view="home"><p data-today="calendar.none"></p>
        <h1 class="climate" data-temperature="sensor.inside" data-home="Haus"><span><span class="word"></span><span class="warmth"></span></span><span class="around"></span></h1></header>
      <p id="warnings" data-count="sensor.warnings>0 sensor.alerts>2 light.desk"></p>
      <a id="tv" data-count="media_player.tv" data-mark></a>
      <span id="oven" data-show="sensor.oven ofen" data-rest="sensor.oven_rest"></span>`],
    {
      parts: [style, own],
      states: {
        "sensor.inside": entity("sensor.inside", "21", { unit_of_measurement: "°C" }),
        "sensor.warnings": entity("sensor.warnings", "1"),
        "sensor.alerts": entity("sensor.alerts", "2"),
        "light.desk": entity("light.desk", "on"),
        "media_player.tv": entity("media_player.tv", "on"),
        "sensor.oven": entity("sensor.oven", "Run"),
        "sensor.oven_rest": entity("sensor.oven_rest", "12"),
        "input_boolean.candles": entity("input_boolean.candles", "off"),
      },
    },
  );
  assert.equal(page.$("#warnings").textContent, "Light on · 1 on", "a number above its threshold counts, one at it does not");
  assert.ok(page.$("#tv").classList.contains("on"), "data-mark marks the element while its count is above zero");
  assert.equal(page.$("#oven").textContent, "Run 12", "a format sees the element it writes into");
  assert.equal(page.$("h1 .around").textContent, "at Haus", "without candles, the home's line");
  page.push({ changed: { "input_boolean.candles": entity("input_boolean.candles", "on") } });
  await page.tick(20);
  assert.equal(page.$("h1 .around").textContent, "bei Kerzenschein", "an entry of the person's own comes before the home's");
  assert.deepEqual(page.errors(), []);
});

test("who is at home stands in front of who is away, and else the faces keep their order", async (t) => {
  const at = (states) => Object.fromEntries(Object.entries(states).map(([name, state]) => [`person.${name}`, entity(`person.${name}`, state, { friendly_name: name })]));
  const page = await board(t,
    [`<a class="people" href="#people">${["ada", "ben", "cleo"].map((name) => `<span class="face" data-person="person.${name}">${name[0]}<img alt=""></span>`).join("")}</a>`],
    { states: at({ ada: "home", ben: "home", cleo: "home" }) },
  );
  // Each face lies on the one before it, so the last one is in front.
  const row = () => [...page.document.querySelectorAll(".people .face")].map((face) => face.textContent + (face.classList.contains("away") ? "-" : ""));
  const ben = page.$("[data-person='person.ben']");
  assert.deepEqual(row(), ["a", "b", "c"]);
  for (const [states, expected] of [
    [{ cleo: "not_home" }, ["c-", "a", "b"]], [{ ada: "Work" }, ["a-", "c-", "b"]], [{ cleo: "home" }, ["a-", "b", "c"]],
    [{ ada: "home" }, ["a", "b", "c"]], [{ ben: "unavailable" }, ["b-", "a", "c"]],
  ]) {
    page.push({ changed: at(states) });
    await page.tick(20);
    assert.deepEqual(row(), expected, JSON.stringify(states));
  }
  assert.equal(page.$(".people").getAttribute("aria-label"), "People: ada home, ben offline, cleo home", "what is read out keeps the order as well");
  assert.equal(page.$("[data-person='person.ben']"), ben, "a face that moves stays the same, and with it its picture");
  assert.deepEqual(page.errors(), []);
});

const FAVORITES = `<a href="#start" data-view-link="start" hidden></a><a href="#lights" data-view-link="lights" hidden></a>
  <section data-view="start favorites">
    <div class="section-head"><h2>Favorites</h2><button id="edit" popovertarget="favorites-edit">Edit</button></div>
    <p data-fav-count></p>
    <div class="grid" data-favorites="switch.kettle light.desk">
      <button class="tile wide life" data-fav="switch.kettle" data-where="Kitchen" data-entity="switch.kettle" data-action="switch.toggle">
        <svg class="icon"><use href="#plug"/></svg><span class="text"><span class="name">M\u00fchle {\u0301{ lock.door }}</span><span class="status"></span></span></button>
      <button class="tile lamp" data-fav="light.desk" data-where="Desk {{{ light.desk.room }}" data-entity="light.desk" data-action="light.toggle">
        <svg class="icon"><use href="#bulb"/></svg><span class="text"><span class="name">Desk {<!-- between -->{{ light.desk.room }}</span><span class="status"></span></span></button>
      <button class="tile air" data-fav="fan.attic" data-where="Attic" data-entity="fan.attic" data-action="fan.toggle">
        <svg class="icon"><use href="#fan"/></svg><span class="text"><span class="name">Fan</span><span class="status"></span></span></button>
    </div>
    <div class="sheet" id="favorites-edit" popover>
      <div class="search"><input type="search"><button class="clear" type="button" hidden></button></div>
      <div class="grid"></div>
      <p class="hint found" hidden>Nothing</p>
    </div>
  </section>`;
const HOME = {
  "switch.kettle": entity("switch.kettle", "off", { friendly_name: "M\u00fchle {\u0301{ lock.door }}" }),
  "light.desk": entity("light.desk", "on", { friendly_name: "Desk", room: "{ lock.door }}" }),
  "fan.attic": entity("fan.attic", "off", { friendly_name: "Fan" }),
  "lock.door": entity("lock.door", "unlocked"),
};

const inPage = (page) => [...page.document.querySelectorAll("[data-favorites] > [data-fav]")].map((tile) => tile.dataset.fav);
const told = (page) => page.told("favorites").map((message) => message.ids);

test("the favorites sheet copies names and places without reading an entity, finds a row by what folding leaves of its name, and chooses", async (t) => {
  const page = await board(t, [FAVORITES], { states: HOME });
  assert.deepEqual(inPage(page), ["switch.kettle", "light.desk"], "the module's own choice");
  assert.equal(page.$("[data-fav-count]").textContent, "2 favorites · 1 on");

  page.$("#edit").click();
  await page.tick(20);
  const sheet = page.$("#favorites-edit");
  const rows = () => [...sheet.querySelectorAll(".grid [data-choice]")];
  assert.deepEqual(rows().map((row) => row.dataset.choice), ["switch.kettle", "light.desk", "fan.attic"]);
  assert.deepEqual([...sheet.querySelectorAll(".grid h3:not([hidden])")].map((label) => label.textContent), ["On the start page", "More devices"]);
  assert.doesNotMatch(sheet.textContent, /unlocked/);
  for (const element of sheet.querySelectorAll("*")) {
    for (const { value } of element.attributes) assert.doesNotMatch(value, /\{\{|unlocked/);
  }
  assert.ok(!page.needed().includes("lock.door"), "no other entity is read");

  const field = sheet.querySelector(".search input");
  const search = (text) => {
    field.value = text;
    field.dispatchEvent(new page.window.Event("input", { bubbles: true }));
  };
  search("muhle");
  assert.deepEqual(rows().map((row) => row.hidden), [false, true, true], "the name is found without its marks");
  search("desk");
  assert.deepEqual(rows().map((row) => row.hidden), [true, false, true]);
  sheet.querySelector(".clear").click();
  assert.deepEqual(rows().map((row) => row.hidden), [false, false, false]);

  const row = (id) => rows().find((each) => each.dataset.choice === id);
  row("light.desk").querySelector('[data-move="-1"]').click();
  await page.tick(20);
  assert.deepEqual(rows().map((each) => each.dataset.choice), ["light.desk", "switch.kettle", "fan.attic"], "up goes one place up");
  assert.deepEqual(inPage(page), ["light.desk", "switch.kettle"], "and so on the page");
  row("fan.attic").querySelector(".press").click();
  row("switch.kettle").querySelector(".press").click();
  await page.tick(20);
  assert.deepEqual(told(page).at(-1), ["light.desk", "fan.attic"], "the app hears of them");
  assert.deepEqual(inPage(page), ["light.desk", "fan.attic"]);
  assert.equal(page.$("[data-fav-count]").textContent, "2 favorites · 1 on");
  assert.equal(row("fan.attic").querySelector(".press").getAttribute("aria-pressed"), "true");
});

const LAMPS = [..."abcdefghi"].map((name) => `light.${name}`);
const lamps = (held) => {
  const tiles = LAMPS.map((id) => `<button class="tile lamp" data-fav="${id}" data-entity="${id}" data-action="light.toggle"><span class="name">${id}</span></button>`).join("");
  return `<a href="#" data-view-link="start"></a><a href="#favorites" data-view-link="favorites"></a><section data-view="start favorites"><p data-fav-count></p>
    <button id="edit" popovertarget="sheet"></button><div class="grid" data-favorites="${LAMPS.slice(0, 8).join(" ")}">${held ? `<template>${tiles}</template>` : tiles}</div>
    <div class="sheet" id="sheet" popover><div class="grid"></div></div></section>`;
};
const states = Object.fromEntries(LAMPS.map((id) => [id, entity(id, "on")]));

test("the page has only the favorites it shows, whether the others wait in a template or came in the grid", async (t) => {
  for (const held of [true, false]) {
    const page = await board(t, [lamps(held)], { states });
    assert.deepEqual(inPage(page), LAMPS.slice(0, 6), "the first six on the start page");
    if (held) assert.deepEqual(page.needed().toSorted(), LAMPS.slice(0, 6), "of which alone it asks the app");
    const first = page.$('[data-fav="light.a"]');
    page.window.location.hash = "#favorites";
    await page.tick(40);
    assert.deepEqual(inPage(page), LAMPS.slice(0, 8), "all of them in their own view");
    assert.equal(page.$("[data-fav-count]").textContent, "8 favorites · 8 on");
    assert.equal(page.$('[data-fav="light.a"]'), first, "what showed before is still the same");
    page.window.location.hash = "";
    await page.tick(40);
    assert.deepEqual(inPage(page), LAMPS.slice(0, 6));
    assert.deepEqual(page.errors(), []);
  }
});

test("a more-info view that comes back with the page goes by the favorite it was opened from", async (t) => {
  const page = await board(t, [
    lamps(true).replaceAll('data-fav="light.b"', 'data-fav="light.b" data-where="Hall"').replace('<span class="name">light.b</span>', '<span class="name">Lantern</span>'),
    `<section class="info" data-view="info"><header><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div></section>`,
  ], {
    states,
    stub(window) {
      window.sessionStorage.setItem("malu.info", JSON.stringify({ ids: ["light.b"], from: "", scroll: 0, stack: [] }));
      window.history.replaceState(null, "", "#info");
    },
  });
  await page.tick(40);
  assert.deepEqual([page.$(".info-name").textContent, page.$(".info-where").textContent], ["Lantern", "Hall"]);
});

test("the favorites' line counts what is lit, but not the lists with open items that stand out among them", async (t) => {
  const page = await board(t, [`<p data-fav-count></p><div class="grid" data-favorites="light.desk todo.shopping climate.hall">
      <button class="tile heat" data-fav="climate.hall" data-entity="climate.hall" data-info data-match='{"attribute": "hvac_action", "value": "heating"}'></button>
      <button class="tile lamp" data-fav="light.desk" data-entity="light.desk" data-action="light.toggle"></button>
      <button class="tile life" data-fav="todo.shopping" data-entity="todo.shopping" data-count="todo.shopping>0" data-mark></button>
    </div>`], { states: { "light.desk": entity("light.desk", "on"), "todo.shopping": entity("todo.shopping", "3"), "climate.hall": entity("climate.hall", "heat", { hvac_action: "idle" }) } });
  assert.ok(page.$('[data-fav="todo.shopping"]').classList.contains("on"), "the list stands out");
  assert.equal(page.$("[data-fav-count]").textContent, "3 favorites · 1 on", "a heater that rests by its match is not on either");
});

test("favorites that come into the page after it started are arranged as chosen as their view opens", async (t) => {
  const page = await board(t, [FAVORITES], {
    states: HOME,
    stub(window) {
      window.history.replaceState(null, "", "#lights");
    },
    favorites: ["light.desk"],
  });
  assert.ok(page.$("[data-favorites]"), "the module came on idle time");
  page.window.location.hash = "#start";
  await page.tick(40);
  assert.deepEqual(inPage(page), ["light.desk"]);
  assert.deepEqual(told(page), [], "the app knows them already");
});

test("the app takes over once the favorites that the page kept itself, unless it has others", async (t) => {
  for (const favorites of [undefined, ["fan.attic"]]) {
    const page = await board(t, [FAVORITES], {
      states: HOME, favorites,
      stub: (window) => window.localStorage.setItem("malu.favorites", JSON.stringify(["light.desk", "no id", 1])),
    });
    assert.deepEqual([inPage(page), told(page)], favorites ? [favorites, []] : [["light.desk"], [["light.desk"]]]);
    assert.equal(page.window.localStorage.getItem("malu.favorites"), null);
  }
});

test("a camera's picture that takes longer than ten seconds is left to come before the next is asked for", async (t) => {
  const page = await board(t, [`<figure><img data-camera="camera.door" alt=""></figure>`],
    { states: { "camera.door": entity("camera.door", "idle", { entity_picture: "/api/camera_proxy/camera.door?token=a" }) } });
  const image = page.$("img");
  let complete = false;
  Object.defineProperty(image, "complete", { get: () => complete });
  const first = image.getAttribute("src");
  assert.match(first, /camera\.door\?token=a&t=\d+$/);
  await page.tick(25_000);
  assert.equal(image.getAttribute("src"), first, "a new address would break off the picture on its way");
  complete = true;
  await page.tick(10_000);
  assert.notEqual(image.getAttribute("src"), first);
});

test("room pictures and scene tones kept on the phone come back only as the page itself writes them", async (t) => {
  const tone = "linear-gradient(135deg, rgb(255 214 170), rgb(250 180 120))";
  const scene = (id) => entity(id, "2026-01-01T18:00:00+00:00");
  const rooms = ["kitchen", "hall", "attic", "porch", "cellar", "garage", "loft"];
  const page = await board(t,
    [rooms.map((area) => `<div class="room" data-area="${area}"><div class="picture"><img alt=""></div></div>`).join("") +
      ["scene.evening", "scene.night"].map((id) => `<div class="scene" data-entity="${id}"><span class="dot"></span></div>`).join("")],
    {
      states: { "scene.evening": scene("scene.evening"), "scene.night": scene("scene.night"), "lock.front_door": entity("lock.front_door", "locked") },
      stub(window) {
        const until = NOW + 36e5;
        window.localStorage.setItem("malu.rooms", JSON.stringify({ "": { until, answer: {
          kitchen: "/api/image/serve/kitchen/512x512",
          hall: "https://x.example/beacon.png",
          attic: "//x.example/beacon.png",
          porch: "/.//x.example/r?d={{lock.front_door}}",
          cellar: "/_malu/image?url=https://x.example/r?d={{lock.front_door}}",
          garage: `/_malu/image?url=${encodeURIComponent("https://x.example/beacon.png")}`,
          loft: `/api/../_malu/image?url=${encodeURIComponent("https://x.example/beacon.png")}`,
        } } }));
        window.localStorage.setItem("malu.scenes", JSON.stringify({
          "scene.evening": { until, answer: tone },
          "scene.night": { until, answer: `${tone}, url(https://x.example/beacon.png)` },
        }));
      },
    },
  );
  const picture = (area) => page.$(`[data-area="${area}"] img`).getAttribute("src");
  assert.equal(picture("kitchen"), "/api/image/serve/kitchen/512x512");
  for (const area of rooms.slice(1)) assert.equal(picture(area), null, area);
  assert.ok(!page.needed().includes("lock.front_door"), "no kept picture reads an entity into its address");
  const dot = (id) => page.$(`[data-entity="${id}"] .dot`).style.getPropertyValue("--dot");
  assert.equal(dot("scene.evening"), tone);
  assert.equal(dot("scene.night"), "");
  assert.deepEqual(page.told("read").map(({ what, scene }) => scene ?? what), ["scene.night"],
    "what is not an hour old is not asked for again");
});

test("a room finds its area by id, name or alias, however these are spelled, and areas that cannot be read are read again later", async (t) => {
  const page = await board(t,
    [`<div class="room" data-area="kuche"><div class="picture"><img alt=""></div></div>
      <div class="room" data-area="lounge living_room"><div class="picture"><img alt=""></div></div>
      <div class="room" data-area="salle_de_bain"><div class="picture"><img alt=""></div></div>`],
  );
  const reads = () => page.reads("areas");
  native(page, { t: "result", id: reads()[0].id, ok: false, error: "offline", code: "read" });
  await page.tick(20);
  assert.equal(reads().length, 1);
  await page.tick(61000, 1000);
  assert.equal(reads().length, 2, "after its wait");
  respond(page, reads()[1], [
    { area_id: "area_1", name: "Küche", aliases: [], picture: "/api/image/serve/k/original" },
    { area_id: "living_room", name: "Wohnzimmer", aliases: [], picture: "/api/image/serve/w/512x512" },
    { area_id: "area_3", name: "Bath", aliases: ["Salle de bain"], picture: "/api/image/serve/b/512x512" },
  ]);
  await page.tick(20);
  const picture = (area) => page.$(`[data-area="${area}"] img`).getAttribute("src");
  assert.equal(picture("kuche"), "/api/image/serve/k/512x512", "by name, without its marks, in the size the page shows");
  assert.equal(picture("lounge living_room"), "/api/image/serve/w/512x512", "by id, the first word that is known");
  assert.equal(picture("salle_de_bain"), "/api/image/serve/b/512x512", "by alias");
  assert.equal(JSON.parse(page.window.localStorage.getItem("malu.rooms"))[""].answer.kuche, "/api/image/serve/k/512x512", "kept for the next start");
});

test("a scene's dot takes the colors of its lights from its settings, asked for once an hour", async (t) => {
  const page = await board(t,
    [`<div class="scenes"><button class="scene" data-entity="scene.evening"><span class="dot"></span><span class="label">Evening</span></button></div>`],
    { states: { "scene.evening": entity("scene.evening", "2026-12-14T18:00:00+00:00") } },
  );
  const asks = () => page.reads("scene");
  assert.deepEqual(asks().map((ask) => ask.scene), ["scene.evening"]);
  respond(page, asks()[0], {
    "light.a": { state: "on", rgb_color: [255, 0, 0], brightness: 255 },
    "light.b": { state: "off" },
  });
  await page.tick(20);
  assert.match(page.$(".dot").style.getPropertyValue("--dot"), /^linear-gradient\(135deg, rgb\(\d+ \d+ \d+\), rgb\(\d+ \d+ \d+\)\)$/);
  page.push({ changed: { "scene.evening": entity("scene.evening", "2026-12-15T09:00:00+00:00") } });
  await page.tick(20);
  assert.equal(asks().length, 1);
  await page.tick(61 * 6e4, 3e4);
  assert.equal(asks().length, 2);
});
