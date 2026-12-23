import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, entity, malu } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const SHOPPING = "todo.shopping";
const states = { [SHOPPING]: entity(SHOPPING, "2", { supported_features: 15 }) };

test("a list shows and settles also where the phone's storage has no room left to keep it", async () => {
  const { page, native, told } = await dashboard([`<div class="todo" data-todo="${SHOPPING}"></div>`], {
    states, parts: SCRIPTS.map(malu),
    script: () => {
      for (let size = 2 ** 22, name = 0; size; name += 1) {
        try {
          localStorage.setItem(name, "x".repeat(size));
        } catch {
          size >>= 1;
        }
      }
    },
  });
  const read = async (items) => {
    const reads = (await told("call")).filter(({ action }) => action === "todo.get_items");
    await native({ t: "result", id: reads.at(-1).id, ok: true, response: { [SHOPPING]: { items } } });
  };
  const rows = () => page.locator(".todo-open .todo-item").allTextContents();
  const milk = { uid: "1", summary: "Milk", status: "needs_action" };
  await read([milk, { uid: "2", summary: "Eggs", status: "needs_action" }]);
  assert.deepEqual(await rows(), ["Milk", "Eggs"]);
  await page.waitForFunction(() => window.maluNative.sent.some(({ t }) => t === "error"));
  assert.match((await told("error"))[0].message, /malu\.lists.*quota/, "the app hears of the full storage");
});
