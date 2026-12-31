import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, entity, malu, styles } from "../malu.mjs";
import { dashboard, finger, wait } from "./page.mjs";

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

test("the style of a card and one from an answer win over Malu's look, by a plain selector too", async () => {
  const board = await dashboard([
    `<div class="grid"><button class="tile"><svg class="icon"></svg>Long</button></div>`,
    `<card><style>button { background: rgb(1, 2, 3); } .key { color: rgb(4, 5, 6); }</style><button class="key" main>Key</button></card>`,
  ], { styles: still, ownStyle: "@layer own {\nbutton { border-radius: 3px; } tile:first-child > icon { opacity: 0.5; }\n}", parts });
  assert.deepEqual([...await look(board, ".tile", "borderRadius"), ...await look(board, ".tile > .icon", "opacity")], ["3px", "0.5"]);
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

test("words that a style makes larger without a word about their lines get lines that hold them", async () => {
  const words = ["h1", "h3", "big", "p", "strong", "small"];
  const inside = words.map((word) => `<${word}>Two words</${word}>`).join("");
  const board = await dashboard([`<card><box>${inside}</box></card>`, `<page bare>${inside}</page>`],
    { styles: still, ownStyle: `@layer own {\n${words.join()} { font-size: 60px; }\n}`, parts });
  const lines = await board.page.evaluate((words) => [...document.querySelectorAll(words)].map((each) => parseFloat(getComputedStyle(each).lineHeight)), words.join());
  assert.equal(lines.length, 2 * words.length);
  assert.ok(lines.every((line) => line > 66 && line < 90), String(lines));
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
    `<card title="Next"><box id="d"><input placeholder="Text"></box><box id="e"><h3>List</h3><ul><li><button>One</button></li><li><button>Two</button></li></ul></box></card>`],
  { states: HOME, styles: still, parts });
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
  assert.equal((await at("#e")).top - d.bottom, 16, "a title inside of a box needs no more room above it");
  assert.deepEqual(await look(board, "#e button", "backgroundColor", "paddingLeft"), ["rgba(0, 0, 0, 0)", "0px"], "a row that is a key looks as a row");
});

test("a line parts the rows of a list, but for those that the card gives an edge or no distance itself", async () => {
  const rows = ["One", "Two"].map((name) => `<li class="entry"><strong>${name}</strong><small>Line</small></li>`).join("");
  const byCard = {
    plain: "", red: ".entry { color: red }", apart: "ul { display: grid; gap: 24px } li { margin: 0; padding: 0 }",
    edged: ".entry { padding: 12px 0; border-bottom: 1px solid red }", stacked: "li { display: flex; flex-direction: column }",
  };
  const cards = Object.entries(byCard).map(([id, css]) => `<card><box id="${id}"><ul>${rows}</ul></box></card><style>${css}</style>`);
  const board = await dashboard(cards, { styles: still, parts });
  const line = (id) => look(board, `#${id} li + li`, "borderTopWidth", "paddingTop");
  assert.deepEqual(await Promise.all(Object.keys(byCard).map(line)), [["1px", "12px"], ["1px", "12px"], ["0px", "0px"], ["0px", "12px"], ["1px", "12px"]]);
  const [first, second] = await boxes(board, "#apart li");
  assert.equal(second.top - first.bottom, 24);
  const [[row], [name]] = [await boxes(board, "#stacked li"), await boxes(board, "#stacked li > strong")];
  assert.equal(name.left, row.left, "what is stacked begins at the side");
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
  assert.deepEqual(await look(board, "#c", "color"), ["rgb(250, 250, 250)"], "and so has a card that joined it");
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
  assert.equal((await look(plain, "page", "borderBottomWidth"))[0], `${menu.bottom - menu.top}px`, "what the page ends with lies above the bar");
  assert.deepEqual(await look(own, "page", "borderBottomWidth"), ["0px"]);
});

