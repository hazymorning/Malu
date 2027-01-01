import { test } from "node:test";
import assert from "node:assert/strict";
import { entity, malu } from "./malu.mjs";
import { native, style } from "./page.mjs";
import { NOW, board, calls } from "./parts.mjs";

const parts = [style, malu("script-music.js")];

const ALL = 1 | 4 | 8 | 16 | 32 | 128 | 2048 | 16384 | 32768 | 262144 | 524288;
const HALL = "media_player.hall";
const DEN = "media_player.den";
const KITCHEN = "media_player.kitchen";
const NAMES = { [HALL]: "Hall", [DEN]: "Den", [KITCHEN]: "Kitchen" };
const speaker = (id, state, more = {}) => ({
  entity_id: id, state, attributes: { friendly_name: NAMES[id] ?? id, supported_features: ALL, volume_level: 0.4, ...more },
});
const song = (title, more = {}) => ({ media_title: title, media_artist: "Band", ...more });

const LINKS = `<a href="#home" data-view-link="home">Home</a><a href="#media" data-view-link="media">Media</a>`;
const TOP = `<div class="top" data-view="media group"><a class="round key" href="#" data-view-link="home" data-back></a>
  <button class="pick" popovertarget="speakers" data-in="media"><span class="name" data-picked></span></button>
  <a class="round key" href="#group" data-view-link="group" data-in="media"><span class="badge" data-together></span></a></div>`;
const player = (ids) => `<section class="player" data-view="media" data-speakers="${ids.join(" ")}">
  <span class="art" aria-hidden="true"><svg class="icon"><use href="#music"/></svg><img alt=""><img alt=""></span>
  <div class="about"><div class="words"><h2 class="title"><span class="run"><span class="said">Nothing playing</span><span class="copy" aria-hidden="true"></span></span></h2>
    <p class="artist"></p></div><button class="round key bluetooth" aria-pressed="false" hidden></button></div>
  <div class="transport">
    <button class="round shuffle" data-do="media_player.shuffle_set" aria-pressed="false"></button>
    <button class="round" data-do="media_player.media_previous_track"></button>
    <button class="round main" data-do="media_player.media_play_pause">
      <svg class="icon when-paused"><use href="#play"/></svg><svg class="icon when-playing"><use href="#pause"/></svg><svg class="icon when-off"><use href="#power"/></svg></button>
    <button class="round" data-do="media_player.media_next_track"></button>
    <button class="round repeat" data-do="media_player.repeat_set" aria-pressed="false"><svg class="icon"><use href="#repeat"/></svg></button>
  </div>
  <div class="level-row"><button class="step-key" id="quieter" data-step="-1"></button>
    <div class="tile meter media wide level" data-drag="volume" role="slider"><span class="fill" style="--max: 1"></span>
      <span class="text"><span class="name">Volume</span><span class="status"></span></span></div>
    <button class="step-key" id="louder" data-step="1"></button></div>
  <div class="popup speakers" id="speakers" popover>${ids.map((id) => `<button class="option" data-speaker="${id}" data-press><span class="name">${NAMES[id] ?? id}</span>
    <svg class="icon"><use href="#check"/></svg></button>`).join("")}</div>
</section>`;
const GROUP = [
  `<header class="greeting" data-view="group"><p data-together-line></p><h1>Group speakers</h1></header>`,
  `<section data-view="group"><div class="grid"><button class="tile media wide" data-party><svg class="icon"><use href="#link"/></svg>
    <span class="text"><span class="name">Party mode</span><span class="status"></span></span></button></div></section>`,
  `<section data-view="group"><div class="section-head"><h2 data-together-title>Together</h2></div><div class="grid" data-joins></div></section>`,
  `<section data-view="group"><div class="balance" data-balance><div class="grid"></div></div></section>`,
];
const MINI = `<aside class="mini" aria-label="Playback" hidden><div class="mini-track"></div><div class="mini-dots" hidden></div></aside>`;
const HOME = `<div class="grid" data-view="home">${[HALL, DEN, KITCHEN].map((id) => `<button class="tile media" id="${NAMES[id].toLowerCase()}" data-entity="${id}" data-info>
  <svg class="icon"><use href="#speaker"/></svg><span class="text"><span class="name">${NAMES[id]}</span></span></button>`).join("")}</div>`;

// For tests of what a join does, not of the question before it.
const UNASKED = "(window.maluStyle ??= []).push(({ asks }) => asks(() => false));";
async function home(t, states, { modules = [LINKS, TOP, player([HALL, DEN, KITCHEN]), ...GROUP, MINI, HOME], at = "#media", more = [], stub } = {}) {
  const page = await board(t, modules, { parts: [...parts, ...more], states: Object.fromEntries(states.map((entity) => [entity.entity_id, entity])), stub });
  page.window.location.hash = at;
  await page.tick(60);
  return page;
}
const key = (page, action) => page.$(`.player [data-do="media_player.${action}"]`);
const answer = (page) => page.calls().forEach(({ id }) => native(page, { t: "result", id, ok: true }));
const changed = (page, ...entities) => page.push({ changed: Object.fromEntries(entities.map((entity) => [entity.entity_id, entity])) });
const both = (more = {}) => ({ group_members: [HALL, DEN], ...more });

