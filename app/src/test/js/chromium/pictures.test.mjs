import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu, styles } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const parts = SCRIPTS.map(malu);
const HALL = "media_player.hall";
const COVER = `/api/media_player_proxy/${HALL}`;
const NOW = `<div class="now" data-now="${HALL}"><span class="cover"><svg class="icon"></svg><img alt=""></span>`
  + `<span class="text"><span class="title"></span><span class="status"></span></span></div>`;
const PLAYER = `<section class="player" data-view="media" data-speakers="${HALL}"><span class="art"><svg class="icon"></svg><img alt=""></span></section>`;
const MINI = `<aside class="mini" hidden><div class="mini-track"></div><div class="mini-dots" hidden></div></aside>`;
const HOME = `<a href="#" data-view-link="home">Home</a><a href="#media" data-view-link="media">Media</a>`;

const ago = (seconds) => new Date(Date.now() - seconds * 1000).toISOString();
const song = (name, { token = "a", since = 10, ...more } = {}) => ({ [HALL]: {
  entity_id: HALL, state: "playing", last_updated: ago(since),
  attributes: {
    friendly_name: "Hall", supported_features: 152511, media_title: name, media_duration: 180, media_position: 0, media_position_updated_at: ago(since),
    entity_picture: `${COVER}?${token ? `token=${token}&` : ""}cache=${name}`, ...more,
  },
} });
// Covers named after their song, each of which takes as long as told.
function covers(delays = {}) {
  const asked = [];
  const file = (url) => {
    const name = url.searchParams.get("cache");
    asked.push(`${name}${url.searchParams.has("token") ? "" : " by name"}`);
    if (delays[name] === null) return undefined;
    return ["image/svg+xml", `<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" fill="#446"/><circle cx="32" cy="32" r="${8 + name.length}" fill="#eca"/></svg>`, delays[name]];
  };
  return { asked, files: { [COVER]: file } };
}
// What a card shows in each frame, once for each change: its title, the song of its cover, and whether they can be seen.
const watch = (board, card) => board.page.evaluate((selector) => {
  window.shown = [];
  const look = () => {
    const [holder] = document.querySelectorAll(selector);
    const image = holder?.querySelector(".cover img");
    const cover = image?.getAttribute("src") && !image.classList.contains("coming") ? new URL(image.src).searchParams.get("cache") : null;
    const title = holder?.querySelector(".title, .name")?.textContent;
    const seen = Number(getComputedStyle(holder?.querySelector(".text") ?? document.body).opacity) > 0;
    const now = holder ? `${seen ? title : ""}|${seen ? cover : ""}` : "";
    if (window.shown.at(-1) !== now) window.shown.push(now);
    requestAnimationFrame(look);
  };
  look();
}, card);
const shown = (board) => board.page.evaluate(() => window.shown);
const until = (board, last) => board.page.waitForFunction((wanted) => window.shown.at(-1) === wanted, last);

test("the next cover shows once it has come, in the same moment as its title, and the last one stays until then", async () => {
  const { asked, files } = covers({ Two: 200 });
  const board = await dashboard([NOW], { states: song("One"), files, parts, styles });
  await watch(board, ".now");
  await until(board, "One|One");
  await board.native({ t: "states", changed: song("Two") });
  await until(board, "Two|Two");
  assert.deepEqual(await shown(board), ["One|One", "Two|Two"]);
  assert.deepEqual(asked, ["One", "Two"], "each is fetched once");
});

test("a cover that takes long lets its title go ahead, without the last song's cover beside it", async () => {
  const { files } = covers({ Two: 900 });
  const board = await dashboard([NOW], { states: song("One"), files, parts, styles });
  await watch(board, ".now");
  await until(board, "One|One");
  await board.native({ t: "states", changed: song("Two") });
  await until(board, "Two|Two");
  assert.deepEqual(await shown(board), ["One|One", "Two|null", "Two|Two"]);
});

test("a song that goes on under another token, as after a restart of Home Assistant, keeps the cover that shows", async () => {
  const { asked, files } = covers();
  const board = await dashboard([HOME, NOW, PLAYER, MINI], { states: song("One"), files, parts, styles });
  await watch(board, ".mini-card");
  await until(board, "One|One");
  const count = asked.length;
  await board.page.evaluate(() => (window.first = document.querySelector(".mini-card img")));
  await board.native({ t: "states", changed: song("One", { token: "b", supported_features: 152463 }) });
  await board.frames(4);
  assert.deepEqual(await shown(board), ["One|One"], "also where the card's keys change with it");
  assert.equal(asked.length, count);
  assert.ok(await board.page.evaluate(() => window.first === document.querySelector(".mini-card img")));
});

test("the song of the last run shows at once while it lasts, by the cover the phone kept", async () => {
  const { asked, files } = covers();
  const board = await dashboard([HOME, NOW, PLAYER, MINI], { states: song("One", { token: null }), answer: { live: false }, files, parts, styles });
  await watch(board, ".mini-card");
  await until(board, "One|One");
  await board.native({ t: "states", live: true, changed: song("One") });
  await board.frames(4);
  assert.deepEqual(await shown(board), ["One|One"]);
  assert.deepEqual([...new Set(asked)], ["One by name"]);
});

test("a song that is over by the next start does not show again: its place stays empty until the home tells what plays", async () => {
  const { files } = covers();
  const board = await dashboard([HOME, NOW, PLAYER, MINI], { states: song("One", { token: null, since: 200 }), answer: { live: false }, files, parts, styles });
  await watch(board, ".mini-card");
  await board.frames(4);
  assert.deepEqual(await shown(board), ["|"]);
  await board.native({ t: "states", live: true, changed: song("Two") });
  await until(board, "Two|Two");
  assert.ok(!(await shown(board)).some((each) => each.includes("One")));
});

test("a cover the phone does not have comes with the home's answer", async () => {
  const { asked, files } = covers();
  const known = files[COVER];
  files[COVER] = (url) => (url.searchParams.has("token") ? known(url) : undefined);
  const board = await dashboard([NOW], { states: song("One", { token: null }), answer: { live: false }, files, parts, styles });
  await watch(board, ".now");
  await until(board, "One|null");
  await board.native({ t: "states", live: true, changed: song("One") });
  await until(board, "One|One");
  assert.deepEqual(asked, ["One"]);
});

test("the page tells what it shows for a while only, until when, and the color below", async () => {
  const { files } = covers();
  const board = await dashboard([HOME, PLAYER, MINI], { states: song("One", { since: 60 }), files, parts, styles });
  await board.page.waitForFunction(() => document.querySelector(".mini-card .cover img[src]"));
  await board.native({ t: "passing" });
  const [{ boxes }] = await board.told("passing");
  const [cover, text, card] = await board.page.evaluate(() => [".cover", ".text", ""].map((part) => {
    const element = document.querySelector(`.mini-card ${part}`);
    const { left, top, right, bottom } = element.getBoundingClientRect();
    return { left, top, right, bottom, color: getComputedStyle(element).backgroundColor };
  }));
  assert.deepEqual(boxes.map(({ left, right }) => [left, right]), [[cover.left - 4, cover.right + 4], [text.left - 4, text.right + 4]]);
  assert.ok(boxes.every(({ until: end }) => Math.abs(end - Date.now() - 120_000) < 5000), JSON.stringify(boxes));
  const hex = `#${card.color.match(/\d+/g).slice(0, 3).map((channel) => Number(channel).toString(16).padStart(2, "0")).join("")}`;
  assert.deepEqual(boxes.map(({ color }) => color), [hex, hex]);
});
