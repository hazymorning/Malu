// Malu script: dials. The ring of a heater and of a robot, and the scales of a lamp.
(window.maluStyle ??= []).push((style) => {
  const {
    html, all, refuse, valid, exists, domainOf, listOf, setText, esc, svg, atEdge, decimal, whole, number, temp, percent, word,
    named, besides, pausedBy, FORMATS, draw, showChosen, supports, attributes, live, chips, nameOf, chip, chart, GONE, SETTLE,
    nextStep, isWarmth, isOpening, heaterChart, block, lampTiles, BUILDERS, T, texts, share,
  } = style;

  texts({
    de: {
      white: "Weißton", color: "Farbe", effect: "Effekt", noEffect: "Keiner", lamps: "Lampen",
      kelvins: ["Kerzenlicht", "Warmweiß", "Neutralweiß", "Tageslicht"],
      colors: ["Rot", "Orange", "Gelb", "Grün", "Türkis", "Blau", "Lila", "Rosa"], operation: "Modus", preset: "Profil",
      cooler: "Kühler", warmer: "Wärmer", inside: "Aktuell", goal: "Ziel", targetOf: (name) => `Zieltemperatur ${name}`,
      heatTo: "Heizen bis", coolTo: "Kühlen ab", degreesSaid: (value) => `${value} Grad`, brightness: "Helligkeit",
      brightnessOf: (name) => `Helligkeit ${name}`, darker: "Dunkler", brighter: "Heller",
      whiteOf: (name) => `Weißton ${name}`, colorOf: (name) => `Farbe ${name}`, percentSaid: (value) => `${value} Prozent`,
      roomTemperature: "Raumtemperatur", roomHumidity: "Luftfeuchte", clean: "Saugen", outWord: "unterwegs",
      neverOut: "War nicht unterwegs", resume: "Fortsetzen", suction: "Saugkraft", map: "Karte",
      mapOf: (name) => `Karte von ${name}`,
    },
    en: {
      white: "White", color: "Color", effect: "Effect", noEffect: "None", lamps: "Lights",
      kelvins: ["Candle", "Warm", "Neutral", "Daylight"],
      colors: ["Red", "Orange", "Yellow", "Green", "Turquoise", "Blue", "Purple", "Pink"], operation: "Mode",
      preset: "Preset", cooler: "Cooler", warmer: "Warmer", inside: "Inside", goal: "Target",
      targetOf: (name) => `Target temperature ${name}`, heatTo: "Heat to", coolTo: "Cool to",
      degreesSaid: (value) => `${value} degrees`, brightness: "Brightness", brightnessOf: (name) => `Brightness ${name}`,
      darker: "Darker", brighter: "Brighter", whiteOf: (name) => `White ${name}`, colorOf: (name) => `Color ${name}`,
      percentSaid: (value) => `${value} percent`, roomTemperature: "Room temperature", roomHumidity: "Room humidity",
      clean: "Clean", outWord: "out",
      neverOut: "Never out", resume: "Resume", suction: "Suction", map: "Map", mapOf: (name) => `Map of ${name}`,
    },
  });

  const clamp = (v) => Math.round(Math.min(255, Math.max(0, v)));
  // White light in soft tones that read on the page, from candle to daylight; between two anchors the tones blend.
  const WHITES = [[2200, [227, 150, 72]], [2700, [233, 176, 104]], [4000, [236, 218, 188]], [5500, [212, 221, 228]], [6500, [170, 196, 222]]];
  function whiteTone(kelvin) {
    const upper = WHITES.findIndex(([each]) => each >= kelvin);
    if (upper <= 0) return [...WHITES[upper < 0 ? WHITES.length - 1 : 0][1]];
    const [[from, low], [to, high]] = [WHITES[upper - 1], WHITES[upper]];
    const share = (kelvin - from) / (to - from);
    return low.map((value, i) => Math.round(value + (high[i] - value) * share));
  }
  const mix = (a, b, share) => a.map((v, i) => clamp(v * (1 - share) + b[i] * share));
  const rgb = (color) => `rgb(${color.join(" ")})`;

  // Dials: a heater's ring, and a light's brightness, white and color on scales. A finger turns the knob or slides along
  // a scale, minus and plus step, and so do the keyboard's keys; meanwhile the face shows large what will be set. A
  // heater hears of its target as the finger lets go or once the taps pause, a light already while the finger slides.
  // What a dial sends, the runtime shows ahead of Home Assistant; a refused change shakes the dial, and it shows what is.
  const RING = { size: 320, outer: 152, knob: 140, sweep: 270 };
  const QUIET = 700;
  const LIVE = 300;
  const ASIDE = 6;
  const COLOR_MODES = ["hs", "xy", "rgb", "rgbw", "rgbww"];
  const ringPoint = (share, radius) => {
    const turn = ((share - 0.5) * RING.sweep * Math.PI) / 180;
    return [RING.size / 2 + radius * Math.sin(turn), RING.size / 2 - radius * Math.cos(turn)];
  };
  const bell = (distance, width) => (distance >= width ? 0 : (1 + Math.cos((Math.PI * distance) / width)) / 2);
  const shareOf = (value, r) => Math.min(1, Math.max(0, (value - r.low) / (r.high - r.low)));
  const snapped = (value, r) => Math.min(r.high, Math.max(r.low, Number((Math.round(value / r.stride) * r.stride).toFixed(2))));
  // A dial moves only from its first picture on.
  const placing = new WeakSet();
  const placeSoon = (dial) => {
    if (placing.has(dial)) return;
    placing.add(dial);
    requestAnimationFrame(() => requestAnimationFrame(() => dial.classList.add("placed")));
  };
  const painted = new WeakMap();
  const dialFace = (unit, label, note = "") => `<div class="dial-face"><p class="dial-label">${label.map((part) => `<span class="${part}"></span>`).join("")}</p>`
    + `<p class="dial-value"><span class="number"></span><span class="unit">${unit}</span></p><p class="dial-note">${note}</p></div>`;
  const showValue = (holder, text, measured) => {
    setText(holder.querySelector(".dial-value .number"), text);
    const unit = holder.querySelector(".dial-value .unit");
    if (unit.hidden === measured) unit.hidden = !measured;
  };
  const dialKey = (step, label, icon) => `<button class="round key" data-dial-step="${step}" aria-label="${esc(label)}">${svg(icon)}</button>`;

  // The heater's ring: a tick every half degree, longer every degree and every five. Around the knob the ticks swell
  // evenly and leave it a gap; up to it they take the tint, and where the room has yet to warm while it heats they pulse.
  // A dot marks the room's temperature: the dial's data-room sensor, else the heater's own reading. While one that says what
  // it does rests for a window of data-openings, the ring is that of a heater that is off, and says what stands open.
  const TICK = { half: 9, whole: 13, five: 19, peak: 27, calm: 12, reach: 30, gap: 8.5, room: 116 };
  const RANGE = ["target_temp_low", "target_temp_high"];
  function heatReading(id, sensor, openings = []) {
    const entity = exists(id) ? ha.entity(id) : null;
    const a = entity?.attributes ?? {};
    const stride = number(a.target_temp_step) || 0.5;
    const low = number(a.min_temp) ?? 7;
    const high = Math.max(number(a.max_temp) ?? 35, low + stride);
    const gone = !entity || GONE.has(entity.state);
    const off = gone || entity.state === "off";
    const value = number(a.temperature);
    const room = number(exists(sensor) ? ha.state(sensor) : a.current_temperature);
    // A device that heats and cools may keep the room between two temperatures, in place of one.
    const range = !off && value === null && RANGE.every((end) => number(a[end]) !== null) ? RANGE.map((end) => number(a[end])) : null;
    const open = entity ? pausedBy(entity, openings) : "";
    const paused = open !== "" && !off && a.hvac_action !== undefined;
    return { state: entity?.state, action: a.hvac_action, open, paused, low, high, stride, near: stride / 2, room, value, range, gone, off,
      resting: off || paused || value === null };
  }
  function heatDial(id, name, room, openings) {
    const r = heatReading(id, room);
    const every = r.high - r.low > 40 ? 1 : 0.5;
    const lines = [];
    for (let value = r.low; value <= r.high + 0.001; value += every) {
      const [x, y] = ringPoint(shareOf(value, r), RING.outer);
      lines.push(`<line data-value="${value.toFixed(1)}" x1="${x.toFixed(1)}" y1="${y.toFixed(1)}"/>`);
    }
    return `<div class="dial heat"${attributes({ "data-dial": id, "data-kind": "heat", "data-room": room, "data-openings": openings.join(" ") })}>`
      + `<svg class="dial-scale" viewBox="0 0 ${RING.size} ${RING.size}" aria-hidden="true"><g class="dial-ticks">${lines.join("")}</g>`
      + `<circle class="dial-room" r="2.5" hidden/></svg>`
      + dialFace("°", ["where", "doing"])
      + `<div class="dial-knob"><div class="dial-grip" role="slider" tabindex="0" aria-label="${esc(T.targetOf(name))}"></div></div>`
      + `<div class="dial-keys">${dialKey(-1, T.cooler, "minus")}${dialKey(1, T.warmer, "plus")}</div></div>`;
  }
  const tickLength = (value) => (Math.abs(value % 5) < 0.01 ? TICK.five : Math.abs(value % 1) < 0.01 ? TICK.whole : TICK.half);
  function paintHeat(holder, r, target, large) {
    holder.classList.toggle("resting", r.resting);
    holder.classList.toggle("cool", r.state === "cool" || r.action === "cooling");
    holder.classList.toggle("warming", !r.resting && r.action === "heating");
    holder.classList.toggle("paused", !large && r.open !== "");
    const doing = r.gone ? word(r.state ?? "unavailable") : r.paused ? word("off")
      : ["heating", "cooling"].includes(r.action) ? word(r.action) : ["off", "auto"].includes(r.state) ? word(r.state) : "";
    setText(holder.querySelector(".doing"), large ? T.goal : doing);
    setText(holder.querySelector(".where"), large ? "" : T.inside);
    const big = large ? target : r.room;
    showValue(holder, big === null ? "–" : decimal.format(big), big !== null);
    const goal = r.paused ? "" : r.range ? T.target(T.range(...r.range.map(temp))) : r.resting ? "" : T.target(temp(target));
    setText(holder.querySelector(".dial-note"), large ? (r.room === null ? "" : `${T.inside} ${temp(r.room)}`)
      : [r.open, goal].filter(Boolean).join(" · "));
    const knobAt = r.resting || target === null ? null : shareOf(target, r);
    const roomAt = r.room === null || r.room < r.low || r.room > r.high ? null : shareOf(r.room, r);
    for (const line of holder.querySelectorAll(".dial-ticks line")) {
      const value = Number(line.dataset.value);
      const share = shareOf(value, r);
      const away = knobAt === null ? Infinity : Math.abs(share - knobAt) * RING.sweep;
      const lens = TICK.half + (TICK.peak - TICK.half) * bell(away, TICK.reach);
      const even = away <= TICK.calm ? 1 : bell(away - TICK.calm, TICK.reach - TICK.calm);
      const [x, y] = ringPoint(share, RING.outer - (tickLength(value) * (1 - even) + lens * even));
      let kind = "";
      let mix = 20 + 34 * bell(away, 72);
      if (away < TICK.gap) kind = "gap";
      else if (knobAt === null) {
        kind = roomAt !== null && share <= roomAt + 0.001 ? "near" : "";
        mix = kind ? 64 : 20;
      } else if (share <= knobAt + 0.001) {
        kind = roomAt !== null && share > roomAt + 0.001 ? "due" : "lit";
        mix = 42 + 58 * (knobAt ? share / knobAt : 1);
      }
      const drawn = `${x.toFixed(1)} ${y.toFixed(1)} ${kind} ${Math.round(mix)}`;
      if (painted.get(line) === drawn) continue;
      painted.set(line, drawn);
      line.setAttribute("x2", x.toFixed(1));
      line.setAttribute("y2", y.toFixed(1));
      if (kind) line.setAttribute("class", kind);
      else line.removeAttribute("class");
      line.style.setProperty("--mix", `${Math.round(mix)}%`);
    }
    const dot = holder.querySelector(".dial-room");
    dot.toggleAttribute("hidden", roomAt === null);
    if (roomAt !== null) {
      const [x, y] = ringPoint(roomAt, TICK.room);
      dot.setAttribute("cx", x.toFixed(1));
      dot.setAttribute("cy", y.toFixed(1));
      dot.classList.toggle("under", knobAt !== null && Math.abs(roomAt - knobAt) * RING.sweep < TICK.calm + 4);
    }
    holder.querySelector(".dial-knob").style.rotate = `${(((target === null ? 0 : shareOf(target, r)) - 0.5) * RING.sweep).toFixed(2)}deg`;
  }

  // A light: its brightness large over a scale with a tick every five percent, longer every quarter, and below it the
  // key that switches it, with darker and brighter beside it. Off, a finger on the scale switches it on where it lands.
  // A light that cannot dim has only the key.
  const LINE = { every: 5, short: 12, long: 20, peak: 34, calm: 16, reach: 64, clear: 11, open: 18, width: 2.5 };
  function lightReading(id) {
    const entity = exists(id) ? ha.entity(id) : null;
    const a = entity?.attributes ?? {};
    const modes = Array.isArray(a.supported_color_modes) ? a.supported_color_modes : [];
    const on = entity?.state === "on";
    const brightness = number(a.brightness);
    const gone = !entity || GONE.has(entity.state);
    return { state: entity?.state, gone, on, dims: !modes.length || modes.some((mode) => mode !== "onoff"), low: 1, high: 100,
      stride: 1, near: 1.5, value: on ? (brightness === null ? 100 : Math.max(1, Math.round((brightness / 255) * 100))) : null, resting: gone };
  }
  const ticksOf = (tone) => Array.from({ length: 100 / LINE.every + 1 }, (_, i) => `<i data-at="${i * LINE.every}"${tone ? ` style="--tone: ${tone(i * LINE.every / 100)}"` : ""}></i>`).join("");
  const scaleOf = (label, tone) => `<div class="dimmer-scale" role="slider" tabindex="0" aria-label="${esc(label)}">`
    + `<div class="dimmer-ticks">${ticksOf(tone)}<span class="dimmer-knob"></span></div></div>`;
  function lightDial(id, name, { action, params }) {
    const { dims } = lightReading(id);
    return `<div class="dimmer${dims ? "" : " plain"}" data-dial="${esc(id)}" data-kind="light">`
      + `<div class="dimmer-face"><p class="dial-label"></p><p class="dial-value"><span class="number"></span><span class="unit">%</span></p>`
      + `<p class="dial-note"></p></div>${dims ? scaleOf(T.brightnessOf(name)) : ""}<div class="dimmer-keys">${dims ? dialKey(-1, T.darker, "minus") : ""}`
      + `<button class="round key power"${attributes({ "data-entity": id, "data-action": action || "light.toggle", "data-params": params, "aria-label": T.power })}>${svg("power")}</button>`
      + `${dims ? dialKey(1, T.brighter, "plus") : ""}</div></div>`;
  }
  // Around the knob the ticks swell evenly and leave it a gap; further out the scale's rhythm returns.
  function tickShape(tick, away) {
    const lens = LINE.short + (LINE.peak - LINE.short) * bell(away, LINE.reach);
    const even = away <= LINE.calm ? 1 : bell(away - LINE.calm, LINE.reach - LINE.calm);
    const length = (Number(tick.dataset.at) % 25 ? LINE.short : LINE.long) * (1 - even) + lens * even;
    return { length, seen: Math.min(1, Math.max(0, (away - LINE.clear) / (LINE.open - LINE.clear))) };
  }
  function placeKnob(holder, at) {
    const place = at === null ? "" : String(at);
    if (holder.style.getPropertyValue("--at") !== place) holder.style.setProperty("--at", place);
  }
  function paintTicks(holder, at, lit) {
    const ticks = holder.querySelector(".dimmer-ticks");
    if (!ticks) return;
    const span = Math.max(ticks.clientWidth - LINE.width, 1);
    for (const tick of ticks.children) {
      if (tick.localName !== "i") continue;
      const share = Number(tick.dataset.at) / 100;
      const away = at === null ? Infinity : Math.abs(share - at) * span;
      const { length, seen } = tickShape(tick, away);
      const on = lit && at !== null && share <= at + 0.001;
      const mix = on ? 42 + 58 * (at ? share / at : 1) : 20 + 34 * bell(away, 160);
      const drawn = `${length.toFixed(1)} ${seen.toFixed(2)} ${on ? 1 : 0} ${Math.round(mix)}`;
      if (painted.get(tick) === drawn) continue;
      painted.set(tick, drawn);
      tick.style.height = `${length.toFixed(1)}px`;
      tick.style.opacity = seen < 1 ? seen.toFixed(2) : "";
      tick.classList.toggle("lit", on);
      if (lit) tick.style.setProperty("--mix", `${Math.round(mix)}%`);
    }
  }
  function paintLight(holder, r, level, large) {
    const shown = !r.gone && r.dims && (r.on || large) && level !== null;
    holder.classList.toggle("lit", shown);
    holder.classList.toggle("resting", r.resting);
    setText(holder.querySelector(".dial-label"), shown ? T.brightness : "");
    showValue(holder, r.gone ? "–" : shown ? whole.format(level) : word(r.on ? "on" : "off"), shown);
    setText(holder.querySelector(".dial-note"), r.gone ? word(r.state ?? "unavailable") : "");
    const power = holder.querySelector(".power");
    if (power.getAttribute("aria-pressed") !== String(r.on)) power.setAttribute("aria-pressed", String(r.on));
    const at = shown ? level / 100 : null;
    placeKnob(holder, at);
    paintTicks(holder, at, true);
  }

  // White and color lie on scales like the brightness, each tick in its own tone and the knob in the chosen one. The
  // knob shows on the scale of the mode the light is in; a finger on the other scale switches the light over.
  const hueTone = (hue) => `hsl(${Math.round(hue)} 62% 56%)`;
  const HUES = [[15, 0], [40, 1], [70, 2], [160, 3], [195, 4], [250, 5], [290, 6], [345, 7], [360, 0]];
  const hueName = (hue) => T.colors[HUES.find(([upto]) => hue < upto)?.[1] ?? 0];
  const kelvinSaid = (kelvin) => {
    const index = kelvin < 2450 ? 0 : kelvin < 3350 ? 1 : kelvin < 4750 ? 2 : 3;
    return `${T.kelvins[index]} · ${Math.round(kelvin / 100) * 100} K`;
  };
  function toneReading(id, read) {
    const entity = exists(id) ? ha.entity(id) : null;
    const gone = !entity || GONE.has(entity.state);
    return { state: entity?.state, gone, resting: gone, on: entity?.state === "on", ...read(entity?.attributes ?? {}, entity?.state === "on") };
  }
  const whiteReading = (id) => toneReading(id, (a, on) => {
    const low = number(a.min_color_temp_kelvin) ?? 2000;
    const high = Math.max(number(a.max_color_temp_kelvin) ?? 6500, low + 100);
    const kelvin = number(a.color_temp_kelvin) ?? (number(a.color_temp) > 0 ? 1e6 / a.color_temp : null);
    const active = on && a.color_mode === "color_temp" && kelvin !== null;
    return { low, high, stride: 100, near: 80, value: active ? Math.min(high, Math.max(low, kelvin)) : null };
  });
  const hueReading = (id) => toneReading(id, (a, on) => {
    const [hue, saturation] = Array.isArray(a.hs_color) ? a.hs_color.map(Number) : [];
    const active = on && COLOR_MODES.includes(a.color_mode) && Number.isFinite(hue);
    return { low: 0, high: 359, stride: 1, near: 6, value: active ? Math.round(hue) % 360 : null, saturation: active ? saturation : null };
  });
  function toneScale(id, kind, label) {
    const r = DIALS[kind].read(id);
    return `<div class="dimmer tone" data-dial="${esc(id)}" data-kind="${kind}">`
      + `${scaleOf(label, (share) => DIALS[kind].tone(r.low + share * (r.high - r.low)))}</div>`;
  }
  function paintTone(holder, r, value, large) {
    const shown = !r.gone && value !== null && (r.value !== null || large);
    const kind = DIALS[holder.dataset.kind];
    holder.classList.toggle("lit", shown);
    holder.classList.toggle("resting", r.resting);
    setText(holder.closest(".block")?.querySelector(".tone-value"), shown ? kind.say(value) : "");
    const tone = shown ? kind.tone(value) : "";
    if (holder.style.getPropertyValue("--knob") !== tone) holder.style.setProperty("--knob", tone);
    const at = shown ? shareOf(value, r) : null;
    placeKnob(holder, at);
    paintTicks(holder, at, false);
  }

  // An end of a range on a scale of its own. Home Assistant takes both ends together; one that passes the other takes it
  // along.
  const rangeEnd = (index, tint) => ({
    read: (id) => {
      const r = heatReading(id);
      return { ...r, value: r.range?.[index] ?? null, resting: !r.range };
    },
    paint: paintTone, step: (r) => r.stride, tone: () => `var(--${tint})`, say: (value) => (value === null ? word("off") : temp(value)),
    send: (id, value) => ha.call("climate.set_temperature", Object.fromEntries(RANGE.map((end, i) => {
      const other = number(ha.attr(id, end)) ?? value;
      return [end, i === index ? value : i < index ? Math.min(other, value) : Math.max(other, value)];
    })), { entity_id: id }),
  });

  const DIALS = {
    heat: {
      read: heatReading, paint: paintHeat, step: (r) => r.stride,
      say: (value) => (value === null ? word("off") : T.degreesSaid(decimal.format(value))),
      send: (id, value) => ha.call("climate.set_temperature", { temperature: value }, { entity_id: id }),
    },
    lowest: rangeEnd(0, "heat"),
    highest: rangeEnd(1, "air"),
    light: {
      read: lightReading, paint: paintLight, step: () => 5, live: true,
      say: (value) => (value === null ? word("off") : T.percentSaid(whole.format(value))),
      send: (id, value) => ha.call("light.turn_on", { brightness_pct: value }, { entity_id: id }),
    },
    white: {
      read: whiteReading, paint: paintTone, step: () => 100, page: () => 500, live: true, tone: (value) => rgb(whiteTone(value)),
      say: (value) => (value === null ? word("off") : kelvinSaid(value)),
      send: (id, value) => ha.call("light.turn_on", { color_temp_kelvin: Math.round(value) }, { entity_id: id }),
    },
    hue: {
      read: hueReading, paint: paintTone, step: () => 10, page: () => 30, live: true, tone: hueTone,
      say: (value) => (value === null ? word("off") : hueName(value)),
      apart: (a, b) => Math.min(Math.abs(a - b), 360 - Math.abs(a - b)),
      send: (id, value) => {
        const saturation = hueReading(id).saturation;
        return ha.call("light.turn_on", { hs_color: [value, saturation >= 25 ? saturation : 80] }, { entity_id: id });
      },
    },
  };
  const kindOf = (holder) => DIALS[holder.dataset.kind];
  const readingOf = (holder) => kindOf(holder).read(holder.dataset.dial, holder.dataset.room, listOf(holder.dataset.openings));
  const apart = (kind, a, b) => (kind.apart ? kind.apart(a, b) : Math.abs(a - b));
  // White and color are one setting of a light: what one scale sends ends a turn the other still waits on.
  const rivalsOf = (holder) => (holder.classList.contains("tone")
    ? all(".dimmer.tone").filter((other) => other !== holder && other.dataset.dial === holder.dataset.dial) : []);

  // A turn in progress, for each dial: the value it shows, until when it shows it large, and when it last sent. Its last
  // value is where the entity is headed: what it was as the turn began, then what the turn sent.
  const turns = new WeakMap();
  function paintDial(holder) {
    const kind = kindOf(holder);
    if (!kind) return;
    const r = readingOf(holder);
    let turn = turns.get(holder);
    const now = performance.now();
    if (turn && !turn.held && !turn.timer && turn.sent && now > turn.large) {
      turns.delete(holder);
      turn = null;
    }
    const value = turn ? turn.value : r.value;
    const large = Boolean(turn) && (turn.held || Boolean(turn.timer) || now < turn.large);
    holder.classList.toggle("turning", Boolean(turn?.held));
    kind.paint(holder, r, value, large);
    const handle = holder.querySelector("[role='slider']");
    if (handle) {
      const said = { "aria-valuemin": r.low, "aria-valuemax": r.high, "aria-valuenow": value ?? "", "aria-valuetext": kind.say(value) };
      for (const [name, each] of Object.entries(said)) if (handle.getAttribute(name) !== String(each)) handle.setAttribute(name, String(each));
      handle.tabIndex = r.resting ? -1 : 0;
    }
    const [minus, plus] = holder.querySelectorAll("[data-dial-step]");
    if (minus) minus.disabled = r.resting || value === null || value <= r.low;
    if (plus) plus.disabled = r.resting || (value !== null && value >= r.high);
    placeSoon(holder);
  }

  const repaint = draw("[data-dial]", paintDial);
  addEventListener("resize", repaint);

  function sendTurn(holder, final = true) {
    const turn = turns.get(holder);
    if (!turn) return;
    const kind = kindOf(holder);
    const r = readingOf(holder);
    const now = performance.now();
    clearTimeout(turn.timer);
    turn.timer = 0;
    if (final) Object.assign(turn, { sent: true, large: now + SETTLE });
    if (number(turn.last) === null || apart(kind, turn.last, turn.value) >= r.near / 3) {
      turn.last = turn.value;
      turn.at = now;
      for (const other of rivalsOf(holder)) {
        clearTimeout(turns.get(other)?.timer);
        turns.delete(other);
        repaint(other);
      }
      kind.send(holder.dataset.dial, turn.value).catch(() => {
        turns.delete(holder);
        refuse(holder);
        repaint(holder);
      });
    }
    if (final) setTimeout(() => repaint(holder), SETTLE + 50);
    repaint(holder);
  }
  // Keys move the value at once and send it once they pause.
  function nudge(holder, value) {
    const r = readingOf(holder);
    if (r.resting) return;
    const turn = turns.get(holder) ?? { last: r.value };
    clearTimeout(turn.timer);
    turns.set(holder, { ...turn, value: snapped(value, r), held: false, sent: false, large: performance.now() + QUIET + SETTLE,
      timer: setTimeout(() => sendTurn(holder), QUIET) });
    repaint(holder);
  }
  const valueOf = (holder) => turns.get(holder)?.value ?? readingOf(holder).value;
  const dialOf = (element) => {
    const holder = element?.closest("[data-dial]");
    return holder && kindOf(holder) ? holder : null;
  };
  addEventListener("click", (event) => {
    const key = event.target.closest?.("[data-dial-step]");
    const holder = dialOf(key);
    if (!holder || key.disabled) return;
    const kind = kindOf(holder);
    const r = readingOf(holder);
    const from = valueOf(holder) ?? 0;
    const by = kind.step(r);
    const down = Number(key.dataset.dialStep) < 0;
    // Steps larger than the dial's own land on whole steps.
    const to = by > r.stride ? nextStep(from, by, down) : from + (down ? -by : by);
    ha.haptic();
    nudge(holder, to);
  });
  // The light's key switches it, and the dial shows at once what is, not what was being set.
  addEventListener("click", (event) => {
    const holder = dialOf(event.target.closest?.("[data-action]"));
    if (!holder) return;
    clearTimeout(turns.get(holder)?.timer);
    turns.delete(holder);
    repaint(holder);
  });
  addEventListener("keydown", (event) => {
    const holder = dialOf(event.target.closest?.("[role='slider']"));
    if (!holder) return;
    const kind = kindOf(holder);
    const r = readingOf(holder);
    const from = valueOf(holder) ?? r.low;
    const page = kind.page?.(r) ?? (kind.step(r) > r.stride ? 10 : 1);
    const to = { ArrowUp: from + r.stride, ArrowRight: from + r.stride, ArrowDown: from - r.stride, ArrowLeft: from - r.stride,
      PageUp: from + page, PageDown: from - page, Home: r.low, End: r.high }[event.key];
    if (to === undefined) return;
    event.preventDefault();
    nudge(holder, to);
  });

  // A finger turns the knob around the ring; at the opening below it stays at the end it came from. On a scale a finger
  // that moves sideways takes the knob along, one that moves up or down scrolls the page, and a tap sets the value where
  // it lands. Let go or taken away by the system, the dial keeps the value where the finger was.
  let grasp = null;
  const scaleShare = (holder, x) => {
    const box = holder.querySelector(".dimmer-ticks").getBoundingClientRect();
    return Math.min(1, Math.max(0, (x - box.left - LINE.width / 2) / Math.max(box.width - LINE.width, 1)));
  };
  function ringShare(holder, event, before) {
    const box = holder.getBoundingClientRect();
    const angle = (Math.atan2(event.clientX - (box.left + box.width / 2), box.top + box.height / 2 - event.clientY) * 180) / Math.PI;
    if (Math.abs(angle) > RING.sweep / 2) return before < 0.5 ? 0 : 1;
    const share = angle / RING.sweep + 0.5;
    return Math.abs(share - before) > 0.5 ? null : share;
  }
  const valueAt = (r, share) => snapped(r.low + share * (r.high - r.low), r);
  function take(holder, value, last) {
    const turn = turns.get(holder) ?? { last };
    clearTimeout(turn.timer);
    turns.set(holder, { ...turn, value, held: true, timer: 0, sent: false, large: performance.now() + SETTLE });
    repaint(holder);
  }
  addEventListener("pointerdown", (event) => {
    const handle = event.target.closest?.(".dial-grip, .dimmer-scale");
    const holder = dialOf(handle);
    if (!holder || event.button > 0 || !event.isPrimary || atEdge(event)) return;
    const r = readingOf(holder);
    if (r.resting) return;
    const ring = handle.matches(".dial-grip");
    const value = valueOf(holder);
    grasp = { holder, handle, ring, pointer: event.pointerId, x: event.clientX, moving: ring, start: r.value,
      share: value === null ? 0 : shareOf(value, r) };
    if (!ring) return;
    event.preventDefault();
    handle.setPointerCapture?.(event.pointerId);
    take(holder, value ?? r.low, r.value);
  });
  addEventListener("pointermove", (event) => {
    if (!grasp || event.pointerId !== grasp.pointer) return;
    const { holder, handle, ring } = grasp;
    const kind = kindOf(holder);
    const r = readingOf(holder);
    if (!grasp.moving) {
      if (Math.abs(event.clientX - grasp.x) < ASIDE) return;
      grasp.moving = true;
      handle.setPointerCapture?.(event.pointerId);
      take(holder, valueOf(holder) ?? valueAt(r, scaleShare(holder, event.clientX)), grasp.start);
    }
    const share = ring ? ringShare(holder, event, grasp.share) : scaleShare(holder, event.clientX);
    if (share === null) return;
    if (ring) grasp.share = share;
    const value = valueAt(r, share);
    const turn = turns.get(holder);
    if (!turn || turn.value === value) return;
    const tick = (each) => Math.floor((shareOf(each, r) * 100) / LINE.every);
    if (ring || tick(turn.value) !== tick(value)) ha.haptic();
    turn.value = value;
    if (kind.live) {
      clearTimeout(turn.timer);
      const wait = turn.at === undefined ? 0 : LIVE - (performance.now() - turn.at);
      if (wait <= 0) sendTurn(holder, false);
      else turn.timer = setTimeout(() => sendTurn(holder, false), wait);
    }
    repaint(holder);
  });
  function letGoOfDial(event) {
    if (!grasp || event.pointerId !== grasp.pointer) return;
    const { holder, moving, start } = grasp;
    grasp = null;
    const ends = event.type === "pointerup";
    if (!moving) {
      if (!ends) return;
      take(holder, valueAt(readingOf(holder), scaleShare(holder, event.clientX)), start);
    }
    const turn = turns.get(holder);
    if (!turn) return;
    turn.held = false;
    if (ends) ha.haptic();
    sendTurn(holder);
  }
  addEventListener("pointerup", letGoOfDial);
  addEventListener("pointercancel", letGoOfDial);

  // A robot's card lists its sensors: a battery, a share of the work done, and a text such as the room it is in.
  function vacuumReading(id, listed) {
    const state = ha.state(id) ?? "unavailable";
    const sensors = listed.filter(exists);
    const battery = sensors.find((each) => ha.attr(each, "device_class") === "battery");
    const progress = sensors.find((each) => each !== battery && ha.attr(each, "unit_of_measurement") === "%");
    const place = sensors.find((each) => domainOf(each) === "sensor" && number(ha.state(each)) === null
      && ha.attr(each, "device_class") !== "timestamp" && !GONE.has(ha.state(each)) && String(ha.state(each)).toLowerCase() !== "none");
    return {
      state, battery: number(battery ? ha.state(battery) : ha.attr(id, "battery_level")), charge: battery ?? `${id}:battery_level`,
      place: place ? String(ha.state(place)) : "",
      progress: progress && ["cleaning", "paused"].includes(state) ? number(ha.state(progress)) : null,
    };
  }
  // At its dock it charges or is ready, and at work it says how far it got.
  const charges = ({ state, battery }) => state === "docked" && battery !== null && battery < 100;
  const robotSaid = (reading) => word(charges(reading) ? "charging" : reading.state === "docked" ? "ready" : reading.state);
  FORMATS.vacuum = (entity, value, element) => {
    const reading = vacuumReading(entity.entity_id, besides(element));
    const share = charges(reading) ? reading.battery : reading.progress;
    return share === null ? robotSaid(reading) : `${robotSaid(reading)} · ${percent(share)}`;
  };

  // How full a battery is, as a bar in its shape: data-battery names its sensor, or an attribute as id:attribute.
  const LOW = 20;
  const batteryBar = (source) => `<span class="battery" role="img" data-battery="${esc(source)}" hidden></span>`;
  draw("[data-battery]", (bar) => {
    const [id, attribute] = bar.dataset.battery.split(":");
    const level = valid(id) ? number(attribute ? ha.attr(id, attribute) : ha.state(id)) : null;
    bar.hidden = level === null;
    if (bar.hidden) return;
    bar.style.setProperty("--level", level);
    bar.classList.toggle("low", level < LOW);
    bar.setAttribute("aria-label", `${T.classes.battery} ${percent(level)}`);
  });

  // While it cleans, a ring shows how far it got, around the key that pauses it and sends it on.
  function vacuumDial(id, sensors, charge, key) {
    const [x1, y1] = ringPoint(0, RING.knob);
    const [x2, y2] = ringPoint(1, RING.knob);
    const arc = `M ${x1.toFixed(1)} ${y1.toFixed(1)} A ${RING.knob} ${RING.knob} 0 1 1 ${x2.toFixed(1)} ${y2.toFixed(1)}`;
    const marks = [0.25, 0.5, 0.75].map((share) => {
      const [x, y] = ringPoint(share, RING.knob - 20);
      return `<circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="1.5"/>`;
    }).join("");
    return `<div class="dial vacuum"${attributes({ "data-vacuum": id, "data-sensors": sensors.join(" ") })}>`
      + `<svg class="dial-scale" viewBox="0 0 ${RING.size} ${RING.size}" aria-hidden="true"><path class="dial-track" d="${arc}"/>`
      + `<path class="dial-fill" d="${arc}" pathLength="100"/><g class="dial-marks">${marks}</g></svg>`
      + `${dialFace("%", ["doing", "where"], batteryBar(charge))}<div class="dial-keys">${key}</div></div>`;
  }
  draw("[data-vacuum]", (holder) => {
    const { state, progress, place } = vacuumReading(holder.dataset.vacuum, listOf(holder.dataset.sensors));
    holder.classList.toggle("cleaning", state === "cleaning");
    setText(holder.querySelector(".doing"), word(state));
    setText(holder.querySelector(".where"), place);
    showValue(holder, progress === null ? "–" : whole.format(progress), progress !== null);
    holder.querySelector(".dial-fill").style.strokeDashoffset = `${(100 - Math.min(100, Math.max(0, progress ?? 0))).toFixed(2)}px`;
    placeSoon(holder);
  });

  // Its map has the shape of the last picture until the next has come, so that what lies below keeps its place.
  const SHAPE = "malu.map";
  const shape = (ratio) => html.style.setProperty("--map", ratio);
  shape(localStorage.getItem(SHAPE) ?? "");
  document.addEventListener("load", ({ target }) => {
    if (!target.matches?.(".map > img")) return;
    const ratio = `${target.naturalWidth} / ${target.naturalHeight}`;
    localStorage.setItem(SHAPE, ratio);
    shape(ratio);
  }, true);

  const TONE_VALUE = '<span class="tone-value"></span>';
  function lightBlocks(state, entity) {
    const [id] = state.ids;
    const a = entity.attributes;
    const modes = Array.isArray(a.supported_color_modes) ? a.supported_color_modes : [];
    const parts = [block("", lightDial(id, state.name, { action: state.action, params: state.action ? state.params : undefined }), "dial")];
    if (modes.includes("color_temp")) parts.push(block(T.white, toneScale(id, "white", T.whiteOf(state.name)), "white", TONE_VALUE));
    if (modes.some((mode) => COLOR_MODES.includes(mode))) parts.push(block(T.color, toneScale(id, "hue", T.colorOf(state.name)), "color", TONE_VALUE));
    if (Array.isArray(a.effect_list) && a.effect_list.length) {
      parts.push(block(T.effect, chips(a.effect_list.map((effect) => chip({ id, action: "light.turn_on", params: { effect }, label: effect === "off" || effect === "None" ? T.noEffect : effect, match: { attribute: "effect", value: effect } }))), "effect"));
    }
    const members = Array.isArray(a.entity_id) ? a.entity_id.filter((member) => valid(member) && domainOf(member) === "light" && member !== id) : [];
    parts.push(block(T.lamps, lampTiles(members, state), "lamps"));
    parts.push(block(T.history, chart(id, "band", state.tint), "history"));
    return parts;
  }

  // The mode a heater is in lies at rest too while a window is open, and says that it waits.
  const modeChip = (id, mode, openings) => `<button class="chip"${attributes({ "data-entity": id, "data-action": "climate.set_hvac_mode",
    "data-params": { hvac_mode: mode }, "data-hvac": mode, "data-openings": openings.join(" ") })}>`
    + `<span class="label">${esc(word(mode))}<span class="status"></span></span></button>`;
  draw("[data-hvac]", (key) => {
    const { state, paused } = heatReading(key.dataset.entity, null, listOf(key.dataset.openings));
    const chosen = key.dataset.hvac === state;
    showChosen(key, chosen && !paused);
    setText(key.querySelector(".status"), chosen && paused ? word("paused") : "");
  });

  const HEATING_MODES = new Set(["heat", "heat_cool", "auto"]);
  function climateBlocks(state, entity) {
    const [id, ...sensors] = state.ids;
    const a = entity.attributes;
    const openings = sensors.filter(isOpening);
    const present = sensors.filter((each) => exists(each) && !openings.includes(each));
    const humid = (sensor) => ha.attr(sensor, "device_class") === "humidity";
    const warmth = present.find(isWarmth);
    const parts = [block("", heatDial(id, state.name, warmth, openings), "dial")];
    if (heatReading(id).range) {
      parts.push(block(T.heatTo, toneScale(id, "lowest", `${T.heatTo}, ${state.name}`), "lowest", TONE_VALUE),
        block(T.coolTo, toneScale(id, "highest", `${T.coolTo}, ${state.name}`), "highest", TONE_VALUE));
    }
    const modes = Array.isArray(a.hvac_modes) ? a.hvac_modes : [];
    if (modes.length > 1) {
      parts.push(block(T.operation, chips(modes.map((mode) => modeChip(id, mode, openings))), "operation"));
    }
    const presets = Array.isArray(a.preset_modes) ? a.preset_modes : [];
    if (presets.length) {
      parts.push(block(T.preset, chips(presets.map((preset) => chip({ id, action: "climate.set_preset_mode", params: { preset_mode: preset }, label: named(preset), match: { attribute: "preset_mode", value: preset } }))), "preset"));
    }
    // What it did stands under the temperature of the room, or by itself where nothing tells that.
    const works = a.hvac_action === undefined ? "" : entity.state === "cool" || !modes.some((mode) => HEATING_MODES.has(mode)) ? "cool" : "heat";
    const measured = warmth ?? (number(a.current_temperature) === null ? null : `${id}:current_temperature`);
    if (measured) {
      parts.push(block(T.history, heaterChart(id, measured, openings, works), "temperature"));
    } else if (works) {
      parts.push(block(T.history, chart(id, "band", state.tint, { attribute: "hvac_action", states: "heating preheating cooling", word: T.onWord }), "heating"));
    }
    for (const other of present.filter((sensor) => sensor !== warmth)) {
      const title = humid(other) ? T.roomHumidity : isWarmth(other) ? T.roomTemperature : nameOf(other);
      parts.push(block(title, chart(other, "line", humid(other) ? "air" : "heat"), "reading"));
    }
    return parts;
  }

  // A key as wide as what it belongs to; the first of a card is its main key.
  const wideKey = ([icon, label, action], id, look = "") => `<button class="go${look}"${attributes({ "data-entity": id, "data-action": action })} data-press>`
    + `${svg(icon)}<span class="name">${esc(label)}</span></button>`;
  // A card says what it does and holds the keys that make sense then, until there is something to show on the ring.
  function vacuumBlocks(state, entity) {
    const [id, ...listed] = state.ids;
    const a = entity.attributes;
    const reading = vacuumReading(id, listed);
    const { state: does, progress, place, charge } = reading;
    const [away, underway] = [does !== "docked" && !GONE.has(does), ["cleaning", "returning"].includes(does)];
    const main = underway ? supports(id, "pause") && ["pause", T.pause, "vacuum.pause"]
      : !GONE.has(does) && supports(id, "start") && ["play", does === "paused" ? T.resume : T.clean, "vacuum.start"];
    const home = away && does !== "returning" && supports(id, "home") && ["home", T.dock, "vacuum.return_to_base"];
    const parts = [progress === null
      ? block("", `<div class="chart life robot${away ? " on" : ""}${does === "error" ? " fails" : ""}"><div class="head"><span class="value">${esc(robotSaid(reading))}</span>${batteryBar(charge)}</div>`
        + `${away && place ? `<p class="said">${esc(place)}</p>` : ""}${[main, home].filter(Boolean).map((key, i) => wideKey(key, id, i ? "" : " main")).join("")}</div>`, "head")
      : block("", vacuumDial(id, listed, charge, main ? `<button class="round main"${attributes({ "data-entity": id, "data-action": main[2], "aria-label": main[1] })}>${svg(main[0])}</button>` : "")
        + (home ? wideKey(home, id) : ""), "dial")];
    const speeds = Array.isArray(a.fan_speed_list) ? a.fan_speed_list.map(String) : [];
    if (supports(id, "fanSpeed") && speeds.length > 1) {
      parts.push(block(T.suction, chips(speeds.map((speed) => chip({
        id, action: "vacuum.set_fan_speed", params: { fan_speed: speed }, label: named(speed), match: { attribute: "fan_speed", value: speed },
      }))), "suction"));
    }
    for (const map of listed.filter((each) => domainOf(each) === "image")) {
      parts.push(block(T.map, `<figure class="map"><img data-camera="${esc(map)}" alt="${esc(T.mapOf(state.name))}"></figure>`, "map"));
    }
    parts.push(block(T.history, chart(id, "band", state.tint, { word: T.outWord, none: T.neverOut, states: "cleaning returning" }), "history"));
    return parts;
  }
  Object.assign(BUILDERS, { light: lightBlocks, climate: climateBlocks, vacuum: vacuumBlocks });

  share({ clamp, whiteTone, mix, rgb, batteryBar });
});
