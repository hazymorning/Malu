import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { native } from "./page.mjs";
import { INFO, board, calls, showInfo } from "./parts.mjs";

// jsdom lays nothing out: each scale's ticks span 300 pixels from 51.25 on.
function layOut(page) {
  for (const ticks of page.document.querySelectorAll(".dimmer-ticks")) {
    ticks.getBoundingClientRect = () => ({ left: 50, top: 0, width: 302.5, height: 40, right: 352.5, bottom: 40 });
  }
}
const along = (share) => 51.25 + 300 * share;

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

test("a heater that keeps the room between two temperatures says both, and each has a scale that sends the two together", async (t) => {
  const air = (low, high, more = {}) => bath(null, { target_temp_low: low, target_temp_high: high, hvac_modes: ["off", "heat", "heat_cool"], max_temp: 27, ...more });
  const ranged = (low, high, more) => ({ ...air(low, high, more), state: "heat_cool" });
  const page = await board(t, [INFO, `<p data-show="climate.bath thermostat" data-view="info"></p>`], { states: { "climate.bath": ranged(20, 24) } });
  await showInfo(page, ["climate.bath"]);
  assert.equal(page.$(".dial-note").textContent, "Target 20° to 24°");
  assert.equal(page.$("[data-show='climate.bath thermostat']").textContent, "20° · Target 20° to 24° · Heating");
  assert.equal(page.$(".dial-value .number").textContent, "20", "over the temperature of the room");
  const scale = (end) => page.$(`.info-body [data-kind="${end}"]`);
  const told = (end) => scale(end).closest(".block").querySelector(".section-head").textContent;
  assert.deepEqual([told("lowest"), told("highest")], ["Heat to20°", "Cool to24°"]);
  layOut(page);
  const set = async (end, value) => {
    const at = along((value - 7) / 20);
    page.finger("pointerdown", scale(end).querySelector(".dimmer-scale"), at);
    page.finger("pointerup", scale(end).querySelector(".dimmer-scale"), at);
    await page.tick(20);
    return calls(page).at(-1);
  };
  assert.deepEqual(await set("lowest", 21.5), ["climate.set_temperature", { target_temp_low: 21.5, target_temp_high: 24 }, "climate.bath"]);
  assert.equal(page.$(".dial-note").textContent, "Target 21.5° to 24°", "it shows at once");
  assert.deepEqual((await set("highest", 26))[1], { target_temp_low: 21.5, target_temp_high: 26 });
  assert.deepEqual((await set("highest", 19))[1], { target_temp_low: 19, target_temp_high: 19 }, "one that passes the other takes it along");

  page.push({ changed: { "climate.bath": bath(21) } });
  await page.tick(7000, 100);
  assert.equal(scale("lowest"), null, "with one target again, its ring is all it needs");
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

test("a light's brightness follows a finger along its scale while it slides, and a tap sets it where it lands", async (t) => {
  const page = await lightPage(t, lit(128));
  const dial = page.$(".info-body [data-dial='light.desk'][data-kind='light']");
  const scale = dial.querySelector(".dimmer-scale");
  const face = () => dial.querySelector(".dial-value .number").textContent;
  const sent = () => calls(page).filter(([action]) => action === "light.turn_on").map(([, data]) => data.brightness_pct);
  const percentAt = (value) => along((value - 1) / 99);

  assert.equal(face(), "50", "the face shows the brightness");
  assert.equal(dial.style.getPropertyValue("--at"), "0.5");
  assert.equal(dial.querySelector(".dial-label").textContent, "Brightness");
  assert.equal(scale.getAttribute("aria-valuetext"), "50 percent");

  page.finger("pointerdown", scale, percentAt(80));
  page.finger("pointerup", scale, percentAt(80));
  await page.tick(20);
  assert.deepEqual(sent(), [80], "a tap sets the brightness where it lands");
  assert.equal(face(), "80");

  await page.tick(400);
  page.finger("pointerdown", scale, percentAt(80));
  page.finger("pointermove", scale, percentAt(80) + 4, 104);
  assert.deepEqual(sent(), [80], "a finger that has barely moved takes nothing yet");
  page.finger("pointermove", scale, percentAt(60), 104);
  assert.deepEqual(sent(), [80, 60], "a light hears at once as the finger slides");
  page.finger("pointermove", scale, percentAt(40), 104);
  assert.deepEqual(sent(), [80, 60], "then at most every 300 ms");
  await page.tick(320);
  assert.deepEqual(sent(), [80, 60, 40]);
  page.finger("pointermove", scale, percentAt(30), 104);
  page.finger("pointerup", scale, percentAt(30), 104);
  await page.tick(20);
  assert.deepEqual(sent(), [80, 60, 40, 30], "and where the finger lets go");
  assert.equal(face(), "30");

  // A finger that moves up or down scrolls the page, and the engine takes it away from the scale.
  page.finger("pointerdown", scale, percentAt(70));
  page.finger("pointermove", scale, percentAt(70) + 2, 160);
  page.finger("pointercancel", scale, percentAt(70) + 2, 160);
  await page.tick(20);
  assert.deepEqual(sent(), [80, 60, 40, 30], "a scroll sets nothing");
  assert.equal(face(), "30");

  const [darker, brighter] = dial.querySelectorAll("[data-dial-step]");
  page.push({ changed: { "light.desk": lit(77) } });
  await page.tick(1600);
  page.push({ changed: { "light.desk": lit(133) } });
  await page.tick(20);
  assert.equal(face(), "52", "once Home Assistant has reported what was sent, the dial follows it");
  brighter.click();
  await page.tick(20);
  assert.equal(face(), "55", "plus lands on the next fifth");
  darker.click();
  darker.click();
  await page.tick(720);
  assert.deepEqual(sent().at(-1), 45, "and the taps go once they pause");

  const power = dial.querySelector(".power");
  assert.equal(power.getAttribute("aria-pressed"), "true", "its key is on as the light is");
  power.click();
  await page.tick(20);
  assert.equal(power.getAttribute("aria-pressed"), "false");
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"], "and switches it");
  assert.equal(face(), "Off", "and the dial shows at once what it does, not what was being set");
  assert.deepEqual(calls(page).filter(([action]) => action === "light.turn_on").length, 5);
  assert.deepEqual(page.errors(), []);
});

test("a light that is off switches on where a finger lands on its scale, and a refused change shakes the dial", async (t) => {
  const page = await lightPage(t, lamp("off"));
  const dial = page.$(".info-body [data-dial='light.desk'][data-kind='light']");
  const scale = dial.querySelector(".dimmer-scale");
  const [darker, brighter] = dial.querySelectorAll("[data-dial-step]");
  assert.equal(dial.querySelector(".dial-value .number").textContent, "Off");
  assert.ok(darker.disabled && !brighter.disabled, "off, it can only get brighter");
  assert.equal(dial.style.getPropertyValue("--at"), "", "and its knob rests");

  page.finger("pointerdown", scale, along(0.25));
  page.finger("pointerup", scale, along(0.25));
  await page.tick(20);
  const [call] = page.calls();
  assert.deepEqual([call.action, call.data], ["light.turn_on", { brightness_pct: 26 }]);
  native(page, { t: "result", id: call.id, ok: false, error: "unavailable" });
  await page.tick(40);
  assert.equal(dial.getAttribute("data-error"), "failed");
  assert.equal(dial.querySelector(".dial-value .number").textContent, "Off", "it shows what is");

  page.push({ changed: { "light.desk": lamp("off", { supported_color_modes: ["onoff"] }) } });
  await showInfo(page, ["light.desk"]);
  assert.ok(page.$(".info-body .dimmer.plain .power"), "a light that cannot dim has only its key");
  assert.equal(page.$(".info-body .dimmer.plain .dimmer-scale"), null);
  assert.equal(page.$(".info-body .dimmer.plain [data-dial-step]"), null);
});

test("a light's white and colour lie on scales of their own tones; what one sends ends what the other waits on", async (t) => {
  const page = await lightPage(t, lit(200));
  const white = page.$(".info-body [data-kind='white']");
  const hue = page.$(".info-body [data-kind='hue']");
  const told = (scale) => scale.closest(".block").querySelector(".tone-value").textContent;
  assert.equal(told(white), "Warm · 2700 K", "the white it shines in");
  assert.equal(told(hue), "", "and no colour while it shines white");
  assert.ok(white.classList.contains("lit") && !hue.classList.contains("lit"));
  assert.equal(white.querySelectorAll(".dimmer-ticks i").length, 21);
  assert.match(white.querySelector(".dimmer-ticks i").style.getPropertyValue("--tone"), /^rgb\(/, "each tick in its own tone");

  const key = (scale, name) => scale.querySelector("[role='slider']")
    .dispatchEvent(new page.window.KeyboardEvent("keydown", { key: name, bubbles: true, cancelable: true }));
  page.finger("pointerdown", white.querySelector(".dimmer-scale"), along(0.5));
  page.finger("pointerup", white.querySelector(".dimmer-scale"), along(0.5));
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.turn_on", { color_temp_kelvin: 4300 }, "light.desk"], "white goes in steps of 100 K");
  assert.equal(told(white), "Neutral · 4300 K");
  page.push({ changed: { "light.desk": lit(200, { color_temp_kelvin: 4300 }) } });
  await page.tick(1600);
  key(white, "PageUp");
  await page.tick(720);
  assert.deepEqual(calls(page).at(-1), ["light.turn_on", { color_temp_kelvin: 4800 }, "light.desk"], "a page of white is 500 K");

  key(white, "PageUp");
  page.finger("pointerdown", hue.querySelector(".dimmer-scale"), along(0.6));
  page.finger("pointerup", hue.querySelector(".dimmer-scale"), along(0.6));
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.turn_on", { hs_color: [215, 80] }, "light.desk"], "from white, a clear colour");
  assert.equal(told(hue), "Blue");
  await page.tick(720);
  assert.deepEqual(calls(page).at(-1)[1], { hs_color: [215, 80] }, "the colour ends the white that waited to go");

  page.push({ changed: { "light.desk": lit(200, { color_mode: "hs", hs_color: [215, 80] }) } });
  await page.tick(1600);
  assert.equal(told(hue), "Blue");
  assert.equal(told(white), "", "a light in colour shows no white");
  assert.ok(hue.classList.contains("lit") && !white.classList.contains("lit"));
  assert.deepEqual(page.errors(), []);
});