test("the player shows the speaker that plays and only the keys it can use, on the entity that plays", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song", { shuffle: true, repeat: "one" })), speaker(DEN, "idle"), speaker(KITCHEN, "off")]);
  assert.equal(page.$(".player .said").textContent, "Song", "the speaker that plays shows");
  assert.equal(page.$(".player .artist").textContent, "Band");
  assert.equal(page.$("[data-picked]").textContent, "Hall");
  for (const action of ["shuffle_set", "media_previous_track", "media_next_track", "repeat_set"]) {
    assert.ok(!key(page, action).classList.contains("away"), action);
    assert.equal(key(page, action).dataset.entity, HALL);
  }
  assert.deepEqual(JSON.parse(key(page, "shuffle_set").dataset.params), { shuffle: false }, "shuffle turns off what is on");
  assert.deepEqual(JSON.parse(key(page, "repeat_set").dataset.params), { repeat: "off" }, "repeat goes on to the next");
  assert.equal(page.$(".player .repeat use").getAttribute("href"), "#repeat-one");
  assert.equal(page.$(".player .shuffle").getAttribute("aria-pressed"), "true");
  const main = page.$(".player .main");
  assert.equal(main.dataset.action, "media_player.media_play_pause");
  assert.equal(main.dataset.entity, HALL);
  assert.equal(main.dataset.state, "playing", "the page shows the state of what the key plays");
  assert.equal(main.getAttribute("aria-label"), "Pause");
  assert.ok(page.$(".player > .art").classList.contains("playing"), "the cover lifts while it plays");
  assert.equal(page.$(".player .level").dataset.entity, HALL);
  assert.equal(page.$(".player .level .status").textContent, "40 %");
  assert.ok(page.$(".mini").hidden, "the mini player rests in the player's own view");
  assert.ok(page.document.documentElement.classList.contains("music"));

  page.$(`[data-speaker="${KITCHEN}"]`).click();
  await page.tick(40);
  assert.equal(localStorage(page), KITCHEN, "a speaker chosen is kept");
  assert.equal(page.$(".player .said").textContent, "Nothing playing");
  assert.equal(page.$(".player .artist").textContent, "Off");
  assert.ok(["shuffle_set", "media_previous_track", "media_next_track", "repeat_set"].every((action) => key(page, action).classList.contains("away")),
    "a speaker that is off has nothing to skip");
  assert.equal(main.dataset.action, "media_player.turn_on", "its main key switches it on");
  assert.equal(main.dataset.mode, "power");
  assert.ok(!page.$(".player > .art").classList.contains("playing"));
  assert.equal(page.errors().length, 0);
});
const localStorage = (page) => page.window.localStorage.getItem("malu.music");

test("a pause tap shows play at once and keeps it once the speaker reports it, after six seconds too", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  const main = page.$(".player .main");
  main.click();
  await page.tick(0);
  assert.equal(main.dataset.state, "paused", "the play icon shows at once");
  assert.deepEqual(calls(page), [["media_player.media_play_pause", {}, HALL]]);
  await page.tick(40);
  assert.equal(main.getAttribute("aria-label"), "Play");
  answer(page);
  changed(page, speaker(HALL, "paused", song("Song")));
  await page.tick(6500, 100);
  assert.equal(main.dataset.state, "paused", "and stays");
  assert.equal(main.getAttribute("aria-label"), "Play");
});

test("shuffle shows at once and goes back when the speaker never reports it", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song", { shuffle: false, repeat: "off" })), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  const shuffle = page.$(".player .shuffle");
  shuffle.click();
  await page.tick(40);
  assert.deepEqual(calls(page), [["media_player.shuffle_set", { shuffle: true }, HALL]]);
  assert.equal(shuffle.getAttribute("aria-pressed"), "true");
  await page.tick(6500, 100);
  assert.equal(shuffle.getAttribute("aria-pressed"), "false", "without an answer it goes back");
  assert.deepEqual(JSON.parse(shuffle.dataset.params), { shuffle: true });
});

