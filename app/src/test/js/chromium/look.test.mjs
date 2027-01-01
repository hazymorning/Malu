import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu } from "../malu.mjs";
import { dashboard } from "./page.mjs";

test("the engine paints the look in whatever color space it is declared, and a module's stylesheet that loads later counts", async () => {
  const board = await dashboard([`<link rel="stylesheet" href="/raised.css"><p>Home</p>`], {
    styles: `:root { --malu-page: oklch(0.97 0.006 80); --malu-surface: color-mix(in srgb, #efe9e1 50%, white);
      --malu-ink: hsl(36 9% 11%); --malu-ink-muted: lab(40% 2 5); --malu-radius: calc(1rem + 8px); }`,
    files: { "/raised.css": ["text/css", ":root { --malu-raised: rgb(255 255 255 / 0.5); }", 300] },
  });
  const looks = async () => (await board.told("look")).map((message) => message.look);
  const first = { page: "#f7f5f1", surface: "#f7f4f0", ink: "#1f1d1a", inkMuted: "#645d56", radius: 24 };
  assert.deepEqual((await looks())[0], first);

  await board.page.waitForFunction(() => window.maluNative.sent.filter((message) => message.t === "look").length > 1);
  assert.deepEqual((await looks()).at(-1), { ...first, raised: "#fbfaf8" }, "a translucent surface shows over the page");
});

const parts = ["style-basics.css", "style-parts.css"].map(malu).join("\n");
const pressing = (board) => ({
  scales: (...ids) => board.page.evaluate((list) => list.map((id) => getComputedStyle(document.getElementById(id)).scale), ids),
  async press(id) {
    const [x, y] = await board.center(`#${id}`);
    await board.page.mouse.move(x, y);
    await board.page.mouse.down();
  },
  release: () => board.page.mouse.up(),
});

test("a card with data-press gives way as a whole, unless a key on it takes the press", async () => {
  const board = await dashboard([
    `<a id="dish" href="#dish" data-press style="display: block; height: 80px">Dinner</a>
    <div id="card" data-press><a id="open" href="#media">Hall</a><button id="next">Next</button></div>`,
  ], { styles: `${parts} * { transition: none !important; }`, touch: false });
  const { scales, press, release } = pressing(board);

  await press("dish");
  assert.deepEqual(await scales("dish"), ["0.97"]);
  await release();
  assert.deepEqual(await scales("dish"), ["none"]);

  await press("open");
  assert.deepEqual(await scales("card", "open"), ["0.97", "none"], "the card gives way once, its link with it");
  await release();
  await press("next");
  assert.deepEqual(await scales("card", "next"), ["none", "0.97"]);
  await release();
});

test("a stylesheet's own rules for a card or a key win over the press the parts give it", async () => {
  const board = await dashboard([
    `<a class="room" id="room" href="#kitchen">Kitchen</a>
    <a class="dish" id="dish" href="#dish" data-press style="display: block; height: 80px">Dinner</a>
    <div data-press><a href="#media">Hall</a><button class="round" id="main">Play</button></div>`,
  ], { styles: `${parts} .room, .dish, .round { transition: none; } .room:active, .dish:active, .round:active { scale: 1; }`, touch: false });
  const { scales, press, release } = pressing(board);
  const transitions = await board.page.evaluate(() => ["room", "dish", "main"].map((id) => getComputedStyle(document.getElementById(id)).transitionProperty));
  assert.deepEqual(transitions, ["none", "none", "none"]);
  for (const id of ["room", "dish", "main"]) {
    await press(id);
    assert.deepEqual(await scales(id), ["1"], id);
    await release();
  }
});

