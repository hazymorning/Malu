import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { native } from "./page.mjs";
import { INFO, board, calls, showInfo } from "./parts.mjs";

// jsdom lays nothing out: each slider of a more-info view is 200 pixels wide, and each band 372, of which the finger has 300.
function layOut(page) {
  for (const slider of page.document.querySelectorAll(".info-body [data-drag]")) {
    Object.defineProperty(slider, "offsetWidth", { value: slider.matches(".tones") ? 372 : 200, configurable: true });
  }
}
const along = (share) => 36 + 300 * share;
const tap = (page, band, share) => page.finger("click", band, along(share), 100, { pointerType: "touch" });
const press = (page, target, key) => target.dispatchEvent(new page.window.KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }));

const bath = (temperature, more = {}) => entity("climate.bath", "heat", {
  friendly_name: "Bath", hvac_modes: ["off", "heat"], hvac_action: "heating", target_temp_step: 0.5, min_temp: 7, max_temp: 23,
  current_temperature: 20, temperature, ...more,
});

test("a heater's dial moves its target with each key at once, sends it once the taps pause, and shakes when it is refused", async (t) => {
  const page = await board(t, [INFO], { states: { "climate.bath": bath(21) } });
  await showInfo(page, ["climate.bath"]);
  const dial = page.$(".info-body .dial[data-dial='climate.bath']");
  const [cooler, warmer] = dial.querySelectorAll("[data-dial-step]");
  const grip = dial.querySelector("[role='slider']");
  const face = () => dial.querySelector(".dial-value .number").textContent;
  const sent = () => calls(page).map(([action, data, id]) => `${action} ${data.temperature} ${id}`);

  assert.equal(face(), "20", "at rest the face shows the room");
  assert.equal(dial.querySelector(".dial-note").textContent, "Target 21°");
  assert.deepEqual([grip.getAttribute("aria-valuenow"), grip.getAttribute("aria-valuetext")], ["21", "21 degrees"]);

  warmer.click();
  warmer.click();
  await page.tick(20);
  assert.equal(face(), "22", "each tap moves the target at once, shown large");
  assert.equal(dial.querySelector(".doing").textContent, "Target");
  await page.tick(400);
  warmer.click();
  await page.tick(680);
  assert.deepEqual(sent(), [], "while the taps go on, nothing is sent");
  await page.tick(40);
  assert.deepEqual(sent(), ["climate.set_temperature 22.5 climate.bath"], "once they pause, the target goes once");

  page.push({ changed: { "climate.bath": bath(21.5) } });
  await page.tick(40);
  assert.equal(face(), "22.5", "a report of a step between moves nothing back");
  page.push({ changed: { "climate.bath": bath(22.5) } });
  await page.tick(1600);
  assert.equal(face(), "20", "once the taps have settled, the face shows the room again");
  assert.equal(dial.querySelector(".dial-note").textContent, "Target 22.5°", "and the new target under it");

  cooler.click();
  await page.tick(720);
  assert.equal(sent().at(-1), "climate.set_temperature 22 climate.bath");
  native(page, { t: "result", id: page.calls().at(-1).id, ok: false, error: "unavailable" });
  await page.tick(40);
  assert.equal(dial.getAttribute("data-error"), "failed", "a target Home Assistant refuses shakes the dial");
  assert.equal(grip.getAttribute("aria-valuenow"), "22.5", "and it shows what is");

  page.push({ changed: { "climate.bath": bath(23) } });
  await page.tick(40);
  assert.ok(warmer.disabled && !cooler.disabled, "at its highest, plus rests");
  page.push({ changed: { "climate.bath": { ...bath(23), state: "off" } } });
  await page.tick(40);
  assert.ok(dial.classList.contains("resting") && warmer.disabled && cooler.disabled, "off, the dial rests");
  assert.equal(grip.tabIndex, -1);
  assert.equal(sent().length, 2);
  assert.deepEqual(page.errors(), []);
});

test("a dial moves only from its first picture on, a heater's ring and a robot's alike", async (t) => {
  const page = await board(t, [INFO], { states: {
    "climate.bath": bath(21), "vacuum.rover": entity("vacuum.rover", "cleaning", { friendly_name: "Rover", supported_features: 8212 }),
    "sensor.rover_done": entity("sensor.rover_done", "40", { unit_of_measurement: "%" }),
  } });
  for (const [holds, id, ...more] of [["data-dial", "climate.bath"], ["data-vacuum", "vacuum.rover", "sensor.rover_done"]]) {
    page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: [id, ...more] }));
    page.window.location.hash = "#info";
    const dial = () => page.$(`.info-body .dial[${holds}="${id}"]`);
    while (!dial()) await page.tick(1);
    assert.ok(!dial().classList.contains("placed"), `${id} stands still as it comes`);
    await page.tick(48);
    assert.ok(dial().classList.contains("placed"), id);
    page.window.location.hash = "#home";
    await page.tick(40);
  }
  assert.deepEqual(page.errors(), []);
});

