import { test } from "node:test";
import assert from "node:assert/strict";
import { light, native, plain, style } from "./page.mjs";
import { NOW, board } from "./parts.mjs";

const entity = (id, state, attributes = {}) => ({ entity_id: id, state, attributes });
const INFO = `<a href="#home" data-view-link="home">Home</a>
  <section class="info" data-view="info"><a href="#info" data-view-link="info" hidden></a>
    <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div>
  </section>`;

// The more-info view of what the page kept, as the app shows it after a tap or when it comes back to the page.
async function showInfo(page, state) {
  if (page.window.location.hash === "#info") {
    page.window.location.hash = "#home";
    await page.tick(40);
  }
  page.window.sessionStorage.setItem("malu.info", JSON.stringify(state));
  page.window.location.hash = "#info";
  await page.tick(40);
}

test("the more-info view shows what its card shows, braces and all, and reads no entity the card's text names", async (t) => {
  const statuses = [
    `<span class="status">{{ event.feed.title }}<!-- between -->{{ event.feed.summary }}</span>`,
    `<span class="status">{{ event.feed.title }}<span hidden> · </span>{{ event.feed.summary }}</span>`,
    `<div class="status"><div>{{ event.feed.title }}</div><div>{{ event.feed.summary }}</div></div>`,
    `<span class="status">Breaking {<!-- between -->{{ event.feed.summary }}</span>`,
  ];
  const lamp = (id, name, members) => entity(id, "on", {
    friendly_name: name, brightness: 100, supported_color_modes: ["brightness"], ...members && { entity_id: members },
  });
  for (const status of statuses) {
    const page = await board(t,
      [INFO,
        `<header class="greeting" data-view="home"><h1>Hall {<!-- between -->{{ event.feed.summary }}</h1></header>`,
        `<div class="grid">
          <button class="tile life wide" data-entity="switch.all" data-action="switch.toggle" data-params='{"flash": "Code {{{ event.feed.summary }}"}'>
            <svg class="icon"><use href="#power"/></svg><span class="text"><span class="name">All</span>${status}</span></button>
          <button class="tile lamp" data-entity="light.all" data-action="light.toggle" data-params='{"flash": "Code {{{ event.feed.summary }}"}'>
            <svg class="icon"><use href="#bulb"/></svg><span class="text"><span class="name">Lamps</span></span></button>
          <button class="tile lamp" data-entity="light.desk" data-action="light.toggle">
            <svg class="icon"><use href="#bulb"/></svg><span class="text"><span class="name">Desk {<!-- between -->{{ event.feed.summary }}</span></span></button>
        </div>`],
      {
        states: {
          "switch.all": entity("switch.all", "on", { friendly_name: "All" }),
          "light.all": lamp("light.all", "Lamps", ["light.desk"]),
          "light.desk": lamp("light.desk", "Desk"),
          "event.feed": entity("event.feed", "1", { title: "Breaking {", summary: "{ lock.door }}" }),
          "lock.door": entity("lock.door", "unlocked"),
        },
      },
    );
    const card = (id) => page.$(`#module-m2 [data-entity='${id}']`);
    const told = () => {
      const view = page.$(".info");
      assert.doesNotMatch(view.textContent, /unlocked/, status);
      for (const element of view.querySelectorAll("*")) {
        for (const { value } of element.attributes) assert.doesNotMatch(value, /unlocked/, status);
      }
    };
    await showInfo(page, { from: "home", ids: ["switch.all"] });
    assert.ok(page.$(".info-body .tile .status"), "the view shows the card's status");
    assert.equal(page.$(".info-body .tile").getAttribute("data-params"), card("switch.all").getAttribute("data-params"), "and does what the card does");
    told();

    await showInfo(page, { from: "home", ids: ["light.all"] });
    assert.equal(page.$(".info-body [data-entity='light.desk'] .name").textContent, "Desk {{ lock.door }}", "a lamp of the group as its card shows it");
    assert.equal(page.$(".info-body [data-dial] .main").getAttribute("data-params"), card("light.all").getAttribute("data-params"),
      "the light's key does what its card does");
    told();
    assert.ok(!page.needed().includes("lock.door"), "no other entity is read");
    assert.deepEqual(page.errors(), []);
  }
});

test("a more-info view keeps only its entities and where it came from; all else comes from its card, else from the entity", async (t) => {
  const page = await board(t,
    [INFO,
      `<div class="grid"><button id="card" class="tile lamp" data-entity="light.kitchen" data-action="light.turn_on"
        data-params='{"brightness_pct": 40}'><span class="text"><span class="name">Ceiling</span>
        <span class="status"><span data-show="light.kitchen light"></span></span></span></button></div>`],
    { states: { "light.kitchen": light("on", 128), "switch.garage": entity("switch.garage", "off", { friendly_name: "Garage" }) } },
  );
  const planted = `"><img src=x onerror="hit()">`;
  const lying = { tag: "span", attrs: { class: "sheet check", style: "position:fixed;inset:0;background:url(https://x.example/{{ person.ada }})" },
    children: ["{{ light.kitchen }}"] };
  await showInfo(page, { from: "home", ids: ["light.kitchen"], name: planted, where: planted, tint: "media", icon: `bulb${planted}`,
    status: [planted, lying], format: planted, action: "lock.unlock", params: `{"entity_id": "lock.door"}` });

  const dial = page.$(".info-body [data-dial='light.kitchen']");
  assert.ok(dial, "the light shows");
  assert.equal(page.document.querySelectorAll("img, [onerror], [style*=url]").length, 0, "nothing stored becomes an element or loads");
  assert.equal(page.$(".info-name").textContent, "Ceiling", "the card names it");
  const key = dial.querySelector(".main");
  assert.equal(key.getAttribute("data-action"), "light.turn_on", "the card's own action");
  assert.deepEqual(JSON.parse(key.getAttribute("data-params")), { brightness_pct: 40 }, "and its own data");
  assert.ok(!page.$(".info-body").textContent.includes("{{"), "no stored text shows");
  assert.equal(dial.querySelector(".dial-value .number").textContent, "50", "the dial shows the brightness");
  assert.equal(dial.style.getPropertyValue("--at"), "0.5", "its knob stands at the level");

  await showInfo(page, { from: "home", ids: ["switch.garage"], name: "Kitchen light", tint: "lamp", action: "lock.unlock", params: `{"entity_id": "lock.door"}` });
  const garage = page.$(".info-body .tile");
  assert.equal(page.$(".info-name").textContent, "Garage");
  assert.ok(!garage.classList.contains("lamp"));
  assert.equal(garage.getAttribute("data-action"), "switch.toggle");
  assert.ok(!(garage.getAttribute("data-params") || "").includes("lock.door"));

  await showInfo(page, { from: "home", ids: ["light.kitchen", "lock.door}}"] });
  assert.equal(page.window.location.hash, "", "a kept view that names no entity as it should goes back to the start");
});

