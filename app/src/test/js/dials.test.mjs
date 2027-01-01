import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "./malu.mjs";
import { native } from "./page.mjs";
import { INFO, board, calls, showInfo } from "./parts.mjs";

// jsdom lays nothing out: each slider of a more-info view is 200 pixels wide, and a ring 320, with its middle at 260, 260.
function layOut(page) {
  for (const slider of page.document.querySelectorAll(".info-body [data-drag]")) Object.defineProperty(slider, "offsetWidth", { value: 200, configurable: true });
  for (const dial of page.document.querySelectorAll(".info-body .dial")) {
    dial.getBoundingClientRect = () => ({ left: 100, top: 100, width: 320, height: 320, right: 420, bottom: 420 });
  }
}
// Where a share of a ring lies, over its opening as well.
const around = (share, radius = 140) => {
  const turn = ((share - 0.5) * 270 * Math.PI) / 180;
  return [260 + radius * Math.sin(turn), 260 - radius * Math.cos(turn)];
};
const tap = (page, dial, [x, y]) => page.finger("click", dial.querySelector(".dial-scale"), x, y, { pointerType: "touch" });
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

test("a dial moves only from its first picture on, a heater's ring, a lamp's and a robot's alike", async (t) => {
  const page = await board(t, [INFO], { states: {
    "climate.bath": bath(21), "light.desk": lit(128), "vacuum.rover": entity("vacuum.rover", "cleaning", { friendly_name: "Rover", supported_features: 8212 }),
    "sensor.rover_done": entity("sensor.rover_done", "40", { unit_of_measurement: "%" }),
  } });
  for (const [holds, id, ...more] of [[".dial[data-dial", "climate.bath"], [".lamp-light[data-light", "light.desk"], [".dial[data-vacuum", "vacuum.rover", "sensor.rover_done"]]) {
    page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: [id, ...more] }));
    page.window.location.hash = "#info";
    const dial = () => page.$(`.info-body ${holds}="${id}"]`)?.closest(".block").querySelector(".dial");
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
  layOut(page);
  const at = (value) => around((value - 7) / 16);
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
  const dial = page.$(".info-body .dial.lamp");
  return {
    page, dial, grip: dial.querySelector(".dial-grip"), power: dial.querySelector(".dial-keys .round"),
    sets: (kind) => page.$(`.info-body [data-sets="${kind}"]`),
    says: async () => {
      await page.tick(20);
      return [".where", ".doing", ".number", ".unit:not([hidden])"].map((part) => dial.querySelector(part)?.textContent ?? "").filter(Boolean).join(" ");
    },
    tone: () => dial.parentElement.style.getPropertyValue("--tone"),
    lit: () => dial.querySelectorAll(".dial-ticks .lit").length,
    sent: () => calls(page).filter(([action]) => action === "light.turn_on").map(([, data]) => Object.values(data)[0]),
  };
}

