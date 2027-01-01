import { test } from "node:test";
import assert from "node:assert/strict";
import { dashboard, native } from "./page.mjs";

test("while the dashboard is edited, each module lies in a block with its name above it, and all boxes are read before one moves", async () => {
  let readAfterMove = false;
  const page = await dashboard([`<p>Lamp</p>`, `<p>Nothing to show</p>`, `<nav id="bar" style="position: fixed">Menu</nav>`], {
    stub(window) {
      const boxes = { "module-m0": [16, 40, 300, 120], "module-m2": [16, 200, 300, 80] };
      window.Element.prototype.getBoundingClientRect = function () {
        if (window.document.querySelector("[data-frame]")) readAfterMove = true;
        const [left, top, width, height] = boxes[this.id] ?? [0, 0, 0, 0];
        return { left, top, width, height, right: left + width, bottom: top + height };
      };
    },
  });
  page.window.scrollY = 500;
  native(page, { t: "editing", on: true });
  assert.equal(readAfterMove, false);
  const frame = page.$('[data-frame="m0"]');
  assert.deepEqual([frame.style.transform, frame.style.width, frame.style.height], ["translate(-8px, 476px)", "348px", "208px"]);
  assert.equal(frame.textContent, "Module 0");
  assert.equal(page.$('[data-frame="m1"]'), null, "a module that shows nothing has no frame");
  assert.equal(page.$('[data-frame="m2"]').style.transform, "translate(-8px, 636px)");
  assert.ok(page.$("#bar").classList.contains("malu-unpinned"), "a bar fixed to the screen lies in the page meanwhile");
  native(page, { t: "editing", on: false });
  assert.equal(page.$("#malu-edit"), null);
  assert.ok(!page.$("#bar").classList.contains("malu-unpinned"));
});