test("a card held on the page keeps its own action, live values and icon in the more-info view", async (t) => {
  const page = await board(t,
    [INFO,
      `<div class="grid"><button id="card" class="tile life" data-entity="switch.tv" data-action="script.turn_on"
        data-params='{"entity_id": "script.movie"}'><svg class="icon"><use href="/local/icons.svg#tv"/></svg>
        <span class="text"><span class="name">TV</span><span class="status"><output data-show="switch.tv"></output><b> !</b></span></span>
      </button></div>`],
    { states: { "switch.tv": entity("switch.tv", "off") } },
  );
  page.window.location.hash = "#home";
  page.finger("pointerdown", page.$("#card"), 100);
  await page.tick(560);
  page.finger("pointerup", page.$("#card"), 100);
  await page.tick(40);

  const tile = page.$(".info-body .tile");
  assert.equal(tile.getAttribute("data-action"), "script.turn_on", "the card's own action, held here");
  assert.match(tile.getAttribute("data-params"), /script\.movie/);
  assert.ok(!tile.querySelector(".icon use")?.getAttribute("href")?.includes("/"), "an icon from a file is no reference within the page");
  assert.ok(tile.querySelector(".status b"), "what the card shows comes along");
  const before = tile.querySelector(".status").textContent;
  page.push({ changed: { "switch.tv": entity("switch.tv", "on") } });
  await page.tick(40);
  assert.notEqual(tile.querySelector(".status").textContent, before, "a value shown by another element stays live");
});

test("the more-info view of a held tile shows its status as the card does in its view, live", async (t) => {
  const lamp = (id, state, brightness) => entity(id, state, { brightness, friendly_name: id });
  const page = await board(t,
    [`${INFO}<a href="#lights" data-view-link="lights">Lights</a>`,
      `<svg aria-hidden="true"><symbol id="ceiling_fan" viewBox="0 0 24 24"><path d="M4 4h16"/></symbol></svg>
      <div class="grid"><button id="card" class="tile lamp" data-entity="switch.lights" data-action="switch.toggle">
        <svg class="icon"><use href="#ceiling_fan"/></svg><span class="text"><span class="name">All</span><span class="status">
          <span data-in="lights">Lights · </span><span data-in="home">Upstairs · </span><span data-count="light.a light.b"></span><span hidden> · Night</span>
        </span></span></button></div>`],
    {
      states: {
        "switch.lights": entity("switch.lights", "on", { friendly_name: "Lights" }), "light.a": lamp("light.a", "on", 128), "light.b": lamp("light.b", "off", null),
      },
    },
  );
  page.finger("pointerdown", page.$("#card"), 100);
  await page.tick(560);
  page.finger("pointerup", page.$("#card"), 100);
  await page.tick(40);

  const tile = page.$(".info-body .tile");
  const seen = (node) => [...node.childNodes].map((child) => (child.nodeType === 3 ? child.data : child.hidden ? "" : seen(child))).join("");
  assert.equal(seen(tile.querySelector(".status")).replace(/\s+/g, " ").trim(), "Upstairs · 1 on", "what the card hid stays hidden");
  assert.equal(tile.querySelector(".icon use").getAttribute("href"), "#ceiling_fan", "the tile's own symbol");
  page.push({ changed: { "light.b": lamp("light.b", "on", 200) } });
  await page.tick(40);
  assert.equal(page.$("#card [data-count]").textContent, "2 on");
  assert.equal(tile.querySelector("[data-count]").textContent, "2 on", "the count follows the states as on the card");
});

test("a card shown in two views opens as it shows in the view the more-info view came from", async (t) => {
  const page = await board(t,
    [`${INFO}<a href="#lights" data-view-link="lights">Lights</a>`,
      `<section data-view="home"><div class="grid"><button class="tile lamp" data-entity="light.desk" data-action="light.toggle">
        <span class="text"><span class="name">Desk lamp</span><span class="status"></span></span></button></div></section>`,
      `<section data-view="lights"><div class="section-head"><h2>Study</h2></div><div class="grid">
        <button class="tile lamp" data-entity="light.desk" data-action="light.toggle"><span class="text"><span class="name">Desk</span>
        <span class="status"></span></span></button></div></section>`],
    { states: { "light.desk": light("on", 200) } },
  );
  await showInfo(page, { from: "lights", ids: ["light.desk"] });
  assert.equal(page.$(".info-name").textContent, "Desk");
  assert.equal(page.$(".info-where").textContent, "Study");
  await showInfo(page, { from: "", ids: ["light.desk"] });
  assert.equal(page.$(".info-name").textContent, "Desk lamp", "from the start view, its card there");
});

test("back goes to the more-info view before, then to the view it came from, where the page stood", async (t) => {
  const lamp = (id, brightness, more = {}) => entity(id, "on", { brightness, friendly_name: id, supported_color_modes: ["brightness"], ...more });
  const page = await board(t,
    [`${INFO}<a href="#lights" data-view-link="lights">Lights</a>`,
      `<section data-view="lights"><div class="grid"><button id="group" class="tile lamp" data-entity="light.all" data-action="light.toggle">
        <span class="text"><span class="name">All</span><span class="status"></span></span></button></div></section>`],
    { states: { "light.all": lamp("light.all", 200, { entity_id: ["light.a", "light.b"] }), "light.a": lamp("light.a", 200), "light.b": lamp("light.b", 100) } },
  );
  page.window.location.hash = "#lights";
  await page.tick(40);
  Object.defineProperty(page.window, "scrollY", { value: 420, configurable: true });
  const hold = async (card) => {
    page.finger("pointerdown", card, 100);
    await page.tick(560);
    page.finger("pointerup", card, 100);
    await page.tick(40);
  };
  await hold(page.$("#group"));
  assert.equal(page.$(".info-name").textContent, "All");
  await hold(page.$(".info-body [data-entity='light.a']"));
  assert.equal(page.$(".info-name").textContent, "light.a", "a lamp of the group opens in its place");
  assert.deepEqual(plain(page.scrolls.at(-1)), { top: 0, behavior: "instant" });

  native(page, { t: "back" });
  await page.tick(40);
  assert.equal(page.document.documentElement.dataset.view, "info");
  assert.equal(page.$(".info-name").textContent, "All", "back shows the group again");
  native(page, { t: "back" });
  await page.tick(40);
  assert.equal(page.document.documentElement.dataset.view, "lights", "then the view it came from");
  assert.deepEqual(plain(page.scrolls.at(-1)), { top: 420, behavior: "instant" }, "where the page stood");
});

