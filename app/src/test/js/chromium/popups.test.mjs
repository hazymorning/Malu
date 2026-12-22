import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const desk = { "light.desk": { entity_id: "light.desk", state: "off", attributes: {} } };
const styles = `#under { display: block; width: 200px; height: 80px; margin: 24px; }
  #menu, #note { margin: 0; inset: auto 16px 16px auto; width: 200px; height: 160px; }
  #sheet { margin: 0; inset: auto 0 0 0; width: 100%; height: 240px; }
  #sheet::backdrop { background: rgb(0 0 0 / 0.3); }`;
const under = `<button id="under" data-entity="light.desk" data-action="light.toggle">Desk</button>`;

// What reaches the button under the popups, and whether they are open.
async function watch(board) {
  await board.page.evaluate(() => {
    window.heard = [];
    for (const type of ["pointerdown", "pointerup", "click"]) {
      document.getElementById("under").addEventListener(type, () => window.heard.push(type));
    }
  });
  return {
    // A popup is open for the app once it has heard so.
    async opens(selector) {
      await board.tap(...(await board.center(selector)));
      await board.page.waitForFunction(() => window.maluNative.sent.some((message) => message.t === "popups" && message.open));
    },
    heard: () => board.page.evaluate(() => window.heard.splice(0)),
    open: () => board.page.evaluate(() => Array.from(document.querySelectorAll(":popover-open"), (popup) => popup.id)),
    popups: async () => (await board.told("popups")).map((message) => message.open),
    calls: async () => (await board.told("call")).length,
  };
}

const focused = (board) => board.page.evaluate(() => document.activeElement.id || document.activeElement.dataset.answer || document.activeElement.localName);

// Which of the keys the tab key reaches.
async function reached(board, ...keys) {
  const met = new Set();
  for (let presses = 0; presses < keys.length + 2; presses += 1) {
    await board.page.keyboard.press("Tab");
    met.add(await focused(board));
  }
  return keys.filter((key) => met.has(key));
}

for (const touch of [true, false]) {
  test(`a tap beside a popup closes it and reaches nothing under it, and the next tap goes through (${touch ? "finger" : "mouse"})`, async () => {
    const board = await dashboard([`${under}<button id="open" popovertarget="menu">Menu</button>
      <div id="menu" popover><button id="item">Item</button></div>`], { states: desk, styles, touch });
    const page = await watch(board);

    await page.opens("#open");
    assert.deepEqual(await page.open(), ["menu"]);
    await board.tap(...(await board.center("#item")));
    assert.deepEqual(await page.open(), ["menu"], "a tap in the popup leaves it open");

    await board.tap(...(await board.center("#under")));
    await board.frames();
    assert.deepEqual(await page.open(), []);
    assert.deepEqual(await page.heard(), [], "the button under it hears nothing of that tap");
    assert.equal(await page.calls(), 0);
    assert.deepEqual(await page.popups(), [true, false]);

    await board.tap(...(await board.center("#under")));
    await board.frames();
    assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"], "the next tap reaches it at once");
    assert.equal(await page.calls(), 1);
  });
}

test("a sheet closes with a tap on its scrim, and what lies under the scrim takes nothing", async () => {
  const board = await dashboard([`${under}<button id="open" popovertarget="sheet">Sheet</button>
    <div id="sheet" popover><button id="inside" popovertarget="sheet" popovertargetaction="hide">Close</button></div>`], { states: desk, styles });
  const page = await watch(board);

  await page.opens("#open");
  assert.deepEqual(await page.open(), ["sheet"]);
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.open(), []);
  assert.deepEqual(await page.heard(), []);

  await board.tap(...(await board.center("#open")));
  await board.tap(...(await board.center("#inside")));
  await board.frames();
  assert.deepEqual(await page.open(), [], "its own close key closes it too");
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"], "and the page takes the next tap at once");
});

test("a question nested in a sheet closes with a tap on the dimmed sheet, and the key under the finger takes nothing", async () => {
  const board = await dashboard([`<button id="open" popovertarget="remote">Remote</button>
    <div class="sheet" id="remote" popover>${under}<div style="height: 240px"></div>
      <button class="tile" id="motion" data-entity="input_boolean.motion" data-action="input_boolean.toggle"><span class="name">Motion</span></button>
    </div>`], {
    states: { ...desk, "input_boolean.motion": { entity_id: "input_boolean.motion", state: "off", attributes: {} } },
    styles: `${["style-basics.css", "style-parts.css"].map(malu).join("\n")} #under { display: block; width: 200px; height: 80px; }`,
    parts: [...SCRIPTS.map(malu), "(window.maluStyle ??= []).push(({ ASK }) => { ASK.everywhere = true; });"],
    reducedMotion: "reduce",
  });
  const page = await watch(board);

  await page.opens("#open");
  await board.tap(...(await board.center("#motion")));
  await board.page.waitForFunction(() => document.querySelector("#remote > #malu-ask:popover-open"));
  const [, key] = await board.center("#under");
  const question = await board.page.locator("#malu-ask").boundingBox();
  assert.ok(key < question.y, "the key lies above the question, under its scrim");
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.open(), ["remote"], "the question closes, the sheet stays");
  assert.deepEqual(await page.heard(), [], "the key hears nothing of that tap");
  assert.equal(await page.calls(), 0);

  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"], "the sheet takes the next tap at once");
  assert.equal(await page.calls(), 1);
});