test("every kind of card looks the same at rest and the same while it is on, and one that can do nothing is pale", async () => {
  const board = await dashboard([
    `<div id="rest"><button class="tile"></button><button class="scene"></button><button class="chip"></button><div class="todo-item"></div>
      <div class="days"><p>8°</p></div><div class="chart"><p>21°</p></div><button class="tile" data-active data-match="{}"></button></div>
    <div id="on"><button class="tile" data-active></button><button class="tile on"></button><button class="scene on"></button>
      <button class="chip on"></button><div class="todo-item editing"></div><button class="tile on" data-active data-match="{}"></button></div>
    <div id="idle"><button class="tile" disabled></button><button class="tile on" disabled></button></div>`,
  ], { styles: [parts, malu("style-views.css"), "* { transition: none !important; }"].join("\n") });
  const looks = (id) => board.page.evaluate((holder) => [...new Set([...document.getElementById(holder).children].map((card) => {
    const style = getComputedStyle(card);
    return [style.backgroundColor, style.boxShadow, style.outlineColor, style.borderRadius].join(" | ");
  }))], id);
  const [rest, on] = [await looks("rest"), await looks("on")];
  assert.equal(rest.length, 1, rest.join("\n"));
  assert.equal(on.length, 1, on.join("\n"));
  assert.notEqual(rest[0], on[0]);
  const shape = (look) => look.split(" | ")[1].replace(/(rgba?|color)\([^)]*\)/g, "").trim();
  assert.equal(shape(rest[0]), shape(on[0]), "the shadow only takes on its color, so that no blur is drawn anew");
  assert.deepEqual(await board.page.evaluate(() => [...document.getElementById("idle").children].map((card) => getComputedStyle(card).opacity)), ["0.5", "1"]);
});

test("a card that goes on starts each of its transitions once, a room with a photo as well", async () => {
  const pixel = "data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACwAAAAAAQABAAACAkQBADs=";
  const board = await dashboard([`<a class="room" data-press><span class="picture"><img src="${pixel}" alt=""></span>
      <span class="text"><span class="name">Kitchen</span><span class="status">On</span></span></a>
    <button class="tile"><svg class="icon"></svg><span class="text"><span class="name">Lamp</span><span class="status">On</span></span></button>
    <button class="chip"><svg class="icon"></svg><span class="label">Dock</span></button>
    <button class="scene"><span class="dot"></span><span class="label">Evening</span></button>`],
  { styles: `${[parts, malu("style-views.css")].join("\n")} :root { --rest-shade: #FFFFFF; --rest-haze: #EEEEEE; --rest-filter: contrast(.5); --ink-lit: #000000; }` });
  const started = await board.page.evaluate(async () => {
    const seen = {};
    for (const type of ["transitionrun", "transitioncancel"]) {
      document.addEventListener(type, ({ target, pseudoElement, propertyName }) => {
        const key = `${target.closest(".room, .tile, .chip, .scene").classList[0]} ${target.classList[0] ?? target.localName}${pseudoElement} ${propertyName}`;
        seen[key] = [...(seen[key] ?? []), type];
      });
    }
    for (const card of document.querySelectorAll(".room, .tile, .chip, .scene")) card.classList.add("on");
    await new Promise((done) => setTimeout(done, 900));
    return seen;
  });
  for (const [what, events] of Object.entries(started)) assert.deepEqual(events, ["transitionrun"], what);
  const rooms = Object.keys(started).filter((what) => what.startsWith("room")).sort();
  assert.deepEqual(rooms, ["room img filter", "room room box-shadow", "room room::after --haze", "room room::after --shade"]);
});

for (const reducedMotion of ["no-preference", "reduce"]) {
  test(`a sheet, a popup and a fold ${reducedMotion === "reduce" ? "are there at once where less motion is wanted" : "come in moving"}`, async () => {
    const board = await dashboard([`<div class="sheet" id="sheet" popover="manual">Sheet</div><div class="popup speakers" id="popup" popover="manual">Popup</div>
      <details class="more" id="fold"><summary><span>More</span><span>Less</span><svg class="icon"></svg></summary><div style="height: 200px">Rest</div></details>`],
    { styles: [parts, malu("style-views.css"), malu("style-music.css")].join("\n"), reducedMotion });
    const moving = () => board.page.evaluate(() => new Set(document.getAnimations().map((animation) => animation.transitionProperty)
      .filter((name) => !["opacity", "content-visibility"].includes(name))).size);
    await board.page.evaluate(() => {
      for (const id of ["sheet", "popup"]) document.getElementById(id).showPopover();
      document.getElementById("fold").open = true;
    });
    assert.equal(await moving() > 0, reducedMotion !== "reduce");
    await board.page.waitForFunction(() => document.getAnimations().length === 0);
    await board.page.evaluate(() => {
      for (const id of ["sheet", "popup"]) document.getElementById(id).hidePopover();
      document.getElementById("fold").open = false;
    });
    assert.equal(await moving() > 0, reducedMotion !== "reduce");
  });
}

