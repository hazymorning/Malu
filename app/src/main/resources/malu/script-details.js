// Malu script: details. The more-info view of a device and what it shows for each kind of device.
(window.maluStyle ??= []).push((style) => {
  const {
    html, all, refuse, valid, exists, domainOf, friendly, listOf, setText, made, esc, still, MOVE, readJSON, answers,
    DETECTIONS, number, named, isPower, attempt, draw, unveil, OPENS, supports, TINT_OF, tintOf, attributes, live, grid,
    chips, nameOf, tile: tileMarkup, chip, chart, onHold, T, texts, share,
  } = style;

  texts({
    de: {
      runNow: "Jetzt ausführen", speed: "Stufe", speedOf: (n) => `Stufe ${n}`, oscillate: "Schwenken", mode: "Modus",
      time: "Zeitpunkt", state: "Status", openWord: "offen", alwaysClosed: "Durchgehend geschlossen",
      detectedWord: "erkannt", neverDetected: "Nichts erkannt", atHome: "Zu Hause", homeWord: "zu Hause",
      neverHome: "War nicht zu Hause", sceneLamps: "Lampen in dieser Szene", less: "Weniger", more: "Mehr",
      reset: "Zurücksetzen", choice: "Auswahl", nextChange: "Nächste Änderung: ", stop: "Stopp", position: "Position",
      unlockedWord: "entriegelt", alwaysLocked: "Durchgehend verriegelt",
      missing: "Dieses Gerät ist in Home Assistant gerade nicht verfügbar. Sobald es wieder da ist, siehst du hier alle Details.",
    },
    en: {
      runNow: "Run now", speed: "Speed", speedOf: (n) => `Speed ${n}`, oscillate: "Oscillate", mode: "Mode", time: "Time",
      state: "State", openWord: "open", alwaysClosed: "Closed all the time", detectedWord: "detected",
      neverDetected: "Nothing detected", atHome: "At home", homeWord: "at home", neverHome: "Away all the time",
      sceneLamps: "Lights in this scene", less: "Less", more: "More", reset: "Reset", choice: "Choice",
      nextChange: "Next change: ", stop: "Stop", position: "Position", unlockedWord: "unlocked",
      alwaysLocked: "Locked all the time",
      missing: "Home Assistant does not report this device right now. Once it is back, everything about it shows here.",
    },
  });

  const viewTitle = (name) => (name ? document.querySelector(`header.greeting[data-view="${CSS.escape(name)}"] > h1:not(.climate)`)?.textContent.trim() ?? "" : "");

  // The more-info view keeps its entities, the view it came from ("" for the start) and the scroll; the rest is its card's.
  const INFO = "malu.info";
  const CARDS = ".tile, :is(.scene, .chip)[data-entity], [data-hold], [data-info]";
  const readInfo = () => {
    const state = readJSON(sessionStorage, INFO, (value) => Array.isArray(value?.ids) && value.ids.length > 0 && value.ids.every(valid));
    return state && {
      ids: state.ids,
      from: typeof state.from === "string" ? state.from : "",
      scroll: Number.isFinite(state.scroll) ? state.scroll : 0,
      stack: Array.isArray(state.stack) ? state.stack.filter((ids) => Array.isArray(ids) && ids.length > 0 && ids.every(valid)) : [],
    };
  };
  const writeInfo = ({ ids, from, scroll, stack }) => sessionStorage.setItem(INFO, JSON.stringify({ ids, from, scroll, stack }));
  let opened = null;

  // A dashboard without a more-info view has a sheet instead, which is there as long as it is open.
  const VIEW = ".info[data-view]";
  let sheet = null;
  const inView = () => html.dataset.view === "info" && document.querySelector(VIEW) !== null;
  function hasView() {
    dispatchEvent(new CustomEvent("malu-place", { detail: { selector: VIEW } }));
    return document.querySelector(VIEW) !== null;
  }
  function openSheet(pointer) {
    const opening = made(`<div class="sheet details" popover role="dialog" aria-labelledby="malu-info-name" tabindex="-1"><div class="section-head">`
      + `<h2 class="info-name" id="malu-info-name"></h2><span class="info-where"></span></div><section class="info"><div class="info-body"></div></section></div>`);
    opening.addEventListener("toggle", ({ newState }) => {
      if (newState === "open") return;
      if (sheet === opening) sheet = opened = null;
      Promise.allSettled(opening.getAnimations().map(({ finished }) => finished)).then(() => opening.remove());
    });
    document.body.append(opening);
    opening.showPopover();
    sheet = opening;
    // The finger that held the card lifts beside the sheet, which is no tap there to close it.
    if (pointer !== undefined) sheet.setPointerCapture(pointer);
    sheet.focus({ preventScroll: true });
  }

  // On a tile that holds a key of its own for it, that key says what opens.
  const sourceOf = (card) => (card.matches(".tile") && card.querySelector(":scope > .press[data-info]")) || card;
  function idsOf(card) {
    const source = sourceOf(card);
    const listed = listOf(source.dataset.info || card.dataset.hold);
    const own = source.dataset.entity || card.dataset.entity;
    if (!listed.length) return valid(own) ? [own] : [];
    return valid(own) && !listed.includes(own) ? [own, ...listed] : listed;
  }
  const viewOf = (from) => from || ha.startView() || "";
  function seenIn(card, from) {
    const view = viewOf(from);
    const views = card.closest("[data-module]")?.querySelector(":scope > [data-view]")?.dataset.view.split(/\s+/) ?? [];
    return views.length && !views.includes(view) ? views[0] : view;
  }
  // The card a more-info view came from lists the same entities, else it is one that starts with the same.
  function cardFor(ids, from) {
    const cards = all(CARDS).filter((card) => !card.closest(".info") && idsOf(card)[0] === ids[0]);
    const pick = (list) => list.find((card) => seenIn(card, from) === viewOf(from)) ?? list[0];
    return pick(cards.filter((card) => idsOf(card).join(" ") === ids.join(" "))) ?? pick(cards) ?? null;
  }
  function placeOf(card, name, view) {
    const marked = card.closest("[data-where]")?.dataset.where;
    if (marked && marked !== name) return marked;
    const head = card.closest("section, .block")?.querySelector(".section-head h2");
    const spans = head ? all("span[data-in]", head) : [];
    const title = (spans.find((span) => span.dataset.in.split(/\s+/).includes(view)) ?? spans[0] ?? head)?.textContent.trim() ?? "";
    return title && title !== name ? title : viewTitle(view);
  }
  // The card's second line as it shows in its view, whose values draw themselves here too. By now the runtime has hidden
  // what shows only in other views, the card's own view included.
  function statusOf(card, view) {
    const copy = card.querySelector(".status")?.cloneNode(true);
    if (!copy) return "";
    for (const element of all("[data-in]", copy)) {
      if (!element.dataset.in.split(/\s+/).includes(view)) {
        element.remove();
        continue;
      }
      element.removeAttribute("data-in");
      element.hidden = false;
    }
    if (!copy.textContent.trim() && !copy.firstElementChild) return "";
    all("[data-show], [data-count]", copy).forEach((element) => { element.textContent = ""; });
    all("[id]", copy).forEach((element) => element.removeAttribute("id"));
    return copy.innerHTML;
  }
  function describe(card, from) {
    const ids = idsOf(card);
    const source = sourceOf(card);
    const name = card.dataset.name || card.querySelector(".name, .label")?.textContent.trim() || String(friendly(ids[0]));
    const view = seenIn(card, from);
    return {
      ids,
      name,
      where: placeOf(card, name, view),
      tint: tintOf(card, ids[0]),
      icon: card.querySelector(".icon use")?.getAttribute("href")?.match(/^#(.+)/)?.[1] || "",
      status: statusOf(card, view),
      action: (source.dataset.action || card.dataset.action || "").trim(),
      params: source.dataset.params || card.dataset.params || "",
      remote: card.dataset.remote,
    };
  }
  function specOf({ ids, from }) {
    const [id] = ids;
    if (!opened?.isConnected || idsOf(opened)[0] !== id) opened = cardFor(ids, from);
    if (opened) return describe(opened, from);
    return { ids, name: String(friendly(id)), where: "", tint: TINT_OF[domainOf(id)] || "media", icon: "", status: "", action: "", params: "" };
  }

  function openInfo(card, pointer) {
    const ids = idsOf(card);
    if (!ids.length) return;
    opened = card;
    const inside = sheet !== null || inView();
    const now = inside ? readInfo() : null;
    writeInfo(now
      ? { ...now, ids, stack: [...now.stack, now.ids] }
      : { ids, from: html.classList.contains("at-start") ? "" : html.dataset.view ?? "", scroll: scrollY, stack: [] });
    if (inside) showInfoAgain();
    else if (hasView()) location.hash = "info";
    else openSheet(pointer);
  }
  // One more-info view in place of another, as a view that opens.
  function showInfoAgain() {
    if (sheet) {
      detailsAgain();
      sheet.scrollTop = 0;
      return;
    }
    if (!still()) {
      // One that a quick next tap skips has not failed.
      document.startViewTransition(unveil).ready.catch(() => {});
      return;
    }
    unveil();
    document.querySelector(".info")?.closest("[data-module]").animate({ opacity: [0, 1] }, MOVE);
  }

  // Back leads to the more-info view before, else to the view it came from, where the page stood.
  let returning = null;
  addEventListener("malu-view", ({ detail }) => {
    if (detail.previous === "info") opened = null;
    const top = returning;
    returning = null;
    if (top !== null) queueMicrotask(() => scrollTo({ top, behavior: "instant" }));
  });
  function leaveInfo() {
    const state = readInfo();
    if (state?.stack.length) {
      const stack = [...state.stack];
      writeInfo({ ...state, ids: stack.pop(), stack });
      opened = null;
      showInfoAgain();
      return;
    }
    returning = state ? state.scroll : 0;
    location.replace(state?.from && state.from !== "info" ? `#${state.from}` : "#");
  }
  addEventListener("malu-back", (event) => {
    if (!inView()) return;
    event.preventDefault();
    leaveInfo();
  });

  // Holding a card opens its more-info view, but for the entity whose view it already is.
  onHold((node) => {
    const card = node.closest?.(".tile, :is(.scene, .chip)[data-entity], [data-hold]");
    if (!card || card.closest(".sheet:not(.details), .section-head") || node.closest(".keys")) return null;
    const [id] = idsOf(card);
    return id && !((sheet || inView()) && readInfo()?.ids[0] === id) ? (pointer) => openInfo(card, pointer) : null;
  });

  const openers = [];
  const opens = (act) => openers.push(act);
  // A tap goes to the innermost that takes one: a key on a card acts, anywhere else the card opens.
  const TAKES = "[data-info], [data-action], [data-step], [data-oscillate], [popovertarget], a[href]";
  document.addEventListener("click", (event) => {
    const source = event.target.closest?.(TAKES);
    if (!source?.matches(OPENS) || event.defaultPrevented) return;
    event.preventDefault();
    const card = source.closest(".tile, .scene") || source;
    if (!openers.some((act) => act(card))) openInfo(card);
  });

  // A block of a more-info view, with its title, what stands beside the title, and its key.
  const block = (title, inner, key, aside = "") => (inner
    ? `<section class="block"${attributes({ "data-block": key })}>${title ? `<div class="section-head"><h2>${esc(title)}</h2>${aside}</div>` : ""}${inner}</section>`
    : "");
  // Blocks without those of some keys, for a part that leaves them out or puts its own in their place.
  const without = (blocks, ...keys) => blocks.filter((each) => !keys.includes(/ data-block="([^"]*)"/.exec(each)?.[1]));
  const head = (state, { icon, action, status, drag: dragged, meter, extra }, more = "") => block("", grid([tileMarkup({
    id: state.ids[0], action: state.action || action, params: state.action ? state.params : undefined, tint: state.tint,
    icon: state.icon || icon, name: state.name, status: state.status || status, drag: dragged, fill: Boolean(dragged), meter,
    extra: { "data-sensors": state.ids.slice(1).join(" "), ...extra },
  })]) + more, "head");

  // The lamps of a group or a scene switch with a tap, as lamps do everywhere.
  const lampTiles = (members, { where, name }) => grid(members.map((member) => tileMarkup({
    id: member, action: "light.toggle", tint: "lamp", icon: "bulb", name: nameOf(member, where), status: live(member, "light"),
    drag: "light", fill: true, wide: false, where: name,
  })));

  function toggleBlocks(state) {
    const [id] = state.ids;
    const domain = domainOf(id);
    const parts = [head(state, { action: `${domain}.toggle`, status: live(id, "state") })];
    if (domain === "automation") {
      parts.push(block(T.run, chips([chip({ id, action: "automation.trigger", label: T.runNow, icon: "play" })])
        + `<p class="hint">${live(`${id}:last_triggered`, "last")}</p>`, "run"));
    }
    const power = state.ids.find(isPower);
    if (power) parts.push(block(T.classes.power, chart(power, "line", state.tint), "power"));
    parts.push(block(T.history, chart(id, "band", state.tint), "history"));
    return parts;
  }

  function fanBlocks(state, entity) {
    const [id] = state.ids;
    const a = entity.attributes;
    const parts = [head(state, { icon: "fan", action: "fan.toggle", status: live(id, "fan"), drag: "fan" })];
    const size = number(a.percentage_step);
    const speeds = size ? Math.round(100 / size) : 0;
    const list = [];
    if (speeds >= 2 && speeds <= 6) {
      for (let i = 1; i <= speeds; i++) {
        const percentage = Math.floor(i * size + 1e-6);
        list.push(chip({ id, action: "fan.set_percentage", params: { percentage }, label: T.speedOf(i), match: { state: "on", attribute: "percentage", value: percentage, near: size / 2 } }));
      }
    }
    if (list.length) parts.push(block(T.speed, chips(list), "speed"));
    if (typeof a.oscillating === "boolean") {
      parts.push(block(T.oscillate, grid([tileMarkup({
        tint: state.tint, icon: "fan", name: T.oscillate, status: live(`${id}:oscillating`, "yes"), press: true,
        extra: { "data-oscillate": id, "data-match": { attribute: "oscillating", value: true, of: id } },
      })]), "oscillate"));
    }
    if (Array.isArray(a.preset_modes) && a.preset_modes.length) {
      parts.push(block(T.mode, chips(a.preset_modes.map((mode) => chip({ id, action: "fan.set_preset_mode", params: { preset_mode: mode }, label: named(mode), match: { attribute: "preset_mode", value: mode } }))), "mode"));
    }
    parts.push(block(T.history, chart(id, "band", state.tint), "history"));
    return parts;
  }

  addEventListener("click", (event) => {
    const key = event.target.closest?.("[data-oscillate]");
    if (!key || event.defaultPrevented) return;
    const id = key.dataset.oscillate;
    ha.haptic();
    ha.call("fan.oscillate", { oscillating: !ha.attr(id, "oscillating") }, { entity_id: id }).catch(() => refuse(key));
  });

  function sensorBlocks(state) {
    const classes = state.ids.map((id) => ha.attr(id, "device_class"));
    return state.ids.filter(exists).map((id) => {
      const a = ha.entity(id).attributes;
      const twice = classes.filter((known) => known && known === a.device_class).length > 1;
      const numeric = number(ha.state(id)) !== null || a.unit_of_measurement !== undefined || a.state_class !== undefined;
      const title = a.device_class === "timestamp" ? T.time : (!twice && T.classes[a.device_class])
        || (!numeric ? T.state : state.ids.length > 1 ? nameOf(id) : T.history);
      const tint = { temperature: "heat", humidity: "air", moisture: "air", battery: "life" }[a.device_class] || state.tint;
      if (a.device_class === "timestamp") {
        return block(title, `<div class="chart ${esc(tint)}"><div class="head"><span class="value">${live(id, "when")}</span><span class="range">${live(id, "ago")}</span></div></div>`, "reading");
      }
      return block(title, chart(id, numeric ? "line" : "list", tint), "reading");
    });
  }

  function binaryBlocks(state, entity) {
    const [id] = state.ids;
    const kind = entity.attributes.device_class;
    const [active, none] = DETECTIONS.has(kind) ? [T.detectedWord, T.neverDetected]
      : kind === "lock" ? [T.unlockedWord, T.alwaysLocked] : [T.onWord, T.alwaysOff];
    return [head(state, { status: live(id, "binary") }), block(T.history, chart(id, "band", state.tint, { word: active, none, format: "binary" }), "history")];
  }

  function coverBlocks(state, entity) {
    const [id] = state.ids;
    const positioned = supports(id, "position") && entity.attributes.current_position !== undefined;
    const keys = chips([
      supports(id, "open") && chip({ id, action: "cover.open_cover", label: T.open, icon: "up", match: { state: "open" } }),
      supports(id, "stop") && chip({ id, action: "cover.stop_cover", label: T.stop, icon: "stop" }),
      supports(id, "close") && chip({ id, action: "cover.close_cover", label: T.close, icon: "down", match: { state: "closed" } }),
    ]);
    return [
      head(state, {
        icon: "blinds", status: live(id, "cover"), drag: positioned ? "cover" : null, meter: positioned,
        extra: positioned ? { "aria-label": `${state.name} · ${T.position}` } : {},
      }, keys),
      block(T.history, chart(id, "band", state.tint, { word: T.openWord, none: T.alwaysClosed, states: "open opening closing" }), "history"),
    ];
  }

  function lockBlocks(state) {
    const [id] = state.ids;
    const keys = chips([
      chip({ id, action: "lock.lock", label: T.lock, icon: "lock", match: { state: "locked" } }),
      chip({ id, action: "lock.unlock", label: T.unlock, icon: "unlock", match: { state: "unlocked" } }),
      supports(id, "open") && chip({ id, action: "lock.open", label: T.open, icon: "door", match: { state: "open" } }),
    ]);
    return [
      head(state, { icon: "lock", status: live(id, "state") }, keys),
      block(T.history, chart(id, "band", state.tint, { word: T.unlockedWord, none: T.alwaysLocked, states: "unlocked open opening" }), "history"),
    ];
  }

  function personBlocks(state) {
    const [id] = state.ids;
    const initial = esc(String(friendly(id)).trim().charAt(0).toUpperCase());
    return [
      block("", `<div class="now"><span class="portrait" data-person="${esc(id)}">${initial}<img alt=""></span>`
        + `<span class="text"><span class="title">${live(id, "state")}</span><span class="status">${live(id, "since")}</span></span></div>`, "now"),
      block(T.atHome, chart(id, "band", state.tint, { word: T.homeWord, none: T.neverHome, states: "home" }), "history"),
    ];
  }

  const lampsOf = answers("scene", (id) => ha.scene(id).then((entities) => Object.keys(entities ?? {})
    .filter((member) => valid(member) && domainOf(member) === "light")), { fresh: 5 * 6e4 });
  function sceneBlocks(state) {
    const [id] = state.ids;
    return [
      block("", grid([tileMarkup({ id, action: "scene.turn_on", tint: state.tint, icon: "bulb", name: T.turnOn, status: live(id, "last") })]), "head"),
      block(T.sceneLamps, lampTiles(lampsOf(id) ?? [], state), "lamps"),
    ];
  }

  function counterBlocks(state) {
    const [id] = state.ids;
    return [head(state, { status: live(id, "raw") }, chips([
      chip({ id, action: "counter.decrement", label: T.less, icon: "minus" }),
      chip({ id, action: "counter.increment", label: T.more, icon: "plus" }),
      chip({ id, action: "counter.reset", label: T.reset, icon: "restart" }),
    ]))];
  }

  function timerBlocks(state) {
    const [id] = state.ids;
    return [head(state, { icon: "clock", status: live(id, "timer") }, chips([
      chip({ id, action: "timer.start", label: T.start, icon: "play" }),
      chip({ id, action: "timer.pause", label: T.pause, icon: "pause" }),
      chip({ id, action: "timer.cancel", label: T.cancel, icon: "close" }),
    ]))];
  }

  function selectBlocks(state) {
    const [id] = state.ids;
    return [head(state, { status: live(id, "raw") }), block(T.choice, `<div class="chips" data-options="${esc(id)}"></div>`, "options")];
  }

  function scriptBlocks(state) {
    const [id] = state.ids;
    return [head(state, { icon: "play", action: "script.turn_on", status: live(`${id}:last_triggered`, "last") })];
  }

  function scheduleBlocks(state) {
    const [id] = state.ids;
    return [
      head(state, { status: live(id, "state") }, `<p class="hint">${esc(T.nextChange)}${live(`${id}:next_event`, "when")}</p>`),
      block(T.history, chart(id, "band", state.tint), "history"),
    ];
  }

  function plainBlocks(state) {
    const [id] = state.ids;
    return [head(state, { status: live(id, "state") }), block(T.history, chart(id, "list", state.tint), "history")];
  }

  // What a more-info view shows for each domain: a function of its card, with the entity, that gives the markup of its blocks.
  // The head block holds the entity's tile and what stands right under it, such as a blind's keys. Other parts add theirs.
  const BUILDERS = {
    switch: toggleBlocks, input_boolean: toggleBlocks, automation: toggleBlocks, humidifier: toggleBlocks, siren: toggleBlocks,
    fan: fanBlocks, sensor: sensorBlocks, number: sensorBlocks, binary_sensor: binaryBlocks, cover: coverBlocks, lock: lockBlocks,
    person: personBlocks, scene: sceneBlocks, counter: counterBlocks, timer: timerBlocks, input_select: selectBlocks,
    select: selectBlocks, script: scriptBlocks, schedule: scheduleBlocks,
  };

  // A block that stays as it is keeps its place in the page, and with it a map its picture and a chart its drawing.
  const standing = new WeakMap();
  function show(body, blocks) {
    const before = standing.get(body) ?? new Map();
    const now = new Map(blocks.map((markup) => [markup, before.get(markup) ?? made(markup)]));
    for (const [markup, part] of before) if (!now.has(markup)) part.remove();
    let at = body.firstElementChild;
    for (const part of now.values()) {
      if (part === at) at = at.nextElementSibling;
      else body.insertBefore(part, at);
    }
    standing.set(body, now);
  }

  // A more-info view is built from its card and its entity as it opens, and anew where either changes what it holds, such as
  // the keys of a player that wakes up.
  const detailsAgain = draw(".info", (section) => {
    const state = readInfo();
    if (!state) return location.replace("#");
    const spec = specOf(state);
    const [id] = spec.ids;
    const entity = ha.entity(id);
    const holder = section.closest(".sheet") ?? section;
    section.dataset.about = id;
    setText(holder.querySelector(".info-where"), spec.where || viewTitle(state.from));
    setText(holder.querySelector(".info-name"), spec.name);
    let blocks = [`<p class="hint">${esc(T.missing)}</p>`];
    if (entity) {
      blocks = plainBlocks(spec);
      attempt(() => { blocks = (BUILDERS[domainOf(id)] ?? plainBlocks)(spec, entity); });
    }
    show(section.querySelector(".info-body"), blocks.filter(Boolean));
  });
  // Its card may come into the page after it.
  addEventListener("malu-modules", detailsAgain);

  share({ opens, block, without, head, lampTiles, BUILDERS });
});
