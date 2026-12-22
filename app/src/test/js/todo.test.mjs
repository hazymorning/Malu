import { test } from "node:test";
import assert from "node:assert/strict";
import { native } from "./page.mjs";
import { board } from "./parts.mjs";

const entity = (id, state, attributes = {}) => ({ entity_id: id, state, attributes });
// Creating, deleting and updating items; 15 adds moving them.
const shopping = (open, features = 15) => entity("todo.shopping", String(open), { friendly_name: "Shopping", supported_features: features });
const item = (uid, summary, status = "needs_action") => ({ uid, summary, status });
const INFO = `<a href="#home" data-view-link="home">Home</a>
  <section class="info" data-view="info"><a href="#info" data-view-link="info" hidden></a>
    <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div>
  </section>`;

// A list on the page, or in its more-info view, and Home Assistant's side of it: what the page asked last, and the answer
// the test gives.
async function list(t, items, { features = 15, info = false, most = 0 } = {}) {
  const card = `<div class="todo" data-todo="todo.shopping" data-done${most ? ` data-most="${most}"` : ""}></div>`;
  const page = await board(t, [info ? INFO : card], { states: { "todo.shopping": shopping(2, features) } });
  if (info) {
    page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: ["todo.shopping"] }));
    page.window.location.hash = "#info";
    await page.tick(40);
  }
  const asked = (action) => page.calls().filter((call) => call.action === action);
  const answer = async (call, response, ok = true) => {
    native(page, ok ? { t: "result", id: call.id, ok, response } : { t: "result", id: call.id, ok, error: "refused", code: "call" });
    await page.tick(20);
  };
  const read = (items) => answer(asked("todo.get_items").at(-1), { "todo.shopping": { items } });
  const text = (row) => {
    const name = row.querySelector(".name");
    return name.value ?? name.textContent;
  };
  const rows = (part) => [...page.document.querySelectorAll(`.todo-${part} .todo-item`)].map(text);
  const row = (name) => [...page.document.querySelectorAll(".todo-item")].find((each) => text(each) === name);
  const checked = (name) => row(name).querySelector(".check").getAttribute("aria-checked");
  const check = (name) => row(name).querySelector(".check").click();
  const field = () => page.$(".todo-item.editing input");
  const press = (key) => field().dispatchEvent(new page.window.KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }));
  await read(items);
  return { page, asked, answer, read, rows, row, checked, check, field, press };
}

test("a ticked item shows as done at once, and moves to the finished ones once Home Assistant says so and a moment passed", async (t) => {
  const { page, asked, answer, read, rows, checked, check } = await list(t, [item("1", "Milk"), item("2", "Eggs"), item("3", "Bread", "completed")]);
  assert.deepEqual([rows("open"), rows("done")], [["Milk", "Eggs"], ["Bread"]]);

  check("Milk");
  assert.equal(checked("Milk"), "true", "the tick shows at once");
  assert.deepEqual(rows("open"), ["Milk", "Eggs"], "where it stood");
  assert.deepEqual(asked("todo.update_item").map((call) => call.data), [{ item: "1", status: "completed" }]);
  await answer(asked("todo.update_item")[0]);
  await read([item("1", "Milk", "completed"), item("2", "Eggs"), item("3", "Bread", "completed")]);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"], "a moment, also once Home Assistant has it");
  await page.tick(1000);
  assert.deepEqual([rows("open"), rows("done")], [["Eggs"], ["Milk", "Bread"]]);
  assert.equal(checked("Milk"), "true");
  assert.equal(page.sent.filter((message) => message.t === "tap").length, 1, "with a tick under the finger");
});

