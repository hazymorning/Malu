import { test } from "node:test";
import assert from "node:assert/strict";
import { entity } from "../malu.mjs";
import { dashboard, finger, insetsCss } from "./page.mjs";

const card = (name, height = 120) => `<div class="card" style="height: ${height}px">${name}</div>`;
const styles = ".card { background: #ddd; }";

const order = (board) => board.page.evaluate(() => Array.from(document.querySelectorAll("[data-module]"), (section) => section.id));
const frameAt = async (board, id) => board.center(`[data-frame="${id}"]`);
const boxOf = (board, selector) => board.page.evaluate((query) => {
  const box = document.querySelector(query).getBoundingClientRect();
  return { top: Math.round(box.top + scrollY), height: Math.round(box.height) };
}, selector);

const editedDashboard = async (cards, options) => {
  const board = await dashboard(cards, { styles, ...options });
  await board.native({ t: "editing", on: true });
  return board;
};
const lift = async (board, hand, id) => {
  await hand.down(...(await frameAt(board, id)));
  await board.page.waitForFunction(() =>
    window.maluNative.sent.some((message) => message.t === "drag" && message.phase === "start"));
};
const settled = async (board) => {
  await board.page.waitForFunction(() => document.getAnimations().every((animation) => animation.playState !== "running"));
  await board.frames();
};

test("while the dashboard is edited, nothing on the page reacts, and a tap names its module with where its links lead", async () => {
  const board = await dashboard([
    `<a id="link" href="#lights" data-view-link="lights">Lights <button id="inner" data-entity="light.desk" data-action="light.toggle">Lamp</button></a>
     <a href="#hidden" data-view-link="hidden" hidden>Hidden</a><a id="scene" href="#" data-action="scene.turn_on">Evening</a>
     <input id="name" value="Desk"><a id="settings" class="malu-settings" href="#">Settings</a>`,
  ], { states: { "light.desk": entity("light.desk", "off") } });
  await board.page.evaluate(() => {
    window.heard = [];
    for (const type of ["pointerdown", "pointerup", "touchstart", "touchend", "click", "contextmenu", "focusin"]) {
      document.body.addEventListener(type, (event) => window.heard.push(`${type} ${event.target.id}`), true);
    }
  });
  await board.native({ t: "editing", on: true });
  const places = await Promise.all(["#link", "#inner", "#scene", "#name", "#settings"].map((selector) => board.center(selector)));
  await board.page.keyboard.press("Tab");
  assert.equal(await board.page.evaluate(() => document.activeElement.dataset.frame), "m0", "a key reaches the frame, not what lies in it");
  for (const [x, y] of places) await board.tap(x, y);
  assert.deepEqual(await board.page.evaluate(() => window.heard), []);
  assert.deepEqual([...(await board.told("call")), ...(await board.told("settings"))], []);
  assert.equal(await board.page.evaluate(() => location.hash), "");
  assert.deepEqual((await board.told("module")).map(({ id, leads }) => [id, leads]), places.map(() => ["m0", ["Lights Lamp"]]));

  await board.native({ t: "lead", id: "m0", index: 0 });
  assert.equal(await board.page.evaluate(() => location.hash), "#lights", "the app's choice from the module's actions leads there");
  assert.deepEqual(await board.told("call"), [], "without switching the lamp in it");

  await board.native({ t: "editing", on: false });
  await board.tap(...(await board.center("#inner")));
  assert.equal((await board.told("call")).length, 1, "after editing, the lamp switches again");
});

test("while an element is picked, a tap names the innermost one's place in the code, and nothing on the page reacts", async () => {
  const board = await dashboard([
    `<div data-at="0" class="card" style="padding: 40px"><button data-at="40" data-entity="light.desk" data-action="light.toggle"><b>Lamp</b></button></div>`,
  ], { states: { "light.desk": entity("light.desk", "off") } });
  await board.native({ t: "picking", on: true });
  const button = await board.center("button");
  const { left, top } = await board.page.evaluate(() => document.querySelector(".card").getBoundingClientRect().toJSON());
  await board.tap(...button);
  await board.tap(left + 10, top + 10);
  assert.deepEqual((await board.told("pick")).map(({ at }) => at), [40, 0]);
  assert.deepEqual(await board.told("call"), []);

  await board.native({ t: "picking", on: false });
  await board.tap(...button);
  assert.equal((await board.told("pick")).length, 2);
  assert.equal((await board.told("call")).length, 1, "afterwards the lamp switches again");
});