test("a name that needs a second line has it, its row grows as a whole, and a tap beside the words still counts", async () => {
  const tile = (id, name) => `<div class="tile" id="${id}"><button class="press"><svg class="icon"></svg><span class="text"><span class="name">${name}</span>
    <span class="status">Off</span></span></button></div>`;
  const board = await dashboard([`<div class="grid">${tile("lamp", "Counter Lamp")}${tile("desk", "Desk")}${tile("fan", "Fan")}${tile("oven", "Oven")}</div>`],
    { styles: parts });
  const seen = await board.page.evaluate(() => ["lamp", "desk", "fan"].map((id) => {
    const card = document.getElementById(id);
    const name = card.querySelector(".name");
    return { height: card.offsetHeight, pressed: card.querySelector(".press").offsetHeight, cut: name.scrollHeight > name.clientHeight };
  }));
  assert.deepEqual(seen, [{ height: 92, pressed: 92, cut: false }, { height: 92, pressed: 92, cut: false }, { height: 72, pressed: 72, cut: false }]);
});

test("a name takes its second line between two words, whatever the browser would part to balance them", async () => {
  const names = ["Drucker Galerie", "Coffee Machine", "Heizung Küche"];
  const board = await dashboard([`<div class="grid" lang="de">${names.map((name) =>
    `<div class="tile"><svg class="icon"></svg><span class="text"><span class="name">${name}</span></span></div>`).join("")}</div>`], { styles: parts });
  const lines = await board.page.evaluate(() => Array.from(document.querySelectorAll(".name"), ({ firstChild: text }) => {
    const top = (at) => {
      const range = document.createRange();
      range.setStart(text, at);
      range.setEnd(text, at + 1);
      return range.getBoundingClientRect().top;
    };
    return Array.from(text.data, (letter, at) => (at && letter !== " " && top(at) > top(at - 1) + 5 ? `/${letter}` : letter)).join("");
  }));
  assert.deepEqual(lines, names.map((name) => name.replace(" ", " /")));
});

// Android's font size reaches the page as the WebView's text zoom, which makes letters and px heights of lines larger.
const zoomed = (css, zoom) => css.replace(/(\d+)px\/(\d+)(px)?/g, (_, size, line, px) => `${size * zoom}px/${px ? `${line * zoom}px` : line}`)
  .replace(/(font-size|line-height): (\d+)px/g, (_, name, size) => `${name}: ${size * zoom}px`);

test("with letters half as large again, words stay in their cards and a count in the middle of its badge", async () => {
  const words = `<span class="text"><span class="name">Counter Lamp</span><span class="status">Off</span></span>`;
  const board = await dashboard([`<div class="section-head"><h2>Kitchen</h2><button id="edit">Edit</button></div>
    <div class="grid"><button class="tile"><svg class="icon"></svg>${words}</button><button class="tile"></button></div>
    <div class="chips"><button class="chip"><span class="label">Dock the robot</span></button><button class="chip"></button></div>
    <a class="round key"><svg class="icon"></svg><span class="badge">10</span></a>`], { styles: zoomed([parts, malu("style-views.css")].join("\n"), 1.5) });
  const seen = await board.page.evaluate(() => {
    const written = (element) => {
      const range = document.createRange();
      range.selectNodeContents(element);
      return range.getBoundingClientRect();
    };
    const inside = [[".section-head", "h2"], [".tile", ".name"], [".tile", ".status"], [".chip", ".label"]].map(([holder, word]) => {
      const [outer, inner] = [document.querySelector(holder).getBoundingClientRect(), written(document.querySelector(`${holder} ${word}`))];
      return inner.top >= outer.top && inner.bottom <= outer.bottom;
    });
    const [badge, count] = [document.querySelector(".badge").getBoundingClientRect(), written(document.querySelector(".badge"))];
    return { inside, off: Math.abs((badge.top + badge.bottom) / 2 - (count.top + count.bottom) / 2) };
  });
  assert.deepEqual(seen.inside, [true, true, true, true]);
  assert.ok(seen.off < 1, `the count is ${seen.off} px off the middle`);
});