test("a heater that rests for an open window looks like one that is off, its mode as well, and says what stands open", async (t) => {
  const contact = (state, changed) => ({ ...entity("binary_sensor.window", state, { friendly_name: "Bath window", device_class: "window" }), last_changed: changed });
  const page = await board(t, [INFO], { states: {
    "climate.bath": bath(21), "binary_sensor.window": contact("off", "2026-12-15T08:00:00Z"), "sensor.bath": entity("sensor.bath", "19.5", { device_class: "temperature" }),
  } });
  await showInfo(page, ["climate.bath", "sensor.bath", "binary_sensor.window"]);
  const dial = () => page.$(".info-body .dial");
  const says = () => [".dial-label", ".dial-note"].map((part) => dial().querySelector(part).textContent);
  const modes = () => [...page.document.querySelectorAll(".info-body [data-hvac]")]
    .map((key) => [key.textContent, key.classList.contains("on"), key.getAttribute("aria-pressed")]);
  const [off, heat] = [["Off", false, "false"], ["Heat", true, "true"]];
  assert.deepEqual([...page.document.querySelectorAll(".info-body .chart")].map((chart) => chart.dataset.chart).filter((id) => /window/.test(id)), [],
    "the window is no reading of the room");
  assert.deepEqual(says(), ["InsideHeating", "Target 21°"]);
  assert.deepEqual(modes(), [off, heat]);

  page.push({ changed: { "climate.bath": bath(21, { hvac_action: "idle" }), "binary_sensor.window": contact("on", "2026-12-15T09:00:00Z") } });
  await page.tick(40);
  assert.ok(dial().classList.contains("paused") && dial().classList.contains("resting"), "without a knob, keys and a color of its own");
  assert.equal(dial().querySelectorAll(".dial-ticks .lit").length, 0);
  assert.deepEqual(says(), ["InsideOff", "Window open"]);
  assert.deepEqual(modes(), [off, ["HeatPaused", false, "false"]], "the mode it waits in is not on and says so");

  page.push({ changed: { "climate.bath": bath(21, { hvac_action: undefined }) } });
  await page.tick(40);
  assert.ok(!dial().classList.contains("resting"), "one that does not tell whether it heats may well do so");
  assert.deepEqual(says(), ["Inside", "Window open · Target 21°"]);
  assert.deepEqual(modes(), [off, heat]);
  dial().querySelectorAll("[data-dial-step]")[1].click();
  await page.tick(20);
  assert.ok(!dial().classList.contains("paused"), "a target set stands there large");
  assert.deepEqual(says(), ["Target", "Inside 19.5°"]);

  await page.tick(720);
  page.push({ changed: { "climate.bath": bath(21.5), "binary_sensor.window": contact("off", "2026-12-15T09:10:00Z") } });
  await page.tick(1600);
  assert.ok(!dial().classList.contains("paused"));
  assert.deepEqual(says(), ["InsideHeating", "Target 21.5°"]);
  assert.deepEqual(page.errors(), []);
});

