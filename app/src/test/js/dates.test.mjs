import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { respond } from "./page.mjs";
import { INFO, board, showInfo } from "./parts.mjs";

const clock = (time) => new Intl.DateTimeFormat("en", { hour: "2-digit", minute: "2-digit" }).format(new Date(time));

// A date begins at midnight where the phone is, west of Greenwich as well as east of it.
for (const zone of ["Europe/Berlin", "America/New_York"]) {
  test(`a date without a time is that day and shows no time, in ${zone}`, async (t) => {
    process.env.TZ = zone;
    const allDay = (message, start, end, state = "off") => entity(`calendar.${message.toLowerCase()}`, state,
      { message, all_day: true, start_time: `${start} 00:00:00`, end_time: `${end} 00:00:00` });
    const page = await board(t,
      [`<a href="#home" data-view-link="home">Home</a><section class="info" data-view="info"><a href="#info" data-view-link="info" hidden></a>
          <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div></section>`,
        `<p id="trip" data-show="input_datetime.trip when"></p><p id="alarm" data-show="input_datetime.alarm when"></p>
          <p id="waste" data-show="calendar.waste event"></p><p id="party" data-today="calendar.party"></p>
          <div id="days" class="days" data-forecast="weather.home"></div>`],
      { states: {
        "input_datetime.trip": entity("input_datetime.trip", "2026-12-24"), "input_datetime.alarm": entity("input_datetime.alarm", "2026-12-16 07:30:00"),
        "calendar.waste": allDay("Waste", "2026-12-16", "2026-12-17"), "calendar.party": allDay("Party", "2026-12-15", "2026-12-16", "on"),
        "weather.home": entity("weather.home", "sunny", { supported_features: 1 }),
      } },
    );
    const text = (id) => page.$(`#${id}`).textContent;
    assert.equal(text("trip"), "Thu, Dec 24");
    assert.equal(text("alarm"), `Tomorrow, ${clock("2026-12-16T07:30")}`);
    assert.equal(text("waste"), "Waste · Tomorrow");
    assert.equal(text("party"), "Tuesday, December 15 · Party", "a whole day ends at no time worth a word");
    const answer = (action, response) => respond(page, page.calls().findLast((call) => call.action === action), response);
    answer("weather.get_forecasts", { "weather.home": { forecast: ["2026-12-14", "2026-12-15", "2026-12-16"].map((datetime) => ({ datetime, temperature: -3.4 })) } });
    await page.tick(20);
    assert.deepEqual([...page.document.querySelectorAll(".day .name")].map((day) => day.textContent), ["Today", "Tomorrow"]);
    assert.equal(page.$(".day .high").textContent, "\u22123°", "with a minus sign, not a hyphen");

    page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: ["calendar.waste"] }));
    page.window.location.hash = "#info";
    await page.tick(40);
    answer("calendar.get_events", { "calendar.waste": { events: [
      { summary: "Christmas", start: "2026-12-24", end: "2026-12-25" }, { summary: "Waste", start: "2026-12-16", end: "2026-12-17" },
    ] } });
    await page.tick(20);
    assert.deepEqual([...page.document.querySelectorAll(".info [data-block='events'] .status")].map((status) => status.textContent),
      ["Thu, Dec 24, all day", "Tomorrow, all day"]);
    assert.deepEqual(page.errors(), []);
  });
}

test("tomorrow is the next day of the calendar, also when the clocks change in between", async (t) => {
  process.env.TZ = "Europe/Berlin";
  // The day on which the clocks go back has 25 hours, so 24 hours after its first half hour it is still that day.
  const now = new Date("2026-10-25T00:30").getTime();
  assert.equal(new Date(now + 864e5).getDate(), 25);
  const page = await board(t, [`<p id="next" data-show="input_datetime.next when"></p>`],
    { now, states: { "input_datetime.next": entity("input_datetime.next", "2026-10-26 09:00:00") } });
  assert.equal(page.$("#next").textContent, `Tomorrow, ${clock("2026-10-26T09:00")}`);
});

test("a door says how long it has been open, and a person since when they are where they are, but for a start of Home Assistant", async (t) => {
  process.env.TZ = "Europe/Berlin";
  const now = new Date("2026-12-15T18:00").getTime();
  const MINUTE = 6e4;
  const LENGTHS = { 0.2: "1 min", 59: "59 min", 60: "1 h", 100: "1½ h", 2850: "47½ h", 2900: "2 days", 10080: "7 days" };
  const since = (id, state, minutes, more) => ({ ...entity(id, state, more), last_changed: new Date(now - minutes * MINUTE).toISOString() });
  const doors = Object.keys(LENGTHS).map((minutes, i) => since(`binary_sensor.d${i}`, "on", minutes, { device_class: "door" }));
  const people = [["home", 9.5 * 60], ["not_home", 20 * 60], ["Work", 3 * 1440], ["unavailable", 60]].map(([state, minutes], i) => since(`person.p${i}`, state, minutes));
  const started = [since("binary_sensor.early", "on", 700, { device_class: "window" }), since("person.early", "home", 700), entity("sensor.uptime", new Date(now - 702 * MINUTE).toISOString())];
  const all = [...doors, ...people, ...started, since("binary_sensor.shut", "off", 90, { device_class: "door" })];
  const page = await board(t, [all.map(({ entity_id: id }) => `<p id="${id}" data-show="${id} ${id.startsWith("person") ? "stays" : "opening"}"></p>`).join("")],
    { now, states: Object.fromEntries(all.map((each) => [each.entity_id, each])) });
  const text = (id) => page.document.getElementById(id).textContent;
  assert.deepEqual(doors.map(({ entity_id: id }) => text(id)), Object.values(LENGTHS).map((length) => `Open · ${length}`));
  assert.deepEqual(people.map(({ entity_id: id }) => text(id)), [`Home since ${clock(now - 9.5 * 60 * MINUTE)}`, "Away since yesterday", "Work for 3 days", "Offline"]);
  assert.deepEqual(["binary_sensor.shut", "binary_sensor.early", "person.early"].map(text), ["Closed", "Open", "Home"], "as it starts, it reports everything as new");
  assert.deepEqual(page.errors(), []);
});