test("radio from Music Assistant has no shuffle, repeat or previous, and its twin plays while the device keeps its volume", async (t) => {
  const twin = "media_player.hall_2";
  const modules = [LINKS, TOP, player([HALL, DEN]).replace(`data-speaker="${HALL}"`, `data-speaker="${HALL}" data-twin="${twin}"`), MINI];
  const page = await home(t, [
    speaker(HALL, "idle", { volume_level: 0.3 }), speaker(DEN, "idle"),
    speaker(twin, "playing", song("Morning show", { app_id: "music_assistant", media_content_id: "library://radio/7", media_duration: 0 })),
  ], { modules });
  assert.equal(page.$(".player .said").textContent, "Morning show");
  for (const action of ["shuffle_set", "media_previous_track", "repeat_set"]) assert.ok(key(page, action).classList.contains("away"), action);
  assert.equal(key(page, "media_next_track").dataset.entity, twin, "the twin skips");
  assert.equal(page.$(".player .main").dataset.entity, twin);
  assert.equal(page.$(".player .level").dataset.entity, HALL, "the device keeps its volume");
  page.window.location.hash = "#home";
  await page.tick(60);
  assert.deepEqual([...page.document.querySelectorAll(".mini-card button")].map((each) => each.dataset.action.split(".")[1]), ["media_play_pause", "media_next_track"]);
});

test("a line says that music plays, or the radio, and of a speaker in a group what its leader does", async (t) => {
  const twin = "media_player.hall_2";
  const modules = [LINKS, `<p id="line" data-count="${HALL} ${DEN}" data-none="Quiet"></p>`,
    player([HALL, DEN]).replace(`data-speaker="${HALL}"`, `data-speaker="${HALL}" data-twin="${twin}"`)];
  const page = await home(t, [speaker(HALL, "idle"), speaker(DEN, "idle"), speaker(twin, "idle")], { modules });
  const says = async (...entities) => {
    changed(page, ...entities);
    await page.tick(20);
    return page.$("#line").textContent;
  };
  assert.equal(await says(), "Quiet");
  assert.equal(await says(speaker(DEN, "playing", song("One"))), "Music playing");
  assert.equal(await says(speaker(DEN, "idle"), speaker(HALL, "playing"),
    speaker(twin, "playing", song("Morning show", { app_id: "music_assistant", media_content_id: "library://radio/7" }))), "Radio playing", "its twin knows what plays");
  assert.equal(await says(speaker(twin, "idle"), speaker(HALL, "paused", song("One", both())), speaker(DEN, "playing", both())), "Quiet");
  assert.equal(await says(speaker(HALL, "playing", song("One", both()))), "Music playing");
});

