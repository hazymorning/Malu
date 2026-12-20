// Malu script: views.
(window.maluStyle ??= []).push((style) => {
  const {
    CLOCK, SAND, T, TINTS, WEATHER, all, clamp, clock, colorOf, degrees, domainOf, drawing, esc, exists, failed, friendly,
    gradient, html, listOf, mean, mix, moment, number, offer, onServer, percent, readJSON, recovered, setPicture, setText, step,
    svg, today, valid, waiting, word,
  } = style;

  // A scene's state is when it last ran; the one started last today shows as on.
  const dueScenes = drawing();
  function scenes(only) {
    for (const row of all("[data-scenes]")) {
      const chips = all("[data-entity]", row);
      if (!dueScenes(row, only, [...chips.map((chip) => chip.dataset.entity), CLOCK])) continue;
      const started = chips.map((scene) => ({ scene, at: new Date(ha.state(scene.dataset.entity)) }));
      const latest = started.filter(({ at }) => at.toDateString() === new Date().toDateString()).sort((a, b) => b.at - a.at)[0];
      for (const { scene } of started) scene.classList.toggle("on", scene === latest?.scene);
    }
  }

  // Where each band of T.bands begins, in degrees Celsius.
  const BANDS = [-Infinity, 17, 18, 19, 19.5, 22, 23.5, 26];

  // Line 2 of the greeting is the first entry that holds; it never judges the temperature, so that it suits any line 1.
  // An entry gets the circumstances and the heading, and names in ids the entities it reads beyond the heading's own.
  const AROUND = [
    { key: "window", when: (s) => s.window, say: () => T.window },
    { key: "air", when: (s) => s.humidity >= 70, say: () => T.air },
    { key: "vacuum", when: (s) => s.vacuum, say: (s) => T.cleaning(s.vacuum) },
    { key: "away", when: (s) => s.away, say: () => T.away },
    { key: "dry", when: (s) => s.humidity < 40, say: (s) => T.dry(percent(s.humidity)) },
    { key: "humid", when: (s) => s.humidity > 60, say: (s) => T.humid(percent(s.humidity)) },
    { key: "outside", when: (s) => s.outside <= 0 || s.outside >= 30, say: (s) => T.outside(degrees(s.outsideShown)) },
    { key: "humidity", when: (s) => !isNaN(s.humidity), say: (s) => T.humidity(percent(s.humidity)) },
    { key: "home", when: () => true, say: (s) => T.home(s.home) },
  ];
  // Inserts before the named entry, else before the last.
  const around = (entry, before = "home") => {
    const at = AROUND.findIndex((each) => each.key === before);
    AROUND.splice(at < 0 ? AROUND.length - 1 : at, 0, entry);
    greet(null);
  };
  offer("greeting", { around });

  const celsius = (value, unit) => (/F$/i.test(String(unit ?? "")) ? ((value - 32) * 5) / 9 : value);
  // Values are compared as they show, to a tenth of a degree and a whole percent, so that the same display always
  // makes the same sentence.
  const tenth = (value) => Math.round(value * 10) / 10 + 0;
  // Readings outside 5 to 40 °C, such as from a fridge, do not count.
  function indoor(heading) {
    const readings = listOf(heading.dataset.temperature).filter(exists)
      .map((id) => ({ value: number(ha.state(id)), unit: ha.attr(id, "unit_of_measurement") }))
      .filter(({ value }) => value !== null)
      .filter(({ value, unit }) => celsius(value, unit) >= 5 && celsius(value, unit) <= 40);
    if (!readings.length) return null;
    const average = mean(readings.map(({ value, unit }) => celsius(value, unit)));
    const fahrenheit = /F$/i.test(String(readings[0].unit ?? ""));
    const shown = tenth(fahrenheit ? average * 1.8 + 32 : average);
    return { shown, celsius: fahrenheit ? (shown - 32) / 1.8 : shown };
  }
  function circumstances(heading) {
    const states = (key) => listOf(heading.dataset[key]).filter(exists).map((id) => ha.state(id));
    const humidity = mean(listOf(heading.dataset.humidity).filter(exists).map((id) => number(ha.state(id))).filter((value) => value !== null));
    const cleaning = listOf(heading.dataset.vacuums).find((id) => exists(id) && ha.state(id) === "cleaning");
    const people = states("people");
    // Outside is the temperature of a weather entity, or a sensor's own.
    const [outdoor] = listOf(heading.dataset.outside).filter(exists);
    const sensor = outdoor && domainOf(outdoor) !== "weather";
    const outside = outdoor ? number(sensor ? ha.state(outdoor) : ha.attr(outdoor, "temperature")) : null;
    const outsideShown = outside === null ? NaN : tenth(outside);
    return {
      window: states("windows").includes("on"),
      humidity: isNaN(humidity) ? NaN : Math.round(humidity) + 0,
      vacuum: cleaning ? String(friendly(cleaning)) : "",
      away: people.length > 0 && people.every((state) => !["home", "unknown", "unavailable"].includes(state)),
      outside: isNaN(outsideShown) ? NaN : celsius(outsideShown, ha.attr(outdoor, sensor ? "unit_of_measurement" : "temperature_unit")),
      outsideShown,
      home: heading.dataset.home || "",
    };
  }

  const dueGreeting = drawing();
  function greet(only) {
    for (const line of all("[data-today]")) {
      if (!dueGreeting(line, only, [line.dataset.today, CLOCK])) continue;
      const calendar = valid(line.dataset.today) ? ha.entity(line.dataset.today) : null;
      const start = calendar && moment(calendar.attributes.start_time);
      const end = calendar && moment(calendar.attributes.end_time);
      const now = new Date();
      let event = null;
      if (calendar?.state === "on" && calendar.attributes.message && !isNaN(end)) event = T.eventUntil(calendar.attributes.message, clock.format(end));
      else if (start && calendar.attributes.message && start.toDateString() === now.toDateString() && start > now) {
        event = T.eventAt(calendar.attributes.message, clock.format(start));
      }
      setText(line, [today.format(now), event].filter(Boolean).join(" · "));
    }
    const read = AROUND.flatMap((entry) => entry.ids ?? []);
    for (const heading of all("h1.climate")) {
      if (!dueGreeting(heading, only, [...Object.values(heading.dataset).flatMap(listOf), ...read])) continue;
      const warmth = indoor(heading);
      const band = warmth && BANDS.findLastIndex((from) => tenth(warmth.celsius) >= from);
      const state = circumstances(heading);
      setText(heading.querySelector(".word"), warmth ? `${T.bands[band]} ` : T.noReading[0]);
      setText(heading.querySelector(".warmth"), warmth ? degrees(warmth.shown) : "");
      setText(heading.querySelector(".around"), warmth ? AROUND.find((entry) => entry.when(state, heading)).say(state, heading) : T.noReading[1]);
      fitSoon(heading);
    }
  }

  // A heading that would wrap shrinks until its longest line fits. It is measured in the next frame, before it is painted:
  // a measure now would lay out the page while the parts still change it.
  let fitted = new WeakMap();
  const unfitted = new Set();
  const fitSoon = (heading) => {
    if (!unfitted.size) requestAnimationFrame(() => {
      unfitted.forEach(fit);
      unfitted.clear();
    });
    unfitted.add(heading);
  };
  const resized = new ResizeObserver((entries) => entries.forEach((entry) => fit(entry.target)));
  const observed = new WeakSet();
  function fit(heading) {
    if (!observed.has(heading)) {
      observed.add(heading);
      resized.observe(heading);
    }
    const room = heading.clientWidth;
    const lines = all(":scope > span", heading).filter((line) => !line.hidden);
    const key = `${room}|${lines.map((line) => line.textContent).join("|")}`;
    if (!room || fitted.get(heading) === key) return;
    fitted.set(heading, key);
    const range = document.createRange();
    const widest = () => Math.max(0, ...lines.map((line) => {
      range.selectNodeContents(line);
      return range.getBoundingClientRect().width;
    }));
    heading.style.removeProperty("font-size");
    if (widest() <= room) return;
    heading.style.fontSize = "20px";
    const needed = widest();
    if (needed > 0) heading.style.fontSize = `${Math.floor((200 * room) / needed) / 10}px`;
  }
  document.fonts.addEventListener("loadingdone", () => {
    fitted = new WeakMap();
    all("h1.climate").forEach(fit);
  });

  // A camera shows a new picture every ten seconds while its view shows.
  const dueCameras = drawing();
  function cameras(only) {
    const slot = Math.floor(Date.now() / 10000);
    for (const image of all("img[data-camera]")) {
      const id = image.dataset.camera;
      if (image.closest("[data-module]")?.hidden || !valid(id) || !dueCameras(image, only, [id])) continue;
      const source = ha.attr(id, "entity_picture");
      setPicture(image, source ? `${source}${source.includes("?") ? "&" : "?"}t=${slot}` : null);
    }
  }

  const dueFaces = drawing();
  function faces(only) {
    for (const face of all("[data-person]")) {
      const id = face.dataset.person;
      if (!valid(id) || !dueFaces(face, only, [id])) continue;
      setPicture(face.querySelector("img"), ha.attr(id, "entity_picture"));
      const state = ha.state(id);
      if (face.classList.contains("face")) face.classList.toggle("away", state !== undefined && state !== "home");
    }
    for (const people of all(".people")) {
      const ids = all("[data-person]", people).map((face) => face.dataset.person).filter(valid);
      if (!dueFaces(people, only, ids)) continue;
      const label = T.people(ids.map((id) => `${friendly(id)} ${String(word(ha.state(id))).toLowerCase()}`).join(", "));
      if (people.getAttribute("aria-label") !== label) people.setAttribute("aria-label", label);
    }
  }

  const dueWeather = drawing();
  function weather(only) {
    for (const icon of all("[data-weather]")) {
      if (!dueWeather(icon, only, [icon.dataset.weather])) continue;
      const id = WEATHER[ha.state(icon.dataset.weather)] || "cloud";
      const use = icon.querySelector("use");
      if (use && use.getAttribute("href") !== `#${id}`) use.setAttribute("href", `#${id}`);
    }
  }

  // Favorites are kept on the phone; until the user chooses, the module's data-favorites apply. On the start page the
  // first HOME show.
  const KEY = "malu.favorites";
  const HOME = 6;
  let saved = readJSON(localStorage, KEY, Array.isArray);
  const favorites = () => document.querySelector("[data-favorites]");
  const favoritesSheet = () => favorites()?.closest("section")?.querySelector(".sheet[popover]") ?? null;
  const searchField = () => favoritesSheet()?.querySelector(".search input") ?? null;
  const chosen = (pool) => {
    const known = new Set(all("[data-fav]", pool).map((tile) => tile.dataset.fav));
    return (saved ?? listOf(pool.dataset.favorites)).filter((id) => known.has(id));
  };
  function arrange() {
    const pool = favorites();
    if (!pool) return;
    const list = chosen(pool);
    const limit = html.classList.contains("at-start") ? HOME : Infinity;
    for (const tile of all("[data-fav]", pool)) {
      const place = list.indexOf(tile.dataset.fav);
      const hidden = place < 0 || place >= limit;
      if (tile.hidden !== hidden) tile.hidden = hidden;
      tile.style.order = place;
    }
  }
  const dueLine = drawing();
  function favoritesLine(only) {
    const line = document.querySelector("[data-fav-count]");
    const pool = favorites();
    if (!line || !pool) return;
    const list = chosen(pool);
    if (!dueLine(line, only, list)) return;
    // A list with open items stands out among them, but it is not on.
    const on = list.filter((id) => pool.querySelector(`[data-fav="${CSS.escape(id)}"]`)?.hasAttribute("data-active")).length;
    setText(line, list.length ? `${T.favorites(list.length)} · ${on ? T.count(on) : T.allOff}` : T.noFavorites);
  }
  function choose(list) {
    saved = list;
    localStorage.setItem(KEY, JSON.stringify(list));
    arrange();
    fill();
    favoritesLine(null);
  }
  function fill() {
    const sheet = favoritesSheet();
    const pool = favorites();
    if (!sheet || !pool) return;
    const list = chosen(pool);
    const at = (tile) => (list.includes(tile.dataset.fav) ? list.indexOf(tile.dataset.fav) : list.length);
    const rows = [];
    const label = (text) => Object.assign(document.createElement("h3"), { textContent: text });
    let rest = false;
    for (const tile of all("[data-fav]", pool).sort((a, b) => at(a) - at(b))) {
      const id = tile.dataset.fav;
      const place = list.indexOf(id);
      if (place === 0) rows.push(label(T.onStart));
      if (place === HOME) rows.push(label(T.onlyFavorites));
      if (place < 0 && !rest) {
        rest = true;
        rows.push(label(T.moreDevices));
      }
      const name = tile.querySelector(".name")?.textContent ?? String(friendly(id));
      const row = document.createElement("div");
      row.className = ["tile", TINTS.find((tint) => tile.classList.contains(tint)), place >= 0 && "on"].filter(Boolean).join(" ");
      row.dataset.choice = id;
      row.toggleAttribute("data-chosen", place >= 0);
      row.innerHTML = `<button class="press" aria-pressed="${place >= 0}"><span class="text"><span class="name">${esc(name)}</span>`
        + `<span class="status">${esc(tile.dataset.where ?? "")}</span></span></button><span class="keys"${place < 0 ? " hidden" : ""}>`
        + `<button data-move="-1" aria-label="${esc(T.moveUp)}"${place <= 0 ? " disabled" : ""}>${svg("up")}</button>`
        + `<button data-move="1" aria-label="${esc(T.moveDown)}"${place < 0 || place === list.length - 1 ? " disabled" : ""}>${svg("down")}</button></span>`;
      const icon = tile.querySelector(".icon");
      if (icon) row.firstElementChild.prepend(icon.cloneNode(true));
      finds.set(row, fold([name, tile.dataset.where, id].join(" ")));
      rows.push(row);
    }
    sheet.querySelector(".grid").replaceChildren(...rows);
    search();
  }
  document.addEventListener("click", (event) => {
    const row = event.target.closest?.("[data-choice]");
    const pool = favorites();
    if (!row || !pool || !favoritesSheet()?.contains(row)) return;
    const id = row.dataset.choice;
    const list = chosen(pool);
    const place = list.indexOf(id);
    const move = event.target.closest("[data-move]");
    if (move) {
      const next = list.filter((each) => each !== id);
      next.splice(place + Number(move.dataset.move), 0, id);
      choose(next);
    } else if (event.target.closest(".press")) {
      choose(place >= 0 ? list.filter((each) => each !== id) : [...list, id]);
    }
  });

  const finds = new WeakMap();
  const fold = (text) => String(text ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/ß/g, "ss");
  function search() {
    const sheet = favoritesSheet();
    const field = searchField();
    if (!field) return;
    const words = fold(field.value).split(/\s+/).filter(Boolean);
    let found = 0;
    let label = null;
    let under = 0;
    const close = () => {
      if (label) label.hidden = !under;
    };
    for (const child of sheet.querySelector(".grid").children) {
      if (child.tagName === "H3") {
        close();
        label = child;
        under = 0;
        continue;
      }
      const keys = child.querySelector(".keys");
      const resting = words.length > 0 || !child.hasAttribute("data-chosen");
      if (keys && keys.hidden !== resting) keys.hidden = resting;
      const hit = words.every((part) => (finds.get(child) || "").includes(part));
      if (child.hidden === hit) child.hidden = !hit;
      if (hit) {
        under += 1;
        found += 1;
      }
    }
    close();
    const empty = sheet.querySelector(".found");
    if (empty) empty.hidden = found > 0;
    const clear = sheet.querySelector(".search .clear");
    if (clear) clear.hidden = !field.value;
  }
  document.addEventListener("toggle", (event) => {
    if (event.newState !== "open" || event.target !== favoritesSheet()) return;
    const field = searchField();
    if (field) field.value = "";
    fill();
  }, true);
  document.addEventListener("input", (event) => {
    if (event.target === searchField()) search();
  });
  document.addEventListener("keydown", (event) => {
    if (event.key === "Enter" && event.target === searchField()) event.target.blur();
  });
  document.addEventListener("click", (event) => {
    const clear = event.target.closest?.(".search .clear");
    const field = searchField();
    if (!clear || !field || !favoritesSheet().contains(clear)) return;
    field.value = "";
    search();
    field.focus();
  });

  // Area by id, name or alias; the first known word wins; compared as slugs.
  const AREAS = "malu.rooms";
  const slug = (text) => fold(text).replace(/[^a-z0-9]+/g, "_").replace(/^_|_$/g, "");
  const sized = (picture) => String(picture).replace(/\/original$/, "/512x512");
  const kept = (key, keep) => Object.fromEntries(Object.entries(readJSON(localStorage, key, (value) => value && typeof value === "object") ?? {})
    .filter(([name, value]) => keep(name, value)));
  let rooms = kept(AREAS, (area, picture) => onServer(picture));
  const dueRooms = drawing();
  function roomPictures(only) {
    for (const room of all(".room[data-area]")) {
      if (dueRooms(room, only, [])) setPicture(room.querySelector(".picture img"), room.dataset.area.split(/\s+/).map((name) => rooms[name]).find(Boolean));
    }
  }
  let areasRead = false;
  let areasAsked = false;
  function areas() {
    if (areasRead || areasAsked || waiting("areas") || !document.querySelector(".room[data-area]")) return;
    areasAsked = true;
    ha.areas().then((list) => {
      recovered("areas");
      areasRead = true;
      const next = {};
      for (const area of list) {
        if (!area?.picture) continue;
        const names = [area.area_id, slug(area.name), ...(Array.isArray(area.aliases) ? area.aliases.map(slug) : [])];
        for (const name of names) if (name) next[name] ??= sized(area.picture);
      }
      rooms = next;
      localStorage.setItem(AREAS, JSON.stringify(next));
      roomPictures(null);
    }, () => failed("areas")).finally(() => {
      areasAsked = false;
    });
  }

  // Scene colors come from the scenes' settings in Home Assistant, kept on the phone and asked again once a
  // session. Scenes without settings (YAML) keep their tone.
  const SCENES = "malu.scenes";
  const TONE = /^linear-gradient\(135deg(?:, rgb\(\d{1,3} \d{1,3} \d{1,3}\)){2,3}\)$/;
  const sceneColors = kept(SCENES, (id, tone) => valid(id) && typeof tone === "string" && TONE.test(tone));
  const queued = new Set();
  let asking = null;
  function sceneGradient(entities) {
    const colors = [];
    for (const [id, settings] of Object.entries(entities || {})) {
      if (domainOf(id) !== "light" || !settings || typeof settings !== "object") continue;
      if ((settings.state ?? "on") !== "on") continue;
      const brightness = number(settings.brightness);
      const color = mix(colorOf(settings), SAND, 0.12).map((v) => clamp(v * (brightness === null ? 1 : 0.62 + 0.38 * (brightness / 255))));
      if (!colors.some((known) => Math.hypot(...known.map((v, i) => v - color[i])) < 28)) colors.push(color);
    }
    if (!colors.length) return null;
    const sorted = colors.sort((a, b) => a.reduce((s, v) => s + v, 0) - b.reduce((s, v) => s + v, 0)).reverse();
    return gradient(sorted.slice(0, 3));
  }
  const sceneOf = (dot) => dot.closest(".scene").dataset.entity;
  const duePaint = drawing();
  function paintScenes(only) {
    for (const dot of all(".scene[data-entity^='scene.'] .dot")) {
      if (!duePaint(dot, only, [])) continue;
      const wanted = sceneColors[sceneOf(dot)] || "";
      if (dot.style.getPropertyValue("--dot") !== wanted) {
        if (wanted) dot.style.setProperty("--dot", wanted);
        else dot.style.removeProperty("--dot");
      }
    }
  }
  // Scenes in the view that shows are asked first.
  const dueAsk = drawing();
  function askScenes(only) {
    const dots = all(".scene[data-entity^='scene.'] .dot").filter((dot) => dueAsk(dot, only, []))
      .sort((a, b) => Number(Boolean(a.closest("[data-module]")?.hidden)) - Number(Boolean(b.closest("[data-module]")?.hidden)));
    for (const id of dots.map(sceneOf)) {
      if (valid(id) && id !== asking && !sessionStorage.getItem(`${SCENES}.${id}`) && !waiting(`scene ${id}`)) queued.add(id);
    }
    askNext();
  }
  function askNext() {
    const [id] = queued;
    if (asking || !id) return;
    asking = id;
    queued.delete(id);
    ha.scene(id).then((entities) => {
      recovered(`scene ${id}`);
      const painted = entities ? sceneGradient(entities) : null;
      if (painted) sceneColors[id] = painted;
      else delete sceneColors[id];
      localStorage.setItem(SCENES, JSON.stringify(sceneColors));
      sessionStorage.setItem(`${SCENES}.${id}`, "1");
      paintScenes(null);
    }, () => failed(`scene ${id}`)).finally(() => {
      asking = null;
      askNext();
    });
  }

  step(scenes, "views");
  step(weather, "views");
  step(cameras, "views");
  step(roomPictures, "views");
  step(areas, "views");
  step(faces, "views");
  step(greet, "views");
  step(favoritesLine, "views");
  step(paintScenes, "views");
  step(askScenes, "views");
  setInterval(() => cameras(null), 10000);
  addEventListener("malu-view", arrange);
  addEventListener("malu-modules", arrange);
  arrange();
});