test("a warning of the weather says what comes in normal spelling, and until when or from when; its more-info view tells all of each, the worst first", async (t) => {
  process.env.TZ = "Europe/Berlin";
  const now = new Date("2026-12-15T09:30").getTime();
  const warnings = (state, ...list) => entity("sensor.warnings", state, { friendly_name: "Warnings", warning_count: list.length, ...Object.assign({}, ...list.map((each, i) =>
    Object.fromEntries(Object.entries(each).map(([key, value]) => [`warning_${i + 1}_${key}`, value])))) });
  const frost = { name: "FROST", level: 1, start: "2026-12-14T18:00:00+01:00", end: "2026-12-15T11:00:00+01:00", description: "Es tritt Frost auf.", instruction: null };
  const storm = { name: "SCHWERES GEWITTER mit ORKANBÖEN und extrem heftigem STARKREGEN", level: 3, start: "2026-12-16T12:00:00+01:00", end: "2026-12-16T20:00:00+01:00",
    description: "Es besteht <Gefahr>.", instruction: "Bleiben Sie drinnen." };
  const page = await board(t, [INFO, `<button class="tile heat wide when-on" id="tile" data-entity="sensor.warnings" data-name="Weather warning" data-count="sensor.warnings>0" data-mark data-info>
    <span class="text"><span class="name"><span data-show="sensor.warnings warning"></span></span><span class="status"><span data-show="sensor.warnings warned"></span></span></span></button>`],
  { now, states: { "sensor.warnings": warnings("0") } });
  const tile = page.$("#tile");
  const words = () => [tile.classList.contains("on"), tile.querySelector(".name").textContent, tile.querySelector(".status").textContent];
  const tell = async (...given) => {
    page.push({ changed: { "sensor.warnings": warnings(...given) } });
    await page.tick(20);
    return words();
  };
  assert.deepEqual(words(), [false, "No warning", ""]);
  assert.deepEqual(await tell("1", frost), [true, "Frost", `Warning until ${clock("2026-12-15T11:00")}`]);
  assert.deepEqual(await tell("3", frost, storm), [true, "Schweres Gewitter mit Orkanböen und extrem heftigem Starkregen", `Warning from Wed ${clock("2026-12-16T12:00")}`]);
  assert.deepEqual(await tell("2"), [true, "Warning", ""], "a level without a warning by name");
  assert.deepEqual(await tell("1", { ...frost, name: "UV-INDEX", start: null, end: null }), [true, "UV-Index", "Warning"]);

  await tell("3", frost, storm);
  await showInfo(page, ["sensor.warnings"]);
  const cards = [...page.document.querySelectorAll(".info-body .chart")].map((card) => [card.querySelector(".value").textContent, ...[...card.querySelectorAll(".said")].map((line) => line.textContent)]);
  assert.deepEqual(cards, [
    ["Schweres Gewitter mit Orkanböen und extrem heftigem Starkregen", `Warning from Wed ${clock("2026-12-16T12:00")}`, "Es besteht <Gefahr>.", "Bleiben Sie drinnen."],
    ["Frost", `Warning until ${clock("2026-12-15T11:00")}`, "Es tritt Frost auf."],
  ]);
  assert.equal(page.reads("history").length, 0, "its past, a level, says nothing");
  assert.deepEqual(page.errors(), []);
});

test("an event shows by what it is about, without the details its title goes on with", async (t) => {
  const TITLES = {
    "Hair > Wash, Cut, Blow-dry": "Hair", "Dentist: check-up": "Dentist", "Dinner with friends at home": "Dinner", "Team - planning": "Team",
    "Birthday Aunt Erika (75)": "Birthday Aunt", "Book club": "Book club", "Check-up Dr. Miller, 2nd floor": "Check-up", "1:1 Anna": "1:1 Anna",
    "Kindergartenabschlussfest": "Kindergartenabschlussfest", "(open) Yoga": "(open) Yoga", "  Garden – winter  ": "Garden",
  };
  const now = new Date(2026, 11, 15, 9).getTime();
  const about = (i) => entity(`calendar.c${i}`, "off", { message: Object.keys(TITLES)[i], start_time: "2026-12-15 18:45:00", end_time: "2026-12-15 19:30:00" });
  const page = await board(t, Object.keys(TITLES).map((_, i) => `<p id="day${i}" data-today="calendar.c${i}"></p><p id="tile${i}" data-show="calendar.c${i} event"></p>`),
    { now, states: Object.fromEntries(Object.keys(TITLES).map((_, i) => [`calendar.c${i}`, about(i)])) });
  const at = clock("2026-12-15T18:45");
  Object.values(TITLES).forEach((topic, i) => {
    assert.equal(page.$(`#day${i}`).textContent, `Tuesday, December 15 · ${topic} at ${at}`);
    assert.equal(page.$(`#tile${i}`).textContent, `${topic} · Today, ${at}`);
  });
  assert.deepEqual(page.errors(), []);
});