test("the keys of a book or an episode jump within it, each from where the last one led, and it has no shuffle and no repeat", async (t) => {
  const book = (more = {}) => speaker(HALL, "playing", song("Chapter one", { supported_features: ALL | 2, shuffle: false, repeat: "off",
    media_content_id: "library://audiobook/7", media_duration: 3600, media_position: 600, media_position_updated_at: new Date(NOW).toISOString(), ...more }));
  const page = await home(t, [book(), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  const keys = () => ["media_previous_track", "media_next_track"].map((action) => key(page, action));
  const does = (each) => [each.dataset.action, each.dataset.jump, each.getAttribute("aria-label")];
  assert.deepEqual(keys().map(does), [[undefined, "-10", "Back 10 seconds"], [undefined, "30", "Forward 30 seconds"]]);
  for (const action of ["shuffle_set", "repeat_set"]) assert.ok(key(page, action).classList.contains("away"), action);

  const [back, ahead] = keys();
  for (const each of [ahead, ahead, back]) each.click();
  const seeks = () => calls(page).map(([action, { seek_position: to }, id]) => [action, to, id]);
  assert.deepEqual(seeks(), [630, 660, 650].map((to) => ["media_player.media_seek", to, HALL]));
  assert.ok(!page.$(".player").classList.contains("skipping"), "the title stays");
  await page.tick(5000);
  ahead.click();
  assert.equal(seeks().at(-1)[1], 635, "a player that tells no new place in a while stayed at the old one");

  changed(page, book({ media_position: 5, media_position_updated_at: new Date(NOW + 9000).toISOString() }));
  await page.tick(4000);
  back.click();
  assert.equal(seeks().at(-1)[1], 0, "before the start is the start");

  page.window.location.hash = "#home";
  await page.tick(60);
  assert.deepEqual([...page.document.querySelectorAll(".mini-card button")].map((each) => each.dataset.jump), ["-10", undefined, "30"], "in the mini player too");
  changed(page, book({ media_content_id: "library://track/8" }));
  await page.tick(60);
  assert.deepEqual([...page.document.querySelectorAll(".mini-card button")].map((each) => each.dataset.action.split(".")[1]),
    ["media_previous_track", "media_play_pause", "media_next_track"]);
  page.window.location.hash = "#media";
  await page.tick(60);
  assert.deepEqual(keys().map(does), [["media_player.media_previous_track", undefined, "Previous"], ["media_player.media_next_track", undefined, "Next"]]);
  assert.deepEqual(page.errors(), []);
});

test("the line under the title names the speaker where nothing else fills it", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", { source: "Spotify" }), speaker(DEN, "idle"), speaker(KITCHEN, "off")]);
  assert.equal(page.$(".player .said").textContent, "Spotify");
  assert.equal(page.$(".player .artist").textContent, NAMES[HALL], "a title without an artist");

  page.$(`[data-speaker="${DEN}"]`).click();
  await page.tick(40);
  assert.equal(page.$(".player .said").textContent, "Nothing playing");
  assert.equal(page.$(".player .artist").textContent, NAMES[DEN], "a speaker at rest");

  page.$(`[data-speaker="${KITCHEN}"]`).click();
  await page.tick(40);
  assert.equal(page.$(".player .artist").textContent, "Off", "a speaker that is off says so");
});

test("Bluetooth beside the title switches the source to Bluetooth and back to the first other", async (t) => {
  const sources = { source_list: ["Spotify", "Bluetooth", "TV"], source: "Spotify" };
  const page = await home(t, [speaker(HALL, "playing", song("Song", sources)), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  const blue = page.$(".player .bluetooth");
  assert.ok(!blue.hidden);
  assert.equal(blue.getAttribute("aria-pressed"), "false");
  assert.equal(blue.getAttribute("aria-label"), "Turn on Bluetooth");
  blue.click();
  await page.tick(40);
  assert.deepEqual(calls(page), [["media_player.select_source", { source: "Bluetooth" }, HALL]]);
  assert.equal(blue.getAttribute("aria-pressed"), "true", "it shows on at once");
  assert.deepEqual(JSON.parse(blue.dataset.params), { source: "Spotify" }, "off goes back to the first other source");
  assert.equal(blue.getAttribute("aria-label"), "Turn off Bluetooth");

  page.$(`[data-speaker="${DEN}"]`).click();
  await page.tick(40);
  assert.ok(blue.hidden, "a speaker without Bluetooth has no key for it");
});

test("a speaker that plays from Bluetooth without a title shows Bluetooth in the place of its cover", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", { source: "Bluetooth" }), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  const icon = () => page.$(".player > .art .icon use").getAttribute("href");
  assert.equal(icon(), "#bluetooth");
  changed(page, speaker(HALL, "playing", song("Song", { source: "Bluetooth" })));
  await page.tick(40);
  assert.equal(icon(), "#music", "a title it names plays as any other");
});

// The volumes of each under that of all, as the player shows them.
const rows = (page) => [...page.document.querySelectorAll(".player > .level-row + .grid > .level-row > .tile")];
test("in a group the keys go to the leader, the volume is that of all with each one's under it, and a step moves all in proportion", async (t) => {
  const page = await home(t, [
    speaker(HALL, "playing", song("Song", both({ group_role: "master" }))),
    speaker(DEN, "playing", song("Song", both({ volume_level: 0.2, is_volume_muted: true }))),
    speaker(KITCHEN, "idle"),
  ]);
  page.$(`[data-speaker="${DEN}"]`).click();
  await page.tick(40);
  assert.equal(key(page, "media_next_track").dataset.entity, HALL, "the leader skips for the group");
  const level = page.$(".player .level");
  assert.equal(level.querySelector(".name").textContent, "Group");
  assert.equal(level.querySelector(".status").textContent, "30 %");
  assert.equal(level.dataset.entity, undefined);
  assert.equal(level.dataset.drag, "group");
  assert.equal(page.$("[data-together]").textContent, "2");
  assert.ok(!page.$("[data-together]").closest("a").classList.contains("on"), "the key to the group leads there and looks as the others do");

  page.$("#louder").click();
  await page.tick(40);
  assert.deepEqual(calls(page), [
    ["media_player.volume_set", { volume_level: 0.41 }, HALL],
    ["media_player.volume_mute", { is_volume_muted: false }, DEN],
    ["media_player.volume_set", { volume_level: 0.21 }, DEN],
  ], "louder by one percent for all, the muted one sounds again");

  assert.deepEqual(rows(page).map((tile) => [tile.dataset.entity, tile.querySelector(".name").textContent, tile.getAttribute("aria-label")]),
    [[HALL, "Hall", "Volume of Hall"], [DEN, "Den", "Volume of Den"]]);
  const first = rows(page)[0];
  first.nextElementSibling.click();
  await page.tick(40);
  assert.deepEqual(calls(page).slice(3), [["media_player.volume_set", { volume_level: 0.42 }, HALL]], "the keys beside one move that one alone");

  answer(page);
  await page.tick(7000, 100);
  const members = { group_members: [HALL, DEN, KITCHEN] };
  changed(page, ...[HALL, DEN, KITCHEN].map((id) => speaker(id, "playing", song("Song", members))));
  await page.tick(40);
  assert.deepEqual(rows(page).map((tile) => tile.dataset.entity), [HALL, DEN, KITCHEN], "one that joins has its own there as well");
  changed(page, speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle"));
  await page.tick(40);
  assert.deepEqual(rows(page), [], "and none is left once they part");
  assert.equal(page.$(".player > .level-row + .grid").childNodes.length, 0);
});

test("what a script says of the speaker shown changes with it", async (t) => {
  const mine = "(window.maluStyle ??= []).push(({ draw, music, setText }) => draw('#mine', (element) => setText(element, music.now().title)));";
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "paused", song("Other")), speaker(KITCHEN, "idle")],
    { modules: [LINKS, TOP, player([HALL, DEN, KITCHEN]), `<p id="mine" data-view="media"></p>`], more: [mine] });
  assert.equal(page.$("#mine").textContent, "Song");
  page.$(`[data-speaker="${DEN}"]`).click();
  await page.tick(40);
  assert.deepEqual([page.$("[data-picked]").textContent, page.$("#mine").textContent], ["Den", "Other"]);
});