test("cards are never narrower than on a phone, however wide the window is", async () => {
  const board = await dashboard([`<div class="grid">${'<button class="tile"></button>'.repeat(8)}</div>
    <div class="grid three">${'<button class="scene"></button>'.repeat(8)}</div>`], { styles: parts, touch: false });
  for (const width of [320, 360, 411, 412, 599, 600, 640, 700, 800, 944, 1200, 1660]) {
    await board.page.setViewportSize({ width, height: 800 });
    const [cards, small] = await board.page.evaluate(() => [...document.querySelectorAll(".grid")].map((grid) => {
      const [first] = grid.children;
      return { columns: getComputedStyle(grid).gridTemplateColumns.split(" ").length, width: first.offsetWidth, room: grid.offsetWidth };
    }));
    assert.ok(cards.columns === 2 ? cards.width > cards.room * 0.45 : cards.width >= 192, `${width}: ${JSON.stringify(cards)}`);
    assert.ok(small.columns === 3 ? small.width > small.room * 0.28 : small.width >= 128, `${width}: ${JSON.stringify(small)}`);
  }
});

test("keys stand on the lines of the cards, and a remote's pad has its arrows around the main key", async () => {
  const key = (id) => `<button class="tile key${id === "ok" ? " main" : ""}" id="${id}"></button>`;
  const board = await dashboard([`<div class="grid"><div class="keys">${key("back")}${key("home")}</div><button class="tile" id="power"></button>
    <div class="pad">${["up", "left", "ok", "right", "down"].map(key).join("")}</div>
    <div class="level-row"><button class="step-key" id="less"></button><div class="tile wide" id="level"></div><button class="step-key" id="more"></button></div></div>`],
  { styles: parts });
  const box = await board.page.evaluate(() => Object.fromEntries([...document.querySelectorAll("[id]:is(.tile, .step-key)")].map((each) => {
    const { left, right, top } = each.getBoundingClientRect();
    return [each.id, { left: Math.round(left), right: Math.round(right), top: Math.round(top), middle: Math.round((left + right) / 2) }];
  })));
  assert.deepEqual([box.back.left, box.back.right, box.power.right], [box.less.left, box.less.right, box.more.right]);
  assert.ok(box.home.right < box.power.left && box.less.right < box.level.left && box.level.right < box.more.left);
  assert.deepEqual([box.up.middle, box.down.middle], [box.ok.middle, box.ok.middle]);
  assert.deepEqual([box.left.top, box.right.top], [box.ok.top, box.ok.top]);
  assert.ok(box.up.top < box.ok.top && box.ok.top < box.down.top && box.left.right < box.ok.left && box.ok.right < box.right.left);
});

test("the faces of who lives here stand at the right of the bar, with or without a key before them", async () => {
  const people = `<a class="people"><span class="face">A</span><span class="face">B</span></a>`;
  for (const key of ["", `<a class="round key"></a>`]) {
    const board = await dashboard([`<div class="top">${key}${people}</div>`], { styles: [parts, malu("style-views.css")].join("\n") });
    const [bar, faces] = await board.page.evaluate(() => [".top", ".people"].map((part) => document.querySelector(part).getBoundingClientRect().right));
    assert.equal(faces, bar, key);
  }
});