test("a finger turns a heater's knob around the ring and the target goes as it lets go; the keyboard's keys step it", async (t) => {
  const page = await board(t, [INFO], { states: { "climate.bath": bath(21) } });
  await showInfo(page, ["climate.bath"]);
  const dial = page.$(".info-body .dial[data-dial='climate.bath']");
  const grip = dial.querySelector(".dial-grip");
  // jsdom lays nothing out: the ring stands 320 wide at 100, 100, its middle at 260, 260.
  dial.getBoundingClientRect = () => ({ left: 100, top: 100, width: 320, height: 320, right: 420, bottom: 420 });
  const at = (value) => {
    const turn = (((value - 7) / 16 - 0.5) * 270 * Math.PI) / 180;
    return [260 + 120 * Math.sin(turn), 260 - 120 * Math.cos(turn)];
  };
  const face = () => dial.querySelector(".dial-value .number").textContent;
  const sent = () => calls(page).map(([, data]) => data.temperature);
  assert.equal(dial.querySelector(".dial-knob").style.rotate, "101.25deg", "the grip stands where 21 is on the ring");

  page.finger("pointerdown", grip, ...at(21));
  page.finger("pointermove", grip, ...at(19));
  page.finger("pointermove", grip, ...at(15));
  await page.tick(20);
  assert.equal(face(), "15", "the face shows large where the knob is");
  assert.equal(dial.querySelector(".dial-knob").style.rotate, "0deg", "and the grip goes along");
  assert.ok(dial.classList.contains("turning"));
  assert.equal(grip.getAttribute("aria-valuenow"), "15");
  assert.deepEqual(sent(), [], "a heater hears nothing while the finger turns");
  page.finger("pointerup", grip, ...at(15));
  await page.tick(20);
  assert.deepEqual(sent(), [15], "the target goes as the finger lets go");
  assert.ok(!dial.classList.contains("turning"));

  page.finger("pointerdown", grip, ...at(15));
  page.finger("pointermove", grip, ...at(22));
  page.finger("pointermove", grip, 260, 400);
  await page.tick(20);
  assert.equal(face(), "23", "at the opening below, the knob stays at the end it came from");
  page.finger("pointermove", grip, ...at(8));
  await page.tick(20);
  assert.equal(face(), "23", "and does not jump across it");
  page.finger("pointermove", grip, ...at(17));
  page.finger("pointercancel", grip, ...at(17));
  await page.tick(20);
  assert.deepEqual(sent(), [15, 17], "taken away by the system, the dial keeps the value where the finger was");

  page.finger("pointerdown", grip, ...at(17));
  page.finger("pointermove", grip, ...at(21));
  page.finger("pointerup", grip, ...at(21));
  await page.tick(20);
  assert.deepEqual(sent(), [15, 17, 21], "turned back to what Home Assistant reports, it still sends: 17 is on its way");

  page.push({ changed: { "climate.bath": bath(21) } });
  await page.tick(1600);
  const key = (name) => grip.dispatchEvent(new page.window.KeyboardEvent("keydown", { key: name, bubbles: true, cancelable: true }));
  assert.equal(key("ArrowUp"), false, "a key the dial takes does nothing else");
  key("ArrowUp");
  key("PageUp");
  await page.tick(20);
  assert.equal(face(), "23", "arrows step by the heater's own step, a page by a degree");
  key("Home");
  await page.tick(720);
  assert.deepEqual(sent().at(-1), 7, "home is the lowest");
  assert.equal(key("Tab"), true, "other keys are left alone");
  assert.deepEqual(page.errors(), []);
});

test("a heater that keeps the room between two temperatures says both, and each has a slider that sends the two together", async (t) => {
  const air = (low, high, more = {}) => bath(null, { target_temp_low: low, target_temp_high: high, hvac_modes: ["off", "heat", "heat_cool"], max_temp: 27, ...more });
  const ranged = (low, high, more) => ({ ...air(low, high, more), state: "heat_cool" });
  const page = await board(t, [INFO, `<p data-show="climate.bath thermostat" data-view="info"></p>`], { states: { "climate.bath": ranged(20, 24) } });
  await showInfo(page, ["climate.bath"]);
  assert.equal(page.$(".dial-note").textContent, "Target 20° to 24°");
  assert.equal(page.$("[data-show='climate.bath thermostat']").textContent, "20° · Target 20° to 24° · Heating");
  assert.equal(page.$(".dial-value .number").textContent, "20", "over the temperature of the room");
  const slider = (end) => page.$(`.info-body .level-row [data-drag="target_temp_${end}"]`);
  const told = (end) => slider(end).querySelector(".text").textContent;
  assert.deepEqual([told("low"), told("high")], ["Heat to20°", "Cool to24°"]);
  layOut(page);
  // The 20 degrees there are to choose from lie on 200 pixels.
  const drag = async (end, degrees) => {
    page.finger("pointerdown", slider(end), 100);
    page.finger("pointermove", slider(end), 100 + 10 * degrees);
    page.finger("pointerup", slider(end), 100 + 10 * degrees);
    assert.deepEqual(calls(page).length, sent, "nothing goes out before it rests");
    await page.tick(1600);
    sent = calls(page).length;
    return calls(page).at(-1);
  };
  let sent = 0;
  assert.deepEqual(await drag("low", 1.6), ["climate.set_temperature", { target_temp_low: 21.5, target_temp_high: 24 }, "climate.bath"], "in steps of the heater");
  assert.equal(page.$(".dial-note").textContent, "Target 21.5° to 24°", "the ring says it as well");
  assert.deepEqual((await drag("high", 2))[1], { target_temp_low: 21.5, target_temp_high: 26 });
  assert.deepEqual((await drag("high", -7))[1], { target_temp_low: 19, target_temp_high: 19 }, "one that passes the other takes it along");
  slider("low").nextElementSibling.click();
  slider("low").nextElementSibling.click();
  await page.tick(720);
  assert.deepEqual(calls(page).slice(sent).map(([, data]) => data), [{ target_temp_low: 20, target_temp_high: 20 }], "and quick taps on plus go as one");

  page.push({ changed: { "climate.bath": bath(21) } });
  await page.tick(7000, 100);
  assert.equal(slider("low"), null, "with one target again, its ring is all it needs");
  assert.equal(page.$(".dial-note").textContent, "Target 21°");
  assert.deepEqual(page.errors(), []);
});

