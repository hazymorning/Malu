// Malu script: views. The scenes, the rooms and the people of the overview, its greeting, favorites and searches, and the pictures of cameras.
(window.maluStyle ??= []).push((style) => {
  const {
    html, all, valid, exists, domainOf, friendly, listOf, setText, fill, made, esc, svg, readJSON, answers, onServer, setPicture, cover,
    formatter, clock, mean, WEATHER, number, temp, percent, word, moment, isDay, draw, isLit, TINTS, clamp, whiteTone, mix, rgb,
    T, texts, share, topicOf, isGone,
  } = style;

  texts({
    de: {
      bands: ["Kalte", "Kühle", "Frische", "Frische", "Angenehme", "Wohlige", "Warme", "Heiße"],
      noReading: ["Gerade keine", "Messwerte verfügbar"], window: "bei offenem Fenster", air: "und Zeit zum Lüften",
      cleaning: (name) => (`und ${name} saugt`.length <= 20 ? `und ${name} saugt` : "und es wird gesaugt"),
      away: "und niemand zu Hause", dry: "bei trockener Luft", humid: "bei feuchter Luft",
      outside: (degrees) => `und draußen ${degrees}`, humidity: (share) => `bei ${share} Luftfeuchte`,
      home: "zu Hause", eventUntil: (title, time) => `${title} bis ${time}`,
      eventAt: (title, time) => `${title} um ${time}`, people: (names) => `Personen: ${names}`,
      noFavorites: "Noch keine Favoriten", favorites: (n) => (n === 1 ? "1 Favorit" : `${n} Favoriten`),
      onStart: "Auf der Startseite", onlyFavorites: "Nur in den Favoriten", moreDevices: "Weitere Geräte",
      moveUp: "Nach oben", moveDown: "Nach unten",
    },
    en: {
      bands: ["Cold", "Chilly", "Cool", "Cool", "Pleasant", "Cozy", "Warm", "Hot"],
      noReading: ["No readings", "right now"], window: "with a window open", air: "and time for fresh air",
      cleaning: (name) => (`while ${name} cleans`.length <= 20 ? `while ${name} cleans` : "while vacuuming"),
      away: "and nobody home", dry: "with dry air", humid: "with humid air",
      outside: (degrees) => `and ${degrees} outside`, humidity: (share) => `with ${share} humidity`,
      home: "at home", eventUntil: (title, time) => `${title} until ${time}`,
      eventAt: (title, time) => `${title} at ${time}`, people: (names) => `People: ${names}`,
      noFavorites: "No favorites yet", favorites: (n) => (n === 1 ? "1 favorite" : `${n} favorites`),
      onStart: "On the start page", onlyFavorites: "Only in favorites", moreDevices: "More devices", moveUp: "Move up",
      moveDown: "Move down",
    },
  });

  // A scene's state is when it last ran; the one started last today shows as on.
  draw("[data-scenes]", (row) => {
    const started = all("[data-entity]", row).map((scene) => ({ scene, at: new Date(ha.state(scene.dataset.entity)) }));
    const latest = started.filter(({ at }) => isDay(at)).sort((a, b) => b.at - a.at)[0];
    for (const { scene } of started) scene.classList.toggle("on", scene === latest?.scene);
  });

  // Where each band of T.bands begins, in degrees Celsius.
  const BANDS = [-Infinity, 17, 18, 19, 19.5, 22, 23.5, 26];

  // Line 2 of the greeting is the first entry that holds; it never judges the temperature, so that it suits any line 1.
  // An entry gets the circumstances and the heading.
  const AROUND = [
    { key: "window", when: (s) => s.window, say: () => T.window },
    { key: "air", when: (s) => s.humidity >= 70, say: () => T.air },
    { key: "vacuum", when: (s) => s.vacuum, say: (s) => T.cleaning(s.vacuum) },
    { key: "away", when: (s) => s.away, say: () => T.away },
    { key: "dry", when: (s) => s.humidity < 40, say: () => T.dry },
    { key: "humid", when: (s) => s.humidity > 60, say: () => T.humid },
    { key: "outside", when: (s) => s.outside <= 0 || s.outside >= 30, say: (s) => T.outside(temp(s.outsideShown)) },
    { key: "humidity", when: (s) => !isNaN(s.humidity), say: (s) => T.humidity(percent(s.humidity)) },
    { key: "home", when: () => true, say: () => T.home },
  ];
  // Inserts before the named entry, else before the last.
  const around = (entry, before = "home") => {
    const at = AROUND.findIndex((each) => each.key === before);
    AROUND.splice(at < 0 ? AROUND.length - 1 : at, 0, entry);
    greetAgain();
  };
  share({ greeting: { around } });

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
    };
  }

  // The title stands in a span of its own, which the style cuts short if a single word is too long for the line.
  const today = formatter(Intl.DateTimeFormat, { weekday: "long", day: "numeric", month: "long" });
  draw("[data-today]", (line) => {
    const calendar = valid(line.dataset.today) ? ha.entity(line.dataset.today) : null;
    const { message, all_day: allDay, start_time: start, end_time: end } = calendar?.attributes ?? {};
    const title = message && `<span>${esc(topicOf(message))}</span>`;
    let event = null;
    if (title && calendar.state === "on") event = allDay || isNaN(moment(end)) ? title : T.eventUntil(title, clock.format(moment(end)));
    else if (title && isDay(moment(start)) && moment(start) > Date.now()) event = T.eventAt(title, clock.format(moment(start)));
    fill(line, [today.format(new Date()), event].filter(Boolean).join(" · "));
  });
  const greetAgain = draw("h1.climate", (heading) => {
    const warmth = indoor(heading);
    const band = warmth && BANDS.findLastIndex((from) => tenth(warmth.celsius) >= from);
    const state = circumstances(heading);
    setText(heading.querySelector(".word"), warmth ? `${T.bands[band]} ` : T.noReading[0]);
    setText(heading.querySelector(".warmth"), warmth ? temp(warmth.shown) : "");
    setText(heading.querySelector(".around"), warmth ? AROUND.find((entry) => entry.when(state, heading)).say(state, heading) : T.noReading[1]);
    fitSoon(heading);
  });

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

  // A camera shows a new picture every ten seconds while its view shows. One that takes longer is left to come first.
  const camerasAgain = draw("img[data-camera]", (image) => {
    const id = image.dataset.camera;
    const source = valid(id) ? ha.attr(id, "entity_picture") : null;
    if (image.complete) setPicture(image, source ? `${source}${source.includes("?") ? "&" : "?"}t=${Math.floor(Date.now() / 10000)}` : null);
  });
  setInterval(camerasAgain, 10000);

  const isAway = ({ dataset: { person } }) => valid(person) && ![undefined, "home"].includes(ha.state(person));
  draw("[data-person]", (face) => {
    const id = face.dataset.person;
    if (!valid(id)) return;
    setPicture(face.querySelector("img"), ha.attr(id, "entity_picture"));
    if (face.classList.contains("face")) face.classList.toggle("away", isAway(face));
  });
  // Each face lies on the one before it: who is at home stands in front of who is away, and else they keep their order.
  const crowds = new WeakMap();
  draw(".people", (people) => {
    if (!crowds.has(people)) crowds.set(people, all("[data-person]", people));
    const faces = crowds.get(people);
    const [away, home] = [true, false].map((out) => faces.filter((face) => isAway(face) === out));
    const row = [...away, ...home];
    if (all("[data-person]", people).some((face, i) => face !== row[i])) people.append(...row);
    const ids = faces.map((face) => face.dataset.person).filter(valid);
    const label = T.people(ids.map((id) => `${friendly(id)} ${String(word(ha.state(id))).toLowerCase()}`).join(", "));
    if (people.getAttribute("aria-label") !== label) people.setAttribute("aria-label", label);
  });

  draw("[data-weather]", (icon) => {
    const id = WEATHER[ha.state(icon.dataset.weather)] || "cloud";
    const use = icon.querySelector("use");
    if (use && use.getAttribute("href") !== `#${id}`) use.setAttribute("href", `#${id}`);
  });

  // Until the user chooses favorites, those in the module's data-favorites apply. On the start page the first HOME show.
  const HOME = 6;
  // Until 0.3 the page kept them itself, out of reach of a backup.
  const KEY = "malu.favorites";
  const before = readJSON(localStorage, KEY, Array.isArray);
  if (before) {
    if (!ha.favorites()) ha.setFavorites(before);
    localStorage.removeItem(KEY);
  }
  const favorites = () => document.querySelector("[data-favorites]");
  const favoritesSheet = () => favorites()?.closest("section")?.querySelector(".sheet[popover]") ?? null;
  const searchField = () => favoritesSheet()?.querySelector(".search input") ?? null;
  // The tiles to choose from, by their entities. They wait in a template in the grid, so that the page has only those it
  // shows; an older dashboard has them all in the grid itself, and those it does not show leave it.
  const pools = new WeakMap();
  function tilesOf(pool) {
    if (!pools.has(pool)) {
      const tiles = all("[data-fav]", pool.querySelector("template")?.content ?? pool);
      pools.set(pool, new Map(tiles.map((tile) => [tile.dataset.fav, tile])));
    }
    return pools.get(pool);
  }
  const chosen = (pool) => (ha.favorites() ?? listOf(pool.dataset.favorites)).filter((id) => tilesOf(pool).has(id));
  const atStart = () => html.classList.contains("at-start");
  // One that is out of reach gives its place to the next. The app is asked for no more of them than it takes, so the start page
  // does not know of those it does not show.
  function inReach(pool, most = Infinity) {
    const list = [];
    for (const id of chosen(pool)) {
      if (list.length === most) break;
      if (!isGone(tilesOf(pool).get(id))) list.push(id);
    }
    return list;
  }
  // What is in its place already is left alone, with its focus and the finger on it.
  const inOrder = (parent, children) => children.forEach((child, place) => {
    if (parent.children[place] !== child) parent.insertBefore(child, parent.children[place] ?? null);
  });
  // A list with open items, lit by data-mark, stands out among the favorites, but it is not on.
  const countAgain = draw("[data-fav-count]", (line) => {
    const pool = favorites();
    if (!pool) return;
    const count = (atStart() ? chosen : inReach)(pool).length;
    const on = all("[data-fav]:not([data-mark])", pool).filter(isLit).length;
    setText(line, count ? `${T.favorites(count)} · ${on ? T.count(on) : T.allOff}` : T.noFavorites);
  }, { last: true });
  function arrange(pool) {
    const list = inReach(pool, atStart() ? HOME : undefined);
    const tiles = list.map((id) => tilesOf(pool).get(id));
    // The page marks a tile that comes in as on right after this pass.
    if (tiles.some((tile) => !tile.isConnected)) countAgain();
    for (const tile of all("[data-fav]", pool)) if (!tiles.includes(tile)) tile.remove();
    inOrder(pool, tiles);
  }
  const arrangeAgain = draw("[data-favorites]", arrange);
  // Also where their view does not show: a more-info view that comes back with the page goes by the tile it was opened from.
  addEventListener("malu-modules", () => all("[data-favorites]").forEach(arrange));

  // The sheet where the user chooses and orders them has a row for each tile, in three parts under a word each. A row stays
  // the same element wherever it goes, and keeps the focus.
  let rows = new Map();
  let parts = [];
  const finds = new WeakMap();
  const fold = (text) => String(text ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/ß/g, "ss");
  function rowOf(id, tile) {
    const name = tile.querySelector(".name")?.textContent ?? String(friendly(id));
    const row = made(`<div class="tile ${TINTS.find((tint) => tile.classList.contains(tint)) ?? ""}" data-choice="${esc(id)}">`
      + `<button class="press"><span class="text"><span class="name">${esc(name)}</span><span class="status"></span></span></button>`
      + `<span class="keys"><button data-move="-1" aria-label="${esc(T.moveUp)}">${svg("up")}</button>`
      + `<button data-move="1" aria-label="${esc(T.moveDown)}">${svg("down")}</button></span></div>`);
    const icon = tile.querySelector(".icon");
    if (icon) row.firstElementChild.prepend(icon.cloneNode(true));
    finds.set(row, fold([name, tile.dataset.where, id].join(" ")));
    return row;
  }
  function fillSheet() {
    rows = new Map(Array.from(tilesOf(favorites()), ([id, tile]) => [id, rowOf(id, tile)]));
    parts = [T.onStart, T.onlyFavorites, T.moreDevices].map((text) => ({ label: made(`<h3>${esc(text)}</h3>`), rows: [] }));
    favoritesSheet().querySelector(".grid").replaceChildren();
    sortSheet();
  }
  function sortSheet() {
    const list = chosen(favorites());
    const others = [...rows.keys()].filter((id) => !list.includes(id));
    const last = inReach(favorites(), HOME)[HOME - 1];
    const ends = last ? list.indexOf(last) + 1 : list.length;
    [list.slice(0, ends), list.slice(ends), others].forEach((ids, part) => { parts[part].rows = ids.map((id) => rows.get(id)); });
    for (const [id, row] of rows) {
      const place = list.indexOf(id);
      const tile = tilesOf(favorites()).get(id);
      setText(row.querySelector(".status"), [tile.dataset.where, place >= 0 && isGone(tile) && word("unavailable")].filter(Boolean).join(" · "));
      row.classList.toggle("on", place >= 0);
      row.querySelector(".press").setAttribute("aria-pressed", place >= 0);
      row.querySelector('[data-move="-1"]').setAttribute("aria-disabled", place === 0);
      row.querySelector('[data-move="1"]').setAttribute("aria-disabled", place === list.length - 1);
    }
    const focused = document.activeElement;
    inOrder(favoritesSheet().querySelector(".grid"), parts.flatMap((part) => [part.label, ...part.rows]));
    if (focused !== document.activeElement) focused.focus({ preventScroll: true });
    search();
  }
  function search() {
    const text = searchField()?.value ?? "";
    const words = fold(text).split(/\s+/).filter(Boolean);
    for (const row of rows.values()) {
      row.hidden = !words.every((each) => finds.get(row).includes(each));
      row.querySelector(".keys").hidden = words.length > 0 || !row.classList.contains("on");
    }
    for (const part of parts) part.label.hidden = part.rows.every((row) => row.hidden);
    favoritesSheet().querySelector(".found")?.toggleAttribute("hidden", parts.some((part) => !part.label.hidden));
    favoritesSheet().querySelector(".search .clear")?.toggleAttribute("hidden", !text);
  }

  function choose(list) {
    ha.setFavorites(list);
    arrangeAgain();
    sortSheet();
  }
  // A quick next tap in the same place goes on with the favorite that the last one moved away from there.
  const AGAIN = 1000;
  let moved = null;
  function move(id, by) {
    const list = chosen(favorites());
    const from = list.indexOf(id);
    const now = performance.now();
    if (moved?.from !== from || moved.by !== by || now - moved.at > AGAIN) moved = { id, from, by };
    moved.at = now;
    const to = list.indexOf(moved.id) + by;
    if (to < 0 || to >= list.length) return;
    const next = list.filter((each) => each !== moved.id);
    next.splice(to, 0, moved.id);
    choose(next);
  }
  document.addEventListener("click", (event) => {
    const id = event.target.closest?.("[data-choice]")?.dataset.choice;
    if (!id || !favoritesSheet()?.contains(event.target)) return;
    const key = event.target.closest("[data-move]");
    const list = chosen(favorites());
    if (key) move(id, Number(key.dataset.move));
    else if (event.target.closest(".press")) choose(list.includes(id) ? list.filter((each) => each !== id) : [...list, id]);
  });
  document.addEventListener("toggle", (event) => {
    if (event.newState !== "open" || event.target !== favoritesSheet()) return;
    const field = searchField();
    if (field) field.value = "";
    fillSheet();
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

  // A room shows the picture of its area, found by the first word that is known: an area's ID, name or alias, compared as
  // slugs.
  const slug = (text) => fold(text).replace(/[^a-z0-9]+/g, "_").replace(/^_|_$/g, "");
  const areaPictures = answers("malu.rooms", () => ha.areas().then((areas) => {
    const pictures = {};
    for (const { area_id: id, name, aliases, picture } of areas) {
      if (!picture) continue;
      for (const each of [id, slug(name), ...(Array.isArray(aliases) ? aliases.map(slug) : [])]) {
        if (each) pictures[each] ??= String(picture).replace(/\/original$/, "/512x512");
      }
    }
    return pictures;
  }), {
    kept: (pictures) => Object.fromEntries(Object.entries(pictures ?? {}).filter(([, picture]) => onServer(picture))),
  });
  draw(".room[data-area]", (room) => {
    const pictures = areaPictures("") ?? {};
    setPicture(room.querySelector(".picture img"), room.dataset.area.split(/\s+/).map((name) => pictures[name]).find(Boolean));
  });
  // A card asks for the photo of a room by its name, however that writes an umlaut, and by its entity for the face of a person
  // or the cover of what plays.
  const spelled = (name) => slug(name).replace(/(?<=[aou])e/g, "");
  draw("img[data-picture-of]", (image) => {
    const of = image.dataset.pictureOf;
    const room = of.replace(/^area\./, "");
    if (of === room && valid(of)) return setPicture(image, domainOf(of) === "media_player" ? cover(ha.entity(of)?.attributes ?? {}) : ha.attr(of, "entity_picture"));
    setPicture(image, Object.entries(areaPictures("") ?? {}).find(([name]) => spelled(name) === spelled(room))?.[1]);
  });

  function hsColor([hue, saturation]) {
    const s = Math.min(100, Math.max(0, saturation)) / 100;
    const f = (n) => {
      const k = (n + hue / 60) % 6;
      return 255 * (1 - s * Math.max(0, Math.min(k, 4 - k, 1)));
    };
    return [f(5), f(3), f(1)].map(clamp);
  }
  function xyColor([x, y]) {
    if (!y) return null;
    const X = x / y;
    const Z = (1 - x - y) / y;
    const linear = [X * 1.656492 - 0.354851 - Z * 0.255038, -X * 0.707196 + 1.655397 + Z * 0.036152, X * 0.051713 - 0.121364 + Z * 1.01153];
    const top = Math.max(...linear, 1e-6);
    return linear.map((v) => {
      const c = Math.max(0, v / top);
      return clamp(255 * (c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055));
    });
  }
  function colorOf(settings) {
    if (Array.isArray(settings.rgb_color) && settings.rgb_color.length >= 3) return settings.rgb_color.slice(0, 3).map(clamp);
    if (Array.isArray(settings.hs_color)) return hsColor(settings.hs_color);
    if (Array.isArray(settings.xy_color)) return xyColor(settings.xy_color) || whiteTone(2700);
    if (number(settings.color_temp_kelvin) !== null) return whiteTone(settings.color_temp_kelvin);
    if (number(settings.color_temp) > 0) return whiteTone(1e6 / settings.color_temp);
    return whiteTone(2700);
  }

  const SAND = [243, 236, 226];
  const gradient = (colors) => (colors.length === 1
    ? `linear-gradient(135deg, ${rgb(mix(colors[0], [255, 255, 255], 0.45))}, ${rgb(colors[0])})`
    : `linear-gradient(135deg, ${colors.map(rgb).join(", ")})`);

  // A scene's dot takes the colors of its lights from the scene's settings in Home Assistant. One without settings, as
  // those written in YAML, keeps its tone.
  const TONE = /^linear-gradient\(135deg(?:, rgb\(\d{1,3} \d{1,3} \d{1,3}\)){2,3}\)$/;
  const sceneTone = answers("malu.scenes", (id) => ha.scene(id).then(sceneGradient), {
    kept: (tone) => (tone === "" || TONE.test(tone) ? tone : undefined),
  });
  function sceneGradient(entities) {
    const colors = [];
    for (const [id, settings] of Object.entries(entities ?? {})) {
      if (domainOf(id) !== "light" || !settings || typeof settings !== "object") continue;
      if ((settings.state ?? "on") !== "on") continue;
      const brightness = number(settings.brightness);
      const color = mix(colorOf(settings), SAND, 0.12).map((v) => clamp(v * (brightness === null ? 1 : 0.62 + 0.38 * (brightness / 255))));
      if (!colors.some((known) => Math.hypot(...known.map((v, i) => v - color[i])) < 28)) colors.push(color);
    }
    const sorted = colors.sort((a, b) => a.reduce((s, v) => s + v, 0) - b.reduce((s, v) => s + v, 0)).reverse();
    return sorted.length ? gradient(sorted.slice(0, 3)) : "";
  }
  draw(".scene[data-entity^='scene.']", (scene) => {
    const id = scene.dataset.entity;
    if (valid(id)) scene.querySelector(".dot")?.style.setProperty("--dot", sceneTone(id) ?? "");
  });
});