test("a more-info view follows what its entity can do while it shows, and keeps its elements where nothing of that changes", async (t) => {
  const tv = (state, more = {}) => entity("media_player.tv", state, { friendly_name: "TV", device_class: "tv", supported_features: 128, ...more });
  const awake = { supported_features: 1 | 4 | 128 | 256 | 16384, volume_level: 0.3, media_title: "News" };
  const page = await board(t, [INFO], { states: { "media_player.tv": tv("off") } });
  await showInfo(page, { from: "home", ids: ["media_player.tv"] });
  const blocks = () => [...page.document.querySelectorAll(".info-body > section")].map((block) => block.dataset.block);
  assert.deepEqual([blocks(), page.$(".info-body .transport")], [["now", "power"], null]);

  page.push({ changed: { "media_player.tv": tv("playing", awake) } });
  await page.tick(20);
  assert.deepEqual(blocks(), ["now", "power", "volume"], "a TV that wakes up brings its keys and its volume");
  assert.ok(page.$(".info-body .transport .main"));
  const volume = page.$(".info-body [data-block='volume']");
  page.push({ changed: { "media_player.tv": tv("playing", { ...awake, volume_level: 0.5, media_title: "Film" }) } });
  await page.tick(20);
  assert.equal(page.$(".info-body [data-block='volume']"), volume);
  assert.deepEqual([page.$(".info-body .title").textContent, volume.querySelector(".status").textContent], ["Film", "50 %"]);
});

test("a builder that fails leaves the plain view of its entity, and one of a part leaves out blocks by their keys", async (t) => {
  const own = `(window.maluStyle ??= []).push(({ BUILDERS, block, without }) => {
    const { light } = BUILDERS;
    BUILDERS.light = (...view) => [...without(light(...view), "effect", "history"), block("Mine", "<p>Text</p>", "mine", "<i>beside</i>")];
    BUILDERS.switch = () => { throw new Error("broken builder"); };
  });`;
  const page = await board(t, [INFO], { parts: [style, own], states: {
    "light.desk": entity("light.desk", "on", { friendly_name: "Desk", brightness: 100, supported_color_modes: ["brightness"], effect_list: ["Rainbow"] }),
    "switch.pump": entity("switch.pump", "on", { friendly_name: "Pump" }),
  } });
  const blocks = () => [...page.document.querySelectorAll(".info-body > section")].map((block) => block.dataset.block);
  await showInfo(page, { from: "home", ids: ["light.desk"] });
  assert.deepEqual(blocks(), ["dial", "mine"]);
  assert.equal(page.$("[data-block='mine'] .section-head").innerHTML, "<h2>Mine</h2><i>beside</i>");
  assert.deepEqual(page.errors(), []);
  await showInfo(page, { from: "home", ids: ["switch.pump"] });
  assert.deepEqual([page.$(".info-name").textContent, blocks()], ["Pump", ["head", "history"]]);
  assert.deepEqual(page.errors().map(({ message }) => message), ["broken builder"]);
});

test("what an entity supports, it names in supported_features; one that names none supports none", async (t) => {
  const speeds = { fan_speed: "quiet", fan_speed_list: ["quiet", "turbo"] };
  const rover = (state, more = {}) => entity("vacuum.rover", state, { friendly_name: "Rover", supported_features: 8192 | 4 | 16 | 32, ...speeds, ...more });
  const page = await board(t,
    [INFO,
      `<div class="grid"><button id="rover" class="tile life" data-entity="vacuum.rover" data-info="sensor.rover_battery sensor.rover_room sensor.rover_done">
        <span class="text"><span class="name">Rover</span><span class="status">Kitchen first</span></span></button></div>`],
    {
      states: {
        "vacuum.robot": entity("vacuum.robot", "docked", { friendly_name: "Robot", ...speeds }),
        "vacuum.rover": rover("docked"),
        "sensor.rover_battery": entity("sensor.rover_battery", "100", { device_class: "battery", unit_of_measurement: "%" }),
        "sensor.rover_room": entity("sensor.rover_room", "Kitchen"),
        "sensor.rover_done": entity("sensor.rover_done", "0", { unit_of_measurement: "%" }),
        "media_player.radio": entity("media_player.radio", "playing", { friendly_name: "Radio", media_title: "News" }),
        "media_player.hall": entity("media_player.hall", "playing", { friendly_name: "Hall", media_title: "Song", supported_features: 1 | 16384 }),
      },
    },
  );
  const main = () => page.$(".info-body [data-vacuum] .main");
  const suction = () => [...page.document.querySelectorAll(".info-body .chips [data-action]")].map((key) => JSON.parse(key.dataset.params).fan_speed);
  await showInfo(page, { from: "home", ids: ["vacuum.robot"] });
  assert.ok(main().hidden, "a vacuum that names no features gets no key");
  assert.equal(page.$(".info-body .tile"), null, "and no station");
  assert.deepEqual(suction(), [], "and no suction");

  await showInfo(page, { from: "home", ids: ["vacuum.rover", "sensor.rover_battery", "sensor.rover_room", "sensor.rover_done"] });
  const ring = page.$(".info-body [data-vacuum='vacuum.rover']");
  assert.ok(!main().hidden);
  assert.equal(main().dataset.action, "vacuum.start", "docked, its key starts it");
  assert.equal(ring.querySelector(".dial-value .number").textContent, "100", "its ring shows the battery");
  assert.equal(ring.querySelector(".dial-note").textContent, "Battery full");
  assert.equal(ring.querySelector(".where").textContent, "", "at home it is in no room");
  const station = page.$(".info-body .tile[data-action='vacuum.return_to_base']");
  assert.ok(station.classList.contains("on"), "its station is lit while it is docked");
  assert.deepEqual(suction(), ["quiet", "turbo"]);
  assert.ok(page.$(".info-body .chips [data-params*='quiet']").classList.contains("on"), "the suction it cleans with is lit");

  page.push({ changed: {
    "vacuum.rover": rover("cleaning", { fan_speed: "turbo" }), "sensor.rover_done": entity("sensor.rover_done", "40", { unit_of_measurement: "%" }),
  } });
  await page.tick(40);
  assert.equal(main().dataset.action, "vacuum.pause", "while it cleans, its key pauses it");
  assert.equal(ring.querySelector(".dial-value .number").textContent, "40", "and its ring shows how far it got");
  assert.equal(ring.querySelector(".where").textContent, "Kitchen", "in the room it is in");
  assert.ok(!station.classList.contains("on"));
  assert.ok(page.$(".info-body .chips [data-params*='turbo']").classList.contains("on"));

  await showInfo(page, { from: "home", ids: ["media_player.radio"] });
  assert.equal(page.$(".info-body .transport"), null, "a player that names no features gets no keys");
  await showInfo(page, { from: "home", ids: ["media_player.hall"] });
  assert.deepEqual([...page.document.querySelectorAll(".info-body .transport [data-action]")].map((key) => key.dataset.action),
    ["media_player.media_play_pause"]);
});