test("a group is led by the member that reports group_role master, else by the first there is", async (t) => {
  const members = (more = {}) => ({ group_members: ["media_player.gone", DEN, HALL], ...more });
  const page = await home(t, [speaker(HALL, "playing", song("Song", members({ group_role: "Master" }))), speaker(DEN, "playing", song("Song", members())), speaker(KITCHEN, "idle")]);
  assert.equal(key(page, "media_next_track").dataset.entity, HALL, "wherever it stands among them");
  changed(page, speaker(HALL, "playing", song("Song", members())));
  await page.tick(40);
  assert.equal(key(page, "media_next_track").dataset.entity, DEN);
});

test("a speaker alone has its own volume and its steps, and none stands under it", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")]);
  assert.deepEqual(rows(page), []);
  page.$("#quieter").click();
  await page.tick(40);
  assert.deepEqual(calls(page), [["media_player.volume_set", { volume_level: 0.39 }, HALL]]);
});

test("a join goes out at once and shakes when the speakers never report it", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")], { at: "#group", more: [UNASKED] });
  assert.equal(page.$("[data-together-line]").textContent, "Only Hall");
  const row = page.$(`[data-join="${DEN}"]`);
  assert.equal(row.getAttribute("aria-pressed"), "false");
  row.click();
  await page.tick(40);
  assert.deepEqual(calls(page), [["media_player.join", { group_members: [DEN] }, HALL]]);
  assert.equal(row.getAttribute("aria-pressed"), "true", "it shows joined at once");
  assert.ok(row.hasAttribute("data-pending"));
  assert.equal(row.querySelector(".status").textContent, "Joining …");
  answer(page);
  await page.tick(15100, 100);
  assert.equal(row.dataset.error, "failed", "it shakes");
  assert.equal(row.getAttribute("aria-pressed"), "false", "and goes back");
  assert.ok(!row.hasAttribute("data-pending"));
});

test("a speaker joins once the speakers report it; a quiet speaker alone joins the music of the one tapped", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "playing", song("Other"))], { at: "#group", more: [UNASKED] });
  page.$(`[data-join="${DEN}"]`).click();
  await page.tick(40);
  changed(page, speaker(HALL, "playing", song("Song", both())), speaker(DEN, "playing", song("Song", both())));
  await page.tick(40);
  const row = page.$(`[data-join="${DEN}"]`);
  assert.equal(row.getAttribute("aria-pressed"), "true");
  assert.equal(row.querySelector(".status").textContent, "Plays along");
  assert.equal(page.$("[data-together-line]").textContent, "Hall and Den");
  assert.deepEqual([...page.document.querySelectorAll("[data-balance] .level-row [data-entity]")].map((tile) => tile.dataset.entity), [HALL, DEN],
    "one volume for each of the group");

  page.$(`[data-join="${DEN}"]`).click();
  await page.tick(40);
  assert.deepEqual(calls(page).at(-1), ["media_player.unjoin", {}, DEN], "a tap lets it go");

  page.window.localStorage.setItem("malu.music", DEN);
  changed(page, speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"));
  await page.tick(40);
  page.$(`[data-join="${KITCHEN}"]`).click();
  await page.tick(40);
  assert.deepEqual(calls(page).at(-1), ["media_player.join", { group_members: [DEN] }, KITCHEN], "the quiet one joins the music");
});

