// Malu script: music. It acts only through Home Assistant's media player actions; what a player cannot do does not show.
(window.maluStyle ??= []).push((style) => {
  const {
    html, all, goBack, refuse, exists, friendly, listOf, set, setText, fill, made, esc, svg, still, MOVE, fadeIn,
    samples, cover, listed, mean, number, percent, word, draw, redraw, supports, attributes, live, GONE,
    dragAs, closeSheet, pullable, opens, appName, deviceOf, controlOf, SOUNDING, levelRow, isSpoken, keyOf, playerKey, setPlaying, T, texts, share,
  } = style;

  texts({
    de: {
      nothing: "Gerade läuft nichts", music: "Musik", openMedia: "Medien öffnen", play: "Wiedergabe",
      chooseNow: (name) => `Lautsprecher auswählen, aktuell ${name}`, group: "Gruppieren",
      groupCount: (n) => `Gruppieren, ${n} Lautsprecher spielen zusammen`, groupVolume: "Gruppe",
      allVolume: (n) => `Lautstärke aller ${n} Lautsprecher`,
      repeat: (how) => `Wiederholen: ${how}`, repeats: { off: "aus", all: "alle", one: "einen Titel" },
      bluetoothOn: "Bluetooth einschalten", bluetoothOff: "Bluetooth ausschalten", party: "Partymodus", part: "Trennen",
      gathering: "Wird gruppiert …", parting: "Wird getrennt …", allTogether: "Alle Lautsprecher zusammen",
      playTogether: (n, of) => `${n < of ? `${n} von ${of}` : "Alle"} spielen zusammen`,
      grouped: (n, of) => (n < of ? `${n} von ${of} gruppiert` : "Alle gruppiert"), everyone: "Alle Lautsprecher",
      allBut: (name) => `Alle außer ${name}`, andMore: (name, n) => `${name} und ${n} weitere`, only: (name) => `Nur ${name}`,
      togetherWith: (name) => `Zusammen mit ${name}`, join: "Hinzufügen", joining: "Wird hinzugefügt …", leaving: "Wird entfernt …",
      along: "Spielt mit", otherGroup: "Andere Gruppe", radioOn: "Radio läuft",
    },
    en: {
      nothing: "Nothing playing", music: "Music", openMedia: "Open media", play: "Play",
      chooseNow: (name) => `Choose speaker, now ${name}`, group: "Group speakers",
      groupCount: (n) => `Group speakers, ${n} play together`, groupVolume: "Group",
      allVolume: (n) => `Volume of all ${n} speakers`,
      repeat: (how) => `Repeat: ${how}`, repeats: { off: "off", all: "all", one: "one title" },
      bluetoothOn: "Turn on Bluetooth", bluetoothOff: "Turn off Bluetooth", party: "Party mode", part: "Ungroup",
      gathering: "Grouping …", parting: "Ungrouping …", allTogether: "All speakers together",
      playTogether: (n, of) => `${n < of ? `${n} of ${of}` : "All"} play together`,
      grouped: (n, of) => (n < of ? `${n} of ${of} grouped` : "All grouped"), everyone: "All speakers",
      allBut: (name) => `All but ${name}`, andMore: (name, n) => `${name} and ${n} more`, only: (name) => `Only ${name}`,
      togetherWith: (name) => `Together with ${name}`, join: "Add", joining: "Joining …", leaving: "Leaving …",
      along: "Plays along", otherGroup: "Another group", radioOn: "Radio playing",
    },
  });

  const REPEATS = ["off", "all", "one"];
  // How long a tap that groups speakers waits for them to report it.
  const JOIN_WAIT = 15000;
  const PICKED = "malu.music";
  // A long title rests this long, in milliseconds, then runs so many pixels a second. Its start fades out meanwhile, until just
  // before its copy stands there.
  const MARQUEE = { wait: 2600, speed: 30, ends: 800 };

  const playerOf = () => document.querySelector(".player[data-speakers]");
  const speakers = () => listOf(playerOf()?.dataset.speakers);
  const playerView = () => playerOf()?.closest("[data-view]")?.dataset.view.split(/\s+/)[0];
  const groupView = () => document.querySelector("[data-together]")?.closest("[data-view-link]")?.dataset.viewLink;
  const at = (view) => view !== undefined && html.dataset.view === view;
  const nameOf = (id) => playerOf()?.querySelector(`[data-speaker="${CSS.escape(id)}"] .name`)?.textContent.trim() || String(friendly(id));
  const namesOf = (ids) => listed.format(ids.map(nameOf));
  const usable = (id) => exists(id) && !GONE.has(ha.state(id));
  const groupable = (id) => usable(id) && supports(id, "group");

  // A group's leader: the member that reports group_role master, else the first of group_members.
  const leaderOf = (id) => {
    const members = ha.attr(id, "group_members");
    if (!Array.isArray(members) || members.length < 2 || !members.includes(id)) return id;
    const present = members.filter(exists);
    return present.find((member) => String(ha.attr(member, "group_role")).toLowerCase() === "master") ?? present[0] ?? id;
  };
  const groupOf = (id) => {
    const lead = leaderOf(id);
    const members = ha.attr(lead, "group_members");
    const list = Array.isArray(members) && members.length > 1 && members.includes(lead) ? members.filter(usable) : [];
    const rooms = speakers();
    return [lead, ...rooms.filter((each) => each !== lead && list.includes(each)), ...list.filter((each) => each !== lead && !rooms.includes(each))];
  };

  // A group in few words: two speakers by their names, all but one, and else what say makes of their number and that of all
  // that can play together.
  function together(group, say) {
    const able = speakers().filter(groupable);
    const apart = able.filter((id) => !group.includes(id));
    if (group.length < (apart.length ? 3 : 2)) return namesOf(group);
    return apart.length === 1 ? T.allBut(nameOf(apart[0])) : say(able.length - apart.length, able.length);
  }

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
  // Whatever shows the speaker picked, also in a script of one's own, is drawn with it.
  const pick = (id) => {
    localStorage.setItem(PICKED, id);
    redraw();
  };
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

  // A title too long for its line runs until its copy stands in its place. It measures only when its text or width changes,
  // and rests out of sight. Only its transform moves, which costs the page nothing while it goes on.
  const marquees = new WeakMap();
  function fadeStart(title, { animation, duration }) {
    if (!title.isConnected) return;
    const at = (animation.currentTime ?? 0) % duration;
    const [sets, comes] = [MARQUEE.wait, duration - MARQUEE.ends];
    const underway = at >= sets && at < comes;
    title.classList.toggle("underway", underway);
    marquees.get(title).timer = setTimeout(fadeStart, Math.max((underway ? comes : at < sets ? sets : duration + sets) - at, 50), title, { animation, duration });
  }
  function runTitle(title, measure) {
    const run = title.querySelector(".run");
    const said = run?.querySelector(".said");
    const copy = run?.querySelector(".copy");
    if (!said || !copy) return;
    const moving = at(playerView()) && !still();
    const was = marquees.get(title);
    const look = `${said.textContent}|${moving}`;
    if (!measure && was?.look === look) return;
    was?.animation?.cancel();
    clearTimeout(was?.timer);
    title.classList.remove("running", "underway");
    setText(copy, "");
    const now = { look };
    marquees.set(title, now);
    if (moving && said.scrollWidth > said.clientWidth + 1) {
      title.classList.add("running");
      setText(copy, said.textContent);
      const distance = copy.getBoundingClientRect().left - said.getBoundingClientRect().left;
      const duration = MARQUEE.wait + (distance / MARQUEE.speed) * 1000;
      now.animation = run.animate([
        { transform: "translateX(0)" }, { transform: "translateX(0)", offset: MARQUEE.wait / duration }, { transform: `translateX(${-distance}px)` },
      ], { duration, iterations: Infinity });
      fadeStart(title, { animation: now.animation, duration });
    }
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

  const spoken = new WeakMap();
  function stage(player, now) {
    pulls(player);
    const art = player.querySelector(":scope > .art");
    if (art) {
      art.classList.toggle("wide", now.wide);
      art.classList.toggle("playing", now.state === "playing" || now.state === "buffering");
      const use = art.querySelector(".icon use");
      if (use) set(use, "href", `#${now.icon}`);
      const image = art.querySelector("img");
      if (image) image.onload = image.onerror = ({ type }) => tintFrom(type === "load" ? image : null);
    }
    setPlaying(player, now.control, now.picture, () => {
      if (!now.picture) tintFrom(null);
      const words = player.querySelector(".words");
      // The second line names the speaker where nothing else fills it, so that the title keeps its place.
      const second = now.artist || nameOf(now.id);
      const said = `${now.title}\n${second}`;
      const before = spoken.get(words);
      if (words && before !== said) {
        spoken.set(words, said);
        const title = player.querySelector(".title");
        setText(title?.querySelector(".said") ?? title, now.title);
        if (title) runTitle(title, true);
        setText(player.querySelector(".artist"), second);
        skipped();
        if (before && at(playerView())) fadeIn(words);
      } else if (skipping && ha.attr(skipping.id, "media_position_updated_at") !== skipping.since) {
        skipped();
      }
    });
    const title = player.querySelector(".title");
    if (title) {
      if (!hooked.has(title)) titles.observe(title);
      hooked.add(title);
      runTitle(title, false);
    }
    keys(player, now);
    bluetooth(player, now);
    level(player, now);
    spread(player, now);
  }

  // Radio from Music Assistant has no shuffle, repeat or previous, and a book no order either.
  function keys(player, now) {
    const music = sounding(now);
    const can = (feature) => music && supports(now.control, feature);
    const order = music && !now.radio && !isSpoken(now.control);
    const shown = {
      "media_player.shuffle_set": order && can("shuffle") && typeof now.shuffle === "boolean" && { shuffle: !now.shuffle },
      "media_player.media_previous_track": !now.radio && can("previous") && {},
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
    for (const kind of ["previous", "next"]) {
      const key = player.querySelector(`[data-do="media_player.media_${kind}_track"]`);
      if (!key) continue;
      const { action, jump, label, icon } = keyOf(now.control, kind);
      set(key, "data-action", action ?? null);
      set(key, "data-jump", jump ? String(jump) : null);
      set(key, "aria-label", label);
      const use = key.querySelector("use");
      if (use) set(use, "href", `#${icon}`);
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
      : power ? ["media_player.turn_on", now.lead, T.turnOn]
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
    if (holder.hasAttribute("data-held")) return;
    const grouped = now.group.length > 1;
    const levels = ids.map((id) => number(ha.attr(id, "volume_level")) ?? 0);
    const average = mean(levels) || 0;
    set(holder, "data-entity", grouped ? null : now.id);
    set(holder, "data-drag", grouped ? "group" : "volume");
    holder.classList.toggle("on", grouped && now.group.some((id) => ha.state(id) === "playing"));
    setText(holder.querySelector(".name"), grouped ? T.groupVolume : T.volume);
    const muted = ids.length > 0 && ids.every((id) => ha.attr(id, "is_volume_muted") === true);
    setText(holder.querySelector(".status"), !ids.length ? word("unavailable") : muted ? T.muted : percent(average * 100));
    set(holder, "aria-label", grouped ? T.allVolume(now.group.length) : T.volume);
  }
  // A group's volume moves all in the proportions they had when it began: one at 0 stays there, a quiet one falls silent
  // only with all, and a muted one sounds again once the level rises.
  let leveling = null;
  const levelsOf = () => volumesOf(nowOf(picked())).map((id) => [id, number(ha.attr(id, "volume_level")) ?? 0]);
  const meanOf = (levels) => mean(levels.map(([, level]) => level)) || 0;
  dragAs("group", {
    level: () => Math.round(meanOf(levelsOf()) * 100) / 100,
    set: (share, holder, last) => {
      if (!leveling) {
        const levels = levelsOf();
        leveling = { levels, average: meanOf(levels) };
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
    extra: { "aria-label": T.volumeOf(nameOf(id)), ...extra },
  });
  function spread(player, now) {
    const holder = player.querySelector(".level[aria-controls]");
    const popup = holder && document.getElementById(holder.getAttribute("aria-controls"));
    const list = popup?.querySelector("[data-volumes]");
    if (!list) return;
    const grouped = now.group.length > 1;
    holder.querySelector(".spread")?.toggleAttribute("hidden", !grouped);
    if (!grouped) return closeSheet(popup);
    fill(list, roomsOf(now).map((id) => levelRow(volumeSpec(id))).join(""));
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
    const have = new Map(all(":scope > .level-row", list).map((row) => [row.querySelector("[data-entity]").dataset.entity, row]));
    if ([...have.keys()].join(" ") === ids.join(" ")) return;
    const smooth = !arrived && !still() && have.size > 0;
    const spots = new Map(smooth ? [...have.values()].map((row) => [row, row.getBoundingClientRect()]) : []);
    const from = smooth ? holder.offsetHeight : 0;
    shifts.forEach((animation) => animation.cancel());
    shifts = [];
    holder.classList.remove("moving");
    for (const [id, row] of have) if (!ids.includes(id)) row.remove();
    const added = [];
    ids.forEach((id, index) => {
      const row = have.get(id) ?? made(levelRow(volumeSpec(id, { "data-info": true })));
      if (!have.has(id)) added.push(row);
      if (list.children[index] !== row) list.insertBefore(row, list.children[index] ?? null);
    });
    if (!smooth) return;
    for (const row of added) shifts.push(row.animate([{ opacity: 0, scale: 0.96 }, { opacity: 1, scale: 1 }], { ...MOVE, delay: MOVE.duration / 2, fill: "backwards" }));
    for (const [row, was] of spots) {
      if (!row.isConnected) continue;
      const place = row.getBoundingClientRect();
      const [dx, dy] = [was.left - place.left, was.top - place.top];
      if (Math.abs(dx) + Math.abs(dy) > 0.5) shifts.push(row.animate([{ translate: `${dx}px ${dy}px` }, { translate: "0 0" }], MOVE));
    }
    const to = holder.offsetHeight;
    if (Math.abs(to - from) < 1) return;
    holder.classList.add("moving");
    const growth = holder.animate([{ height: `${from}px` }, { height: `${to}px` }], MOVE);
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
    setText(document.querySelector("[data-together-line]"), now.group.length > 1 ? together(now.group, T.grouped) : T.only(nameOf(now.id)));
    setText(document.querySelector("[data-together-title]"), T.togetherWith(nameOf(now.id)));
    const others = supports(now.id, "group") ? list.filter((id) => id !== now.id && supports(id, "group")) : [];
    fill(holder, others.map((id) => `<button class="tile media join" data-join="${esc(id)}" aria-pressed="false">${svg("check", "tick")}`
      + `<span class="text"><span class="name">${esc(nameOf(id))}</span><span class="status"></span></span></button>`).join(""));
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
        : inside ? T.along : apartSays(nowOf(id)));
    }
  }
  async function join(row) {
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
    again();
    const done = await answered([ha.call(action, data, { entity_id: target })], () => groupOf(anchor).includes(id) === !inside);
    moving.delete(id);
    if (!done) refuse(row);
    again();
  }

  let party = "";
  function partyTile(list) {
    const key = document.querySelector("[data-party]");
    if (!key) return;
    const able = list.filter(groupable);
    const grouped = able.filter((id) => groupOf(id).length > 1).length;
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
      : grouped ? T.playTogether(grouped, able.length) : T.allTogether);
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
    again();
    const done = await (grouped
      ? answered(members.map((id) => ha.call("media_player.unjoin", {}, { entity_id: id })), () => list.every((id) => groupOf(id).length === 1))
      : answered([ha.call("media_player.join", { group_members: members }, { entity_id: lead })], () => members.every((id) => groupOf(lead).includes(id))));
    party = "";
    if (!done) refuse(key);
    again();
  }

  // What a speaker outside of the group does.
  function apartSays(now) {
    if (now.kind === "gone") return word("unavailable");
    if (now.group.length > 1) return T.otherGroup;
    if (!sounding(now) && now.kind !== "told") return word(now.state);
    return now.state === "paused" ? `${word("paused")} · ${now.title}` : now.title;
  }

  function chooser(player, mine) {
    for (const row of all("[data-speaker]", player)) {
      set(row, "aria-pressed", String(row.dataset.speaker === mine));
      set(row, "data-state", usable(row.dataset.speaker) ? null : "unavailable");
    }
  }
  function choose(row) {
    ha.haptic();
    pick(row.dataset.speaker);
    closeSheet(row.closest("[popover]"));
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
  const playedBy = (card) => card.querySelector("[data-playback]")?.dataset.playback;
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
    const open = { href: `#${view}`, label: T.openMedia, icon: "music", keys: "" };
    const cards = at(view) || at(groupView()) ? [] : [
      ...playing(list).map((now) => ({
        ...open, hold: now.lead, listen: speakerIn(now, list), icon: now.icon, playback: now.control,
        keys: (now.radio ? "" : playerKey(now.control, "previous", "skip inner")) + playerKey(now.control, "playPause", "round main inner")
          + playerKey(now.control, "next", "skip inner"),
        name: nameOf(now.lead), where: T.music, title: now.title, picture: now.picture,
        status: together(now.group, (n, of) => (n < of ? T.andMore(nameOf(now.lead), n - 1) : T.everyone)),
        group: now.group.length > 1, active: now.state !== "paused",
      })),
      ...makers.map((make) => make()).filter(Boolean).map((card) => ({ ...open, ...card })),
    ];
    const shape = cards.map(cardMarkup).join("");
    if (shapes.get(track) !== shape) {
      // A first fill is at the start already; scrolling there would cost a layout.
      if (shapes.has(track) && cards.length) track.scrollLeft = 0;
      shapes.set(track, shape);
      // A player whose keys change keeps the picture and words it shows.
      const shown = new Map(Array.from(track.children, (element) => [playedBy(element), element]));
      track.innerHTML = shape;
      for (const element of track.children) {
        const before = shown.get(playedBy(element));
        if (before) for (const part of [".cover img", ".text"]) element.querySelector(part).replaceWith(before.querySelector(part));
      }
      dots.replaceChildren(...cards.map((card, index) => Object.assign(document.createElement("span"), { className: index ? "" : "on" })));
    }
    cards.forEach((card, index) => {
      const element = track.children[index];
      element.dataset.name = card.name ?? "";
      element.dataset.where = card.where ?? "";
      setPlaying(element, card.playback, card.picture, () => {
        setText(element.querySelector(".name"), card.title ?? "");
        setText(element.querySelector(".status"), card.status ?? "");
      });
      element.querySelector(".group").hidden = !card.group;
      element.classList.toggle("active", Boolean(card.active));
    });
    if (aside.hidden !== !cards.length) {
      aside.hidden = !cards.length;
      if (cards.length) fadeIn(aside);
    }
    if (dots.hidden !== cards.length < 2) dots.hidden = cards.length < 2;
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
    [".player [data-do$='_track']:not([data-jump])", skip],
    [".player .level[aria-controls]", spreadTap],
    ["[data-speaker]", choose],
    ["[data-join]", join],
    ["[data-party]", partyTap],
    ["[data-listen]", (link) => pick(link.dataset.listen)],
    ["[data-view-link]", (link) => link.dataset.viewLink === playerView() && arrive()],
  ];
  document.addEventListener("click", (event) => {
    if (event.defaultPrevented) return;
    for (const [selector, act] of TAPS) {
      const element = event.target.closest?.(selector);
      if (element) return act(element);
    }
  });

  // A player first seen in its own view arrives as if by a link: the page opened there, or its module came late.
  const met = new WeakSet();
  let seen = null;
  function listening() {
    const player = playerOf();
    const list = listOf(player?.dataset.speakers);
    if (!list.length) return;
    const view = html.dataset.view;
    if (!met.has(player)) {
      met.add(player);
      if (at(playerView())) arrive();
    }
    html.classList.toggle("music", at(playerView()));
    const now = nowOf(picked(list));
    top(now, list);
    // A player in another view waits until that opens.
    if (!player.closest("[hidden]")) {
      stage(player, now);
      chooser(player, now.id);
    }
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
  const again = draw("html", listening);
  for (const type of ["malu-modules", "malu-live"]) addEventListener(type, () => again());

  // tell(teller) says what a speaker plays where Home Assistant cannot, card(maker) adds a card to the mini player, now(id)
  // reads what a speaker plays, without an id the one shown, and says(id) that music plays, if it does: a speaker of a group
  // plays what its lead does.
  share({ music: {
    tell: (teller) => {
      tellers.push(teller);
      again();
    },
    card: (maker) => {
      makers.push(maker);
      again();
    },
    now: (id) => (id ? nowOf(id) : speakers().length ? nowOf(picked()) : null),
    says: (id) => {
      const { kind, state, radio } = nowOf(id);
      return kind !== "track" || state === "paused" ? "" : radio ? T.radioOn : T.musicOn;
    },
  } });
});