test("a pad leaves its upper corners to the key before it and the one after it, flush with its top and with the cards", async () => {
  const key = `<button class="tile key"></button>`;
  const board = await dashboard([`<div class="grid"><div class="tile wide"></div><div class="pad-corners">${key}<div class="pad">${key.repeat(5)}</div>${key}</div></div>`],
    { styles: parts });
  for (const width of [320, 360, 412]) {
    await board.page.setViewportSize({ width, height: 800 });
    const [card, back, pad, home] = await board.page.evaluate(() => [".wide", ".pad-corners > :first-child", ".pad", ".pad-corners > :last-child"]
      .map((part) => document.querySelector(part).getBoundingClientRect().toJSON()));
    assert.deepEqual([back.top, home.top, back.left, home.right].map(Math.round), [pad.top, pad.top, card.left, card.right].map(Math.round), `${width}`);
    const radius = pad.width / 2;
    assert.ok(Math.hypot(pad.left + radius - back.right, pad.top + radius - back.bottom) > radius + 8, `${width}: clear of the pad`);
  }
});

test("a key that is only a glyph has the active color while it is on, pressed or open and the main key always, but none of a pad or of the menu bar", async () => {
  const key = (id, look, more = "") => `<button class="${look}" id="${id}" ${more}></button>`;
  const board = await dashboard([
    key("back", "round key") + key("play", "round main") + key("group", "round key on") + key("shuffle", "round", `aria-pressed="true"`)
      + key("order", "round", `aria-pressed="false"`) + key("open", "round key", `aria-expanded="true"`) + key("mute", "tile key") + key("dock", "tile key main")
      + key("tv", "tile key", "data-active") + key("box", "tile key", `data-active data-match="{}"`) + key("lamp", "tile", "data-active"),
    `<div class="grid"><div class="pad">${key("up", "tile key on")}${key("left", "tile key", "data-active")}${key("ok", "tile key main")}</div></div>`,
    `<nav class="menu-bar"><a id="counts"><span class="badge">2</span></a><a id="empty"><span class="badge"></span></a><a id="here" class="on"></a></nav>`,
    `<div class="top"><a class="round key" id="warns"><span class="badge">1</span></a></div>`,
  ], { styles: `${[parts, malu("style-views.css"), malu("style-music.css")].join("\n")} :root { --media: #0000C0; --on: #00C000; } * { transition: none !important; }` });
  const faced = (color) => board.page.evaluate((face) => Array.from(document.querySelectorAll(".board [id]")).filter((each) => getComputedStyle(each).background.includes(face)).map(({ id }) => id), color);
  assert.deepEqual(await faced("rgb(0, 0, 192)"), ["play", "group", "shuffle", "open", "dock", "tv"]);
  assert.deepEqual(await faced("rgb(0, 192, 0)"), ["lamp", "counts", "here"], "those of the menu bar are lit as a card is");
});

test("the day and its next event share one line, in which only a long title gives way", async () => {
  const day = (id, title) => `<header class="greeting"><p id="${id}" data-today="calendar.home">Wednesday, December 30 · <span>${title}</span> at 2:45 PM</p></header>`;
  const board = await dashboard([day("long", "Haircut, with a wash, a dye and a blow-dry"), day("short", "Haircut")], { styles: `${parts} ${malu("style-views.css")}` });
  const look = (id) => board.page.evaluate((name) => {
    const line = document.getElementById(name);
    const title = line.querySelector("span");
    const time = document.createRange();
    time.selectNode(line.lastChild);
    return { rows: line.clientHeight / 20, timed: time.getBoundingClientRect().right <= line.getBoundingClientRect().right, cut: title.scrollWidth > title.clientWidth };
  }, id);
  assert.deepEqual(await look("long"), { rows: 1, timed: true, cut: true });
  assert.deepEqual(await look("short"), { rows: 1, timed: true, cut: false });
});

test("a sheet has as much room above its first line as beside it and no grip, and a cover's glyph gives way to its picture", async () => {
  const pixel = "data:image/gif;base64,R0lGODlhAQABAIAAAP///wAAACwAAAAAAQABAAACAkQBADs=";
  const cover = (src) => `<span class="cover"><svg class="icon"></svg><img${src} alt=""></span>`;
  const board = await dashboard([`<div class="sheet" id="sheet" popover="manual"><h3>Sheet</h3></div>${cover("")}${cover(` src="${pixel}"`)}`], { styles: parts, reducedMotion: "reduce" });
  const seen = await board.page.evaluate(() => {
    const sheet = document.getElementById("sheet");
    sheet.showPopover();
    const { paddingTop, paddingLeft } = getComputedStyle(sheet);
    return [paddingTop === paddingLeft, getComputedStyle(sheet, "::before").content, ...Array.from(document.querySelectorAll(".cover .icon"), (icon) => icon.checkVisibility({ opacityProperty: true }))];
  });
  assert.deepEqual(seen, [true, "none", true, false]);
});