test("a light's ring is lit up to how bright it is, a finger turns its knob, and a tap takes the knob to a round number", async (t) => {
  const { page, dial, grip, power, says, tone, lit: shown, sent } = await lightPage(t, lit(128));
  assert.deepEqual([await says(), dial.querySelector(".dial-knob").style.rotate], ["Brightness 50 %", "0.53deg"]);
  assert.equal(shown(), 24, "every second percent up to there has a tick, and around the knob there are none");
  assert.equal(tone(), "oklch(min(0.870, var(--tone-most)) calc(0.100 + var(--tone-more)) 72.0)", "in the tone of its light");
  assert.deepEqual(["role", "aria-label", "aria-valuenow", "aria-valuetext"].map((name) => grip.getAttribute(name)), ["slider", "Brightness Desk", "50", "50 %"]);

  page.finger("pointerdown", grip, ...around(0.5));
  page.finger("pointermove", grip, ...around(0.65));
  page.finger("pointermove", grip, ...around(0.8));
  assert.deepEqual([await says(), sent()], ["Brightness 80 %", [65]], "it goes along with the finger, and the light four times a second");
  await page.tick(250);
  assert.deepEqual(sent(), [65, 80], "where the finger rests as well");
  page.finger("pointermove", grip, ...around(0.95));
  page.finger("pointermove", grip, 260, 400);
  assert.equal(await says(), "Brightness 100 %", "at the opening below, the knob stays at the end it came from");
  page.finger("pointermove", grip, ...around(0.1));
  assert.equal(await says(), "Brightness 100 %", "and does not jump across it");
  page.finger("pointermove", grip, ...around(0.55));
  page.finger("pointermove", grip, ...around(0.2));
  page.finger("pointermove", grip, 260, 400);
  assert.deepEqual([await says(), shown()], ["Brightness Off", 0], "down to off");
  page.finger("pointermove", grip, ...around(0.43));
  page.finger("pointerup", grip, ...around(0.43));
  page.finger("click", dial, ...around(0.43), { pointerType: "mouse" });
  assert.deepEqual([await says(), sent().at(-1)], ["Brightness 43 %", 43], "the last goes as it lets go, and the click that ends the drag is no tap");

  await page.tick(420);
  const before = sent().length;
  tap(page, dial, around(0.72));
  assert.equal(await says(), "Brightness 70 %", "a tap on the ring takes it there, to a round number");
  for (const [place, why] of [[around(0.3, 60), "within the ring"], [around(1.2), "at its opening"]]) {
    tap(page, dial, place);
    assert.equal(await says(), "Brightness 70 %", `nothing lies ${why}`);
  }
  dial.click();
  assert.deepEqual(sent().slice(before), [70], "nor where a click says no place");

  assert.equal(power.getAttribute("aria-pressed"), "true", "its key is on as the light is");
  power.click();
  assert.deepEqual([await says(), power.getAttribute("aria-pressed")], ["Brightness Off", "false"], "it shows at once what the key does, not what was being set");
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"]);

  page.push({ changed: { "light.desk": lit(128) } });
  await page.tick(7000, 100);
  press(page, grip, "ArrowUp");
  press(page, grip, "PageUp");
  press(page, grip, "ArrowDown");
  assert.deepEqual([await says(), sent().slice(-3)], ["Brightness 59 %", [51, 60, 59]], "a keyboard moves it by a percent, and to the next ten");
  assert.deepEqual(page.errors(), []);
});

test("a light that is off says so and comes on where a finger taps its ring; one that cannot dim has only its switch", async (t) => {
  const { page, dial, power, says, tone, lit: shown } = await lightPage(t, lamp("off"));
  assert.deepEqual([await says(), shown(), tone(), dial.classList.contains("resting")], ["Brightness Off", 0, "", true], "without light it has no tone and no knob");
  tap(page, dial, around(0.26));
  await page.tick(20);
  const [call] = page.calls();
  assert.deepEqual([call.action, call.data], ["light.turn_on", { brightness_pct: 25 }]);
  assert.deepEqual([await says(), dial.classList.contains("resting")], ["Brightness 25 %", false]);
  native(page, { t: "result", id: call.id, ok: false, error: "unavailable" });
  await page.tick(1600);
  assert.equal(dial.getAttribute("data-error"), "failed", "one that Home Assistant refuses shakes the ring");
  assert.equal(await says(), "Brightness Off", "and it shows what is");

  page.push({ changed: { "light.desk": lamp("unavailable") } });
  assert.deepEqual([await says(), shown()], ["Brightness Offline –", 0]);
  tap(page, dial, around(0.5));
  await page.tick(20);
  assert.equal(page.calls().length, 1, "one out of reach is sent nothing");

  page.push({ changed: { "light.desk": lamp("on", { supported_color_modes: ["onoff"], color_mode: "onoff" }) } });
  await showInfo(page, ["light.desk"]);
  const plain = page.$(".info-body .dial.lamp");
  assert.deepEqual([plain.querySelector(".number").textContent, plain.querySelectorAll(".dial-ticks .lit").length], ["On", 51]);
  assert.deepEqual([plain.querySelector(".dial-knob"), page.$(".info-body [data-sets]")], [null, null]);
  assert.ok(power !== plain.querySelector(".round"));
  plain.querySelector(".round").click();
  await page.tick(20);
  assert.deepEqual(calls(page).at(-1), ["light.toggle", {}, "light.desk"]);
  assert.deepEqual([plain.querySelector(".number").textContent, plain.querySelectorAll(".dial-ticks .lit").length], ["Off", 0]);
  assert.deepEqual(page.errors(), []);
});