test("a menu bar with more keys than fit scrolls, and none of them gets too narrow for its symbol", async () => {
  const keys = Array.from({ length: 11 }, (_, index) => `<a href="#v${index}" data-view-link="v${index}"></a>`).join("");
  const board = await dashboard([`<nav class="menu-bar">${keys}<button class="malu-settings"></button></nav>`], { styles: still, parts });
  const row = await boxes(board, ".menu-bar > *");
  assert.deepEqual([...new Set(row.map(({ left, right }) => right - left))], [36]);
  assert.deepEqual([...new Set(row.slice(1).map(({ left }, index) => left - row[index].right))], [16]);
  await board.page.evaluate(() => { document.querySelector(".menu-bar").scrollLeft = 9999; });
  assert.equal((await boxes(board, ".malu-settings"))[0].right, 400 - 24);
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

const RESET = "* { margin: 0; padding: 0; box-sizing: border-box; }";
const ofAnswer = (css) => `@layer own {\n${css}\n}`;

test("a style of a card or of an answer that clears all distances takes the browser's, not Malu's", async () => {
  const card = `<card title="Den"><blockquote>Words</blockquote><tile entity="light.desk"/><box><strong>Title</strong><button>Key</button><ul><li>One</li><li>Two</li></ul></box></card>`;
  const distances = async (modules, ownStyle) => {
    const board = await dashboard(modules, { states: HOME, styles: still, ownStyle, parts });
    const of = (selector) => look(board, selector, "margin", "padding");
    return { malus: await Promise.all(["tile", "tile .text", "box", "box button", "li + li", ".section-head", ".board"].map(of)), text: await of("blockquote") };
  };
  const [plain, card_, dashboard_] = await Promise.all([
    distances([card]), distances([`${card}<style>${RESET}</style>`]), distances([card], ofAnswer(RESET)),
  ]);
  assert.notDeepEqual(plain.text, ["0px", "0px"], "the browser has some of its own");
  for (const reset of [card_, dashboard_]) assert.deepEqual(reset, { malus: plain.malus, text: ["0px", "0px"] });
});

test("the look that a dashboard gives its page reaches a bare one as well, and what it says of the layout that one alone", async () => {
  const css = `html, body { background: rgb(1, 2, 3); color: rgb(4, 5, 6); padding: 10px; font-family: serif; overflow-x: hidden } main { padding: 0 } :root { --radius: 3px } .screen { height: 100dvh }`;
  const modules = [`<page bare data-view="home"><div class="screen">Hello</div><p style="height: 900px"></p><div id="bar" style="position: sticky; bottom: 0; height: 50px"></div></page>`, `<card data-view="den"><box>Den</box></card>`, `<a href="#" data-view-link="home" hidden></a>`];
  const open = (ownStyle, hash) => dashboard(modules, { styles: still, ownStyle, parts, hash, insets: { top: 40, bottom: 20 } });
  const [home, den, before] = await Promise.all([open(ofAnswer(css), ""), open(ofAnswer(css), "#den"), open("", "#den")]);
  await home.frames(3);
  assert.deepEqual(await look(home, "page", "backgroundColor", "color", "padding", "fontFamily"), ["rgb(1, 2, 3)", "rgb(4, 5, 6)", "10px", "serif"]);
  assert.deepEqual(await look(home, "body", "backgroundColor"), ["rgb(1, 2, 3)"]);
  assert.deepEqual(await look(home, ".screen", "height"), ["740px"], "the screen is what the bars leave of it");
  assert.equal((await boxes(home, "#bar"))[0].bottom, 780, "what hides at its edges is no window of its own");
  assert.deepEqual(await look(den, "body", "backgroundColor", "fontFamily"), ["rgb(1, 2, 3)", "serif"]);
  assert.deepEqual(await look(den, "box", "borderRadius"), ["3px"]);
  for (const place of ["body", ".board"]) assert.deepEqual(await look(den, place, "padding"), await look(before, place, "padding"), "Malu keeps its distances around cards");
});

test("what someone has stick to an edge of the window keeps clear of the phone's bars and of Malu's, and its ground goes on below them", async () => {
  const css = `header { position: fixed; top: 0; left: 0; right: 0; height: 60px; background: rgb(1, 2, 3) }
    .bar { position: sticky; bottom: 0; height: 50px; background: rgb(4, 5, 6); padding-bottom: env(safe-area-inset-bottom, 9px) }
    .key { position: fixed; inset: auto 24px 16px auto; width: 60px; height: 60px }
    .ground { position: fixed; inset: 0; z-index: -1 } .hill { position: fixed; bottom: 0; left: 0; height: 90px; width: 90px; pointer-events: none }
    page::before { content: ""; position: fixed; bottom: 0; height: 30px }`;
  const long = `<p style="height: 1500px"></p>`;
  const [own, malus] = await Promise.all([
    [`<page bare><header></header>${long}<i class="key"></i><i class="ground"></i><i class="hill"></i><nav class="bar"></nav></page><style>${css}</style>`],
    [`<nav class="menu-bar"><a href="#" data-view-link="home">Home</a></nav>`, `<page bare data-view="home">${long}<i class="key" id="styled"></i><i id="written" style="position: fixed; bottom: 0; left: 0; width: 60px; height: 60px"></i></page><style>${css}</style>`],
  ].map((modules) => dashboard(modules, { styles: still, parts, insets: { top: 40, bottom: 20 } })));
  const at = async (board, selector) => (await boxes(board, selector))[0];
  assert.deepEqual([(await at(own, "header")).top, (await at(own, ".bar")).bottom, (await at(own, ".key")).bottom], [40, 780, 764]);
  assert.deepEqual(await look(own, ".bar", "paddingBottom"), ["0px"]);
  assert.deepEqual([await at(own, ".ground"), (await at(own, ".hill")).bottom], [{ left: 0, top: 0, right: 400, bottom: 800 }, 800], "what only decorates the page reaches its edges");
  assert.equal(await own.page.evaluate(() => getComputedStyle(document.querySelector("page"), "::before").bottom), "0px");
  assert.deepEqual(await own.page.evaluate(() => [[200, 20], [200, 790]].map(([x, y]) => document.elementFromPoint(x, y).localName)), ["header", "nav"]);
  const inner = await dashboard([`<page bare><div class="list"><b>Head</b>${long}</div><div style="overflow: auto; height: 100px"><b>Head</b>${long}</div><b id="free">Head</b>${long}</page>
    <style>b { position: sticky; top: 0; display: block } .list { overflow-y: auto; height: 200px } body { overflow-x: hidden }</style>`], { styles: still, parts, insets: { top: 40 } });
  await inner.page.evaluate(() => { document.querySelectorAll("page > div").forEach((list) => { list.scrollTop = 500; }); });
  const heads = async () => (await boxes(inner, "b")).map(({ top }) => top);
  assert.deepEqual((await heads()).slice(0, 2), [40, 240], "what scrolls by itself is a window of its own");
  await inner.page.evaluate(() => scrollTo({ top: 700, behavior: "instant" }));
  assert.equal((await heads())[2], 40);
  const menu = await at(malus, ".menu-bar");
  assert.deepEqual([(await at(malus, "#styled")).bottom, (await at(malus, "#written")).bottom], [menu.top - 16, menu.top]);
  await malus.page.evaluate(() => document.querySelector("page").prepend(document.querySelector("#written")));
  await malus.frames();
  assert.equal((await at(malus, "#written")).bottom, menu.top, "also once a script moved it");
  const [over] = await Promise.all([dashboard([`<nav class="menu-bar"><a href="#" data-view-link="home">Home</a></nav>`,
    `<page bare data-view="home"><dialog><p>First</p><b>Last</b></dialog></page><style>@media all { dialog { inset: auto 0 0 0; margin: 0; padding: 0; border: 0; position: fixed; bottom: 0 }
      dialog::after { content: ""; position: fixed; bottom: 0; height: 9px } }</style>`], { styles: still, parts, insets: { top: 40, bottom: 20 } })]);
  await over.page.evaluate(() => document.querySelector("dialog").showModal());
  assert.equal((await at(over, "dialog")).bottom, 780, "what opens over the page covers Malu's bar");
  assert.deepEqual(await over.page.evaluate(() => {
    const dialog = document.querySelector("dialog");
    return [getComputedStyle(dialog, "::after").bottom, dialog.scrollHeight - dialog.clientHeight];
  }), ["0px", 0]);
});

test("a page of its own ends above Malu's bar whatever distances it sets itself, and its ground goes on below that", async () => {
  const menu = `<nav class="menu-bar"><a href="#" data-view-link="home">Home</a><a href="#more" data-view-link="more">More</a></nav>`;
  const page = (inner, css) => [menu, `<page bare data-view="home">${inner}</page><style>${css}</style>`];
  const at = async (board, selector) => (await boxes(board, selector))[0];
  const [long, whole, wrapped, joined] = await Promise.all([
    page(`<p style="height: 1500px"></p><b id="last">Last</b>`, "page { padding: 24px; background: linear-gradient(red, blue) } b { display: block }"),
    page(`<b>First</b><b id="last">Last</b>`, "page { height: 100dvh; padding: 24px; display: flex; flex-direction: column; justify-content: space-between }"),
    page(`<div id="wrap"><b>First</b></div>`, "#wrap { min-height: 100dvh }"),
    [...page(`<b id="last">Last</b>`, "page { display: grid; align-content: end }"), `<card title="Below" data-view="home">More</card>`],
  ].map((modules) => dashboard(modules, { styles: still, parts, insets: { top: 40, bottom: 20 } })));
  const { top } = await at(long, ".menu-bar");
  await long.page.evaluate(() => scrollTo({ top: 9999, behavior: "instant" }));
  assert.equal((await at(long, "#last")).bottom, top - 24);
  assert.deepEqual([(await at(long, "page")).bottom, ...await look(long, "page", "backgroundOrigin")], [780, "border-box"]);
  assert.equal((await at(whole, "#last")).bottom, top - 24);
  assert.equal((await at(wrapped, "#wrap")).bottom, top);
  for (const board of [whole, wrapped]) assert.equal(await board.page.evaluate(() => document.documentElement.scrollHeight), 800, "a page of one screen does not scroll");
  assert.equal((await at(joined, ".own.grid")).top - (await at(joined, "#last")).bottom, 32);
});

test("a style written by hand lies among Malu's rules, one from an answer above them, and one for a page counts there alone", async () => {
  const button = `<div class="grid"><button class="tile">Tile</button></div>`;
  const css = "button { border-radius: 3px; }";
  const radius = async (ownStyle, hash = "") => {
    const board = await dashboard([`<section data-view="home">${button}</section>`, `<section data-view="den">${button}</section>`, `<a href="#" data-view-link="home"></a>`],
      { styles: still, ownStyle, parts, hash });
    return (await look(board, `section:not([hidden]) > [data-view] .tile`, "borderRadius"))[0];
  };
  const [malus, byHand, answered] = await Promise.all([radius(""), radius(css), radius(ofAnswer(css))]);
  assert.deepEqual([byHand, answered], [malus, "3px"]);
  const ofPage = ofAnswer(`@scope (:root[data-view="den"]) {\n${css}\n}`);
  assert.deepEqual(await Promise.all([radius(ofPage), radius(ofPage, "#den")]), [malus, "3px"]);
});

test("the look of a page is that of the window while the page is in sight, and only its distances stay its own", async () => {
  const css = ":root { --card: rgb(0, 0, 0); --page: var(--card); --gap: 4px } body { --ink: rgb(250, 250, 250) } @media (min-width: 9999px) { :root { --page: red } }";
  const others = [`<nav class="menu-bar"><a href="#" data-view-link="home">Home</a><a href="#den" data-view-link="den">Den</a></nav>`, `<card data-view="home">Home</card>`];
  const card = `<card data-view="den"><box>Den</box><tile entity="light.desk"/><tile entity="light.desk"/></card>`;
  const dens = [[card, ofAnswer(`@scope (:root[data-view="den"]) {\n${css}\n}`), "4px"],
    [`<page bare data-view="den"><style>${css}</style></page>${card}`, "", "16px"]];
  await Promise.all(dens.map(async ([den, ownStyle, gap]) => {
    const board = await dashboard([...others, den], { states: HOME, styles: still, ownStyle, parts });
    const open = async (view, address) => {
      await board.page.evaluate((hash) => { location.hash = hash; }, address);
      await board.page.waitForFunction((name) => document.documentElement.dataset.view === name, view);
      await board.frames(3);
      return board.page.evaluate(() => [getComputedStyle(document.body).backgroundColor, getComputedStyle(document.documentElement).getPropertyValue("--gap")]);
    };
    const plain = await look(board, "body", "backgroundColor");
    assert.deepEqual([...await open("den", "#den"), ...await look(board, "box", "color")], ["rgb(0, 0, 0)", gap, "rgb(250, 250, 250)"]);
    const [first, second] = await boxes(board, "tile");
    assert.equal(second.top, first.top, "a color by any name leaves the tiles side by side");
    assert.deepEqual(await open("home", "#"), [...plain, "16px"]);
  }));
});

test("a look that is dark, or light, on every phone has the rest of Malu's colors from that side as well", async () => {
  const [black, paper] = ["--page: rgb(0, 0, 0)", "--page: rgb(255, 250, 240)"];
  const [white, ink] = ["--ink: rgb(255, 255, 255)", "--ink: rgb(20, 20, 10)"];
  const both = `:root { ${paper}; ${ink} } @media (prefers-color-scheme: dark) { :root { ${black}; ${white} } }`;
  const looks = [
    ["light", `:root { ${black}; ${white} }`, "dark"], ["light", `:root { ${black} }`, "dark"], ["light", `:root { ${white} }`, "dark"],
    ["dark", `:root { ${paper}; ${ink} }`, "light"], ["dark", `:root { ${paper} }`, "light"], ["dark", `:root { ${black} }`, "dark"],
    ["light", both, "light"], ["dark", both, "dark"], ["light", "", "light"], ["dark", "", "dark"],
  ];
  const card = `<card><style>#card { color: rgb(1, 1, 1) } @media (prefers-color-scheme: dark) { #card { color: rgb(2, 2, 2) } }</style><p id="card">Card</p></card>`;
  const float = `<p id="float" style="background: var(--float); color: var(--ink)">Song</p>`;
  await Promise.all(looks.map(async ([colorScheme, css, side]) => {
    const board = await dashboard([float, card], { styles: still, ownStyle: ofAnswer(css), parts, colorScheme });
    const shown = () => board.page.evaluate(() => {
      const channel = (color) => Number(/[\d.]+/.exec(color.replace(/^color\(srgb /, ""))[0]) * (color.startsWith("color(") ? 255 : 1);
      const { backgroundColor, color } = getComputedStyle(document.getElementById("float"));
      return { ground: channel(backgroundColor), words: channel(color), card: getComputedStyle(document.getElementById("card")).color };
    });
    const { ground, words, card: own } = await shown();
    assert.ok(side === "dark" ? words - ground > 100 : ground - words > 100, `${colorScheme}, ${css}: ${words} on ${ground}`);
    assert.equal(own, side === "dark" ? "rgb(2, 2, 2)" : "rgb(1, 1, 1)", `${colorScheme}, ${css}: so does a card`);
    const other = colorScheme === "dark" ? "light" : "dark";
    await board.page.emulateMedia({ colorScheme: other });
    await board.frames(3);
    const then = await shown();
    const stays = css !== both && css !== "";
    assert.equal(then.words > then.ground, stays ? side === "dark" : other === "dark", `${colorScheme}, ${css}: also once the phone changes`);
  }));
});

test("a ground that is painted over the whole window is the page's, and what Malu draws there goes with it", async () => {
  const tile = `<tile entity="light.desk"/>`;
  const bare = (inner, css) => [`<page bare>${inner}<style>${css}</style></page>`, ""];
  const [night, day] = ["background: #000; color: #eee", "background: #fff; color: #111"];
  const wrap = `<div class="wrap" style="padding: 24px">${tile}</div>`;
  const pages = [
    ["light", ...bare(wrap, `.wrap { min-height: 100dvh; ${night} }`), true, "a wrapper"],
    ["light", ...bare(`<card>${tile}</card>`, `card { min-height: 100dvh; ${night} }`), true, "a card"],
    ["light", ...bare(wrap, `:root { --night: #000 } .wrap { min-height: 100vh; background: radial-gradient(rgb(255 0 0 / .1), transparent), linear-gradient(var(--night), #222); color: white }`), true, "one color that runs into another"],
    ["dark", ...bare(wrap, `page { ${day} }`), false, "the page"],
    ["light", ...bare(wrap, `body { ${day} } @media (prefers-color-scheme: dark) { body { ${night} } }`), false, "both sides"],
    ["dark", ...bare(wrap, `body { ${day} } @media (prefers-color-scheme: dark) { body { ${night} } }`), true, "both sides"],
    ["light", `<card>${tile}</card>`, ofAnswer(`body { ${night} }`), true, "a dashboard"],
    ["light", ...bare(`${wrap}<dialog></dialog>`, `dialog { min-height: 100vh; ${night} } .rail { position: fixed; height: 100vh; ${night} } .wrap { min-height: 100vh; background: var(--lost) }`), null, "what opens over it or lies beside it"],
  ];
  const plain = await dashboard([`<card>${tile}</card>`], { states: HOME, styles: still, parts });
  const [usual] = await boxes(plain, "tile");
  const usualGround = await look(plain, "body", "backgroundColor");
  await Promise.all(pages.map(async ([colorScheme, html, ownStyle, isDark, name]) => {
    const board = await dashboard([html], { states: HOME, styles: still, ownStyle, parts, colorScheme });
    const [[body], [ground], [words], [box]] = await Promise.all([look(board, "body", "backgroundColor"), look(board, "tile", "backgroundColor"), look(board, "tile .name", "color"), boxes(board, "tile")]);
    assert.deepEqual([body], isDark === null ? usualGround : [isDark ? "rgb(0, 0, 0)" : "rgb(255, 255, 255)"], `${name}: the strip behind the phone's bars`);
    const [light, dark] = [words, ground].map((color) => Number(/\d+/.exec(color)[0]));
    assert.ok(isDark ? light - dark > 100 : dark - light > 100, `${name}: ${words} on ${ground}`);
    assert.equal(box.bottom - box.top, usual.bottom - usual.top, `${name}: a tile is as high as any other`);
  }));
});

test("the style of a card reaches the symbol of a tile by naming the tile, and its motion runs", async () => {
  const board = await dashboard([`<card><icon name="sun"/><tile entity="light.desk"/></card><style>
      icon { color: rgb(1, 1, 1); } tile.on icon { color: rgb(2, 2, 2); animation: turn 1s infinite; } tile { --glyph: red } @keyframes turn { to { rotate: 360deg } }</style>`],
    { states: HOME, styles, parts });
  assert.deepEqual([...await look(board, "card > icon", "color"), ...await look(board, "tile icon", "color", "animationName")], ["rgb(1, 1, 1)", "rgb(2, 2, 2)", "turn"]);
  assert.equal(await board.page.evaluate(() => document.getAnimations().some(({ animationName }) => animationName === "turn")), true);
});

test("a ring is filled as far as its value goes, and empty where that is no number", async () => {
  const board = await dashboard([`<card><ring value="{{ sensor.warmth }}" max="38.8"></ring><ring value="{{ sensor.gone }}"></ring><ring></ring></card>`],
    { states: { ...HOME, "sensor.gone": entity("sensor.gone", "unavailable") }, styles: still, parts });
  const filled = await board.page.evaluate(() => [...document.querySelectorAll("ring > svg > circle + circle")].map((circle) => {
    const { strokeDasharray, opacity } = getComputedStyle(circle);
    return [parseFloat(strokeDasharray.replace("calc(", "")), opacity];
  }));
  assert.deepEqual(filled, [[50, "1"], [0, "0"], [0, "0"]]);
});

test("what only holds things together leaves no two of them closer than Malu does", async () => {
  const [tile, key] = [`<tile entity="light.desk"></tile>`, `<button>Key</button>`];
  const board = await dashboard([`<card title="Den"><div>${tile}${tile}<box>Box</box></div><section><box>One</box><box>Two</box></section>
      <div class="named">${tile}${tile}${tile}</div><div><h3>Part</h3>${tile}</div>
      <box><div><h3>Air</h3><big>21</big><small>quiet</small>${key}${key}</div></box><div class="keys">${key}${key}</div><row><chart entity="sensor.warmth">A</chart><chart entity="sensor.warmth">B</chart></row></card>`,
    `<page bare>${tile}${tile}</page>`], { states: HOME, styles: still, parts });
  const gaps = async (selector) => (await boxes(board, `${selector} > *`)).map((box, index, all) => all[index - 1] && [box.top - all[index - 1].bottom, box.left - all[index - 1].right])
    .slice(1).map(([down, right]) => Math.max(down, right));
  assert.deepEqual(await gaps("card > div:first-of-type + div"), [16, 16], "tiles stand side by side, a box below them");
  assert.deepEqual(await gaps("card > section"), [16]);
  assert.deepEqual(await gaps(".named"), [16, 16]);
  assert.deepEqual(await gaps("box > div"), [8, 4, 16, 16]);
  assert.deepEqual(await gaps(".keys"), [16]);
  assert.deepEqual(await gaps("row"), [16], "a chart keeps its title above it");
  assert.deepEqual(await gaps("row > div:last-child"), [16]);
  const [part] = await boxes(board, "card > div:has(> h3)");
  assert.equal(part.top - (await boxes(board, ".named"))[0].bottom, 32, "a title keeps the distance of a section");
  const [page, [first, second]] = [(await boxes(board, "page"))[0], await boxes(board, "page > tile")];
  assert.deepEqual([first.left - page.left, page.right - first.right, first.top - page.top, second.top - first.bottom], [24, 24, 32, 16], "tiles that need a card keep away from the edges without one, too");
});

test("a finger that holds a tile opens its details, in a sheet where a dashboard has no view for them, which stays as it lifts", async () => {
  const board = await dashboard([`<card title="Den"><tile entity="light.desk"/></card>`], { states: HOME, styles, parts, insets: { bottom: 20 } });
  const hand = await finger(board.page);
  await hand.down(...await board.center("tile"));
  await board.page.waitForSelector(".sheet.details:popover-open");
  await hand.up();
  await wait(500);
  const [sheet] = await boxes(board, ".sheet.details:popover-open");
  const [title, first, last] = [(await boxes(board, ".info-name"))[0], (await boxes(board, ".info-body > *"))[0], (await boxes(board, ".info-body > *")).at(-1)];
  assert.deepEqual([title.left - sheet.left, first.left - sheet.left, sheet.right - first.right, sheet.bottom - last.bottom], [24, 24, 24, 24 + 20]);
  assert.equal(first.top - title.bottom, 16);
  assert.deepEqual(await board.told("call"), [], "the hold is no tap");
  await board.tap(200, 20);
  await board.page.waitForFunction(() => !document.querySelector(".sheet.details"));
  assert.deepEqual((await board.told("popups")).map(({ open }) => open), [true, false]);
  assert.deepEqual(await board.told("error"), []);
});
