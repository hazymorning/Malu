import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { respond } from "./page.mjs";
import { board } from "./parts.mjs";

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
    assert.deepEqual([...page.document.querySelectorAll(".day .label")].map((day) => day.textContent), ["Today", "Tomorrow"]);
    assert.equal(page.$(".day .temps").textContent, "\u22123°", "with a minus sign, not a hyphen");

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