test("party mode brings every speaker to the music with one call, and parts them all at once", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")], { at: "#group", more: [UNASKED] });
  const party = page.$("[data-party]");
  assert.equal(party.querySelector(".name").textContent, "Party mode");
  assert.equal(party.querySelector(".status").textContent, "All speakers together");
  party.click();
  await page.tick(40);
  assert.deepEqual(calls(page), [["media_player.join", { group_members: [DEN, KITCHEN] }, HALL]]);
  assert.ok(party.classList.contains("busy"));
  assert.equal(party.getAttribute("aria-disabled"), "true");
  assert.equal(party.querySelector(".status").textContent, "Grouping …");
  const all = { group_members: [HALL, DEN, KITCHEN] };
  changed(page, speaker(HALL, "playing", song("Song", all)), speaker(DEN, "playing", song("Song", all)), speaker(KITCHEN, "playing", song("Song", all)));
  await page.tick(40);
  assert.ok(!party.classList.contains("busy"));
  assert.equal(party.querySelector(".name").textContent, "Ungroup");
  assert.equal(party.querySelector(".status").textContent, "All play together");
  assert.equal(party.querySelector("use").getAttribute("href"), "#unlink");

  page.window.localStorage.setItem("malu.music", KITCHEN);
  party.click();
  await page.tick(0);
  assert.deepEqual(calls(page).slice(1), [["media_player.unjoin", {}, DEN], ["media_player.unjoin", {}, KITCHEN]], "every call of the tap leaves at once");
  assert.equal(localStorage(page), HALL, "the player stays with the music");
});

test("a group is told in few words: two speakers by their names, all but one, how many of them, or all", async (t) => {
  const [ATTIC, CELLAR, TV] = ["media_player.attic", "media_player.cellar", "media_player.tv"];
  const list = [HALL, DEN, KITCHEN, ATTIC, CELLAR, TV];
  const states = (group, away = []) => list.map((id) => speaker(id, away.includes(id) ? "unavailable" : group.includes(id) ? "playing" : "idle", {
    ...(group.includes(id) ? song("Song", group.length > 1 ? { group_members: group } : {}) : {}), ...(id === TV ? { supported_features: 1 } : {}),
  }));
  const page = await home(t, states([HALL]), { modules: [LINKS, TOP, player(list), ...GROUP, MINI, HOME], more: [UNASKED] });
  const said = async (...now) => {
    changed(page, ...states(...now));
    page.window.location.hash = "#group";
    await page.tick(60);
    const words = [page.$("[data-together-line]").textContent, page.$("[data-party] .status").textContent];
    page.window.location.hash = "#home";
    await page.tick(60);
    return [...words, page.$(".mini-card .status").textContent];
  };
  assert.deepEqual(await said([HALL]), ["Only Hall", "All speakers together", "Hall"]);
  assert.deepEqual(await said([HALL, DEN]), ["Hall and Den", "2 of 5 play together", "Hall and Den"]);
  assert.deepEqual(await said([HALL, DEN, KITCHEN]), ["3 of 5 grouped", "3 of 5 play together", "Hall and 2 more"]);
  assert.deepEqual(await said([HALL, DEN, KITCHEN, ATTIC]), [`All but ${CELLAR}`, "4 of 5 play together", `All but ${CELLAR}`]);
  assert.deepEqual(await said([HALL, DEN, KITCHEN, ATTIC], [CELLAR]), ["All grouped", "All play together", "All speakers"],
    "all that can play along: none that is offline, and no player that never could");
  assert.deepEqual(page.errors(), []);
});

test("a join and the party tile ask first, saying what yes does", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song", both())), speaker(DEN, "playing", song("Song", both())), speaker(KITCHEN, "idle")],
    { at: "#group" });
  const asked = async (selector) => {
    page.$(selector).click();
    await page.tick(40);
    return page.$("#malu-ask").querySelector(".yes").textContent;
  };
  const yes = async () => {
    await page.tick(420);
    page.$("#malu-ask .yes").click();
    await page.tick(40);
  };
  assert.equal(await asked(`[data-join="${KITCHEN}"]`), "Add");
  assert.deepEqual(calls(page), [], "a tap only asks");
  await yes();
  assert.deepEqual(calls(page), [["media_player.join", { group_members: [KITCHEN] }, HALL]]);
  assert.equal(await asked(`[data-join="${DEN}"]`), "Ungroup");
  await yes();
  assert.deepEqual(calls(page).at(-1), ["media_player.unjoin", {}, DEN]);
  assert.equal(await asked("[data-party]"), "Ungroup", "party mode, while speakers play together");
  assert.deepEqual(page.errors(), []);
});

test("the mini player is there as the page appears, though its player waits in a view not shown", async (t) => {
  let atReady = null;
  const page = await board(t, [LINKS, TOP, player([HALL, DEN, KITCHEN]), ...GROUP, MINI, HOME], {
    parts,
    states: { [HALL]: speaker(HALL, "playing", song("Song")), [DEN]: speaker(DEN, "idle"), [KITCHEN]: speaker(KITCHEN, "off") },
    stub(window) {
      const post = window.maluNative.postMessage;
      window.maluNative.postMessage = (message) => {
        if (JSON.parse(message).t === "ready") atReady = window.document.querySelector(".mini:not([hidden]) .mini-card .name")?.textContent;
        post(message);
      };
    },
  });
  assert.equal(page.window.document.documentElement.dataset.view, "home");
  assert.equal(atReady, "Song");
  assert.deepEqual(page.errors(), []);
});