const lamp = (state, more = {}) => entity("light.desk", state, {
  friendly_name: "Desk", supported_color_modes: ["color_temp", "hs"], min_color_temp_kelvin: 2000, max_color_temp_kelvin: 6500, ...more,
});
const lit = (brightness, more = {}) => lamp("on", { brightness, color_mode: "color_temp", color_temp_kelvin: 2700, hs_color: [30, 60], ...more });

async function lightPage(t, state) {
  const page = await board(t, [INFO], { states: { "light.desk": state } });
  await showInfo(page, ["light.desk"]);
  layOut(page);
  return page;
}

test("a light is its tile as a large card: a finger dims it, a tap and its key switch it, and it says large what it gives", async (t) => {
  const page = await lightPage(t, lit(128));
  const card = page.$(".info-body .beam .tile");
  const power = page.$(".info-body .beam .round");
  const face = () => card.querySelector(".number").textContent + card.querySelector(".unit").textContent;
  const sent = () => calls(page).filter(([action]) => action === "light.turn_on").map(([, data]) => data.brightness_pct);

  assert.equal(face(), "50%");
  assert.equal(card.querySelector(".fill").style.getPropertyValue("--level"), "128");
  assert.match(card.style.getPropertyValue("--tone"), /^rgb\(/, "in the tone of its light");
  assert.deepEqual(["role", "aria-label", "aria-valuetext"].map((name) => card.getAttribute(name)), ["slider", "Brightness Desk", "50%"]);

  page.finger("pointerdown", card, 100);
  page.finger("pointermove", card, 160);
  await page.tick(20);
  assert.deepEqual([face(), sent()], ["80%", [80]], "it follows the finger from where it was");
  page.finger("pointermove", card, 40);
  page.finger("pointermove", card, -20);
  assert.equal(face(), "Off", "down to off");
  page.finger("pointermove", card, 90);
  page.finger("pointerup", card, 90);
  card.click();
  await page.tick(20);
  assert.deepEqual([face(), sent()], ["45%", [80, 45]], "the last goes as it lets go, and the click that ends the drag switches nothing");

  // A finger that moves up or down scrolls the page, and the engine takes it away from the card.
  page.finger("pointerdown", card, 100);
  page.finger("pointermove", card, 104, 160);
  page.finger("pointercancel", card, 104, 160);
  assert.deepEqual(sent(), [80, 45], "a scroll sets nothing");

  await page.tick(420);
  assert.equal(power.getAttribute("aria-pressed"), "true", "its key is on as the light is");
  power.click();
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"]);
  assert.deepEqual([face(), power.getAttribute("aria-pressed")], ["Off", "false"], "it shows at once what the key does, not what was being set");

  page.push({ changed: { "light.desk": lit(128) } });
  await page.tick(7000, 100);
  press(page, card, "ArrowUp");
  press(page, card, "PageUp");
  press(page, card, "ArrowDown");
  await page.tick(20);
  assert.deepEqual([face(), sent().slice(2)], ["59%", [51, 60, 59]], "a keyboard moves it by a percent, and to the next ten");
  await page.tick(1600);
  card.click();
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"], "a tap switches it, as on any tile");
  assert.deepEqual(page.errors(), []);
});

test("a light that is off says so and comes on under a finger; one that cannot dim has only its switch", async (t) => {
  const page = await lightPage(t, lamp("off"));
  const card = page.$(".info-body .beam .tile");
  const face = () => card.querySelector(".number").textContent + card.querySelector(".unit").textContent;
  assert.equal(face(), "Off");
  assert.equal(card.style.getPropertyValue("--tone"), "", "without light it has no tone");
  assert.deepEqual([...page.document.querySelectorAll(".info-body .tones")].map((band) => band.classList.contains("on")), [false, false]);

  page.finger("pointerdown", card, 100);
  page.finger("pointermove", card, 152);
  page.finger("pointerup", card, 152);
  await page.tick(20);
  const [call] = page.calls();
  assert.deepEqual([call.action, call.data], ["light.turn_on", { brightness_pct: 26 }]);
  native(page, { t: "result", id: call.id, ok: false, error: "unavailable" });
  await page.tick(1600);
  assert.equal(card.getAttribute("data-error"), "failed", "one that Home Assistant refuses shakes the card");
  assert.equal(face(), "Off", "and it shows what is");

  page.push({ changed: { "light.desk": lamp("on", { supported_color_modes: ["onoff"], color_mode: "onoff" }) } });
  await showInfo(page, ["light.desk"]);
  const plain = page.$(".info-body .beam .tile");
  assert.equal(plain.querySelector(".number").textContent, "On");
  assert.deepEqual([plain.dataset.drag, plain.getAttribute("role"), plain.querySelector(".fill"), page.$(".info-body .tones")], [undefined, null, null, null]);
  plain.click();
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"]);
});

test("a light's whites and colors lie in bands: it goes where a tap lands, and the band of the other mode is pale", async (t) => {
  const page = await lightPage(t, lit(200));
  const card = page.$(".info-body .beam .tile");
  const [white, hue] = ["white", "hue"].map((kind) => page.$(`.info-body .tones[data-drag="${kind}"]`));
  const told = (band) => band.closest(".block").querySelector(".tone-value").textContent;
  const on = () => [white, hue].map((band) => band.classList.contains("on"));
  assert.deepEqual([told(white), told(hue), on()], ["Warm · 2700 K", "", [true, false]], "it shines white, in no color");
  assert.deepEqual([white.getAttribute("aria-label"), white.getAttribute("aria-valuetext"), hue.getAttribute("aria-valuetext")], ["White Desk", "Warm · 2700 K", "Off"]);

  tap(page, white, 0.5);
  await page.tick(20);
  assert.deepEqual(calls(page), [["light.turn_on", { color_temp_kelvin: 4300 }, "light.desk"]], "white goes in steps of 100 K");
  assert.equal(told(white), "Neutral · 4300 K");
  await page.tick(1600);
  press(page, white, "ArrowUp");
  press(page, white, "PageUp");
  await page.tick(20);
  assert.deepEqual(calls(page).slice(1).map(([, data]) => data.color_temp_kelvin), [4400, 5000], "and so does a keyboard");

  await page.tick(1600);
  const before = card.style.getPropertyValue("--tone");
  tap(page, hue, 0.6);
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.turn_on", { hs_color: [215, 80] }, "light.desk"], "from white, a clear color");
  assert.deepEqual([told(hue), told(white), on()], ["Blue", "", [false, true]], "at once it shines in color");
  assert.notEqual(card.style.getPropertyValue("--tone"), before, "and so does its card");

  page.push({ changed: { "light.desk": lit(200, { color_mode: "hs", hs_color: [215, 60] }) } });
  await page.tick(7000, 100);
  page.finger("pointerdown", hue, along(0.2));
  page.finger("pointermove", hue, along(0.3));
  page.finger("pointermove", hue, along(0.35));
  page.finger("pointermove", hue, 900);
  page.finger("pointerup", hue, 900);
  assert.deepEqual(calls(page).slice(4).map(([, data]) => data.hs_color), [[108, 60], [359, 60]], "a finger takes it along, and it keeps how strong it is");
  page.finger("pointerdown", white, along(0.5));
  page.finger("pointermove", white, along(0.5) + 3, 180);
  page.finger("pointercancel", white, along(0.5) + 3, 180);
  assert.equal(calls(page).length, 6, "a scroll across a band sets nothing");
  hue.click();
  assert.equal(calls(page).length, 6, "nor does a click that says no place");
  page.push({ changed: { "light.desk": lit(200, { color_mode: "hs", hs_color: [360, 100] }) } });
  await page.tick(7000, 100);
  assert.equal(card.style.getPropertyValue("--tone"), "oklch(82% .095 25.0)", "the circle of the hues closes");
  assert.deepEqual(page.errors(), []);
});