test("a tick Home Assistant refuses goes back at once, and its row shakes", async (t) => {
  const { page, asked, answer, read, rows, row, checked, check } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  check("Eggs");
  assert.equal(checked("Eggs"), "true");
  await answer(asked("todo.update_item")[0], null, false);
  assert.equal(checked("Eggs"), "false");
  assert.equal(row("Eggs").getAttribute("data-error"), "failed");
  await read([item("1", "Milk"), item("2", "Eggs")]);
  await page.tick(1000);
  assert.equal(checked("Eggs"), "false");
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);
});

test("rows that stay are kept as they are, in the order Home Assistant gives", async (t) => {
  const { page, read, rows } = await list(t, [item("1", "Milk"), item("2", "Eggs"), item("3", "Tea")]);
  const row = (name) => [...page.document.querySelectorAll(".todo-open .todo-item")].find((each) => each.textContent === name);
  const [milk, eggs] = [row("Milk"), row("Eggs")];
  page.push({ changed: { "todo.shopping": shopping(3) } });
  await page.tick(20);
  await read([item("2", "Eggs"), item("1", "Milk"), item("4", "Jam")]);
  assert.deepEqual(rows("open"), ["Eggs", "Milk", "Jam"], "a changed count reads the list again");
  assert.ok(row("Eggs") === eggs && row("Milk") === milk, "the same rows, moved");
});

test("a list that cannot be read is read again after its wait", async (t) => {
  const page = await board(t, [`<div class="todo" data-todo="todo.shopping"></div>`], { states: { "todo.shopping": shopping(2) } });
  const reads = () => page.calls().filter((call) => call.action === "todo.get_items");
  native(page, { t: "result", id: reads()[0].id, ok: false, error: "offline", code: "call" });
  await page.tick(20);
  page.push({ changed: { "todo.shopping": shopping(3) } });
  await page.tick(20);
  assert.equal(reads().length, 1, "within its wait, not even a change reads it");
  await page.tick(61000, 1000);
  assert.equal(reads().length, 2);
});

test("a list is read again as the app comes back or its view opens, once a minute has passed, as its count tells no new text", async (t) => {
  const { page, asked, read, rows } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  const back = async () => {
    page.document.dispatchEvent(new page.window.Event("visibilitychange"));
    await page.tick(20);
  };
  await page.tick(20000);
  await back();
  assert.equal(asked("todo.get_items").length, 1, "within the minute it stays as it is");
  await page.tick(40000);
  await back();
  assert.equal(asked("todo.get_items").length, 2);
  await read([item("1", "Oat milk"), item("2", "Eggs")]);
  assert.deepEqual(rows("open"), ["Oat milk", "Eggs"]);
});

test("the items the phone kept of a list show at once at the next start, and are read anew", async (t) => {
  const card = `<div class="todo" data-todo="todo.shopping"></div>`;
  const kept = { "todo.shopping": [item("1", "Milk"), item("2", "Eggs"), null, "junk"] };
  const page = await board(t, [card], {
    states: { "todo.shopping": shopping(2) },
    stub: (window) => window.localStorage.setItem("malu.lists", JSON.stringify(kept)),
  });
  const rows = () => [...page.document.querySelectorAll(".todo-open .name")].map((name) => name.textContent);
  assert.deepEqual(rows(), ["Milk", "Eggs"]);
  page.$(".todo-item .check").click();
  const [reading, ticked] = page.calls();
  assert.deepEqual([reading.action, ticked.action, ticked.data.item], ["todo.get_items", "todo.update_item", "1"], "a tap on one acts on its item");
  native(page, { t: "result", id: reading.id, ok: true, response: { "todo.shopping": { items: [item("2", "Eggs"), item("3", "Tea"), item("1", "Milk")] } } });
  await page.tick(20);
  assert.deepEqual(rows(), ["Eggs", "Tea", "Milk"]);
  assert.equal(page.$('[data-key="1"] .check').getAttribute("aria-checked"), "true", "and an answer older than the tap leaves it");
  assert.deepEqual(JSON.parse(page.window.localStorage.getItem("malu.lists"))["todo.shopping"].map(({ summary }) => summary), ["Eggs", "Tea", "Milk"]);
});