test("a fold opens and closes at the tap: its cards take their place at once, and what lies below glides there from where it was", async () => {
  const board = await dashboard([`<details class="more"><summary data-press><span>More</span><span>Less</span><svg class="icon"></svg></summary>
      <div class="grid">${'<button class="tile"></button>'.repeat(4)}</div></details>`, `<p id="below">Below</p>`], { styles: parts, parts: SCRIPTS.map(malu) });
  const tap = () => board.page.evaluate(async () => {
    await Promise.all(document.getAnimations().map((animation) => animation.finished));
    const fold = document.querySelector("details");
    const top = () => document.getElementById("below").getBoundingClientRect().top;
    const [height, at] = [fold.offsetHeight, top()];
    document.querySelector("summary").click();
    const moved = document.getAnimations().filter((animation) => !animation.transitionProperty).flatMap(({ effect }) => effect.getKeyframes())
      .flatMap(({ offset, computedOffset, easing, composite, ...changed }) => Object.keys(changed));
    return { open: fold.open, by: fold.offsetHeight - height, stays: Math.abs(top() - at) < 1, moved: [...new Set(moved)].sort() };
  });
  const [opened, closed] = [await tap(), await tap()];
  assert.ok(opened.open && opened.by > 150 && !closed.open && closed.by === -opened.by, JSON.stringify([opened, closed]));
  for (const each of [opened, closed]) assert.deepEqual([each.stays, each.moved], [true, ["clipPath", "translate"]], "no height moves, which would lay out the page for every frame");
});

test("chips stand in twos or threes by their number, or as a card says, and their words are whole beside a glyph", async () => {
  const chip = `<button class="chip"><svg class="icon"></svg><span class="label">Cancel it</span></button>`;
  const row = (count, extra = "") => `<div class="chips${extra}">${chip.repeat(count)}</div>`;
  const board = await dashboard([[1, 2, 3, 4, 5, 6, 7].map((count) => row(count)).join("") + row(3, " two") + row(4, " three")], { styles: parts });
  const seen = await board.page.evaluate(() => [...document.querySelectorAll(".chips")].map((chips) => ({
    columns: getComputedStyle(chips).gridTemplateColumns.split(" ").length,
    cut: [...chips.querySelectorAll(".label")].some((label) => label.scrollWidth > label.clientWidth),
  })));
  assert.deepEqual(seen.map(({ columns }) => columns), [2, 2, 3, 2, 3, 3, 3, 2, 3]);
  assert.ok(seen.every(({ cut }) => !cut));
});

test("a forecast lies as far from its card on all sides, scrolls to its last day and never makes the page wider", async () => {
  const look = ["style-basics.css", "style-parts.css", "style-views.css"].map(malu).join("\n");
  const states = { "weather.home": { entity_id: "weather.home", state: "rainy", attributes: { supported_features: 1 } } };
  for (const count of [2, 9]) {
    const board = await dashboard([`<section><div class="days" data-forecast="weather.home"></div></section>`], { states, parts: SCRIPTS.map(malu), styles: look });
    const [{ id }] = await board.told("call");
    const today = new Date();
    const forecast = Array.from({ length: count }, (_, i) => ({
      datetime: new Date(today.getFullYear(), today.getMonth(), today.getDate() + i).toISOString(), condition: "rainy",
      temperature: 10 - i, templow: -i, precipitation_probability: 100,
    }));
    await board.native({ t: "result", id, ok: true, response: { "weather.home": { forecast } } });
    await board.page.waitForSelector(".day .wet");
    const room = await board.page.evaluate(() => {
      const card = document.querySelector(".days");
      const { left, top, right, bottom } = card.getBoundingClientRect();
      const far = (side, pick) => pick(...[...card.querySelectorAll(".day > *")].map((part) => part.getBoundingClientRect()[side]));
      const start = [far("left", Math.min) - left, far("top", Math.min) - top, bottom - far("bottom", Math.max)];
      const scrolls = card.scrollWidth > card.clientWidth;
      card.scrollLeft = 1e4;
      return { sides: [...start, right - far("right", Math.max)].map(Math.round), scrolls, wider: document.documentElement.scrollWidth - innerWidth };
    });
    assert.deepEqual(room, { sides: [24, 24, 24, 24], scrolls: count === 9, wider: 0 });
  }
});