test("a held card follows the finger while the others make room, and the app hears the new order", async () => {
  const board = await editedDashboard([card("A"), card("B"), card("C")]);
  const hand = await finger(board.page);

  await lift(board, hand, "m0");
  assert.deepEqual((await board.told("drag")).map((message) => message.phase), ["start"]);
  const [x, y] = await frameAt(board, "m2");
  await hand.move(x, y + 40, 12);
  await board.frames();
  assert.deepEqual(await order(board), ["module-m1", "module-m2", "module-m0"]);
  const held = await boxOf(board, "#module-m0");
  const frame = await boxOf(board, '[data-frame="m0"]');
  assert.equal(frame.top, held.top - 8, "its frame goes along with it");

  await hand.up();
  await settled(board);
  assert.deepEqual((await board.told("order")).map((message) => message.ids), [["m1", "m2", "m0"]]);
  assert.deepEqual((await board.told("drag")).map((message) => message.phase), ["start", "end"]);
  assert.deepEqual(await board.told("module"), [], "a card that was held chooses nothing");
  assert.equal(await board.page.evaluate(() => document.querySelector("[data-module]:is(.malu-lifted, [style*='translate'])")), null);
  const dropped = await boxOf(board, "#module-m0");
  assert.equal((await boxOf(board, '[data-frame="m0"]')).top, dropped.top - 8, "frames settle where their cards settle");
});

test("a card dropped on the app's bin leaves the page", async () => {
  const board = await editedDashboard([card("A"), card("B")], { insets: { bottom: 120 } });
  const hand = await finger(board.page);

  await lift(board, hand, "m1");
  await hand.move(200, 740, 12);
  await board.frames();
  assert.deepEqual((await board.told("drag")).map((message) => [message.phase, message.bin]), [["start", undefined], ["over", true]]);
  await hand.up();
  await board.frames();
  assert.deepEqual(await board.told("remove"), [{ t: "remove", id: "m1", load: 1 }]);
  assert.ok(await board.page.evaluate(() => document.getElementById("module-m1").hidden));
  assert.ok(!(await board.page.isVisible('[data-frame="m1"]')), "and so does its frame");
});

test("a card still held when editing ends goes back to its place, and the app hears the drag end but no order", async () => {
  const board = await editedDashboard([card("A"), card("B"), card("C")]);
  const hand = await finger(board.page);

  await lift(board, hand, "m0");
  const [x, y] = await frameAt(board, "m2");
  await hand.move(x, y + 40, 12);
  await board.frames();
  assert.deepEqual(await order(board), ["module-m1", "module-m2", "module-m0"]);

  await board.native({ t: "editing", on: false });
  assert.deepEqual(await order(board), ["module-m0", "module-m1", "module-m2"]);
  assert.equal(await board.page.evaluate(() => document.querySelector("[data-module]:is(.malu-lifted, .malu-binned, [style*='translate']), #malu-edit")), null);
  await hand.move(x, y + 200, 4);
  await hand.up();
  await board.frames();
  assert.deepEqual(await order(board), ["module-m0", "module-m1", "module-m2"], "the finger moves nothing any more");
  assert.deepEqual((await board.told("drag")).map((message) => message.phase), ["start", "end"]);
  assert.deepEqual([...(await board.told("order")), ...(await board.told("remove"))], []);
});

test("a card that the app moves glides to its place with its frame, and what the app takes away is gone", async () => {
  const board = await dashboard([card("A"), card("B"), card("C")], { styles });
  await board.native({ t: "editing", on: true, selected: "m0" });
  const before = await boxOf(board, "#module-m1");
  await board.native({ t: "cards", cards: [["m1", "Bad"], ["m0", "Module 0"], ["m2", "Module 2"]] });
  const [first] = await board.page.evaluate(() => [document.querySelector("#module-m1").getBoundingClientRect().top]);
  assert.ok(Math.abs(first - before.top) < 20, "it begins where it lay");
  await settled(board);
  const tops = await Promise.all(["m1", "m0", "m2"].map(async (id) => [(await boxOf(board, `#module-${id}`)).top, (await boxOf(board, `[data-frame="${id}"]`)).top + 8]));
  assert.deepEqual(tops.map(([own]) => own), tops.map(([, frame]) => frame), "each frame lies on its card");
  assert.ok(tops[0][0] < tops[1][0] && tops[1][0] < tops[2][0]);
  assert.equal(await board.page.innerText('[data-frame="m1"]'), "Bad");
  assert.ok(await board.page.evaluate(() => document.querySelector('[data-frame="m0"]').classList.contains("malu-selected")));

  await board.native({ t: "cards", cards: [["m1", "Bad"], ["m2", "Module 2"]] });
  await settled(board);
  assert.deepEqual(await board.page.evaluate(() => Array.from(document.querySelectorAll("[data-frame]"), (frame) => frame.dataset.frame)), ["m1", "m2"]);
  assert.deepEqual(await order(board), ["module-m1", "module-m2"]);
});