test("a to-do item or an event whose text holds braces with a NUL between them shows that text, not an entity", async (t) => {
  const summary = "Milk {\u0000{lock.door}}";
  const page = await board(t,
    [`<a href="#home" data-view-link="home">Home</a>
      <section class="info" data-view="info"><a href="#info" data-view-link="info" hidden></a>
        <header class="greeting"><p class="info-where"></p><h1 class="info-name"></h1></header><div class="info-body"></div>
      </section>`,
    `<div class="todo" data-todo="todo.shopping"></div>`],
    {
      states: {
        "lock.door": entity("lock.door", "locked"),
        "todo.shopping": shopping(1),
        "calendar.family": entity("calendar.family", "off", { friendly_name: "Family" }),
      },
    },
  );
  page.window.sessionStorage.setItem("malu.info", JSON.stringify({ from: "home", ids: ["calendar.family"] }));
  page.window.location.hash = "#info";
  await page.tick(40);
  const answer = (action, response) => {
    const call = page.calls().findLast((message) => message.action === action);
    native(page, { t: "result", id: call.id, ok: true, response });
  };
  answer("todo.get_items", { "todo.shopping": { items: [{ uid: "1", summary, status: "needs_action" }] } });
  answer("calendar.get_events", { "calendar.family": { events: [{ summary, start: "2026-12-15T10:00:00+00:00", end: "2026-12-15T11:00:00+00:00" }] } });
  await page.tick(40);

  const shown = [page.$(".todo-item .name"), page.$("[data-block='events'] .name")];
  assert.ok(shown.every(Boolean), "both show");
  for (const element of shown) assert.doesNotMatch(element.textContent, /locked/, "the text, not the lock");
  assert.ok(!page.needed().includes("lock.door"), "no other entity is read");
});

test("a tap on an open item turns its text into a field in its place; Enter keeps a changed text, shown at once until the list has it", async (t) => {
  const { page, asked, answer, read, rows, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  page.$(".todo-item .name").click();
  const editing = page.$(".todo-item.editing");
  assert.equal(editing.dataset.key, "1");
  assert.equal(page.document.activeElement, field(), "the field takes the keys");
  assert.equal(field().value, "Milk");
  assert.equal(editing.querySelector(".round").getAttribute("aria-label"), "Delete", "a delete key at its end");
  assert.deepEqual(rows("open"), ["Milk", "Eggs"], "in its place");

  field().value = " Oat milk ";
  press("Enter");
  assert.deepEqual(asked("todo.update_item").map((call) => call.data), [{ item: "1", rename: "Oat milk" }]);
  assert.equal(field(), null, "the field closes");
  assert.deepEqual(rows("open"), ["Oat milk", "Eggs"], "the new text shows at once");
  page.push({ changed: { "todo.shopping": shopping(3) } });
  await page.tick(20);
  await read([item("1", "Milk"), item("2", "Eggs")]);
  assert.deepEqual(rows("open"), ["Oat milk", "Eggs"], "a read that began before the call came back does not take it back");
  await answer(asked("todo.update_item")[0]);
  await read([item("1", "Oat milk"), item("2", "Eggs")]);
  page.push({ changed: { "todo.shopping": shopping(2) } });
  await page.tick(20);
  await read([item("1", "Soy milk"), item("2", "Eggs")]);
  assert.deepEqual(rows("open"), ["Soy milk", "Eggs"], "once the list has it, the list says what shows");
  assert.deepEqual(page.errors(), []);
});

test("leaving the field keeps a changed text, also when the back key leaves its view; an unchanged or empty text and Escape do not", async (t) => {
  const { page, asked, rows, row, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs")], { info: true });
  const edit = (name, text) => {
    row(name).querySelector(".name").click();
    field().value = text;
  };
  for (const text of ["Eggs ", "  "]) {
    edit("Eggs", text);
    field().blur();
    assert.equal(field(), null);
  }
  edit("Eggs", "Eggs!");
  press("Escape");
  assert.equal(field(), null);
  assert.deepEqual(asked("todo.update_item"), []);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);

  edit("Eggs", "Bread");
  field().blur();
  assert.deepEqual(asked("todo.update_item").map((call) => call.data), [{ item: "2", rename: "Bread" }]);
  assert.deepEqual(rows("open"), ["Milk", "Bread"]);

  edit("Milk", "Oat milk");
  native(page, { t: "back" });
  await page.tick(20);
  assert.equal(page.document.documentElement.dataset.view, "home", "back leaves the view");
  assert.deepEqual(asked("todo.update_item").map((call) => call.data).at(-1), { item: "1", rename: "Oat milk" }, "and keeps the text");
  assert.deepEqual(page.errors(), []);
});

test("the delete key folds the item away at once; a delete or a new text Home Assistant refuses comes back, and the row shakes", async (t) => {
  const { page, asked, answer, rows, row, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  row("Milk").querySelector(".name").click();
  const key = page.$(".todo-item.editing .round");
  key.focus();
  assert.ok(field(), "the field stays open while its own key has the focus");
  key.click();
  assert.deepEqual(asked("todo.remove_item").map((call) => call.data), [{ item: "1" }]);
  await page.tick(20);
  assert.deepEqual(rows("open"), ["Eggs"]);
  assert.equal(page.sent.filter((message) => message.t === "tap").length, 1, "with a tick under the finger");
  await answer(asked("todo.remove_item")[0], null, false);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);
  assert.equal(row("Milk").getAttribute("data-error"), "failed");

  row("Eggs").querySelector(".name").click();
  field().value = "Bread";
  press("Enter");
  assert.deepEqual(rows("open"), ["Milk", "Bread"]);
  await answer(asked("todo.update_item")[0], null, false);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);
  assert.equal(row("Eggs").getAttribute("data-error"), "failed");
  assert.deepEqual(page.errors(), []);
});