test("the mini player shows one card for each group that plays, names its rooms, and a tap opens its speaker", async (t) => {
  const page = await home(t, [
    speaker(HALL, "playing", song("Song", both({ entity_picture: "/api/media_player_proxy/media_player.hall?token=a" }))),
    speaker(DEN, "playing", song("Song", both())),
    speaker(KITCHEN, "paused", song("Other")),
  ], { at: "#home", modules: [LINKS, TOP, player([HALL, DEN, KITCHEN]), ...GROUP, MINI, HOME] });
  const cards = () => [...page.document.querySelectorAll(".mini-card")];
  assert.ok(!page.$(".mini").hidden);
  assert.deepEqual(cards().map((card) => card.dataset.hold), [HALL, KITCHEN], "the group that plays first, then the paused one");
  assert.equal(cards()[0].querySelector(".name").textContent, "Song");
  assert.equal(cards()[0].querySelector(".status").textContent, "Hall and Den", "the rooms that play it");
  assert.ok(!cards()[0].querySelector(".group").hidden);
  assert.equal(cards()[0].querySelector(".cover img").getAttribute("src"), "/api/media_player_proxy/media_player.hall?token=a");
  assert.ok(cards()[0].classList.contains("active") && !cards()[1].classList.contains("active"), "a paused one rests");
  assert.equal(cards()[0].querySelector(".main").dataset.entity, HALL);
  assert.equal(cards()[0].querySelector(".bar").dataset.playback, HALL);
  assert.deepEqual([...cards()[0].querySelectorAll("button")].map((key) => key.dataset.action.split(".")[1]),
    ["media_previous_track", "media_play_pause", "media_next_track"], "back, the main key and on");
  assert.ok(!page.$(".mini-dots").hidden);
  assert.deepEqual([...page.document.querySelectorAll(".mini-dots span")].map((dot) => dot.className), ["on", ""]);

  cards()[1].querySelector(".mini-open").click();
  await page.tick(60);
  assert.equal(page.window.location.hash, "#media");
  assert.equal(page.$("[data-picked]").textContent, "Kitchen", "the card's speaker shows");
  assert.ok(page.$(".mini").hidden);
  page.window.location.hash = "#group";
  await page.tick(60);
  assert.ok(page.$(".mini").hidden, "it rests in the group view too");
});

test("hooks tell what a speaker plays, stop it with their own label and add cards of their own", async (t) => {
  const hook = `(window.maluStyle ??= []).push((style) => {
    const music = style.offered("music");
    music.tell((id) => (id === "${KITCHEN}" && ha.state(id) === "on" ? { title: "News", artist: "Channel 1", icon: "tv", wide: true, stop: "Switch off" } : null));
    music.card(() => ({ hold: "camera.door", icon: "bell", name: "Door", title: "Someone at the door", status: "Front", active: true }));
    music.card(() => ({ icon: "tv", name: "TV", title: "News" }));
  });`;
  const page = await home(t, [speaker(HALL, "idle"), speaker(DEN, "idle"), speaker(KITCHEN, "on")], { at: "#home", more: [hook] });
  const cards = [...page.document.querySelectorAll(".mini-card")];
  assert.deepEqual(cards.map((card) => card.dataset.hold), ["camera.door", undefined]);
  assert.ok(cards.every((card) => card.hasAttribute("data-press")), "a card gives way to a press whether or not holding it opens a view");
  assert.equal(page.$(".mini-card .name").textContent, "Someone at the door");

  page.$('[data-view-link="media"]').click();
  await page.tick(60);
  assert.equal(page.$("[data-picked]").textContent, "Kitchen", "coming by the menu, the player shows what a hook tells of");
  assert.equal(page.$(".player .said").textContent, "News");
  assert.ok(page.$(".player > .art").classList.contains("wide"));
  const main = page.$(".player .main");
  assert.equal(main.dataset.action, "media_player.media_stop");
  assert.equal(main.dataset.mode, "power");
  assert.equal(main.getAttribute("aria-label"), "Switch off");
  assert.deepEqual([...page.document.querySelectorAll("[data-speaker]")].map((row) => row.getAttribute("aria-pressed")), ["false", "false", "true"],
    "among the speakers it is the one chosen");
});