test("the chosen card stays in sight where the app moves it, and a row that leaves scrolled counts no more", async () => {
  const row = `<div id="row" style="display: flex; width: 200px; overflow-x: auto">${'<span style="flex: none; width: 150px">Room</span>'.repeat(4)}</div>`;
  const board = await dashboard([card("A"), card("B", 900), card("C", 900), row], { styles });
  await board.page.evaluate(() => (document.getElementById("row").scrollLeft = 120));
  await board.page.waitForFunction(() => window.maluNative.sent.some((message) => message.t === "scrolled"));
  await board.native({ t: "editing", on: true, selected: "m0" });
  await board.native({ t: "cards", cards: [["m1", "B"], ["m2", "C"], ["m0", "A"]] });
  await board.page.waitForFunction(() => {
    const box = document.getElementById("module-m0").getBoundingClientRect();
    return !document.getAnimations().length && box.top > 0 && box.bottom < innerHeight / 2;
  });
  assert.deepEqual((await board.told("scrolled")).map((message) => message.on), [true, false]);
});

test("a card held while the cards change goes back to its place among them", async () => {
  const board = await editedDashboard([card("A"), card("B"), card("C")]);
  const hand = await finger(board.page);
  await lift(board, hand, "m0");
  const [x, y] = await frameAt(board, "m2");
  await hand.move(x, y + 40, 12);
  await board.native({ t: "cards", cards: [["m0", "Module 0"], ["m2", "Module 2"]] });
  await hand.move(x, y + 80, 4);
  await hand.up();
  await settled(board);
  assert.deepEqual(await order(board), ["module-m0", "module-m2"]);
  assert.deepEqual((await board.told("drag")).map((message) => message.phase), ["start", "end"]);
  assert.deepEqual([...(await board.told("order")), ...(await board.told("module"))], []);
});

test("a lifted card holds the page still, and outside editing no listener of a moving finger holds up the page's scrolling", async () => {
  const board = await dashboard([card("A", 500), card("B", 500), card("C", 500)], { styles });
  const holding = async () => {
    const cdp = await board.page.context().newCDPSession(board.page);
    const listeners = [];
    for (const target of ["window", "document"]) {
      const { result } = await cdp.send("Runtime.evaluate", { expression: target });
      listeners.push(...(await cdp.send("DOMDebugger.getEventListeners", { objectId: result.objectId })).listeners);
    }
    return listeners.filter((listener) => listener.type === "touchmove" && !listener.passive).length;
  };
  assert.equal(await holding(), 0);

  await board.native({ t: "editing", on: true });
  const hand = await finger(board.page);
  const [x, y] = await frameAt(board, "m0");
  await board.page.evaluate(() => addEventListener("scrollend", () => (window.scrolled = scrollY), { once: true }));
  await hand.down(x, y);
  await hand.move(x, y - 200, 8);
  await hand.up();
  const scrolled = await (await board.page.waitForFunction(() => window.scrolled)).jsonValue();
  assert.ok(scrolled > 100, "a card that is not held lets the page scroll");

  // How far a flick carries the page varies, and a card held near the edge would scroll it.
  await board.page.evaluate(() => scrollTo(0, 200));
  const [heldX, heldY] = await frameAt(board, "m1");
  await lift(board, hand, "m1");
  const still = await board.page.evaluate(() => scrollY);
  await hand.move(heldX, heldY - 120, 8);
  await board.frames();
  assert.equal(await board.page.evaluate(() => scrollY), still, "a lifted card holds the page still");
  await hand.up();

  await board.native({ t: "editing", on: false });
  assert.equal(await holding(), 0);
});

test("frames follow their modules as one grows and as the insets change, also on a page shorter than the screen", async () => {
  const board = await editedDashboard([card("A"), card("B")]);
  const gap = async (id) => (await boxOf(board, `[data-frame="${id}"]`)).top - (await boxOf(board, `#module-${id}`)).top;

  await board.page.evaluate(() => (document.querySelector("#module-m0 .card").style.height = "220px"));
  await board.frames(3);
  assert.equal(await gap("m1"), -8);
  assert.equal((await boxOf(board, '[data-frame="m0"]')).height, 236);

  await board.native({ t: "insets", css: insetsCss({ top: 60 }), keyboard: false });
  await board.frames(3);
  assert.equal(await gap("m0"), -8);

  const short = await editedDashboard([card("A")]);
  await short.native({ t: "insets", css: insetsCss({ top: 60 }), keyboard: false });
  await short.frames(3);
  const frame = await boxOf(short, '[data-frame="m0"]');
  assert.equal(frame.top, (await boxOf(short, "#module-m0")).top - 8);
});

test("a tap on a frame chooses its module, and so does a key, but a card that was held does not", async () => {
  const board = await editedDashboard([card("A"), card("B"), card("C")]);

  await board.tap(...(await frameAt(board, "m1")));
  const hand = await finger(board.page);
  await lift(board, hand, "m0");
  await hand.up();
  await board.page.focus('[data-frame="m2"]');
  await board.page.keyboard.press("Enter");
  await board.frames();
  assert.deepEqual((await board.told("module")).map((message) => message.id), ["m1", "m2"]);
});