test("while a question stands in a sheet, no key around it can be reached, and its answer gives the focus back to its tile", async () => {
  const board = await dashboard([`<button id="open" popovertarget="remote">Remote</button>
    <div class="sheet" id="remote" popover><button id="other">Other</button>
      <button class="tile" id="motion" data-entity="input_boolean.motion" data-action="input_boolean.toggle"><span class="name">Motion</span></button>
    </div>`], {
    states: { "input_boolean.motion": { entity_id: "input_boolean.motion", state: "off", attributes: {} } },
    styles: ["style-basics.css", "style-parts.css"].map(malu).join("\n"),
    parts: [...SCRIPTS.map(malu), "(window.maluStyle ??= []).push(({ ASK }) => { ASK.everywhere = true; });"],
    reducedMotion: "reduce",
  });
  const keys = ["other", "motion", "no", "yes"];
  await board.page.click("#open");
  await board.page.focus("#motion");
  await board.page.keyboard.press("Enter");
  await board.page.waitForFunction(() => document.querySelector("#remote > #malu-ask:popover-open"));
  assert.deepEqual(await reached(board, ...keys), ["no", "yes"], "the keyboard goes around in the question alone");
  await board.page.focus('#malu-ask [data-answer="no"]');
  await board.page.waitForTimeout(450);
  await board.page.keyboard.press("Enter");
  await board.frames();
  assert.equal(await focused(board), "motion");
  assert.deepEqual(await reached(board, ...keys), ["other", "motion"], "and in the sheet again once it is answered");
});

test("a popup that stays until it is closed lets every tap through, and the app's back key closes it", async () => {
  const board = await dashboard([`${under}<button id="open" popovertarget="note">Note</button><div id="note" popover="manual">Saved</div>`],
    { states: desk, styles });
  const page = await watch(board);

  await page.opens("#open");
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.open(), ["note"]);
  assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"]);

  await board.native({ t: "close" });
  assert.deepEqual(await page.open(), []);
  assert.deepEqual(await page.popups(), [true, false]);
});

test("a popup that leaves the page while it is open frees the page at once, and the app hears it closed", async () => {
  const board = await dashboard([`${under}<button id="open" popovertarget="menu">Menu</button><div id="menu" popover>Menu</div>`],
    { states: desk, styles });
  const page = await watch(board);

  await page.opens("#open");
  await board.page.evaluate(() => document.getElementById("menu").remove());
  await board.frames();
  assert.deepEqual(await page.popups(), [true, false]);
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"]);
});

test("a view that a popup leads to closes it", async () => {
  const board = await dashboard([
    `${under}<a href="#home" data-view-link="home">Home</a><button id="open" popovertarget="menu">Menu</button>
      <div id="menu" popover><a id="go" href="#lights" data-view-link="lights">Lights</a></div>`,
    `<p data-view="home">Home</p>`,
    `<p id="lights" data-view="lights">Lights</p>`,
  ], { states: desk, styles });
  const page = await watch(board);

  await page.opens("#open");
  await board.tap(...(await board.center("#go")));
  await board.page.waitForFunction(() => document.documentElement.dataset.view === "lights"
    && !document.documentElement.matches(":active-view-transition"));
  assert.deepEqual(await page.open(), []);
  assert.ok(await board.page.locator("#lights").isVisible());
  assert.deepEqual(await page.popups(), [true, false]);
  await board.tap(...(await board.center("#under")));
  await board.frames();
  assert.deepEqual(await page.heard(), ["pointerdown", "pointerup", "click"]);
});

test("a button of a duplicated module opens the popup of its own module", async () => {
  const card = `<button class="open" popovertarget="menu">Menu</button><div id="menu" popover><p>Menu</p></div>`;
  const board = await dashboard([card, card], { styles });

  await board.tap(...(await board.center("#module-m1 .open")));
  const opened = await board.page.evaluate(() => Array.from(document.querySelectorAll(":popover-open"), (popup) => popup.closest("section").id));
  assert.deepEqual(opened, ["module-m1"]);
});

test("editing the dashboard closes its popups", async () => {
  const board = await dashboard([`${under}<button id="open" popovertarget="menu">Menu</button><div id="menu" popover>Menu</div>`],
    { states: desk, styles });
  const page = await watch(board);

  await page.opens("#open");
  await board.native({ t: "editing", on: true });
  assert.deepEqual(await page.open(), []);
  assert.deepEqual(await page.popups(), [true, false]);
});

test("the buttons that open a popup or name it say whether it is open, each for the popup of its own module", async () => {
  const card = `<button class="open" popovertarget="menu">Menu</button><button class="names" aria-controls="other menu">Names</button>
    <div id="menu" popover><button class="close" popovertarget="menu" popovertargetaction="hide">Close</button></div>`;
  const board = await dashboard([card, card], { styles });
  const expanded = () => board.page.evaluate(() => Array.from(document.querySelectorAll(".open, .names, .close"),
    (button) => `${button.closest("section").id} ${button.className}: ${button.getAttribute("aria-expanded")}`));
  const untouched = ["module-m0 open: null", "module-m0 names: null", "module-m0 close: null"];

  await board.tap(...(await board.center("#module-m1 .open")));
  await board.frames();
  assert.deepEqual(await expanded(), [...untouched, "module-m1 open: true", "module-m1 names: true", "module-m1 close: null"],
    "the key that only closes it says nothing, and the other module's keys stay as they were");

  await board.tap(...(await board.center("#module-m1 .close")));
  await board.frames();
  const closed = ["module-m1 open: false", "module-m1 names: false", "module-m1 close: null"];
  assert.deepEqual(await expanded(), [...untouched, ...closed]);

  await board.tap(...(await board.center("#module-m0 .open")));
  await board.frames();
  assert.deepEqual(await expanded(), ["module-m0 open: true", "module-m0 names: true", "module-m0 close: null", ...closed]);
});