test("a title goes with a chart, a forecast or a map that has nothing to show, and comes with what they get", async () => {
  const board = await dashboard([`<section data-view="tent"><h3>Heat</h3><div class="chart" id="chart"></div><h3>Days</h3><div class="days" id="days"></div>
      <h3>Map</h3><figure class="map"><img id="map" alt="Map of the tent"></figure></section>
    <section class="block" id="block"><div class="section-head"><h2>Heat</h2></div><div class="chart" id="inner"></div></section>`],
  { styles: [parts, malu("style-views.css")].join("\n") });
  const shown = () => board.page.evaluate(() => [...document.querySelectorAll("h2, h3")].filter((title) => title.offsetHeight).map((title) => title.textContent));
  assert.deepEqual(await shown(), []);
  await board.page.evaluate(() => {
    for (const id of ["chart", "days", "inner"]) document.getElementById(id).innerHTML = "<p>21°</p>";
    document.getElementById("map").src = "data:image/gif;base64,R0lGODlhAQABAAAAACw=";
  });
  assert.deepEqual(await shown(), ["Heat", "Days", "Map", "Heat"]);
});

test("a level ends at its share in a sharp edge, on a card that is on and on one at rest, and is round once it is full", async () => {
  const levels = [1, 5, 38, 50, 96, 100];
  const scale = 2.625;
  const tile = (level, look) => `<div class="tile meter${look}"><span class="fill" style="--level: ${level}; --max: 100"></span></div>`;
  const board = await dashboard([`<div class="grid">${levels.map((level) => tile(level, " on") + tile(level, "")).join("")}</div>`], { scale, styles: `${parts}
    :root { --fill: #C00000; --fill-rest: #0000C0; --on: #FFFFFF; --rest: #FFFFFF; --shadow-on: none; --shadow-off: none; --hairline: transparent; }` });
  await board.page.waitForFunction(() => !document.getAnimations().length);
  const picture = (await board.page.screenshot()).toString("base64");
  // For each card the end of its level in CSS pixels, halfway down and close to a corner, and the pixels that are of neither color.
  const cards = await board.page.evaluate(async ({ picture, scale }) => {
    const image = Object.assign(new Image(), { src: `data:image/png;base64,${picture}` });
    await image.decode();
    const canvas = Object.assign(document.createElement("canvas"), { width: image.width, height: image.height }).getContext("2d");
    canvas.drawImage(image, 0, 0);
    return Array.from(document.querySelectorAll(".tile"), (card) => {
      const { left, top, width, height } = card.getBoundingClientRect();
      const row = (y) => {
        const { data } = canvas.getImageData(Math.round(left * scale), Math.round((top + y) * scale), Math.round(width * scale), 1);
        const green = Array.from({ length: data.length / 4 }, (_, pixel) => data[pixel * 4 + 1]);
        const end = green.findLastIndex((value) => value < 40) + 1;
        return { end: end / scale, blurred: green.slice(end, end + 6).filter((value) => value < 215).length };
      };
      return { width, ...row(height / 2), corner: row(7).end };
    });
  }, { picture, scale });
  levels.forEach((level, index) => {
    const [on, rest] = cards.slice(index * 2);
    assert.ok(Math.abs(on.end - (on.width * level) / 100) < 0.6, `${level} % ends at ${on.end} of ${on.width}`);
    assert.ok(Math.abs(rest.end - (5 + ((rest.width - 10) * level) / 100)) < 0.6, `${level} % at rest ends at ${rest.end} of ${rest.width}`);
    if (level < 96) assert.deepEqual([on.blurred, rest.blurred], [0, 0], `${level} % has no soft edge`);
    else if (level === 100) assert.ok(on.corner < on.end - 3 && rest.corner < rest.end - 3, "a full level is as round as its card");
  });
});