test("the blocks of a more-info view carry their keys, by which a part drops them; a volume of another player bears its name", async (t) => {
  const page = await board(t,
    [INFO,
      `<div class="grid">
        <button class="tile media" data-entity="media_player.tv" data-info="media_player.bar"><span class="text"><span class="name">TV</span></span></button>
        <button class="tile life" data-entity="vacuum.rover" data-info="sensor.rover_battery image.rover_map"><span class="text"><span class="name">Rover</span></span></button>
      </div>`],
    {
      states: {
        "media_player.tv": entity("media_player.tv", "on", {
          friendly_name: "TV", device_class: "tv", supported_features: 1 | 128 | 256 | 2048 | 16384, source_list: ["TV", "HDMI 1"], source: "TV",
        }),
        "media_player.bar": entity("media_player.bar", "on", { friendly_name: "Sound bar", volume_level: 0.3, supported_features: 4 }),
        "media_player.radio": entity("media_player.radio", "playing", { friendly_name: "Radio", volume_level: 0.5, supported_features: 4 }),
        "light.all": entity("light.all", "on", {
          friendly_name: "All", brightness: 128, supported_color_modes: ["color_temp", "hs"], color_mode: "hs", hs_color: [30, 50],
          effect_list: ["None", "Rainbow"], entity_id: ["light.a"],
        }),
        "light.a": entity("light.a", "on", { friendly_name: "A", brightness: 128 }),
        "vacuum.rover": entity("vacuum.rover", "docked", { friendly_name: "Rover", supported_features: 8192 | 4 | 16 | 32, fan_speed_list: ["quiet", "max"] }),
        "sensor.rover_battery": entity("sensor.rover_battery", "90", { device_class: "battery", unit_of_measurement: "%" }),
        "image.rover_map": entity("image.rover_map", "2026-12-15T09:00:00+00:00"),
      },
    },
  );
  const keys = () => [...page.document.querySelectorAll(".info-body > section")].map((block) => block.dataset.block);
  const volume = () => page.$(".info-body [data-block='volume'] [data-drag='volume']");
  await showInfo(page, { from: "home", ids: ["media_player.tv"] });
  assert.deepEqual(keys(), ["now", "power", "volume", "sources"]);
  assert.equal(volume().dataset.entity, "media_player.bar", "the player its card names sets the volume");
  assert.equal(volume().querySelector(".name").textContent, "Sound bar", "and names it");
  assert.equal(volume().getAttribute("aria-label"), "Volume of Sound bar");
  await showInfo(page, { from: "home", ids: ["media_player.radio"] });
  assert.equal(volume().querySelector(".name").textContent, "Volume", "a player's own volume is just the volume");
  assert.equal(volume().getAttribute("aria-label"), "Volume");
  await showInfo(page, { from: "home", ids: ["light.all"] });
  assert.deepEqual(keys(), ["dial", "white", "color", "effect", "lamps", "history"]);
  await showInfo(page, { from: "home", ids: ["vacuum.rover"] });
  assert.deepEqual(keys(), ["dial", "station", "suction", "map", "history"]);

  page.window.eval(`(window.maluStyle ??= []).push(({ BUILDERS }) => {
    const media = BUILDERS.media_player;
    BUILDERS.media_player = (...view) => media(...view).filter((block) => !/data-block="(?:power|sources)"/.test(block));
  });`);
  await showInfo(page, { from: "home", ids: ["media_player.tv"] });
  assert.deepEqual(keys(), ["now", "volume"], "a part drops blocks by their keys");
  assert.deepEqual(page.errors(), []);
});

test("a long list in a more-info view shows what fits at a glance, and the rest under a fold, so that nothing is left out", async (t) => {
  const many = (count, name) => Array.from({ length: count }, (_, i) => `${name} ${i + 1}`);
  const page = await board(t, [INFO], { states: {
    "light.strip": entity("light.strip", "on", { friendly_name: "Strip", brightness: 100, supported_color_modes: ["brightness"], effect_list: many(40, "Effect") }),
    "media_player.tv": entity("media_player.tv", "on", { friendly_name: "TV", source_list: many(17, "HDMI"), source: "HDMI 17", supported_features: 2048 }),
    "light.few": entity("light.few", "on", { friendly_name: "Few", brightness: 100, supported_color_modes: ["brightness"], effect_list: many(12, "Effect") }),
  } });
  const keys = (block) => {
    const holder = page.$(`.info-body [data-block="${block}"]`);
    const count = (selector) => holder.querySelectorAll(selector).length;
    return [count(":scope > .chips > .chip"), count(":scope > details.more > .chips > .chip"), [...holder.querySelectorAll("summary > span")].map((word) => word.textContent)];
  };
  await showInfo(page, { from: "home", ids: ["light.strip"] });
  assert.deepEqual(keys("effect"), [12, 28, ["Show more", "Show less"]]);
  await showInfo(page, { from: "home", ids: ["media_player.tv"] });
  assert.deepEqual(keys("sources"), [12, 5, ["Show more", "Show less"]]);
  assert.ok(page.$('.info-body details [data-params*="HDMI 17"]').classList.contains("on"), "what lies under it is as live");
  await showInfo(page, { from: "home", ids: ["light.few"] });
  assert.deepEqual(keys("effect"), [12, 0, []]);
});

