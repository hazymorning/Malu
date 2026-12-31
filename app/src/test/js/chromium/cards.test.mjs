import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, entity, malu, styles } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const parts = SCRIPTS.map(malu);
const HOME = Object.fromEntries([
  entity("light.desk", "on", { friendly_name: "Desk", brightness: 128, supported_color_modes: ["brightness"] }),
  entity("sensor.warmth", "19.4", { friendly_name: "Warmth", device_class: "temperature", unit_of_measurement: "°C" }),
].map((each) => [each.entity_id, each]));
const still = `${styles} * { transition: none !important; animation: none !important; }`;
const look = (board, selector, ...properties) => board.page.evaluate(([selector, properties]) => {
  const style = getComputedStyle(document.querySelector(selector));
  return properties.map((property) => style[property]);
}, [selector, properties]);
const boxes = (board, selector) => board.page.evaluate((selector) => [...document.querySelectorAll(selector)].map((each) => {
  const { left, top, right, bottom } = each.getBoundingClientRect();
  return { left, top, right, bottom };
}), selector);

test("whatever someone writes wins over Malu's look, by a plain selector too", async () => {
  const board = await dashboard([
    `<div class="grid"><button class="tile">Long</button></div>`,
    `<card><style>button { background: rgb(1, 2, 3); } .key { color: rgb(4, 5, 6); }</style><button class="key" main>Key</button></card>`,
  ], { styles: still, ownStyle: ".tile { border-radius: 3px; } button { letter-spacing: 1px; }", parts });
  assert.deepEqual(await look(board, ".tile", "borderRadius", "letterSpacing"), ["3px", "1px"]);
  assert.deepEqual(await look(board, ".key", "backgroundColor", "color"), ["rgb(1, 2, 3)", "rgb(4, 5, 6)"]);
  assert.deepEqual(await board.told("error"), []);
});

test("the style of a card reaches its own elements only, not what a tile is made of nor another card", async () => {
  const css = `<style>span { color: rgb(1, 2, 3); } .value { font-size: 40px; } box { min-height: 50vh; } big { font-size: 9px; }</style>`;
  const board = await dashboard([
    `<card>${css}<box><span id="mine">Mine</span><b class="value">Big</b></box><tile entity="light.desk"/><chart entity="sensor.warmth"/></card>`,
    `<card><box><span id="other">Other</span><b class="value">Big</b></box></card>`,
  ], { states: HOME, styles: still, parts });
  assert.deepEqual(await look(board, "#mine", "color"), ["rgb(1, 2, 3)"]);
  assert.notDeepEqual(await look(board, "#other", "color"), ["rgb(1, 2, 3)"]);
  assert.notDeepEqual(await look(board, "tile .name", "color"), ["rgb(1, 2, 3)"]);
  assert.deepEqual(await look(board, "#mine + .value", "fontSize"), ["40px"]);
  assert.notDeepEqual(await look(board, "#other + .value", "fontSize"), ["40px"]);
  assert.deepEqual(await board.told("error"), []);
});

test("a name that Malu's look uses as well means only what the card says, and a chart in it stays as it is", async () => {
  const chart = `<chart entity="sensor.warmth"/>`;
  const plain = await dashboard([`<card>${chart}</card>`], { states: HOME, styles: still, parts });
  const board = await dashboard([
    `<card><style>.room { color: red; } .head { color: red; }</style><div class="room">Den</div>${chart}</card>`,
    `<button class="room">Malu's</button>`,
  ], { states: HOME, styles: still, parts });
  const [mine, malus] = await boxes(board, ".room");
  assert.equal(mine.right - mine.left, 352, "no room of Malu's, which is narrow and tall");
  assert.ok(malus.bottom - malus.top > 2 * (mine.bottom - mine.top));
  assert.deepEqual(await look(board, ".chart .head", "display", "justifyContent"), await look(plain, ".chart .head", "display", "justifyContent"));
});

