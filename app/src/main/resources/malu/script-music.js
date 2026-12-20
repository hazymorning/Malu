// Malu script: music. It acts only through Home Assistant's media player actions; what a player cannot do does not show.
(window.maluStyle ??= []).push((style) => {
  const {
    html, all, editing, friendly, listOf, setText, pictureSource, setPicture, LANG, word, number, percent, esc, svg,
    attributes, tile, levelRow, live, show, refuse, redraw, step, cover, appName, dragAs, opens, closeSheet, pullable,
    goBack, leaderOf, deviceOf, controlOf, runProgress, supports, still, offer, playerKey, CLOCK, SOUNDING, GONE, exists, listed,
    mean, samples,
  } = style;

  const T = {
    de: {
      nothing: "Nichts läuft", music: "Musik", play: "Wiedergabe", pause: "Pause",
      chooseNow: (name) => `Lautsprecher wählen, gerade ${name}`, group: "Gruppieren",
      groupCount: (n) => `Gruppieren, ${n} Lautsprecher spielen zusammen`, all: "Alle",
      allVolume: (n) => `Lautstärke aller ${n} Lautsprecher`,
      repeat: (how) => `Wiederholen: ${how}`, repeats: { off: "aus", all: "alle", one: "einen Titel" },
      bluetoothOn: "Bluetooth einschalten", bluetoothOff: "Bluetooth ausschalten", party: "Partymodus", part: "Trennen",
      gathering: "Gruppiert …", parting: "Wird getrennt …", playTogether: (n) => `${n} Lautsprecher spielen zusammen`,
      allTogether: "Alle Lautsprecher zusammen", only: (name) => `Nur ${name}`,
      togetherWith: (name) => `Zusammen mit ${name}`, join: "Dazuholen", joining: "Kommt dazu …", leaving: "Geht …",
      leads: "Gibt den Ton an", along: "Spielt mit", with: (names) => `Mit ${names}`,
    },
    en: {
      nothing: "Nothing playing", music: "Music", play: "Play", pause: "Pause",
      chooseNow: (name) => `Choose speaker, now ${name}`, group: "Group speakers",
      groupCount: (n) => `Group speakers, ${n} play together`, all: "All",
      allVolume: (n) => `Volume of all ${n} speakers`,
      repeat: (how) => `Repeat: ${how}`, repeats: { off: "off", all: "all", one: "one title" },
      bluetoothOn: "Turn on Bluetooth", bluetoothOff: "Turn off Bluetooth", party: "Party mode", part: "Ungroup",
      gathering: "Grouping …", parting: "Ungrouping …", playTogether: (n) => `${n} speakers play together`,
      allTogether: "All speakers together", only: (name) => `Only ${name}`,
      togetherWith: (name) => `Together with ${name}`, join: "Add", joining: "Joining …", leaving: "Leaving …",
      leads: "Leads the group", along: "Plays along", with: (names) => `With ${names}`,
    },
  }[LANG];

  const REPEATS = ["off", "all", "one"];
  // How long a tap that groups speakers waits for them to report it.
  const JOIN_WAIT = 15000;
  const PICKED = "malu.music";
  // gap and fade are those of the title's style.
  const MARQUEE = { wait: 2600, speed: 30, gap: 48, fade: 20 };

  const playerOf = () => document.querySelector(".player[data-speakers]");
  const speakers = () => listOf(playerOf()?.dataset.speakers);
  const playerView = () => playerOf()?.closest("[data-view]")?.dataset.view.split(/\s+/)[0];
  const groupView = () => document.querySelector("[data-together]")?.closest("[data-view-link]")?.dataset.viewLink;
  const at = (view) => view !== undefined && html.dataset.view === view;
  const nameOf = (id) => playerOf()?.querySelector(`[data-speaker="${CSS.escape(id)}"] .name`)?.textContent.trim() || String(friendly(id));
  const namesOf = (ids) => listed.format(ids.map(nameOf));
  const usable = (id) => exists(id) && !GONE.has(ha.state(id));
  const groupable = (id) => usable(id) && supports(id, "group");
  const set = (element, name, value) => {
    if (value === null) element.removeAttribute(name);
    else if (element.getAttribute(name) !== value) element.setAttribute(name, value);
  };

  const groupOf = (id) => {
    const lead = leaderOf(id);
    const members = ha.attr(lead, "group_members");
    const list = Array.isArray(members) && members.length > 1 && members.includes(lead) ? members.filter(usable) : [];
    const rooms = speakers();
    return [lead, ...rooms.filter((each) => each !== lead && list.includes(each)), ...list.filter((each) => each !== lead && !rooms.includes(each))];
  };

  // A teller's answer: {title, artist, picture, icon, wide, stop}, where stop labels a main key that stops.
  const tellers = [];
  function nowOf(id) {
    const lead = leaderOf(id);
    const control = controlOf(lead);
    const state = ha.state(control);
    const tv = ha.attr(lead, "device_class") === "tv";
    const now = { id, lead, control, group: groupOf(id), state, kind: "quiet", title: T.nothing, artist: "", picture: null, icon: tv ? "tv" : "speaker", wide: tv };
    if (!usable(lead)) return { ...now, kind: "gone", state: "unavailable", title: word("unavailable"), artist: nameOf(id) };
    const told = tellers.map((teller) => teller(lead)).find(Boolean);
    if (told) return { ...now, ...told, kind: "told" };
    const text = (name) => String(ha.attr(control, name) ?? "").trim();
    const app = appName(text("app_name"));
    if (SOUNDING.has(state)) {
      const bluetooth = !text("media_title") && /bluetooth/i.test(text("source"));
      return {
        ...now, kind: "track", icon: tv ? "tv" : bluetooth ? "bluetooth" : "music", title: text("media_title") || app || text("source") || T.music,
        artist: text("media_artist") || text("media_album_artist") || text("media_series_title") || (text("media_title") ? app || text("source") : ""),
        picture: cover(ha.entity(control).attributes) ?? null, shuffle: ha.attr(control, "shuffle"), repeat: ha.attr(control, "repeat"),
        radio: text("media_content_id").startsWith("library://radio"),
      };
    }
    if (app && state !== "off") return { ...now, title: app, artist: word(state) };
    return { ...now, artist: state === "off" ? word("off") : "" };
  }
  const sounding = (now) => now.kind === "track";

  const picked = (list = speakers()) => {
    const saved = localStorage.getItem(PICKED);
    return list.includes(saved) ? saved : list.find((id) => sounding(nowOf(id))) ?? list[0];
  };
  const pick = (id) => localStorage.setItem(PICKED, id);
  const speakerIn = (now, list) => now.group.find((id) => list.includes(id));

  function playing(list) {
    const mine = leaderOf(picked(list));
    const rank = (now) => [now.state === "paused" ? 1 : 0, now.lead === mine ? 0 : 1, -now.group.length, list.indexOf(now.lead)];
    return [...new Set(list.map(leaderOf))].map(nowOf).filter(sounding)
      .sort((a, b) => rank(a).map((each, i) => each - rank(b)[i]).find(Boolean) ?? 0);
  }

  // Coming by a link, the player shows the speaker chosen while it makes music, else the one that does, else one a teller
  // speaks of. A speaker tapped elsewhere shows as it is.
  function arrive() {
    const list = speakers();
    if (!list.length || sounding(nowOf(picked(list)))) return;
    const now = playing(list)[0] ?? list.map(nowOf).find((each) => each.kind === "told");
    if (now) pick(speakerIn(now, list));
  }
  // A speaker's tile opens the player; its volume and a long press open its more-info view.
  opens((card) => {
    const id = deviceOf(card.dataset.entity);
    const view = playerView();
    if (!view || !card.matches(".tile:not([data-drag])") || !speakers().includes(id) || card.closest(".player, .info, .sheet")) return false;
    pick(id);
    location.hash = view;
    return true;
  });

  function showCover(art, picture) {
    const layers = all("img", art);
    const front = layers.find((image) => image.classList.contains("shown"));
    const wanted = pictureSource(picture);
    if (!wanted) {
      front?.classList.remove("shown");
      art.classList.remove("pictured");
      tintFrom(null);
      return false;
    }
    const back = layers.find((image) => image !== front);
    if (front?.getAttribute("src") === wanted || !back) return false;
    const reveal = () => {
      if (back.getAttribute("src") !== wanted || !back.naturalWidth) return;
      back.classList.add("shown");
      front?.classList.remove("shown");
      art.classList.add("pictured");
      tintFrom(back);
      speak();
    };
    back.onload = reveal;
    back.onerror = speak;
    if (back.getAttribute("src") !== wanted) back.src = wanted;
    if (!back.complete || !back.naturalWidth) return true;
    reveal();
    return false;
  }

  // While a new cover loads, its title waits for it, 0.7 seconds at most.
  let waiting = null;
  function sayWhenReady(said, apply, loading) {
    if (waiting?.said === said) return;
    clearTimeout(waiting?.timer);
    waiting = loading ? { said, apply, timer: setTimeout(speak, 700) } : null;
    if (!loading) apply();
  }
  function speak() {
    const due = waiting;
    waiting = null;
    clearTimeout(due?.timer);
    due?.apply();
  }

  let tint = null;
  function tintFrom(image) {
    if (!image && !tint) return;
    if (!tint) {
      tint = Object.assign(document.createElement("div"), { className: "tint" });
      tint.setAttribute("aria-hidden", "true");
      document.body.prepend(tint);
    }
    const data = image && samples(image);
    if (!data) return tint.style.removeProperty("--cover-tone");
    const sum = [0, 0, 0];
    for (let i = 0; i < data.length; i += 4) for (let c = 0; c < 3; c += 1) sum[c] += data[i + c];
    tint.style.setProperty("--cover-tone", `rgb(${sum.map((part) => Math.round(part / 64)).join(" ")})`);
  }

  // The ring moves in steps of half a pixel of its 251 px.
  const ringMoves = (ring) => (from, to) => [[ring.querySelector(".done"), [
    { strokeDashoffset: `${(100 - from * 100).toFixed(3)}px`, easing: `steps(${Math.max(1, Math.ceil((to - from) * 500))})` },
    { strokeDashoffset: `${(100 - to * 100).toFixed(3)}px` },
  ]]];

  // A title too long for its line runs; it measures only when its text or width changes, and rests out of sight.
  const marquees = new WeakMap();
  function runTitle(title, measure) {
    const run = title.querySelector(".run");
    const said = run?.querySelector(".said");
    const copy = run?.querySelector(".copy");
    if (!said || !copy) return;
    const moving = at(playerView()) && !still();
    const was = marquees.get(title);
    const look = `${said.textContent}|${moving}`;
    if (!measure && was?.look === look) return;
    was?.animations.forEach((animation) => animation.cancel());
    const width = moving ? said.scrollWidth : 0;
    const long = width > title.clientWidth + 1;
    title.classList.toggle("running", long);
    setText(copy, long ? said.textContent : "");
    const animations = [];
    if (long) {
      const distance = width + MARQUEE.gap;
      const total = MARQUEE.wait + (distance / MARQUEE.speed) * 1000;
      const rest = MARQUEE.wait / total;
      const edge = Math.min(0.04, (1 - rest) / 4);
      const timing = { duration: total, iterations: Infinity, easing: "linear" };
      animations.push(run.animate([
        { transform: "translateX(0)", offset: 0 }, { transform: "translateX(0)", offset: rest },
        { transform: `translateX(${(-distance).toFixed(1)}px)`, offset: 1 },
      ], timing), title.animate([
        { "--title-fade": "0px", offset: 0 }, { "--title-fade": "0px", offset: rest },
        { "--title-fade": `${MARQUEE.fade}px`, offset: rest + edge }, { "--title-fade": `${MARQUEE.fade}px`, offset: 1 - edge },
        { "--title-fade": "0px", offset: 1 },
      ], timing));
    }
    marquees.set(title, { look, animations });
  }
  const titles = new ResizeObserver((entries) => entries.forEach(({ target }) => runTitle(target, true)));

  // After a skip, cover and title fade until another title or position comes, four seconds at most.
  let skipping = null;
  function skip(key) {
    clearTimeout(skipping?.timer);
    const player = key.closest(".player");
    skipping = { player, id: key.dataset.entity, since: ha.attr(key.dataset.entity, "media_position_updated_at"), timer: setTimeout(skipped, 4000) };
    player.classList.add("skipping");
  }
  function skipped() {
    clearTimeout(skipping?.timer);
    skipping?.player.classList.remove("skipping");
    skipping = null;
  }

  function stage(player, now) {
    const art = player.querySelector(":scope > .art");
    let loading = false;
    if (art) {
      art.classList.toggle("wide", now.wide);
      art.classList.toggle("playing", now.state === "playing" || now.state === "buffering");
      const use = art.querySelector(".icon use");
      if (use) set(use, "href", `#${now.icon}`);
      loading = showCover(art, now.picture);
    }
    const ring = player.querySelector(".main .ring");
    const turn = () => ring && runProgress(ring, sounding(now) ? now.control : null, ringMoves(ring), at(playerView()));
    const words = player.querySelector(".words");
    const said = `${now.title}\n${now.artist}`;
    if (words && words.dataset.said !== said) {
      sayWhenReady(said, () => {
        const before = words.dataset.said;
        words.dataset.said = said;
        const title = player.querySelector(".title");
        setText(title?.querySelector(".said") ?? title, now.title);
        if (title) runTitle(title, true);
        setText(player.querySelector(".artist"), now.artist);
        turn();
        skipped();
        if (before !== undefined && at(playerView()) && !still()) {
          words.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 260, easing: "ease-out" });
        }
      }, loading && words.dataset.said !== undefined);
    } else {
      turn();
      if (skipping && ha.attr(skipping.id, "media_position_updated_at") !== skipping.since) skipped();
    }
    const title = player.querySelector(".title");
    if (title) runTitle(title, false);
    keys(player, now);
    bluetooth(player, now);
    level(player, now);
    spread(player, now);
  }

  // Radio from Music Assistant has no shuffle, repeat or previous.
  function keys(player, now) {
    const music = sounding(now);
    const can = (feature) => music && supports(now.control, feature);
    const order = music && !now.radio;
    const shown = {
      "media_player.shuffle_set": order && can("shuffle") && typeof now.shuffle === "boolean" && { shuffle: !now.shuffle },
      "media_player.media_previous_track": order && can("previous") && {},
      "media_player.media_next_track": can("next") && {},
      "media_player.repeat_set": order && can("repeat") && REPEATS.includes(now.repeat) && { repeat: REPEATS[(REPEATS.indexOf(now.repeat) + 1) % 3] },
    };
    for (const key of all("[data-do]", player)) {
      const params = shown[key.dataset.do];
      if (params === undefined) continue;
      key.classList.toggle("away", !params);
      if (!params) continue;
      set(key, "data-entity", now.control);
      set(key, "data-action", key.dataset.do);
      set(key, "data-params", JSON.stringify(params));
    }
    const shuffle = player.querySelector(".shuffle");
    if (shuffle) set(shuffle, "aria-pressed", String(now.shuffle === true));
    const repeat = player.querySelector(".repeat");
    if (repeat) {
      const how = REPEATS.includes(now.repeat) ? now.repeat : "off";
      set(repeat, "aria-pressed", String(how !== "off"));
      set(repeat, "aria-label", T.repeat(T.repeats[how]));
      const use = repeat.querySelector("use");
      if (use) set(use, "href", how === "one" ? "#repeat-one" : "#repeat");
    }
    const main = player.querySelector(".main");
    if (!main) return;
    const stop = now.kind === "told" && now.stop;
    const power = !stop && now.state === "off" && supports(now.lead, "turnOn");
    const [action, entity, label] = stop ? ["media_player.media_stop", now.control, stop]
      : power ? ["media_player.turn_on", now.lead, style.T.turnOn]
        : ["media_player.media_play_pause", now.control, now.state === "playing" || now.state === "buffering" ? T.pause : T.play];
    set(main, "data-action", action);
    set(main, "data-entity", entity);
    set(main, "data-mode", stop || power ? "power" : null);
    set(main, "aria-label", label);
    main.disabled = now.kind === "gone" || !(stop || power || (now.state !== "off" && (supports(now.control, "pause") || supports(now.control, "play"))));
  }

  function bluetooth(player, now) {
    const key = player.querySelector(".bluetooth");
    if (!key) return;
    const list = ha.attr(now.lead, "source_list");
    const sources = now.kind !== "gone" && supports(now.lead, "source") && Array.isArray(list) ? list.map(String) : [];
    const blue = sources.find((source) => /bluetooth/i.test(source));
    if (key.hidden !== !blue) key.hidden = !blue;
    if (!blue) return;
    const on = blue.toLowerCase() === String(ha.attr(now.lead, "source") ?? "").toLowerCase();
    const next = on ? sources.find((source) => source !== blue) : blue;
    key.disabled = !next;
    set(key, "data-entity", now.lead);
    set(key, "data-action", "media_player.select_source");
    set(key, "data-params", JSON.stringify({ source: next ?? blue }));
    set(key, "aria-pressed", String(on));
    set(key, "aria-label", on ? T.bluetoothOff : T.bluetoothOn);
  }

  const roomsOf = (now) => (now.group.length > 1 ? now.group : [now.id]).filter((id) => supports(id, "volume"));
  const volumesOf = (now) => roomsOf(now).filter(usable);
  function level(player, now) {
    const holder = player.querySelector(".level");
    if (!holder) return;
    const ids = volumesOf(now);
    const row = holder.closest(".level-row");
    (row ?? holder).hidden = !ids.length && now.kind !== "gone";
    for (const key of row ? all(":scope > .step-key", row) : []) key.disabled = !ids.length;
    if (holder.classList.contains("sliding") || holder.style.getPropertyValue("--drag")) return;
    const together = now.group.length > 1;
    const levels = ids.map((id) => number(ha.attr(id, "volume_level")) ?? 0);
    const average = mean(levels) || 0;
    set(holder, "data-entity", together ? null : now.id);
    set(holder, "data-drag", together ? "group" : "volume");
    holder.classList.toggle("on", together && now.group.some((id) => ha.state(id) === "playing"));
    if (together) holder.querySelector(".fill")?.style.setProperty("--level", String(Math.round(average * 100) / 100));
    setText(holder.querySelector(".name"), together ? T.all : style.T.volume);
    const muted = ids.length > 0 && ids.every((id) => ha.attr(id, "is_volume_muted") === true);
    setText(holder.querySelector(".status"), !ids.length ? word("unavailable") : muted ? style.T.muted : percent(average * 100));
    set(holder, "aria-label", together ? T.allVolume(now.group.length) : style.T.volume);
  }
  // A group's volume moves all in the proportions they had when it began: one at 0 stays there, a quiet one falls silent
  // only with all, and a muted one sounds again once the level rises.
  let leveling = null;
  dragAs("group", {
    set: (share, holder, last) => {
      if (!leveling) {
        const levels = volumesOf(nowOf(picked())).map((id) => [id, number(ha.attr(id, "volume_level")) ?? 0]);
        leveling = { levels, average: mean(levels.map(([, each]) => each)) || 0 };
      }
      for (const [id, before] of leveling.levels) {
        const scaled = leveling.average > 0 ? (before * share) / leveling.average : share;
        const next = share === 0 ? 0 : Math.min(1, Math.max(scaled, before > 0 ? 0.01 : 0));
        if (share > leveling.average && ha.attr(id, "is_volume_muted") === true) {
          ha.call("media_player.volume_mute", { is_volume_muted: false }, { entity_id: id }).catch(() => {});
        }
        ha.call("media_player.volume_set", { volume_level: Math.round(next * 100) / 100 }, { entity_id: id }).catch(() => {});
      }
      if (last) leveling = null;
    },
  });

  const volumeSpec = (id, extra = {}) => ({
    id, tint: "media", icon: "volume", name: nameOf(id), status: live(id, "volume"), meter: true, drag: "volume", fill: true,
    extra: { "aria-label": style.T.volumeOf(nameOf(id)), ...extra },
  });
  const made = (markup) => {
    const template = document.createElement("template");
    template.innerHTML = markup;
    const element = template.content.firstElementChild;
    all("[data-show]", element).forEach(show);
    return element;
  };
  function spread(player, now) {
    const holder = player.querySelector(".level[aria-controls]");
    const popup = holder && document.getElementById(holder.getAttribute("aria-controls"));
    const list = popup?.querySelector("[data-volumes]");
    if (!list) return;
    const grouped = now.group.length > 1;
    holder.querySelector(".spread")?.toggleAttribute("hidden", !grouped);
    if (!grouped) return closeSheet(popup);
    const ids = roomsOf(now);
    if (list.dataset.shown === ids.join(" ")) return;
    list.dataset.shown = ids.join(" ");
    list.replaceChildren(...ids.map((id) => made(tile(volumeSpec(id)))));
  }
  function spreadTap(holder) {
    const popup = document.getElementById(holder.getAttribute("aria-controls"));
    if (!popup || nowOf(picked()).group.length < 2) return;
    ha.haptic();
    popup.togglePopover();
  }

  let shifts = [];
  function balance(now, arrived) {
    const holder = document.querySelector("[data-balance]");
    const list = holder?.querySelector(".grid");
    if (!list) return;
    const ids = roomsOf(now);
    if (holder.dataset.shown === ids.join(" ")) return;
    const smooth = !arrived && !still() && holder.dataset.shown !== undefined;
    const rows = all(":scope > .level-row", list);
    const spots = new Map(smooth ? rows.map((row) => [row, row.getBoundingClientRect()]) : []);
    const from = smooth ? holder.offsetHeight : 0;
    holder.dataset.shown = ids.join(" ");
    shifts.forEach((animation) => animation.cancel());
    shifts = [];
    holder.classList.remove("moving");
    const have = new Map(rows.map((row) => [row.querySelector("[data-entity]")?.dataset.entity, row]));
    for (const [id, row] of have) if (!ids.includes(id)) row.remove();
    const added = [];
    ids.forEach((id, index) => {
      const row = have.get(id) ?? made(levelRow(volumeSpec(id, { "data-info": true })));
      if (!have.has(id)) added.push(row);
      if (list.children[index] !== row) list.insertBefore(row, list.children[index] ?? null);
    });
    if (!smooth) return;
    const ease = "cubic-bezier(.4, 0, .2, 1)";
    for (const row of added) shifts.push(row.animate([{ opacity: 0, scale: 0.96 }, { opacity: 1, scale: 1 }], { duration: 220, delay: 160, easing: "ease-out", fill: "backwards" }));
    for (const [row, was] of spots) {
      if (!row.isConnected) continue;
      const place = row.getBoundingClientRect();
      const [dx, dy] = [was.left - place.left, was.top - place.top];
      if (Math.abs(dx) + Math.abs(dy) > 0.5) shifts.push(row.animate([{ translate: `${dx}px ${dy}px` }, { translate: "0 0" }], { duration: 320, easing: ease }));
    }
    const to = holder.offsetHeight;
    if (Math.abs(to - from) < 1) return;
    holder.classList.add("moving");
    const growth = holder.animate([{ height: `${from}px` }, { height: `${to}px` }], { duration: 320, easing: ease });
    growth.onfinish = () => holder.classList.remove("moving");
    shifts.push(growth);
  }

  const waitFor = (test, time) => new Promise((resolve) => {
    if (test()) return resolve(true);
    const end = (result) => {
      clearTimeout(timer);
      stop();
      resolve(result);
    };
    const stop = ha.on("*", () => test() && end(true));
    const timer = setTimeout(() => end(test()), time);
  });
  // All calls of one tap leave at once, within the app's window for input; the tap worked once the speakers report it.
  const answered = (calls, test) => new Promise((resolve) => {
    Promise.all(calls).catch(() => resolve(false));
    waitFor(test, JOIN_WAIT).then(resolve);
  });

  // A speaker shown quiet and alone joins the music of the one tapped. A leader stays; the speaker shown leaves instead.
  const moving = new Map();
  function gathering(now, list) {
    const holder = document.querySelector("[data-joins]");
    if (!holder) return;
    setText(document.querySelector("[data-together-line]"), now.group.length > 1 ? namesOf(now.group) : T.only(nameOf(now.id)));
    setText(document.querySelector("[data-together-title]"), T.togetherWith(nameOf(now.id)));
    const others = supports(now.id, "group") ? list.filter((id) => id !== now.id && supports(id, "group")) : [];
    if (holder.dataset.shown !== `${now.id} ${others.join(" ")}`) {
      holder.dataset.shown = `${now.id} ${others.join(" ")}`;
      holder.innerHTML = others.map((id) => `<button class="tile media join" data-join="${esc(id)}" aria-pressed="false">${svg("check", "tick")}`
        + `<span class="text"><span class="name">${esc(nameOf(id))}</span><span class="status"></span></span></button>`).join("");
    }
    for (const row of all("[data-join]", holder)) {
      const id = row.dataset.join;
      const inside = now.group.includes(id);
      const move = moving.get(id);
      row.classList.toggle("on", move ?? inside);
      set(row, "aria-pressed", String(move ?? inside));
      set(row, "data-yes", (move ?? inside) ? T.part : T.join);
      row.toggleAttribute("data-pending", move !== undefined);
      set(row, "data-state", usable(id) ? null : "unavailable");
      setText(row.querySelector(".status"), move !== undefined ? (move ? T.joining : T.leaving)
        : inside ? (id === now.lead ? T.leads : T.along) : sayOf(nowOf(id), id));
    }
  }
  async function together(row) {
    const id = row.dataset.join;
    const anchor = picked();
    const lead = leaderOf(anchor);
    if (moving.has(id)) return;
    if (!usable(id) || !usable(lead)) return refuse(row);
    const inside = groupOf(anchor).includes(id);
    const theirs = nowOf(id);
    const [action, data, target] = inside ? ["media_player.unjoin", {}, id === lead ? anchor : id]
      : groupOf(anchor).length === 1 && !sounding(nowOf(anchor)) && sounding(theirs) && groupable(theirs.lead)
        ? ["media_player.join", { group_members: [anchor] }, theirs.lead]
        : ["media_player.join", { group_members: [id] }, lead];
    ha.haptic();
    moving.set(id, !inside);
    redraw();
    const done = await answered([ha.call(action, data, { entity_id: target })], () => groupOf(anchor).includes(id) === !inside);
    moving.delete(id);
    if (!done) refuse(row);
    redraw();
  }

  let party = "";
  function partyTile(list) {
    const key = document.querySelector("[data-party]");
    if (!key) return;
    const grouped = list.filter((id) => groupOf(id).length > 1).length;
    const apart = grouped > 0 && party !== "gathering";
    key.classList.toggle("on", apart && party !== "parting");
    key.classList.toggle("busy", party !== "");
    set(key, "aria-pressed", String(grouped > 0));
    set(key, "aria-disabled", String(party !== ""));
    set(key, "data-yes", apart ? T.part : null);
    const use = key.querySelector(".icon use");
    if (use) set(use, "href", apart ? "#unlink" : "#link");
    setText(key.querySelector(".name"), apart ? T.part : T.party);
    setText(key.querySelector(".status"), party === "gathering" ? T.gathering : party === "parting" ? T.parting
      : grouped ? T.playTogether(grouped) : T.allTogether);
  }
  // The speaker shown stays with the music: parting, it becomes its group's leader; gathering, the one that leads.
  async function partyTap(key) {
    const list = speakers();
    if (party || !list.length) return;
    const mine = leaderOf(picked(list));
    const grouped = list.some((id) => groupOf(id).length > 1);
    const music = playing(list)[0];
    const lead = grouped || sounding(nowOf(mine)) || !music || !groupable(music.lead) ? mine : music.lead;
    const members = grouped ? [...new Set(list.flatMap((id) => groupOf(id).slice(1)))] : list.filter((id) => id !== lead && groupable(id));
    if (!grouped && (!members.length || !groupable(lead))) return refuse(key);
    ha.haptic();
    party = grouped ? "parting" : "gathering";
    if (list.includes(lead)) pick(lead);
    redraw();
    const done = await (grouped
      ? answered(members.map((id) => ha.call("media_player.unjoin", {}, { entity_id: id })), () => list.every((id) => groupOf(id).length === 1))
      : answered([ha.call("media_player.join", { group_members: members }, { entity_id: lead })], () => members.every((id) => groupOf(lead).includes(id))));
    party = "";
    if (!done) refuse(key);
    redraw();
  }

  function sayOf(now, id) {
    if (now.kind === "gone") return word("unavailable");
    const what = sounding(now) || now.kind === "told" ? (now.state === "paused" ? `${word("paused")} · ${now.title}` : now.title) : "";
    const partners = now.group.filter((member) => member !== id);
    return [partners.length ? T.with(namesOf(partners)) : "", what].filter(Boolean).join(" · ") || word(now.state);
  }

  function chooser(player, mine) {
    for (const row of all("[data-speaker]", player)) {
      const id = row.dataset.speaker;
      const now = nowOf(id);
      set(row, "aria-pressed", String(id === mine));
      set(row, "data-state", now.kind === "gone" ? "unavailable" : null);
      setText(row.querySelector(".status"), sayOf(now, id));
      const image = row.querySelector(".thumb img");
      if (!image) continue;
      const was = image.getAttribute("src");
      setPicture(image, sounding(now) || now.kind === "told" ? now.picture : null);
      if (image.getAttribute("src") !== was) image.classList.remove("ready");
      image.onload ??= () => image.classList.add("ready");
    }
  }
  function choose(row) {
    ha.haptic();
    pick(row.dataset.speaker);
    closeSheet(row.closest("[popover]"));
    redraw();
  }

  function top(now, list) {
    const name = nameOf(now.id);
    setText(document.querySelector("[data-picked]"), name);
    const choice = document.querySelector(".pick");
    if (choice) set(choice, "aria-label", T.chooseNow(name));
    const key = document.querySelector("[data-together]")?.closest("a, button");
    if (!key) return;
    const count = now.group.length;
    key.classList.toggle("cannot-group", !supports(now.id, "group") || !list.some((id) => id !== now.id && supports(id, "group")));
    key.classList.toggle("on", count > 1);
    setText(key.querySelector("[data-together]"), count > 1 ? String(count) : "");
    set(key, "aria-label", count > 1 ? T.groupCount(count) : T.group);
  }

  // A hook's card: {hold, href, label, icon, keys, playback, name, where, title, status, picture, group, active,
  // listen}.
  const makers = [];
  const shapes = new WeakMap();
  const cardMarkup = (card) => `<div class="mini-card media" data-press${attributes({ "data-hold": card.hold })}>`
    + `<a class="mini-open" href="${esc(card.href)}" aria-label="${esc(card.label)}"${attributes({ "data-listen": card.listen })}>`
    + `<span class="cover inner">${svg(card.icon)}<img alt=""><span class="group" hidden>${svg("link")}</span></span>`
    + `<span class="text"><span class="name"></span><span class="status"></span></span></a>${card.keys}`
    + `<span class="bar"${attributes({ "data-playback": card.playback })} data-idle><span></span></span></div>`;
  function mini(list) {
    const aside = document.querySelector(".mini");
    const track = aside?.querySelector(".mini-track");
    const dots = aside?.querySelector(".mini-dots");
    if (!track || !dots) return;
    const view = playerView();
    const open = { href: `#${view}`, label: style.T.openMedia, icon: "music", keys: "" };
    const cards = at(view) || at(groupView()) ? [] : [
      ...playing(list).map((now) => ({
        ...open, hold: now.lead, listen: speakerIn(now, list), icon: now.icon, playback: now.control,
        keys: playerKey(now.control, "playPause", "round main inner") + playerKey(now.control, "next", "skip inner"),
        name: nameOf(now.lead), where: T.music, title: now.title, status: namesOf(now.group), picture: now.picture,
        group: now.group.length > 1, active: now.state !== "paused",
      })),
      ...makers.map((make) => make()).filter(Boolean).map((card) => ({ ...open, ...card })),
    ];
    const shape = cards.map(cardMarkup).join("");
    if (shapes.get(track) !== shape) {
      // A first fill is at the start already; scrolling there would cost a layout.
      if (shapes.has(track) && cards.length) track.scrollLeft = 0;
      shapes.set(track, shape);
      track.innerHTML = shape;
      dots.replaceChildren(...cards.map((card, index) => Object.assign(document.createElement("span"), { className: index ? "" : "on" })));
    }
    cards.forEach((card, index) => {
      const element = track.children[index];
      element.dataset.name = card.name ?? "";
      element.dataset.where = card.where ?? "";
      setText(element.querySelector(".name"), card.title ?? "");
      setText(element.querySelector(".status"), card.status ?? "");
      setPicture(element.querySelector(".cover img"), card.picture);
      element.querySelector(".group").hidden = !card.group;
      element.classList.toggle("active", Boolean(card.active));
    });
    if (aside.hidden !== !cards.length) aside.hidden = !cards.length;
    if (dots.hidden !== cards.length < 2) dots.hidden = cards.length < 2;
    html.classList.toggle("mini-on", cards.length > 0);
    html.classList.toggle("mini-two", cards.length > 1);
  }
  document.addEventListener("scroll", (event) => {
    const track = event.target;
    if (!(track instanceof Element) || !track.matches(".mini-track") || !track.children.length) return;
    const card = track.firstElementChild.getBoundingClientRect().width + (parseFloat(getComputedStyle(track).columnGap) || 0);
    const index = Math.round(track.scrollLeft / card);
    all(".mini-dots span", track.parentElement).forEach((dot, i) => dot.classList.toggle("on", i === index));
  }, { capture: true, passive: true });

  // Only on a phone: moving the page would move a wide screen's rail.
  const phone = matchMedia("(max-width: 599px)");
  const hooked = new WeakSet();
  function leave() {
    const root = document.querySelector("[data-malu-root]");
    if (still()) return goBack();
    root.classList.add("leaving");
    const away = root.getAnimations().find((animation) => animation.transitionProperty === "translate");
    if (away) away.finished.then(goBack, () => root.classList.remove("leaving"));
    else goBack();
  }
  function pulls(player) {
    for (const element of [player, document.querySelector(".pick")?.closest(".top")]) {
      if (!element || hooked.has(element)) continue;
      hooked.add(element);
      pullable(element, {
        moved: document.querySelector("[data-malu-root]"),
        scroller: html,
        ready: () => phone.matches && at(playerView()) && !html.classList.contains("at-start") && !document.querySelector(":popover-open"),
        close: leave,
      });
    }
  }
  // The page's transition goes with html.music, so the new view does not slide back.
  addEventListener("malu-view", () => {
    document.querySelector("[data-malu-root]")?.classList.remove("leaving");
    html.classList.toggle("music", at(playerView()));
  });

  // Back from the group view leads to the player.
  addEventListener("malu-back", (event) => {
    const view = playerView();
    if (!view || html.dataset.view !== groupView()) return;
    event.preventDefault();
    location.replace(`#${view}`);
  });

  // The first row that matches a tap handles it.
  const TAPS = [
    [".player [data-do$='_track']", skip],
    [".player .level[aria-controls]", spreadTap],
    ["[data-speaker]", choose],
    ["[data-join]", together],
    ["[data-party]", partyTap],
    ["[data-listen]", (link) => pick(link.dataset.listen)],
    ["[data-view-link]", (link) => {
      if (link.dataset.viewLink !== playerView()) return;
      arrive();
      redraw();
    }],
  ];
  document.addEventListener("click", (event) => {
    if (editing() || event.defaultPrevented) return;
    for (const [selector, act] of TAPS) {
      const element = event.target.closest?.(selector);
      if (element) return act(element);
    }
  });

  // A render follows the speakers, their twins and groups; with hooks, which may read anything, every change.
  const follows = (only, list) => !only || [...only].some((id) => id !== CLOCK
    && (tellers.length > 0 || makers.length > 0 || list.includes(deviceOf(id)) || list.some((each) => groupOf(each).includes(id))));
  // A player first seen in its own view arrives as if by a link: the page opened there, or its module came late.
  const met = new WeakSet();
  let seen = null;
  function listening(only) {
    const player = playerOf();
    const list = listOf(player?.dataset.speakers);
    if (!list.length || !follows(only, list)) return;
    const view = html.dataset.view;
    if (!met.has(player)) {
      met.add(player);
      if (at(playerView())) arrive();
    }
    html.classList.toggle("music", at(playerView()));
    const title = player.querySelector(".title");
    if (title && !hooked.has(title)) {
      hooked.add(title);
      titles.observe(title);
    }
    pulls(player);
    const now = nowOf(picked(list));
    top(now, list);
    stage(player, now);
    if (at(playerView())) chooser(player, now.id);
    if (at(groupView())) {
      gathering(now, list);
      balance(now, seen !== view);
      partyTile(list);
    }
    seen = view;
    mini(list);
  }
  // The mini player is drawn from the player, so the player's module goes in before the page appears.
  if (document.querySelector(".mini")) dispatchEvent(new CustomEvent("malu-place", { detail: { selector: ".player[data-speakers]" } }));
  step(listening, "views");

  // tell(teller) says what a speaker plays where Home Assistant cannot, card(maker) adds a card to the mini player, now(id)
  // reads what a speaker plays, without an id the one shown.
  offer("music", {
    tell: (teller) => {
      tellers.push(teller);
      redraw();
    },
    card: (maker) => {
      makers.push(maker);
      redraw();
    },
    now: (id) => (id ? nowOf(id) : speakers().length ? nowOf(picked()) : null),
  });
});