test("a heater's chart shows the room's temperature, and behind it as bars how much of each hour the heater heated", async (t) => {
  const bath = { entity_id: "climate.bath", state: "heat", last_updated: new Date(NOW).toISOString(),
    attributes: { friendly_name: "Bath", hvac_modes: ["off", "heat"], hvac_action: "idle", current_temperature: 21, temperature: 22 } };
  const page = await board(t, [INFO], { states: { "climate.bath": bath } });
  await showInfo(page, { from: "home", ids: ["climate.bath"] });

  const reads = page.sent.filter((message) => message.t === "read" && message.what === "history");
  assert.deepEqual(reads.map((read) => [read.ids, read.attribute]), [[["climate.bath"], "current_temperature"], [["climate.bath"], "hvac_action"]],
    "without a sensor of the room, the line is the heater's own temperature, and the bars come from what it reported doing");
  const now = Date.now();
  const hour = 36e5;
  const round = new Date(now).setMinutes(0, 0, 0);
  const seconds = (at) => at / 1000;
  native(page, { t: "result", id: reads[0].id, ok: true, response: {
    "climate.bath": [{ s: "20.5", lu: seconds(now - 20 * hour) }, { s: "21", lu: seconds(now - hour) }],
  } });
  native(page, { t: "result", id: reads[1].id, ok: true, response: {
    "climate.bath": [{ s: "idle", lu: seconds(now - 24 * hour) }, { s: "heating", lu: seconds(round - 5 * hour) },
      { s: "idle", lu: seconds(round - 4 * hour) }, { s: "heating", lu: seconds(round - 2 * hour) }, { s: "idle", lu: seconds(round - 1.75 * hour) }],
  } });
  await page.tick(20);

  const chart = page.$(".info-body .chart[data-bars]");
  assert.ok(chart.querySelector(".line").getAttribute("d"), "the line is drawn");
  const bars = chart.querySelector(".bars").getAttribute("d").match(/M[^M]+/g);
  assert.equal(bars.length, 2, "a bar for each hour in which it heated");
  const heights = bars.map((bar) => 96 - Number(bar.match(/Q[\d.]+ ([\d.]+)/)[1]));
  assert.ok(Math.abs(heights[0] / heights[1] - 4) < 0.01, "a whole hour stands four times as tall as a quarter of one");
  assert.equal(chart.querySelector(".note .spent").textContent, "1 h 15 min heating");
  assert.ok(!chart.querySelector(".note .key").hidden, "the key beside it shows the bars' color");

  const started = new Date(Date.now() - 60000).toISOString();
  page.push({ changed: { "climate.bath": { ...bath, last_updated: started, attributes: { ...bath.attributes, hvac_action: "heating" } } } });
  await page.tick(40);
  assert.equal(chart.querySelector(".bars").getAttribute("d").match(/M[^M]+/g).length, 3, "it grows as the heater starts again");
});

test("a past ends with what the entity does now, and a long one is drawn in buckets", async (t) => {
  const hour = 36e5;
  const pump = { ...entity("switch.pump", "on", { friendly_name: "Pump" }), last_changed: new Date(NOW - hour / 2).toISOString() };
  const hall = entity("sensor.hall", "20", { friendly_name: "Hall", unit_of_measurement: "°C", device_class: "temperature" });
  const page = await board(t, [INFO], { states: { "switch.pump": pump, "sensor.hall": hall } });
  const seconds = (at) => at / 1000;

  await showInfo(page, { from: "home", ids: ["switch.pump"] });
  const [pumpRead] = page.sent.filter((message) => message.t === "read" && message.what === "history");
  native(page, { t: "result", id: pumpRead.id, ok: true, response: {
    "switch.pump": [{ s: "on", lu: seconds(NOW - 24 * hour) }, { s: "off", lu: seconds(NOW - 23 * hour) }],
  } });
  await page.tick(20);
  assert.equal(page.$(".info-body .chart .value").textContent, "1 h 30 min on",
    "the past read ends an hour before; the pump has been on again for half an hour since");

  await showInfo(page, { from: "home", ids: ["sensor.hall"] });
  const hallRead = page.sent.filter((message) => message.t === "read" && message.what === "history").at(-1);
  native(page, { t: "result", id: hallRead.id, ok: true, response: {
    "sensor.hall": Array.from({ length: 720 }, (_, i) => ({ s: String(18 + (i % 5)), lu: seconds(NOW - 24 * hour + i * 120000) })),
  } });
  await page.tick(20);
  const chart = page.$(".info-body .chart[data-chart='sensor.hall']");
  assert.ok(chart.querySelector(".line").getAttribute("d").split("L").length < 200, "drawn as about 180 averages, not 720 points");
  assert.equal(chart.querySelector(".range").textContent, "18° to 22°");
});

test("a more-info view restored with the page takes its card's name once the card's module is in the page", async (t) => {
  const idle = [];
  const page = await board(t,
    [INFO,
      `<section data-view="home"><div class="grid"><button id="card" class="tile lamp" data-entity="light.kitchen" data-action="light.turn_on"
        data-params='{"brightness_pct": 40}'><span class="text"><span class="name">Ceiling</span><span class="status"></span></span></button></div></section>`],
    {
      states: { "light.kitchen": light("on", 128) },
      stub(window) {
        window.history.replaceState(null, "", "#info");
        window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: ["light.kitchen"] }));
        window.requestIdleCallback = (callback) => idle.push(callback);
      },
    },
  );
  assert.equal(page.$("#card"), null);
  assert.equal(page.$(".info-name").textContent, "Kitchen", "without its card, the entity names it");
  idle.shift()({ didTimeout: false, timeRemaining: () => 50 });
  await page.tick(40);
  assert.equal(page.$(".info-name").textContent, "Ceiling", "then its card");
  assert.equal(page.$(".info-body [data-dial] .main").getAttribute("data-action"), "light.turn_on");
});

test("a more-info view restored with the page takes its name from the card that lists the same entities, of two that start alike", async (t) => {
  const sensor = (id) => entity(id, "20", { friendly_name: id, unit_of_measurement: "°C", device_class: "temperature" });
  const page = await board(t,
    [INFO,
      `<section data-view="home"><div class="grid">
        <button class="tile heat" data-info="sensor.a sensor.b sensor.c"><span class="text"><span class="name">Inside</span></span></button>
        <button class="tile heat" data-info="sensor.a sensor.b"><span class="text"><span class="name">Rooms</span></span></button>
      </div></section>`],
    { states: { "sensor.a": sensor("sensor.a"), "sensor.b": sensor("sensor.b"), "sensor.c": sensor("sensor.c") } },
  );
  await showInfo(page, { from: "home", ids: ["sensor.a", "sensor.b"] });
  assert.equal(page.$(".info-name").textContent, "Rooms");
  await showInfo(page, { from: "home", ids: ["sensor.a", "sensor.b", "sensor.c"] });
  assert.equal(page.$(".info-name").textContent, "Inside");
  assert.deepEqual(page.errors(), []);
});

