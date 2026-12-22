import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const styles = ["style-basics.css", "style-parts.css", "style-views.css"].map(malu).join("\n");

const LAMPS = ["a", "b", "c", "d", "e", "f", "g", "h", "i"].map((name) => `light.${name}`);
const favorites = `<a href="#" data-view-link="home"></a><section data-view="home"><button id="edit" popovertarget="sheet">Edit</button>
  <div class="grid" data-favorites="${LAMPS.slice(0, 8).join(" ")}"><template>${LAMPS.map((id) =>
    `<button class="tile lamp" data-fav="${id}" data-where="Hall" data-entity="${id}"><span class="text"><span class="name">${id}</span></span></button>`).join("")}</template></div>
  <div class="sheet" id="sheet" popover><div class="grid"></div></div></section>`;

async function editing() {
  const board = await dashboard([favorites], { styles: `${styles} * { transition: none !important; animation: none !important; }`, parts: SCRIPTS.map(malu) });
  await board.page.click("#edit");
  await board.page.waitForSelector("#sheet:popover-open [data-choice]");
  const { page } = board;
  return {
    ...board,
    order: () => page.evaluate(() => [...document.querySelectorAll("#sheet .on")].map((row) => row.dataset.choice.at(-1)).join("")),
    key: (id, by) => `[data-choice="light.${id}"] [data-move="${by}"]`,
    focused: () => page.evaluate(() => [document.activeElement.closest("[data-choice]")?.dataset.choice, document.activeElement.dataset.move]),
  };
}

test("quick taps in one place move the favorite they began with, and a later one the favorite that lies there by then", async () => {
  const { page, tap, center, frames, order, key } = await editing();
  const [x, y] = await center(key("d", -1));
  for (let time = 0; time < 3; time += 1) {
    await tap(x, y);
    await frames();
  }
  assert.equal(await order(), "dabcefgh", "the fourth is the first after three taps");
  await tap(x, y);
  await frames();
  assert.equal(await order(), "dabcefgh", "a tap more leaves the one that lies there now alone");
  await page.waitForTimeout(1100);
  await tap(x, y);
  await frames();
  assert.equal(await order(), "dacbefgh");
});

test("a favorite that moves keeps the focus on its key, also where it can go no further", async () => {
  const { page, order, key, focused } = await editing();
  await page.focus(key("c", -1));
  for (const expected of ["acbdefgh", "cabdefgh", "cabdefgh"]) {
    await page.keyboard.press("Enter");
    assert.deepEqual([await order(), await focused()], [expected, ["light.c", "-1"]]);
  }
  await page.focus(`[data-choice="light.i"] .press`);
  await page.keyboard.press("Enter");
  assert.deepEqual([await order(), await focused()], ["cabdefghi", ["light.i", undefined]], "nor does one that is chosen lose it");
});