test("a whole dashboard's own style keeps Malu's names apart once a page is all its own", async () => {
  const ownStyle = ":root { --page: rgb(1, 2, 3); } .room { color: red; }";
  const [own, malus] = await Promise.all([`<page bare><div class="room">Den</div></page>`, `<div class="room">Den</div>`].map(async (module) => {
    const board = await dashboard([module], { styles: still, ownStyle, parts });
    return (await boxes(board, ".room"))[0];
  }));
  assert.ok(own.right - own.left > malus.right - malus.left);
});

test("cards keep Malu's distances: inside a surface, between surfaces, under a title and above the next one", async () => {
  const board = await dashboard([`<card title="Den">
      <tile entity="light.desk"/><tile entity="light.desk"/>
      <box id="a"><strong>Title</strong><small>Line</small><button>Key</button></box>
      <box id="b" half><big>1</big></box><box half><big>2</big></box>
      <h3>Part</h3><box id="c"><ul><li>One</li><li hidden>Two</li><li>Three</li></ul></box></card>`,
    `<card title="Next"><box id="d"><input placeholder="Text"></box></card>`], { states: HOME, styles: still, parts });
  const at = async (selector) => (await boxes(board, selector))[0];
  const [title, first, second] = [await at(".section-head h2"), ...await boxes(board, "tile")];
  const [a, b, c, d, part] = [await at("#a"), await at("#b"), await at("#c"), await at("#d"), await at("h3")];
  assert.equal(first.top - title.bottom, 16);
  assert.equal(second.left - first.right, 16);
  assert.equal(a.top - first.bottom, 16);
  assert.equal(b.top - a.bottom, 16);
  assert.equal(part.top - b.bottom, 32);
  assert.equal(c.top - part.bottom, 16);
  assert.equal((await boxes(board, ".section-head h2"))[1].top - c.bottom, 32);
  assert.deepEqual((({ left, top }) => [left - a.left, top - a.top])(await at("#a > strong")), [24, 24]);
  assert.deepEqual((({ left, top }) => [left - b.left, top - b.top])(await at("#b > big")), [20, 20]);
  const key = await at("#a > button");
  assert.deepEqual([key.bottom - key.top >= 52, a.bottom - key.bottom, key.top - (await at("#a > small")).bottom], [true, 24, 16]);
  assert.deepEqual(await look(board, "#a > button", "paddingLeft", "paddingTop"), ["24px", "16px"]);
  assert.deepEqual(await look(board, "#d > input", "paddingLeft", "paddingTop"), ["24px", "16px"]);
  assert.equal((await at("#d > input")).left - d.left, 24);
  const [one, , three] = await boxes(board, "#c li");
  assert.equal(one.top - c.top, 24, "a list has no room above its first row");
  assert.equal(c.bottom - three.bottom, 24);
});

test("parts of the short form keep their distance in a card of the long form, too", async () => {
  const board = await dashboard([
    `<header class="greeting"><p>Day</p><h1>Hello</h1></header><box id="a">One</box>`,
    `<section><div class="section-head"><h2>Den</h2></div><box id="b">Two</box><div class="grid"><tile entity="light.desk"/></div><box id="c">Three</box></section>`,
  ], { states: HOME, styles: still, parts });
  const at = async (selector) => (await boxes(board, selector))[0];
  const [greeting, a, head, b, grid, c] = await Promise.all([".greeting", "#a", ".section-head", "#b", ".grid", "#c"].map(at));
  assert.deepEqual([a.top - greeting.bottom, b.top - head.bottom, grid.top - b.bottom, c.top - grid.bottom], [16, 16, 16, 16]);
});