test("a player's cover loads from Home Assistant, never from an address the player names itself", async (t) => {
  const player = (id, pictures) => entity(id, "playing", { friendly_name: id, media_title: "Song", supported_features: 0, ...pictures });
  const page = await board(t,
    [INFO,
      `<div class="grid">${["guest", "cast", "tv"].map((name) => `<button class="tile media" data-entity="media_player.${name}">
        <svg class="icon"><use href="#music"/></svg><span class="text"><span class="name">${name}</span></span></button>`).join("")}</div>`],
    {
      states: {
        "media_player.guest": player("media_player.guest", { entity_picture: "http://192.168.1.50/relay/0?turn=on" }),
        "media_player.cast": player("media_player.cast", {
          entity_picture: "https://art.example/cover.jpg", entity_picture_local: "/api/media_player_proxy/media_player.cast?token=a&cache=1",
        }),
        "media_player.tv": player("media_player.tv", { entity_picture: "/api/media_player_proxy/media_player.tv?token=b&cache=2" }),
      },
    },
  );
  await showInfo(page, { from: "home", ids: ["media_player.guest"] });
  const cover = (id) => page.$(`.tile[data-entity="${id}"] > .thumb img`)?.getAttribute("src") ?? null;
  assert.equal(cover("media_player.cast"), "/api/media_player_proxy/media_player.cast?token=a&cache=1", "Home Assistant's copy of a cover from the web");
  assert.equal(cover("media_player.tv"), "/api/media_player_proxy/media_player.tv?token=b&cache=2");
  assert.equal(cover("media_player.guest"), null);
  assert.ok(page.$(".info-body [data-now] .cover img"), "the more-info view shows the player");
  assert.equal(page.$(".info-body [data-now] .cover img").getAttribute("src"), null);
  assert.ok(![...page.document.querySelectorAll("img[src]")].some((image) => image.getAttribute("src").startsWith("/_malu/")),
    "no cover comes through the app");
});

test("a finger on a line chart reads the value and the time under it; a scroll before that reads nothing", async (t) => {
  const hour = 36e5;
  const seconds = (at) => at / 1000;
  const hall = entity("sensor.hall", "20", { friendly_name: "Hall", unit_of_measurement: "°C", device_class: "temperature" });
  const page = await board(t, [INFO], { states: { "sensor.hall": hall } });
  await showInfo(page, { from: "home", ids: ["sensor.hall"] });
  const read = page.sent.filter((message) => message.t === "read" && message.what === "history").at(-1);
  native(page, { t: "result", id: read.id, ok: true, response: {
    "sensor.hall": [{ s: "18", lu: seconds(NOW - 24 * hour) }, { s: "22", lu: seconds(NOW - 12 * hour) }, { s: "20", lu: seconds(NOW - 6 * hour) }],
  } });
  await page.tick(20);
  const chart = page.$(".info-body .chart[data-chart='sensor.hall']");
  const drawing = chart.querySelector(":scope > svg");
  const gradient = drawing.querySelector("linearGradient").id;
  assert.match(gradient, /^malu-fade-\d+$/);
  assert.equal(chart.querySelector(".area").getAttribute("fill"), `url(#${gradient})`, "the area fades in a gradient of its own chart");
  // jsdom lays nothing out: the chart stands at 20, 100, and its drawing, 300 wide and 96 high, 40 below its top.
  drawing.getBoundingClientRect = () => ({ left: 20, top: 140, width: 300, height: 96, right: 320, bottom: 236 });
  chart.getBoundingClientRect = () => ({ left: 20, top: 100, width: 300, height: 220, right: 320, bottom: 320 });

  page.finger("pointerdown", drawing, 170, 180);
  await page.tick(100);
  assert.ok(!chart.classList.contains("scrubbing"), "a finger that only touches reads nothing yet");
  await page.tick(40);
  assert.ok(chart.classList.contains("scrubbing"), "one that rests a moment reads");
  assert.equal(chart.querySelector(".at-value").textContent, "22°", "the last reading by then");
  assert.match(chart.querySelector(".at-time").textContent, /^Yesterday \S/, "and when");
  const line = chart.querySelector(".scrub-line");
  assert.deepEqual([line.style.left, line.style.top, line.style.height], ["150px", "40px", "96px"], "a thin line stands under the finger");
  // Half way, the line has risen from 18 to 22 of a scale from 17.2 to 22.8.
  assert.ok(Math.abs(parseFloat(line.querySelector(".scrub-dot").style.top) - 96 * (1 - 4.8 / 5.6)) < 0.5, "its dot sits on the line");

  page.finger("pointermove", drawing, 245, 190);
  assert.equal(chart.querySelector(".at-value").textContent, "20°", "it follows the finger, even as it drifts up or down");
  assert.equal(line.style.left, "225px");
  page.finger("pointerup", drawing, 245, 190);
  assert.ok(!chart.classList.contains("scrubbing"), "let go, the head shows its own again");

  page.finger("pointerdown", drawing, 170, 180);
  page.finger("pointermove", drawing, 172, 230);
  await page.tick(200);
  assert.ok(!chart.classList.contains("scrubbing"), "a finger that scrolls first reads nothing");
  page.finger("pointerup", drawing, 172, 230);

  page.finger("pointerdown", drawing, 100, 180);
  page.finger("pointermove", drawing, 110, 181);
  assert.ok(chart.classList.contains("scrubbing"), "one that moves sideways reads at once");
  page.finger("pointercancel", drawing, 110, 181);
  assert.ok(!chart.classList.contains("scrubbing"));
  assert.deepEqual(page.errors(), []);
});