test("the keys under a light's ring say what it sets: how bright it is, its white or its color", async (t) => {
  const { page, dial, grip, sets, says, tone, lit: shown, sent } = await lightPage(t, lit(200));
  const chosen = () => ["level", "white", "hue"].filter((kind) => sets(kind).getAttribute("aria-pressed") === "true");
  const dots = () => ["white", "hue"].map((kind) => sets(kind).querySelector(".dot").style.getPropertyValue("--dot").split("(")[0]);
  assert.deepEqual([chosen(), dots()], [["level"], ["", "conic-gradient"]], "the white it shines in shows on its key, and for the color all of them");

  sets("white").click();
  assert.deepEqual([await says(), chosen(), shown()], ["White 2700 K Warm", ["white"], 48], "each tick has the white it stands for");
  assert.deepEqual([grip.getAttribute("aria-label"), grip.getAttribute("aria-valuetext")], ["White Desk", "Warm · 2700 K"]);
  tap(page, dial, around(0.5));
  assert.deepEqual([await says(), sent()], ["White 4300 K Neutral", [4300]], "white goes in steps of 100 K");
  await page.tick(1600);
  press(page, grip, "ArrowUp");
  press(page, grip, "PageUp");
  assert.deepEqual(sent(), [4300, 4400, 5000], "and so does a keyboard");

  sets("hue").click();
  assert.deepEqual([await says(), dial.classList.contains("resting"), shown()], ["Color Choose", true, 51], "a light that shines white has no color yet");
  const before = tone();
  tap(page, dial, around(0.6));
  assert.deepEqual([await says(), dots()], ["Color Blue", ["linear-gradient", ""]], "at once it shines in color");
  assert.deepEqual(calls(page).at(-1), ["light.turn_on", { hs_color: [215, 80] }, "light.desk"], "from white, a strong color");
  assert.notEqual(tone(), before);

  for (const [was, goes] of [[95, 95], [40, 80]]) {
    page.push({ changed: { "light.desk": lit(200, { color_mode: "hs", hs_color: [215, was] }) } });
    await page.tick(7000, 100);
    page.finger("pointerdown", grip, ...around(0.6));
    page.finger("pointermove", grip, ...around(0.45));
    page.finger("pointermove", grip, ...around(0.3));
    page.finger("pointerup", grip, ...around(0.3));
    assert.deepEqual(sent().slice(-2), [[162, goes], [108, goes]], "a finger takes it along, and it is as strong as those on the ring, or as it was");
  }
  sets("level").click();
  assert.deepEqual([await says(), chosen()], ["Brightness 78 %", ["level"]], "another key shows at once what it sets, not what was being set");

  for (const [hue, shines] of [[[360, 100], "0.690, 0.175, 24.0"], [[30, 40], "0.865, 0.077, 56.0"], [[30, 8], "0.941, 0.015, 56.0"]]) {
    page.push({ changed: { "light.desk": lit(200, { color_mode: "hs", hs_color: hue }) } });
    await page.tick(7000, 100);
    assert.equal(tone().replace(/oklch\(min\((.*), var\(--tone-most\)\) calc\((.*) \+ var\(--tone-more\)\) (.*)\)/, "$1, $2, $3"), shines, "the circle of the hues closes, and a pale color is close to white");
  }
  sets("hue").click();
  assert.equal(await says(), "Color Choose", "close to white it has no color to speak of");
  page.window.location.hash = "#home";
  await page.tick(40);
  await showInfo(page, ["light.desk"]);
  assert.deepEqual(chosen(), ["level"], "the next time it opens, the ring says again how bright it is");
  assert.deepEqual(page.errors(), []);
});
