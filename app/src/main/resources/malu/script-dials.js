// Malu script: dials. The rings of a heater, of a lamp and of a robot.
(window.maluStyle ??= []).push((style) => {
  const {
    html, refuse, valid, exists, domainOf, listOf, set, setText, esc, svg, atEdge, decimal, whole, number, temp, percent, word,
    named, besides, pausedBy, FORMATS, draw, showChosen, supports, attributes, grid, chips, nameOf, chip,
    chart, GONE, dragAs, leverOf, moveTo, levelRow, SETTLE, isWarmth, isOpening, heaterChart, block, lampTiles, BUILDERS, T,
    texts, share,
  } = style;

  texts({
    de: {
      brightness: "Helligkeit", white: "Weiß\u00ADton", color: "Farbe", choose: "Wählen", effect: "Effekt", noEffect: "Keiner", lamps: "Lampen",
      kelvins: ["Kerzenlicht", "Warmweiß", "Neutralweiß", "Tageslicht"],
      colors: ["Rot", "Orange", "Gelb", "Grün", "Türkis", "Blau", "Lila", "Rosa"], operation: "Modus", preset: "Profil",
      cooler: "Kühler", warmer: "Wärmer", inside: "Aktuell", goal: "Ziel", targetOf: (name) => `Zieltemperatur ${name}`,
      heatTo: "Heizen bis", coolTo: "Kühlen ab", degreesSaid: (value) => `${value} Grad`,
      roomTemperature: "Raumtemperatur", roomHumidity: "Luftfeuchte", clean: "Saugen", outWord: "unterwegs",
      neverOut: "War nicht unterwegs", resume: "Fortsetzen", suction: "Saugkraft", map: "Karte",
      mapOf: (name) => `Karte von ${name}`,
    },
    en: {
      brightness: "Bright\u00ADness", white: "White", color: "Color", choose: "Choose", effect: "Effect", noEffect: "None", lamps: "Lights",
      kelvins: ["Candle", "Warm", "Neutral", "Daylight"],
      colors: ["Red", "Orange", "Yellow", "Green", "Turquoise", "Blue", "Purple", "Pink"], operation: "Mode",
      preset: "Preset", cooler: "Cooler", warmer: "Warmer", inside: "Inside", goal: "Target",
      targetOf: (name) => `Target temperature ${name}`, heatTo: "Heat to", coolTo: "Cool to",
      degreesSaid: (value) => `${value} degrees`, roomTemperature: "Room temperature", roomHumidity: "Room humidity",
      clean: "Clean", outWord: "out", neverOut: "Never out", resume: "Resume", suction: "Suction", map: "Map",
      mapOf: (name) => `Map of ${name}`,
    },
  });

  // A ring, open at its foot: shares of it run from its lower left end to its lower right one.
  const RING = { size: 320, outer: 152, knob: 140, sweep: 270 };
  const ringPoint = (share, radius) => {
    const turn = ((share - 0.5) * RING.sweep * Math.PI) / 180;
    return [RING.size / 2 + radius * Math.sin(turn), RING.size / 2 - radius * Math.cos(turn)];
  };
  const bell = (distance, width) => (distance >= width ? 0 : (1 + Math.cos((Math.PI * distance) / width)) / 2);
  const shareOf = (value, r) => Math.min(1, Math.max(0, (value - r.low) / (r.high - r.low)));
  const snapped = (value, r) => Math.min(r.high, Math.max(r.low, Number((Math.round(value / r.stride) * r.stride).toFixed(2))));
  const valueAt = (share, r) => snapped(r.low + share * (r.high - r.low), r);
  const strideOf = ({ low, high, stride }, steps = 1) => (steps * stride) / (high - low);
  // A dial moves only from its first picture on.
  const placing = new WeakSet();
  const placeSoon = (dial) => {
    if (placing.has(dial)) return;
    placing.add(dial);
    requestAnimationFrame(() => requestAnimationFrame(() => dial.classList.add("placed")));
  };
  const dialFace = (unit, label, note = "") => `<div class="dial-face"><p class="dial-label">${label.map((part) => `<span class="${part}"></span>`).join("")}</p>`
    + `<p class="dial-value"><span class="number"></span><span class="unit">${unit}</span></p><p class="dial-note">${note}</p></div>`;
  const showValue = (holder, text, measured) => {
    setText(holder.querySelector(".dial-value .number"), text);
    const unit = holder.querySelector(".dial-value .unit");
    if (unit.hidden === measured) unit.hidden = !measured;
  };

  // The ring of a heater or a lamp: ticks around its face, a knob that a finger turns, and its keys. Around the knob the
  // ticks swell evenly and leave it a gap. length gives a tick's length elsewhere, by its value, and look its kind and its
  // style, by its share and how many degrees it is away from the knob.
  const TICK = { half: 9, whole: 13, five: 19, peak: 27, calm: 12, reach: 30, gap: 8.5, room: 116 };
  const painted = new WeakMap();
  function tickDial(kind, { own = {}, r, every, unit, label, knob, keys, more = "" }) {
    const lines = [];
    for (let value = r.low; value <= r.high + 0.001; value += every) {
      const [x, y] = ringPoint(shareOf(value, r), RING.outer);
      lines.push(`<line data-value="${value.toFixed(1)}" x1="${x.toFixed(1)}" y1="${y.toFixed(1)}"/>`);
    }
    return `<div class="dial ${kind}"${attributes(own)}>`
      + `<svg class="dial-scale" viewBox="0 0 ${RING.size} ${RING.size}" aria-hidden="true"><g class="dial-ticks">${lines.join("")}</g>${more}</svg>`
      + dialFace(unit, label)
      + (knob ? `<div class="dial-knob"><div class="dial-grip"${attributes({ role: "slider", tabindex: 0, ...knob })}></div></div>` : "")
      + `<div class="dial-keys">${keys}</div></div>`;
  }
  function paintTicks(dial, r, knobAt, length, look) {
    for (const line of dial.querySelectorAll(".dial-ticks line")) {
      const value = Number(line.dataset.value);
      const share = shareOf(value, r);
      const away = knobAt === null ? Infinity : Math.abs(share - knobAt) * RING.sweep;
      const lens = TICK.half + (TICK.peak - TICK.half) * bell(away, TICK.reach);
      const even = away <= TICK.calm ? 1 : bell(away - TICK.calm, TICK.reach - TICK.calm);
      const [x, y] = ringPoint(share, RING.outer - (length(value) * (1 - even) + lens * even));
      const [kind, css] = away < TICK.gap ? ["gap", ""] : look(share, away);
      const drawn = `${x.toFixed(1)} ${y.toFixed(1)} ${kind} ${css}`;
      if (painted.get(line) === drawn) continue;
      painted.set(line, drawn);
      line.setAttribute("x2", x.toFixed(1));
      line.setAttribute("y2", y.toFixed(1));
      if (kind) line.setAttribute("class", kind);
      else line.removeAttribute("class");
      line.style.cssText = css;
    }
  }
  const turnKnob = (dial, share) => {
    dial.querySelector(".dial-knob").style.rotate = `${((share - 0.5) * RING.sweep).toFixed(2)}deg`;
  };
  // Where on a ring a finger is, as a share, beyond its ends over the opening, and how far from the middle, out of its width.
  function spotOn(dial, { clientX, clientY }) {
    const box = dial.getBoundingClientRect();
    const [x, y] = [clientX - (box.left + box.width / 2), box.top + box.height / 2 - clientY];
    return [(Math.atan2(x, y) * 180) / Math.PI / RING.sweep + 0.5, Math.hypot(x, y) / box.width];
  }
  // A knob goes along with a finger. At the opening it stays at the end it came from, and it does not jump across.
  function follow(dial, event, before) {
    const [share] = spotOn(dial, event);
    if (share < 0 || share > 1) return before < 0.5 ? 0 : 1;
    return Math.abs(share - before) > 0.5 ? before : share;
  }

  // A heater's knob moves with a finger, minus and plus step, and so do the keyboard's keys; meanwhile the face shows large
  // what will be set. The heater hears of it as the finger lets go or once the taps pause. What a ring sends, the runtime
  // shows ahead of Home Assistant; a refused change shakes the ring, and it shows what is.
  // It has a tick every half degree, longer every degree and every five. Up to the knob they take the tint, and where the
  // room has yet to warm while it heats they pulse. A dot marks the room's temperature: the dial's data-room sensor, else the
  // heater's own reading. While one that says what it does rests for a window of data-openings, the ring is that of a heater
  // that is off, and says what stands open.
  const QUIET = 700;
  const dialKey = (step, label, icon) => `<button class="round key" data-dial-step="${step}" aria-label="${esc(label)}">${svg(icon)}</button>`;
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
    return { state: entity?.state, action: a.hvac_action, open, paused, low, high, stride, room, value, range, gone, off,
      resting: off || paused || value === null };
  }
  const heatDial = (id, name, room, openings) => {
    const r = heatReading(id, room);
    return tickDial("heat", {
      own: { "data-dial": id, "data-room": room, "data-openings": openings.join(" ") }, r, every: r.high - r.low > 40 ? 1 : 0.5,
      unit: "°", label: ["where", "doing"], knob: { "aria-label": T.targetOf(name) }, more: `<circle class="dial-room" r="2.5" hidden/>`,
      keys: dialKey(-1, T.cooler, "minus") + dialKey(1, T.warmer, "plus"),
    });
  };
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
    paintTicks(holder, r, knobAt, tickLength, (share, away) => {
      const near = roomAt !== null && share <= roomAt + 0.001;
      if (knobAt === null) return [near ? "near" : "", `--mix: ${near ? 64 : 20}%`];
      if (share <= knobAt + 0.001) return [near || roomAt === null ? "lit" : "due", `--mix: ${Math.round(42 + 58 * (knobAt ? share / knobAt : 1))}%`];
      return ["", `--mix: ${Math.round(20 + 34 * bell(away, 72))}%`];
    });
    const dot = holder.querySelector(".dial-room");
    dot.toggleAttribute("hidden", roomAt === null);
    if (roomAt !== null) {
      const [x, y] = ringPoint(roomAt, TICK.room);
      dot.setAttribute("cx", x.toFixed(1));
      dot.setAttribute("cy", y.toFixed(1));
      dot.classList.toggle("under", knobAt !== null && Math.abs(roomAt - knobAt) * RING.sweep < TICK.calm + 4);
    }
    turnKnob(holder, target === null ? 0 : shareOf(target, r));
  }

  // A turn in progress, for each ring: the value it shows, until when it shows it large, and whether it was sent. Its last
  // value is where the heater is headed: what it was as the turn began, then what the turn sent.
  const turns = new WeakMap();
  const readingOf = ({ dataset: { dial, room, openings } }) => heatReading(dial, room, listOf(openings));
  const repaint = draw("[data-dial]", (holder) => {
    const r = readingOf(holder);
    let turn = turns.get(holder);
    const now = performance.now();
    if (turn?.sent && !turn.held && now > turn.large) {
      turns.delete(holder);
      turn = null;
    }
    const value = turn ? turn.value : r.value;
    holder.classList.toggle("turning", Boolean(turn?.held));
    paintHeat(holder, r, value, Boolean(turn) && (!turn.sent || now < turn.large));
    const grip = holder.querySelector(".dial-grip");
    for (const [name, each] of Object.entries({
      valuemin: r.low, valuemax: r.high, valuenow: value ?? "", valuetext: value === null ? word("off") : T.degreesSaid(decimal.format(value)),
    })) set(grip, `aria-${name}`, String(each));
    grip.tabIndex = r.resting ? -1 : 0;
    const [minus, plus] = holder.querySelectorAll("[data-dial-step]");
    minus.disabled = r.resting || value === null || value <= r.low;
    plus.disabled = r.resting || (value !== null && value >= r.high);
    placeSoon(holder);
  });

  // A turn that a finger holds waits for it to let go, and one of taps for a pause.
  function turnTo(holder, value, held) {
    const r = readingOf(holder);
    if (r.resting) return;
    const turn = turns.get(holder) ?? { last: r.value };
    clearTimeout(turn.timer);
    turns.set(holder, { ...turn, value: snapped(value, r), held, sent: false, timer: held ? 0 : setTimeout(sendTurn, QUIET, holder) });
    repaint(holder);
  }
  function sendTurn(holder) {
    const turn = turns.get(holder);
    clearTimeout(turn.timer);
    Object.assign(turn, { held: false, sent: true, large: performance.now() + SETTLE });
    if (turn.last !== turn.value) {
      turn.last = turn.value;
      ha.call("climate.set_temperature", { temperature: turn.value }, { entity_id: holder.dataset.dial }).catch(() => {
        turns.delete(holder);
        refuse(holder);
        repaint(holder);
      });
    }
    setTimeout(repaint, SETTLE + 50, holder);
    repaint(holder);
  }
  const valueOf = (holder) => turns.get(holder)?.value ?? readingOf(holder).value;
  addEventListener("click", (event) => {
    const key = event.target.closest?.("[data-dial-step]");
    if (!key || key.disabled) return;
    const holder = key.closest("[data-dial]");
    ha.haptic();
    turnTo(holder, valueOf(holder) + Number(key.dataset.dialStep) * readingOf(holder).stride, false);
  });
  addEventListener("keydown", (event) => {
    const holder = event.target.closest?.(".dial-grip")?.closest("[data-dial]");
    if (!holder) return;
    const { low, high, stride } = readingOf(holder);
    const from = valueOf(holder);
    const to = { ArrowUp: from + stride, ArrowRight: from + stride, ArrowDown: from - stride, ArrowLeft: from - stride,
      PageUp: from + 1, PageDown: from - 1, Home: low, End: high }[event.key];
    if (to === undefined) return;
    event.preventDefault();
    turnTo(holder, to, false);
  });

  // Taken away by the system, the ring keeps the value where the finger was.
  let grasp = null;
  addEventListener("pointerdown", (event) => {
    const grip = event.target.closest?.(".dial-grip");
    const holder = grip?.closest("[data-dial]");
    if (!holder || event.button > 0 || !event.isPrimary || atEdge(event) || readingOf(holder).resting) return;
    const value = valueOf(holder);
    event.preventDefault();
    grip.setPointerCapture?.(event.pointerId);
    grasp = { holder, pointer: event.pointerId, share: shareOf(value, readingOf(holder)) };
    turnTo(holder, value, true);
  });
  addEventListener("pointermove", (event) => {
    if (event.pointerId !== grasp?.pointer) return;
    const { holder } = grasp;
    grasp.share = follow(holder, event, grasp.share);
    const value = valueAt(grasp.share, readingOf(holder));
    if (turns.get(holder)?.value === value) return;
    ha.haptic();
    turnTo(holder, value, true);
  });
  for (const ends of ["pointerup", "pointercancel"]) addEventListener(ends, (event) => {
    if (event.pointerId !== grasp?.pointer) return;
    const { holder } = grasp;
    grasp = null;
    if (!turns.has(holder)) return;
    if (ends === "pointerup") ha.haptic();
    sendTurn(holder);
  });

  // The two ends of a range, each a slider of its own, which go out once they rest. Home Assistant takes both together; one
  // that passes the other takes it along.
  RANGE.forEach((end, index) => {
    let resting = 0;
    dragAs(end, {
      stride: (id) => strideOf(heatReading(id)),
      level: ({ dataset: { entity } }) => {
        const r = heatReading(entity);
        return r.range && shareOf(r.range[index], r);
      },
      paint: (row, share) => share !== null && setText(row.querySelector(".status"), temp(valueAt(share, heatReading(row.dataset.entity)))),
      set: (share, row) => {
        const id = row.dataset.entity;
        const value = valueAt(share, heatReading(id));
        clearTimeout(resting);
        resting = setTimeout(() => ha.call("climate.set_temperature", Object.fromEntries(RANGE.map((each, i) => {
          const other = number(ha.attr(id, each)) ?? value;
          return [each, i === index ? value : i < index ? Math.min(other, value) : Math.max(other, value)];
        })), { entity_id: id }).catch(() => refuse(row)), QUIET);
      },
    });
  });

  // Between two anchors what they hold blends, and beyond the ends it stays as it is there.
  function between(anchors, at) {
    const next = anchors.findIndex(([each]) => each >= at);
    if (next <= 0) return anchors.at(next).slice(1);
    const [[from, ...low], [to, ...high]] = anchors.slice(next - 1);
    return low.map((v, i) => v + ((high[i] - v) * (at - from)) / (to - from));
  }
  // White light by its kelvins in soft tones that read on the page, for the scenes.
  const WHITES = [[2200, 227, 150, 72], [2700, 233, 176, 104], [4000, 236, 218, 188], [5500, 212, 221, 228], [6500, 170, 196, 222]];
  const clamp = (v) => Math.round(Math.min(255, Math.max(0, v)));
  const mix = (a, b, share) => a.map((v, i) => clamp(v * (1 - share) + b[i] * share));
  const rgb = (color) => `rgb(${color.join(" ")})`;
  const whiteTone = (kelvin) => between(WHITES, kelvin).map(clamp);

  // The tones a lamp shines in, by their lightness, strength and hue: whites from a candle to daylight by their kelvins, and
  // colors by the degrees of a lamp's own hue, where a pale one lies closer to white. A bright page takes them darker and
  // stronger, or they would fade on it.
  const SHINE = {
    white: [[2000, .8, .135, 58], [2700, .87, .1, 72], [4000, .94, .05, 86], [5000, .96, 0, 86], [5000, .96, 0, 245], [6500, .9, .055, 245]],
    hue: [[0, .69, .175, 24], [30, .77, .155, 56], [60, .87, .155, 96], [90, .86, .17, 122], [120, .79, .16, 146], [150, .82, .13, 168],
      [180, .82, .12, 195], [210, .78, .125, 232], [240, .69, .145, 262], [270, .69, .15, 292], [300, .73, .16, 325], [330, .76, .145, 352], [360, .69, .175, 384]],
  };
  const shine = (kind, value, full = 1) => {
    const [light, strong, hue] = between(SHINE[kind], value);
    return `oklch(min(${(.96 - (.96 - light) * full).toFixed(3)}, var(--tone-most)) calc(${(strong * full).toFixed(3)} + var(--tone-more)) ${hue.toFixed(1)})`;
  };

  // What the knob of a lamp's ring sets, one at a time: how bright it is, its white, or its color. Each has its ends, what it
  // is now, or null where the lamp shines without, what it says and what it sends. A lamp is in white or in color, and a finger
  // on the ring of the other switches it over.
  const COLOR_MODES = ["hs", "xy", "rgb", "rgbw", "rgbww"];
  const NAMED = [[15, 0], [40, 1], [70, 2], [160, 3], [195, 4], [250, 5], [290, 6], [345, 7], [360, 0]];
  // The hue of a lamp in color and how strong it is, out of a hundred. Close to white it is none to speak of, and the colors on
  // the ring are strong, so a finger sets a strong one.
  const STRONG = 80;
  const hueOf = (id) => (COLOR_MODES.includes(ha.attr(id, "color_mode")) ? ha.attr(id, "hs_color") : null);
  const SETS = {
    level: {
      title: () => T.brightness, icon: "sun",
      ends: () => ({ low: 0, high: 100, stride: 1 }),
      now: (id) => (number(ha.attr(id, "brightness")) ?? 255) / 2.55,
      say: (value) => [whole.format(value)],
      data: (value) => ({ brightness_pct: value }),
    },
    white: {
      title: () => T.white, dot: `linear-gradient(135deg, ${shine("white", 2000)} 15%, ${shine("white", 4000)}, ${shine("white", 6500)} 85%)`,
      ends: (id) => {
        const low = number(ha.attr(id, "min_color_temp_kelvin")) ?? 2000;
        return { low, high: Math.max(number(ha.attr(id, "max_color_temp_kelvin")) ?? 6500, low + 100), stride: 100 };
      },
      now: (id) => (ha.attr(id, "color_mode") === "color_temp" ? number(ha.attr(id, "color_temp_kelvin")) : null),
      say: (kelvin) => [T.kelvins[[2450, 3350, 4750, Infinity].findIndex((upto) => kelvin < upto)], `${Math.round(kelvin / 100) * 100} K`],
      data: (kelvin) => ({ color_temp_kelvin: kelvin }),
    },
    hue: {
      title: () => T.color, dot: `conic-gradient(${SHINE.hue.map(([hue]) => shine("hue", hue)).join(", ")})`,
      ends: () => ({ low: 0, high: 359, stride: 1 }), by: 10,
      now: (id) => (hueOf(id)?.[1] >= 25 ? hueOf(id)[0] % 360 : null),
      say: (hue) => [T.colors[NAMED.find(([upto]) => hue < upto)[1]]],
      data: (hue, id) => ({ hs_color: [hue, Math.max(STRONG, hueOf(id)?.[1] ?? 0)] }),
    },
  };
  const given = (id, kind) => (ha.state(id) === "on" ? SETS[kind].now(id) : null);
  // Which of them a lamp shines in, and its tone: that of a bulb where it tells none.
  function shining(id) {
    const color = ha.state(id) === "on" && hueOf(id);
    if (color) return ["hue", shine("hue", color[0] % 360, Math.min(1, color[1] / STRONG))];
    const white = given(id, "white");
    return [white && "white", shine("white", white ?? 2700)];
  }

  // The ring is lit up to how bright the lamp is, in the tone it shines in. While it sets that tone, each tick has the one that
  // it stands for. What a finger holds shows before the lamp is there.
  const TICKS = { low: 0, high: 100 };
  const lampTick = (value) => (value % 10 ? TICK.half : value % 50 ? TICK.whole : TICK.five);
  function paintLamp(holder) {
    const { light: id, name } = holder.dataset;
    const dial = holder.querySelector(".dial");
    const grip = dial.querySelector(".dial-grip");
    const kind = grip?.dataset.drag ?? "level";
    const { title, ends, say } = SETS[kind];
    // Only on a key may the word be parted.
    const called = title().replace("\u00AD", "");
    const r = ends(id);
    const held = grip?.style.getPropertyValue("--drag");
    const state = held ? "on" : ha.state(id) ?? "unavailable";
    const gone = GONE.has(state);
    const value = held ? valueAt(Number(held), r) : given(id, kind);
    const share = value === null || !grip ? null : shareOf(value, r);
    const [mode, tone] = held && SHINE[kind] ? [kind, shine(kind, value)] : shining(id);
    holder.style.setProperty("--tone", state === "on" ? tone : "");

    paintTicks(dial, TICKS, share, lampTick, (at, away) => {
      if (SHINE[kind] && !gone) return ["lit", `--tint: ${shine(kind, r.low + at * (r.high - r.low))}`];
      return state === "on" && at <= (share ?? 1) + 0.001 ? ["lit", ""] : ["", `--mix: ${Math.round(20 + 34 * bell(away, 72))}%`];
    });
    dial.classList.toggle("resting", share === null);
    if (grip) turnKnob(dial, share ?? 0);

    const [said, more = ""] = gone ? ["–", word(state)] : state !== "on" || value === 0 ? [word("off")]
      : !grip ? [word("on")] : value === null ? [T.choose] : say(value);
    const measured = share > 0 && !SHINE[kind];
    showValue(dial, said, measured);
    dial.querySelector(".dial-value").classList.toggle("word", state === "on" && Boolean(SHINE[kind]));
    setText(dial.querySelector(".where"), grip ? called : "");
    setText(dial.querySelector(".doing"), more);
    if (grip) for (const [key, each] of Object.entries({
      label: `${called} ${name}`, valuemin: 0, valuemax: 100, valuenow: Math.round((share ?? 0) * 100),
      valuetext: measured ? percent(value) : [said, more].filter(Boolean).join(" · "),
    })) set(grip, `aria-${key}`, String(each));
    for (const key of holder.querySelectorAll("[data-sets]")) {
      const { sets } = key.dataset;
      showChosen(key, sets === kind);
      key.querySelector(".dot")?.style.setProperty("--dot", sets === mode ? "" : SETS[sets].dot);
    }
    placeSoon(dial);
  }
  const repaintLamp = draw(".lamp-light", paintLamp);

  // The knob clicks as it passes each twentieth of the ring.
  const CLICKS = 20;
  for (const [kind, { ends, by = 1, data }] of Object.entries(SETS)) {
    dragAs(kind, {
      action: "light.turn_on", stride: (id) => strideOf(ends(id), by),
      level: ({ dataset: { entity: id } }) => {
        const value = given(id, kind);
        return value === null ? null : shareOf(value, ends(id));
      },
      at: (event, grip, before) => {
        const share = follow(grip.closest(".dial"), event, before);
        if (Math.floor(share * CLICKS) !== Math.floor(before * CLICKS)) ha.haptic();
        return share;
      },
      data: (share, { dataset: { entity: id } }) => data(valueAt(share, ends(id)), id),
      paint: (grip) => repaintLamp(grip.closest(".lamp-light")),
    });
  }
  // A tap on the ring takes the knob there, and how bright the lamp is then ends on a round number. The click of assistive
  // technology comes without a pointer, and so without a place.
  addEventListener("click", ({ target, pointerType, clientX, clientY }) => {
    const dial = pointerType ? target.closest?.(".lamp-light .dial-scale")?.parentElement : null;
    const grip = dial?.querySelector(".dial-grip");
    if (!grip) return;
    const [share, out] = spotOn(dial, { clientX, clientY });
    if (out < 0.3 || Math.abs(share - 0.5) > 0.55) return;
    const to = grip.dataset.drag === "level" ? Math.max(1, Math.round(share * CLICKS)) / CLICKS : share;
    const lever = leverOf(grip);
    if (lever) moveTo(lever, Math.min(1, Math.max(0, to)), dial);
    else refuse(dial);
  });
  // A key under the ring says what its knob sets. The next time the view opens, that is again how bright the lamp is.
  const setBy = (holder, kind) => {
    holder.querySelector(".dial-grip").dataset.drag = kind;
    repaintLamp(holder);
  };
  addEventListener("click", ({ target }) => {
    const key = target.closest?.("[data-sets]");
    if (!key) return;
    ha.haptic();
    setBy(key.closest(".lamp-light"), key.dataset.sets);
  });
  addEventListener("malu-view", ({ detail }) => {
    if (detail.previous === "info") for (const key of document.querySelectorAll(".lamp-light [data-sets='level']")) setBy(key.closest(".lamp-light"), "level");
  });
  function lampRing({ ids: [id], name, action, params }, kinds) {
    const power = `<button class="round key"${attributes({
      "data-entity": id, "data-action": action || "light.toggle", "data-params": action ? params : undefined, "data-on": true, "aria-label": T.power,
    })}>${svg("power")}</button>`;
    const keys = kinds.map((kind) => chip({ id, icon: SETS[kind].icon, dot: SETS[kind].dot, label: SETS[kind].title(), extra: { "data-sets": kind } }));
    return `<div class="lamp-light"${attributes({ "data-light": id, "data-name": name })}>${tickDial("lamp", {
      r: TICKS, every: 2, unit: "%", label: ["where", "doing"], knob: kinds.length > 0 && { "data-entity": id, "data-drag": "level" }, keys: power,
    })}${keys.length > 1 ? chips(keys) : ""}</div>`;
  }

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

  function lightBlocks(state, entity) {
    const [id] = state.ids;
    const a = entity.attributes;
    const modes = Array.isArray(a.supported_color_modes) ? a.supported_color_modes : [];
    const kinds = Object.entries({
      level: !modes.length || modes.some((mode) => mode !== "onoff"), white: modes.includes("color_temp"),
      hue: modes.some((mode) => COLOR_MODES.includes(mode)),
    }).filter(([, can]) => can).map(([kind]) => kind);
    const parts = [block("", lampRing(state, kinds), "dial")];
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
      parts.push(block("", grid([[T.heatTo, "heat"], [T.coolTo, "air"]].map(([name, tint], index) => levelRow([T.cooler, T.warmer], {
        id, tint, icon: "heat", name, status: "", meter: true, drag: RANGE[index], fill: true, extra: { tabindex: 0, "aria-label": `${name}, ${state.name}` },
      }))), "range"));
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