test("a deleted item that comes back while its row still folds away takes the place of that row", async (t) => {
  const { page, asked, answer, rows, row } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  // Folds run until the test ends them.
  const ends = [];
  page.window.Element.prototype.animate = function () {
    const animation = { cancel() {}, finish() {} };
    animation.finished = new page.window.Promise((resolve) => ends.push(() => resolve(animation)));
    return animation;
  };
  row("Milk").querySelector(".name").click();
  page.$(".todo-item.editing .round").click();
  assert.deepEqual(rows("open"), ["Milk", "Eggs"], "the row folds away");
  await answer(asked("todo.remove_item")[0], null, false);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"], "one row, where the fold was");
  assert.equal(row("Milk").getAttribute("data-error"), "failed");
  ends.forEach((end) => end());
  await page.tick(20);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);
  assert.deepEqual(page.errors(), []);
});

test("a finished item is edited with a tap on its text as an open one is, and opens again with its check", async (t) => {
  const { page, asked, answer, read, rows, row, checked, check, field } = await list(t, [item("1", "Milk"), item("3", "Bread", "completed")]);
  row("Bread").querySelector(".name").click();
  assert.equal(page.$(".todo-done .todo-item.editing input"), field(), "in the finished part");
  assert.deepEqual(asked("todo.update_item"), [], "the tap opens nothing");
  row("Milk").querySelector(".name").click();
  assert.equal(page.$(".todo-open .todo-item.editing input"), field(), "one field at a time");
  field().blur();

  check("Bread");
  assert.equal(checked("Bread"), "false", "its check opens it again");
  await answer(asked("todo.update_item")[0]);
  await page.tick(1000);
  await read([item("1", "Milk"), item("3", "Bread")]);
  assert.deepEqual(rows("open"), ["Milk", "Bread"]);
});