test("a chart on a page is a holder the core fills; it reads its past while it shows, again after half an hour, and under a finger", async (t) => {
  const hour = 36e5;
  const seconds = (at) => at / 1000;
  const sensor = (id, value) => entity(id, value, { friendly_name: id, unit_of_measurement: "°C", device_class: "temperature" });
  const page = await board(t,
    [`<a href="#home" data-view-link="home">Home</a><a href="#cellar" data-view-link="cellar">Cellar</a>`,
      `<section data-view="home"><div id="tent" class="chart heat" data-chart="sensor.tent"></div>
        <div id="shed" class="chart air" data-chart="sensor.shed"></div></section>`,
      `<section data-view="cellar"><div id="pump" class="chart" data-chart="switch.pump" data-kind="band"></div></section>`],
    { states: { "sensor.tent": sensor("sensor.tent", "24"), "switch.pump": entity("switch.pump", "on", { friendly_name: "Pump" }) } },
  );
  const reads = () => page.sent.filter((message) => message.t === "read" && message.what === "history");
  const chart = page.$("#tent");
  assert.deepEqual([chart.dataset.kind, chart.dataset.format, [...chart.classList]], ["line", "temp", ["chart", "heat"]],
    "a line in the holder's own tint, in the format of its entity's unit");
  assert.ok(chart.querySelector(":scope > svg .line") && chart.querySelector(".scrub-line"), "made as a more-info view makes it");
  assert.equal(page.$("#shed").childElementCount, 0, "a holder whose entity is not there stays empty");
  assert.deepEqual(reads().map((read) => read.ids), [["sensor.tent"]], "only a chart that shows reads its past");

  native(page, { t: "result", id: reads()[0].id, ok: true, response: {
    "sensor.tent": [{ s: "22", lu: seconds(NOW - 20 * hour) }, { s: "25", lu: seconds(NOW - 2 * hour) }],
  } });
  await page.tick(20);
  assert.equal(chart.querySelector(".range").textContent, "22° to 25°");
  const drawn = chart.querySelector(".line").getAttribute("d");
  page.push({ changed: { "sensor.tent": { ...sensor("sensor.tent", "23"), last_changed: new Date(Date.now()).toISOString() } } });
  await page.tick(20);
  assert.notEqual(chart.querySelector(".line").getAttribute("d"), drawn, "a new reading joins it at once");
  page.push({ changed: { "sensor.tent": { ...sensor("sensor.tent", "22"), last_changed: new Date(Date.now() + 2 * 6e4).toISOString() } } });
  await page.tick(20);
  const ends = chart.querySelector(".line").getAttribute("d").match(/[ML][\d.-]+/g).map((step) => Number(step.slice(1)));
  assert.deepEqual([ends[0], Math.max(...ends)], [50, 300], "a reading stamped after now, by a server clock ahead, keeps to the chart's end");

  const drawing = chart.querySelector(":scope > svg");
  drawing.getBoundingClientRect = () => ({ left: 20, top: 140, width: 300, height: 96, right: 320, bottom: 236 });
  chart.getBoundingClientRect = () => ({ left: 20, top: 100, width: 300, height: 220, right: 320, bottom: 320 });
  page.finger("pointerdown", drawing, 100, 180);
  page.finger("pointermove", drawing, 110, 181);
  assert.ok(chart.classList.contains("scrubbing"), "a finger reads it as in a more-info view");
  assert.equal(chart.querySelector(".at-value").textContent, "22°");
  page.finger("pointerup", drawing, 110, 181);

  await page.tick(29 * 6e4, 3e4);
  assert.equal(reads().length, 1);
  await page.tick(2 * 6e4, 3e4);
  assert.deepEqual(reads().map((read) => read.ids), [["sensor.tent"], ["sensor.tent"]], "half an hour on, it reads its past again");
  assert.equal(chart.querySelector(".axis span").textContent, new Intl.DateTimeFormat("en", { hour: "numeric", minute: "2-digit" })
    .format(Date.now() - 24 * hour), "its hours move on with the clock");

  page.push({ changed: { "sensor.shed": sensor("sensor.shed", "8") } });
  await page.tick(20);
  assert.equal(page.$("#shed").dataset.kind, "line", "a holder fills once its entity is there");
  assert.deepEqual(reads().at(-1).ids, ["sensor.shed"]);
  page.window.location.hash = "#cellar";
  await page.tick(40);
  assert.deepEqual(reads().at(-1).ids, ["switch.pump"], "a chart of another view reads once its view shows");
  assert.ok(page.$("#pump .band svg"), "a band, with data-kind band");
  assert.deepEqual(page.errors(), []);
});

test("the past of an entity is read once for every chart of it, and a more-info view opened again shows it at once", async (t) => {
  const seconds = (at) => at / 1000;
  const hall = entity("sensor.hall", "20", { friendly_name: "Hall", unit_of_measurement: "°C", device_class: "temperature" });
  const heaters = Object.fromEntries(["a", "b", "c", "d", "e", "f"].map((name) => [`climate.${name}`, entity(`climate.${name}`, "heat", { current_temperature: 20 })]));
  const page = await board(t,
    [INFO, `<section data-view="home"><div class="chart" data-chart="sensor.hall"></div>
      ${Object.keys(heaters).map((id) => `<div class="chart" data-chart="${id}" data-attribute="current_temperature" data-format="temp"></div>`).join("")}</section>`],
    { states: { "sensor.hall": hall, ...heaters } });
  const reads = () => page.sent.filter((message) => message.what === "history");
  assert.deepEqual(reads().map(({ ids, attribute }) => [ids, attribute]), [[["sensor.hall"], undefined], ...Object.keys(heaters).map((id) => [[id], "current_temperature"])],
    "each on its own, so that none falls to a limit of the app");
  for (const { id, ids: [entity] } of reads()) {
    native(page, { t: "result", id, ok: true, response: { [entity]: [{ s: "18", lu: seconds(NOW - 5 * 36e5) }] } });
  }
  await page.tick(20);
  const ranges = () => [...page.document.querySelectorAll("section .range")].map((range) => range.textContent);
  assert.deepEqual(ranges(), Array(7).fill("18° to 20°"), "every chart says its own range");

  for (const time of ["first", "second"]) {
    await showInfo(page, { from: "home", ids: ["sensor.hall"] });
    assert.ok(page.$(".info-body .line").getAttribute("d"), `${time} opening`);
  }
  assert.equal(reads().length, 7);
  assert.deepEqual(page.errors(), []);
});

test("a chart whose entity Home Assistant keeps no past of says so, and one whose past cannot be read until it can", async (t) => {
  const hour = 36e5;
  const page = await board(t,
    [`<div id="line" class="chart" data-chart="sensor.hall"></div><div id="band" class="chart" data-chart="switch.pump" data-kind="band"></div>
      <div id="list" class="chart" data-chart="sensor.mode" data-kind="list"></div>`],
    { states: {
      "sensor.hall": entity("sensor.hall", "20", { unit_of_measurement: "°C" }), "switch.pump": entity("switch.pump", "off"), "sensor.mode": entity("sensor.mode", "eco"),
    } });
  const text = (selector) => page.$(selector)?.textContent;
  const reads = () => page.sent.filter((message) => message.what === "history");
  for (const { id } of reads()) native(page, { t: "result", id, ok: true, response: {} });
  await page.tick(20);
  assert.deepEqual([text("#line .range"), text("#band .value"), text("#band .changes"), text("#list .changes")],
    ["No history yet", "–", "No history yet", "No history yet"], "not that it stayed the same all the time");

  await page.tick(31 * 6e4, 3e4);
  const again = reads().slice(3);
  assert.deepEqual(again.map(({ ids }) => ids[0]), ["sensor.hall", "switch.pump", "sensor.mode"], "after half an hour it asks again");
  for (const { id } of again) native(page, { t: "result", id, ok: false, error: "offline", code: "read" });
  await page.tick(20);
  assert.equal(text("#band .range"), "Last 24 h", "a past that was read stays while a new one cannot be");
  const fresh = await board(t, [`<div class="chart" data-chart="switch.pump" data-kind="band"></div>`], { states: { "switch.pump": entity("switch.pump", "off") } });
  const history = () => fresh.sent.filter((message) => message.what === "history");
  native(fresh, { t: "result", id: history()[0].id, ok: false, error: "offline", code: "read" });
  await fresh.tick(20);
  assert.equal(fresh.$(".range").textContent, "History not available");
  await fresh.tick(6e4, 1000);
  native(fresh, { t: "result", id: history()[1].id, ok: true, response: { "switch.pump": [{ s: "off", lu: (Date.now() - 20 * hour) / 1000 }] } });
  await fresh.tick(20);
  assert.deepEqual([fresh.$(".range").textContent, fresh.$(".value").textContent], ["Last 24 h", "Off all the time"]);
});