test("the player comes to life when its module comes, after the page started in another view", async (t) => {
  const idle = [];
  // Without a mini player, nothing in sight asks for the player's module.
  const page = await board(t, [LINKS, HOME, TOP, player([HALL, DEN, KITCHEN])], {
    parts,
    states: Object.fromEntries([speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")].map((each) => [each.entity_id, each])),
    stub(window) {
      window.requestIdleCallback = (callback) => idle.push(callback);
      window.localStorage.setItem("malu.music", KITCHEN);
    },
  });
  page.window.location.hash = "#home";
  await page.tick(60);
  assert.equal(page.$(".player"), null, "the player's module waits for its view");

  page.$('[data-view-link="media"]').click();
  await page.tick(60);
  assert.equal(page.$(".player .said").textContent, "Song", "coming by the menu, the speaker that plays shows");
  assert.equal(page.$("[data-picked]").textContent, "Hall");
  assert.ok(page.document.documentElement.classList.contains("music"));
  assert.equal(page.$(".player .level .fill").style.getPropertyValue("--level"), "0.4", "its volume fills the level");

  page.window.location.hash = "#home";
  await page.tick(60);
  assert.ok(!page.document.documentElement.classList.contains("music"));
  page.$("#kitchen").click();
  await page.tick(60);
  assert.equal(page.window.location.hash, "#media", "a speaker's tile opens the player");
  assert.equal(page.$("[data-picked]").textContent, "Kitchen", "with that speaker, quiet as it is");
});

test("a pull down from the top of the player closes its view on a phone", async (t) => {
  const page = await home(t, [speaker(HALL, "playing", song("Song")), speaker(DEN, "idle"), speaker(KITCHEN, "idle")], {
    stub(window) {
      const media = window.matchMedia.bind(window);
      window.matchMedia = (query) => (query === "(max-width: 599px)" ? { matches: true, media: query, addEventListener() {} } : media(query));
    },
  });
  const art = page.$(".player > .art");
  page.touch("touchstart", art, 100, 100);
  page.touch("touchmove", art, 100, 140);
  page.touch("touchmove", art, 100, 400);
  assert.ok(page.$("[data-malu-root]").classList.contains("pulled"));
  page.touch("touchend", art);
  await page.tick(60);
  assert.equal(page.window.location.hash, "", "back at the start");
  assert.ok(!page.$("[data-malu-root]").classList.contains("leaving"));
});

test("a player in the older markup still plays, without the parts that have gone", async (t) => {
  const old = `<section class="player" data-view="media" data-speakers="${HALL} ${DEN}">
    <span class="art" aria-hidden="true"><svg class="icon"><use href="#music"/></svg><img alt=""><img alt=""></span>
    <div class="about"><div class="words"><h2 class="title">Nothing playing</h2><p class="artist"></p></div></div>
    <div class="timeline" hidden><span class="time"></span><span class="line"><span></span></span><span class="time"></span></div>
    <div class="transport">
      <button class="round shuffle" data-do="media_player.shuffle_set" aria-pressed="false"></button>
      <button class="round" data-do="media_player.media_previous_track"></button>
      <button class="round main" data-do="media_player.media_play_pause"><svg class="icon when-paused"><use href="#play"/></svg></button>
      <button class="round" data-do="media_player.media_next_track"></button>
      <button class="round repeat" data-do="media_player.repeat_set" aria-pressed="false"><svg class="icon"><use href="#repeat"/></svg></button>
    </div>
    <div class="tile meter media wide level" data-drag="volume" role="slider"><span class="fill" style="--max: 1"></span>
      <span class="text"><span class="name">Volume</span><span class="status"></span></span>
      <span class="keys"><button class="round key mute" aria-pressed="false"></button></span></div>
    <div class="popup speakers" id="speakers" popover>${[HALL, DEN].map((id) => `<button class="option" data-speaker="${id}"><span class="thumb"><img alt=""></span>
      <span class="text"><span class="name">${NAMES[id]}</span><span class="status"></span></span><svg class="icon check"><use href="#check"/></svg></button>`).join("")}</div>
  </section>`;
  const aside = `<aside class="mini" data-players="${HALL} ${DEN}" data-open="#media" data-rest="media" hidden><div class="mini-track"></div><div class="mini-dots" hidden></div></aside>`;
  const page = await home(t, [speaker(HALL, "playing", song("A title")), speaker(DEN, "idle")], { modules: [LINKS, old, aside] });
  assert.equal(page.$(".player .title").textContent, "A title");
  assert.equal(page.$(".player .level .status").textContent, "40 %");
  assert.equal(page.$(".player .main").dataset.entity, HALL);
  page.window.location.hash = "#home";
  await page.tick(60);
  assert.deepEqual([...page.document.querySelectorAll(".mini-card")].map((card) => card.dataset.hold), [HALL], "its mini player plays on");
  assert.equal(page.errors().length, 0);
});