test("an item keeps its place while its text is edited, even when the list says meanwhile that it is finished", async (t) => {
  const { page, read, rows, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs")]);
  page.$(".todo-item .name").click();
  const editing = field();
  page.push({ changed: { "todo.shopping": shopping(1) } });
  await page.tick(20);
  await read([item("1", "Milk", "completed"), item("2", "Eggs")]);
  assert.equal(field(), editing, "the same field");
  assert.equal(page.document.activeElement, editing);
  assert.deepEqual(rows("open"), ["Milk", "Eggs"]);
  press("Enter");
  await page.tick(20);
  assert.deepEqual([rows("open"), rows("done")], [["Eggs"], ["Milk"]], "once it closes, the item moves");
});

test("the list's new order moves the other rows around an open field, which keeps the focus and what was typed", async (t) => {
  const { page, asked, read, rows, row, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs"), item("3", "Tea")]);
  row("Tea").querySelector(".name").click();
  const editing = page.$(".todo-item.editing");
  field().value = "Green tea";
  page.push({ changed: { "todo.shopping": shopping(3) } });
  await page.tick(20);
  await read([item("3", "Tea"), item("1", "Milk"), item("2", "Eggs")]);
  assert.deepEqual(rows("open"), ["Green tea", "Milk", "Eggs"], "in the new order");
  assert.equal(page.$(".todo-item.editing"), editing, "the same row");
  assert.equal(page.document.activeElement, field(), "whose field keeps the keys");
  assert.deepEqual(asked("todo.update_item"), [], "and sends nothing before Enter");
  press("Enter");
  assert.deepEqual(asked("todo.update_item").map((call) => call.data), [{ item: "3", rename: "Green tea" }]);
  assert.deepEqual(page.errors(), []);
});

test("an item stays among the rows that show while its text is edited, also when one comes in above it", async (t) => {
  const { page, asked, read, rows, row, field, press } = await list(t, [item("1", "Milk"), item("2", "Eggs"), item("3", "Tea")], { most: 2 });
  const more = () => page.$(".todo-more")?.textContent;
  assert.deepEqual([rows("open"), more()], [["Milk", "Eggs"], "1 more"]);
  row("Eggs").querySelector(".name").click();
  field().value = "Brown eggs";
  page.push({ changed: { "todo.shopping": shopping(4) } });
  await page.tick(20);
  await read([item("4", "Jam"), item("1", "Milk"), item("2", "Eggs"), item("3", "Tea")]);
  assert.deepEqual([rows("open"), more()], [["Jam", "Milk", "Brown eggs"], "1 more"], "the edited item shows past the most");
  assert.equal(page.document.activeElement, field(), "with its field and what was typed");
  press("Enter");
  assert.deepEqual(asked("todo.update_item").map((call) => call.data), [{ item: "2", rename: "Brown eggs" }]);
  await page.tick(20);
  assert.deepEqual([rows("open"), more()], [["Jam", "Milk"], "2 more"], "once the field closes, only the most show again");
  assert.deepEqual(page.errors(), []);
});

test("a list offers only what it supports: renaming where it updates, the delete key where it deletes", async (t) => {
  const offers = async (features) => {
    const { page, row, field } = await list(t, [item("1", "Milk"), item("3", "Bread", "completed")], { features });
    row("Milk").querySelector(".name").click();
    const open = field();
    const offered = { field: Boolean(open), renames: open ? !open.readOnly : false, deletes: Boolean(page.$(".todo-item.editing .round")) };
    open?.blur();
    row("Bread").querySelector(".name").click();
    offered.finished = Boolean(field());
    return offered;
  };
  assert.deepEqual(await offers(5), { field: true, renames: true, deletes: false, finished: true }, "create and update");
  assert.deepEqual(await offers(3), { field: true, renames: false, deletes: true, finished: true }, "create and delete");
  assert.deepEqual(await offers(1), { field: false, renames: false, deletes: false, finished: false }, "create only");
});