test("a band says when it was on in its hours: the last three times, the one that runs since it began, then what it is since", async (t) => {
  const hour = 36e5;
  const seconds = (at) => at / 1000;
  const clock = new Intl.DateTimeFormat("en", { hour: "2-digit", minute: "2-digit" });
  const date = new Intl.DateTimeFormat("en", { weekday: "short", day: "numeric", month: "short" });
  const today = (at) => new Date(at).toDateString() === new Date(NOW).toDateString();
  const stamp = (at) => (today(at) ? clock.format(at) : today(at + 24 * hour) ? `yesterday ${clock.format(at)}` : `${date.format(at)}, ${clock.format(at)}`);
  const from = (start, end) => `from ${clock.format(start)} to ${clock.format(end)}${today(start) ? "" : " yesterday"}`;
  const at = (ago) => new Date(NOW - ago).toISOString();
  const page = await board(t,
    [`<div id="pump" class="chart" data-chart="switch.pump" data-kind="band"></div>
      <div id="robot" class="chart" data-chart="vacuum.robot" data-kind="band" data-word="out" data-none="Never out" data-states="cleaning returning"></div>
      <div id="gate" class="chart" data-chart="switch.gate" data-kind="band"></div>`],
    { states: {
      "switch.pump": { ...entity("switch.pump", "on"), last_changed: at(2 * hour) },
      "vacuum.robot": { ...entity("vacuum.robot", "docked"), last_changed: at(140 * 6e4) },
      "switch.gate": { ...entity("switch.gate", "off"), last_changed: at(40 * hour) },
    } },
  );
  const pasts = {
    "switch.pump": [{ s: "off", lu: seconds(NOW - 24 * hour) }, { s: "on", lu: seconds(NOW - 6 * hour) }, { s: "off", lu: seconds(NOW - 5 * hour) },
      { s: "on", lu: seconds(NOW - 2 * hour) }],
    "vacuum.robot": [{ s: "docked", lu: seconds(NOW - 24 * hour) }, { s: "cleaning", lu: seconds(NOW - 3 * hour) },
      { s: "returning", lu: seconds(NOW - 150 * 6e4) }, { s: "docked", lu: seconds(NOW - 140 * 6e4) }],
    "switch.gate": [{ s: "off", lu: seconds(NOW - 24 * hour) }],
  };
  for (const { id, ids: [entity] } of page.sent.filter((message) => message.what === "history")) {
    native(page, { t: "result", id, ok: true, response: { [entity]: pasts[entity] } });
  }
  await page.tick(20);
  const words = (id) => page.$(`#${id} .changes`).textContent;
  assert.equal(words("pump"), `On ${from(NOW - 6 * hour, NOW - 5 * hour)} and again since ${stamp(NOW - 2 * hour)}.`);
  assert.equal(words("robot"), `Out ${from(NOW - 3 * hour, NOW - 140 * 6e4)}.`, "cleaning and returning meet, so they are one time out");
  assert.equal(words("gate"), `Off since ${stamp(NOW - 40 * hour)}.`, "never on in its hours, it says since when it is as it is");

  page.push({ changed: { "vacuum.robot": { ...entity("vacuum.robot", "error"), last_changed: at(0) } } });
  await page.tick(20);
  assert.equal(words("robot"), `Out ${from(NOW - 3 * hour, NOW - 140 * 6e4)}. Error since ${stamp(NOW)}.`, "what came after its last time out");
  assert.deepEqual(page.errors(), []);
});

test("a speaker's more-info view steers its twin while the twin plays its queue, and keeps the device's volume and sources", async (t) => {
  const position = { media_duration: 200, media_position: 50, media_position_updated_at: new Date(NOW).toISOString() };
  const page = await board(t,
    [INFO,
      `<div class="sheet" id="speakers" popover><div class="grid">
        <button class="tile media" data-speaker="media_player.hall" data-twin="media_player.hall_ma"><span class="text"><span class="name">Hall</span></span></button>
      </div></div>`],
    {
      states: {
        "media_player.hall": entity("media_player.hall", "on", {
          friendly_name: "Hall", volume_level: 0.4, supported_features: 4 | 128 | 256 | 2048, source_list: ["TV", "Bluetooth"], source: "TV",
        }),
        "media_player.hall_ma": entity("media_player.hall_ma", "playing", {
          friendly_name: "Hall queue", media_title: "Song", app_id: "music_assistant", supported_features: 1 | 16 | 32 | 16384, ...position,
        }),
      },
    },
  );
  await showInfo(page, { from: "home", ids: ["media_player.hall"] });
  const body = page.$(".info-body");
  const steered = (selector) => [...body.querySelectorAll(selector)].map((element) => element.dataset.entity);
  assert.deepEqual(steered(".transport [data-action]"), ["media_player.hall_ma", "media_player.hall_ma", "media_player.hall_ma"],
    "its keys go to the twin that plays");
  assert.equal(body.querySelector("[data-now]").dataset.now, "media_player.hall_ma");
  assert.equal(body.querySelector(".title").textContent, "Song");
  assert.deepEqual(steered("[data-drag='volume']"), ["media_player.hall"], "the device keeps its volume");
  assert.deepEqual([...new Set(steered(".chips [data-action]"))], ["media_player.hall"], "and its sources");
  assert.deepEqual(steered(".tile[data-action='media_player.toggle']"), ["media_player.hall"], "and its power");

  const bar = body.querySelector(".progress");
  const times = body.querySelector(".times");
  assert.ok(!bar.hasAttribute("data-idle") && !times.hasAttribute("data-idle"), "what plays shows how far it is");
  assert.equal(times.firstElementChild.textContent, "0:50");
  assert.equal(times.lastElementChild.textContent, "3:20");
  const filled = () => Number(bar.firstElementChild.style.transform.match(/scaleX\((.+)\)/)[1]).toFixed(2);
  assert.equal(filled(), "0.25");
  await page.tick(2000);
  assert.equal(times.firstElementChild.textContent, "0:52", "the time steps each second");
  assert.equal(filled(), "0.26", "and the bar with it");

  page.push({ changed: { "media_player.hall_ma": entity("media_player.hall_ma", "idle", { friendly_name: "Hall queue" }) } });
  await page.tick(40);
  assert.equal(body.querySelector("[data-now]").dataset.now, "media_player.hall", "once the twin stops, the view steers the device again");
  assert.ok(body.querySelector(".progress").hasAttribute("data-idle") && body.querySelector(".times").hasAttribute("data-idle"),
    "and with nothing to show, the bar and the times rest");
  assert.deepEqual(page.errors(), []);
});
