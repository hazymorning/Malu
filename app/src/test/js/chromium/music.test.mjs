import { test } from "node:test";
import assert from "node:assert/strict";
import { SCRIPTS, malu, styles } from "../malu.mjs";
import { dashboard } from "./page.mjs";

const parts = SCRIPTS.map(malu);

const HALL = "media_player.hall";
const hall = (title) => ({ [HALL]: { entity_id: HALL, state: "playing",
  attributes: { friendly_name: "Hall", supported_features: 152511, volume_level: 0.4, media_title: title, media_artist: "Band" } } });
const LINKS = `<a href="#" data-view-link="home">Home</a><a href="#media" data-view-link="media">Media</a>`;
const PLAYER = `<section class="player" data-view="media" data-speakers="${HALL}">
  <span class="art" aria-hidden="true"><svg class="icon"></svg><img alt=""><img alt=""></span>
  <div class="about"><div class="words"><h2 class="title"><span class="run"><span class="said"></span><span class="copy" aria-hidden="true"></span></span></h2>
    <p class="artist"></p></div><button class="round key"></button></div>
  <div class="popup speakers" id="speakers" popover><button class="option" data-speaker="${HALL}"><span class="name">Hall</span></button></div>
</section>`;

test("a title too long for its line runs by its transform alone, and rests flush with the line below it", async () => {
  const board = await dashboard([LINKS, PLAYER], { states: hall("A title much too long for the one line that the player has"), styles, parts, hash: "#media" });
  const running = () => board.page.evaluate(() => document.querySelector(".player .title").getAnimations({ subtree: true })
    .map((animation) => [animation.effect.target.className, ...new Set(animation.effect.getKeyframes().flatMap(Object.keys))]
      .filter((name) => !["offset", "computedOffset", "easing", "composite"].includes(name))));
  await board.page.waitForFunction(() => document.querySelector(".player .title.running"));
  assert.deepEqual(await running(), [["run", "transform"]], "nothing that the page would have to draw anew for every frame");
  // At rest its first letter stands whole at the edge; once it runs, it fades out there.
  const fade = () => board.page.evaluate(() => getComputedStyle(document.querySelector(".player .title")).getPropertyValue("--title-fade"));
  assert.equal(await fade(), "0px");
  await board.page.waitForFunction(() => getComputedStyle(document.querySelector(".player .title")).getPropertyValue("--title-fade") === "16px", null, { timeout: 6000 });
  const lefts = () => board.page.evaluate(() => {
    const title = document.querySelector(".player .title");
    title.getAnimations({ subtree: true }).forEach((animation) => {
      animation.currentTime = 0;
      animation.pause();
    });
    const [said, copy, artist] = [".said", ".copy", ".artist"].map((name) => document.querySelector(`.player ${name}`).getBoundingClientRect().left);
    title.getAnimations({ subtree: true }).forEach((animation) => (animation.currentTime = animation.effect.getTiming().duration - 0.001));
    return { said, artist, returned: Math.round(document.querySelector(".player .copy").getBoundingClientRect().left - said), copied: copy > said };
  });
  const { said, artist, returned, copied } = await lefts();
  assert.equal(said, artist);
  assert.ok(copied);
  assert.equal(returned, 0, "at the end its copy stands where it began");

  await board.native({ t: "states", changed: hall("Short") });
  await board.page.waitForFunction(() => document.querySelector(".player .said").textContent === "Short");
  assert.deepEqual(await running(), [], "one that fits stands still");
});

test("the page keeps free just what the mini player and the menu take, with and without a menu", async () => {
  const MENU = `<nav class="menu-bar"><a href="#media" data-view-link="media"></a><button class="malu-settings"></button></nav>`;
  const MINI = `<aside class="mini" hidden><div class="mini-track"></div><div class="mini-dots" hidden></div></aside>`;
  const CARD = `<div class="grid" data-view="home">${'<button class="tile"></button>'.repeat(24)}</div>`;
  const at = async (modules, width, height) => {
    const board = await dashboard([LINKS, CARD, PLAYER, MINI, ...modules], { states: hall("Song"), styles, parts });
    await board.page.waitForFunction(() => document.querySelector(".mini-card"));
    await board.page.setViewportSize({ width, height });
    await board.page.evaluate(() => scrollTo(0, document.documentElement.scrollHeight));
    return board.page.evaluate(() => {
      const box = (selector) => document.querySelector(selector)?.getBoundingClientRect();
      const [mini, cards, menu] = [box(".mini-card"), box(".grid"), box(".menu-bar")];
      return { under: Math.round((menu && menu.left === 0 && menu.top > 0 ? menu.top : innerHeight) - mini.bottom), over: Math.round(mini.top - cards.bottom), left: Math.round(cards.left) };
    });
  };
  assert.deepEqual(await at([MENU], 400, 800), { under: 12, over: 48, left: 24 });
  assert.deepEqual(await at([], 400, 800), { under: 12, over: 48, left: 24 }, "without a menu it floats at the window's edge");
  assert.deepEqual(await at([MENU], 900, 500), { under: 24, over: 48, left: 96 + 24 });
  assert.deepEqual(await at([], 900, 500), { under: 24, over: 48, left: 24 }, "and no column stays empty beside the page");
});

test("the color behind the player glides as its covers do, and a cover that lifts keeps the shape of its shadow", async () => {
  const board = await dashboard([`<div class="tint" id="tint" style="--cover-tone: rgb(200 40 40)"></div><section class="player"><span class="art" id="art"></span></section>`],
    { styles });
  const seen = await board.page.evaluate(async () => {
    const [tint, art] = ["tint", "art"].map((id) => document.getElementById(id));
    const shape = () => getComputedStyle(art).boxShadow.replace(/(rgba?|color)\([^)]*\)/g, "").trim();
    art.style.transition = "none";
    const rest = shape();
    art.classList.add("playing");
    const lifted = shape();
    tint.style.setProperty("--cover-tone", "rgb(40 40 200)");
    return { rest, lifted, gliding: tint.getAnimations().map((animation) => animation.transitionProperty) };
  });
  assert.equal(seen.rest, seen.lifted);
  assert.notEqual(seen.rest, "none");
  assert.deepEqual(seen.gliding, ["--cover-tone"]);
});