test("a page of its own has the colors of its own root, and a card in it keeps away from the edges", async () => {
  const board = await dashboard([`<page bare><style>:root { --page: rgb(0, 0, 0); --ink: rgb(250, 250, 250); }</style><h1>Hello</h1>
      <card id="a"><tile entity="light.desk"/></card><div style="padding: 0 40px"><card id="b"><tile entity="light.desk" wide/></card></div></page>`,
    `<card><box id="c">Next</box></card>`], { states: HOME, styles: still, parts });
  await board.frames(3);
  assert.deepEqual(await look(board, "h1", "color"), ["rgb(250, 250, 250)"]);
  assert.deepEqual(await look(board, "page", "backgroundColor"), ["rgb(0, 0, 0)"]);
  assert.deepEqual(await look(board, "body", "backgroundColor"), ["rgb(0, 0, 0)"]);
  assert.notDeepEqual(await look(board, "#c", "color"), ["rgb(250, 250, 250)"]);
  const [[title], [first, second]] = [await boxes(board, "h1"), await boxes(board, "tile")];
  assert.deepEqual([first.left, first.top - title.bottom], [24, 32]);
  assert.deepEqual([second.left, second.right], [40, 360], "a card that keeps away by what it lies in stays there");
});

test("cards that join a page of its own keep their distances and lie on the dashboard's color", async () => {
  const menu = `<nav class="menu-bar"><a href="#" data-view-link="home">Home</a></nav>`;
  const page = `<page bare style="background: rgb(0, 0, 0)">Hello</page>`;
  const [card, section] = [`<card><box id="a">One</box></card>`, `<section><div class="grid" id="b"><button class="tile">Two</button></div></section>`];
  const scrolled = () => document.addEventListener("DOMContentLoaded", () => scrollTo(0, 100), true);
  const boards = [[[menu, page, card, section]], [[menu, card, page, section]], [[menu, page, card, section], scrolled]];
  const [below, above, reloaded] = await Promise.all(boards.map(async ([modules, script]) => {
    const board = await dashboard(modules, { styles: still, ownStyle: ":root { --page: rgb(1, 2, 3); }", parts, script });
    await board.frames(3);
    return board;
  }));
  const [[bar], [own], [a], [b]] = await Promise.all([".menu-bar", "page", "#a", "#b"].map((selector) => boxes(below, selector)));
  assert.deepEqual([own.left, own.right, a.left, a.right, b.left], [0, 400, 24, 376, 24]);
  assert.deepEqual([a.top - own.bottom, b.top - a.bottom], [32, 32]);
  assert.equal(await below.page.evaluate(() => document.documentElement.scrollHeight) - b.bottom, 32 + bar.bottom - bar.top);
  const colors = (board) => Promise.all(["body", ".board"].map(async (selector) => (await look(board, selector, "backgroundColor"))[0]));
  assert.deepEqual(await colors(below), ["rgb(0, 0, 0)", "rgb(1, 2, 3)"]);
  assert.deepEqual(await colors(above), ["rgb(1, 2, 3)", "rgb(1, 2, 3)"], "the strip at the top belongs to what stands there");
  assert.equal(await reloaded.page.evaluate(() => scrollY), 100);
  assert.deepEqual(await colors(reloaded), ["rgb(0, 0, 0)", "rgb(1, 2, 3)"], "also where the page takes up the place it was scrolled to");
  await below.page.evaluate(() => document.documentElement.classList.add("malu-editing"));
  assert.deepEqual(await look(below, "body", "backgroundColor"), ["rgb(1, 2, 3)"], "the names in edit mode stay readable");
});

test("the dashboard's bar stays below a page of its own, unless that brings one", async () => {
  const bar = `<nav class="menu-bar"><a href="#" data-view-link="home">Home</a><a href="#den" data-view-link="den">Den</a></nav>`;
  const open = (inside) => dashboard([bar, `<page bare data-view="home"><p>Hello</p>${inside}</page>`], { styles: still, parts });
  const [plain, own] = await Promise.all([open(""), open(`<nav id="own"><a href="#den">Den</a></nav>`)]);
  assert.deepEqual([(await look(plain, ".menu-bar", "display"))[0], (await look(own, ".menu-bar", "display"))[0]], ["flex", "none"]);
  const [menu] = await boxes(plain, ".menu-bar");
  assert.equal((await look(plain, "page", "paddingBottom"))[0], `${menu.bottom - menu.top}px`, "what the page ends with lies above the bar");
  assert.deepEqual(await look(own, "page", "paddingBottom"), ["0px"]);
});