test("a chart has its height before the words under it come", async () => {
  const chart = (words) => `<div class="chart room-chart heat"><p class="changes">${words}</p><div class="said"><p><b>${words && "Heating"}</b> <span>${words}</span></p></div></div>`;
  const board = await dashboard([chart(""), chart("On for 2 h.")], { styles: [parts, malu("style-views.css")].join("\n") });
  const [before, after] = await board.page.evaluate(() => [...document.querySelectorAll(".chart")].map((each) => each.offsetHeight));
  assert.equal(before, after);
});

test("a line chart's drawing keeps to the card's padding as its head and hours do", async () => {
  const board = await dashboard([
    `<div class="chart heat" id="chart" data-kind="line"><div class="head"><span class="value">22°</span><span class="range">20° to 24°</span></div>
      <svg viewBox="0 0 300 96" preserveAspectRatio="none"><path class="line" d="M0 40 L300 60"/></svg>
      <div class="axis"><span>09:30</span><span>21:30</span><span>Now</span></div></div>`,
  ], { styles: [parts, malu("style-views.css")].join("\n") });
  const sides = await board.page.evaluate(() => {
    const box = (selector) => document.querySelector(selector).getBoundingClientRect();
    const chart = box("#chart");
    return ["#chart > .head", "#chart > svg", "#chart > .axis"].map((selector) => [box(selector).left - chart.left, chart.right - box(selector).right]);
  });
  assert.deepEqual(sides, [[24, 24], [24, 24], [24, 24]]);
});

test("a cover that shows one flat colour, such as a black frame, counts as none and its icon shows; a cover with something in it stays", async () => {
  const svg = (shapes) => ["image/svg+xml", `<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64">${shapes}</svg>`];
  const player = (id, token) => ({ entity_id: id, state: "playing", attributes: {
    friendly_name: id, entity_picture: `/api/media_player_proxy/${id}?token=${token}&cache=${id.length}` } });
  const tile = (id) => `<button class="tile media" data-entity="${id}" data-info><svg class="icon"></svg>`
    + `<span class="text"><span class="name">${id}</span><span class="status"></span></span></button>`;
  const board = await dashboard([tile("media_player.tv") + tile("media_player.radio")], {
    parts: SCRIPTS.map(malu),
    states: { "media_player.tv": player("media_player.tv", "a"), "media_player.radio": player("media_player.radio", "a") },
    files: {
      "/api/media_player_proxy/media_player.tv": svg(`<rect width="64" height="64" fill="#000"/>`),
      "/api/media_player_proxy/media_player.radio": svg(`<rect width="64" height="64" fill="#000"/><rect x="40" y="40" width="16" height="16" fill="#e8c070"/>`),
    },
  });
  const shown = (id) => board.page.evaluate((key) => {
    const card = document.querySelector(`[data-entity="${key}"]`);
    return [card.querySelector(".thumb img")?.getAttribute("src") ?? null, card.style.getPropertyValue("--cover") !== ""];
  }, id);
  await board.page.waitForFunction(() => document.querySelector("[data-entity='media_player.radio'] .thumb img")?.naturalWidth > 0);
  await board.page.waitForFunction(() => document.querySelector("[data-entity='media_player.tv'] .thumb img")?.hasAttribute("src") === false);
  assert.deepEqual(await shown("media_player.tv"), [null, false]);
  assert.deepEqual(await shown("media_player.radio"), ["/api/media_player_proxy/media_player.radio?token=a&cache=18", true]);

  await board.native({ t: "states", changed: { "media_player.tv": player("media_player.tv", "b") } });
  await board.frames(3);
  assert.deepEqual(await shown("media_player.tv"), [null, false], "with a new token it is still known for what it showed");
});