test("a page of its own fills the window up to its bars, whose strip goes on with its color, and a new card's tile works under a finger", async () => {
  const board = await dashboard([`<page bare style="background: rgb(10, 20, 0)"><tile entity="light.desk" style="width: 300px"/></page>`],
    { states: HOME, styles: still, parts, insets: { top: 40, bottom: 20 } });
  await board.frames(3);
  const [page] = await boxes(board, "page");
  assert.deepEqual(page, { left: 0, top: 40, right: 400, bottom: 780 });
  assert.deepEqual(await look(board, "body", "backgroundColor"), ["rgb(10, 20, 0)"]);
  await board.tap(...await board.center("tile"));
  const [call] = await board.told("call");
  assert.deepEqual([call.action, call.target], ["light.toggle", { entity_id: "light.desk" }]);
});

test("a preview opens at what is new, in its view and clear of the bars, and the dashboard stays there once that is kept", async () => {
  const card = (name, view, height = 300) => `<card data-view="${view}"><box id="${name}" style="height: ${height}px"></box></card>`;
  const modules = [`<a href="#" data-view-link="home"></a><a href="#den" data-view-link="den"></a><div style="position: fixed; inset: 650px 0 0; z-index: 9"></div>`,
    ...["a", "b", "c"].map((name) => card(name, "home")), card("d", "home", 800), ...["e", "f", "g"].map((name) => card(name, "den")), card("h", "den", 2000)];
  const opened = async (shows, selector) => {
    const board = await dashboard(modules, { styles: still, parts, shows, insets: { top: 40 } });
    const place = async () => ({ top: (await boxes(board, selector))[0].top, y: await board.page.evaluate(() => scrollY) });
    return { board, place, ...await place(), view: (await board.told("ready"))[0].view };
  };
  const [seen, covered, below, elsewhere, tall] = await Promise.all([opened(1, "#a"), opened(2, "#b"), opened(3, "#c"), opened(6, "#f"), opened(8, "#h")]);
  assert.deepEqual([seen.y, seen.view], [0, "home"], "nothing moves for what is in sight");
  for (const { top } of [covered, below, elsewhere, tall]) assert.equal(top, 40 + 24, "where a page begins below the status bar");
  assert.deepEqual([below, elsewhere, tall].map(({ view }) => view), ["home", "den", "den"]);

  const { board, place, y } = below;
  await board.page.evaluate(() => scrollTo({ top: 0, behavior: "instant" }));
  await board.reload();
  assert.equal((await place()).y, y, "the next answer shows its place again");
  const kept = (await board.page.evaluate(() => fetch("/").then((page) => page.text()))).replace(',"shows":3', "");
  await board.page.route("https://malu.localhost/", (route) => route.fulfill({ contentType: "text/html", body: kept }));
  await board.reload();
  assert.equal((await place()).y, y);
});

test("a preview follows a card that grows as its data comes, until someone touches the page", async () => {
  const box = (name, height) => `<card><box id="${name}" style="height: ${height}px"></box></card>`;
  const board = await dashboard([box("above", 600), box("new", 80)], { styles: still, parts, shows: 1 });
  const grow = async (height) => {
    await board.page.evaluate((height) => (document.querySelector("#new").style.height = `${height}px`), height);
    await board.frames(2);
    return (await boxes(board, "#new"))[0].top;
  };
  assert.equal(await grow(900), 24);
  await board.page.evaluate(() => scrollTo({ top: 0, behavior: "instant" }));
  await board.tap(200, 100);
  assert.equal(await grow(1000), 24 + 600 + 32);
});
