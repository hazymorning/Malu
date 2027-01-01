// Malu script: charts. What a device did in the last 24 hours, as a line, a band or a list, and the climate of a room in one
// drawing.
(window.maluStyle ??= []).push((style) => {
  const {
    exists, listOf, setText, made, esc, atEdge, HOUR, answers, clock, capital, mean, number, temp, word, isDay, stamp, isWarmth,
    isOpening, FORMATS, draw, attributes, live, nameOf, block, BUILDERS, GONE, T, texts, share,
  } = style;

  const TIMES = ["Einmal", "Zweimal", "Dreimal", "Viermal", "Fünfmal", "Sechsmal", "Siebenmal", "Achtmal", "Neunmal", "Zehnmal", "Elfmal", "Zwölfmal"];
  texts({
    de: {
      briefly: "Kurz", hoursMinutes: (h, m) => `${h} Std. ${m} Min.`, times: (n) => TIMES[n - 1] ?? `${n}-mal`,
      lastHours: (n) => `Letzte ${n} Stunden`, noHistory: "Noch keine Daten", steady: (value) => `Konstant ${value}`,
      joined: (first, second) => `${first} ${second}`,
      spanFrom: (day, start, end) => `${day ? `${day} ` : ""}von ${start} bis ${end}`, spanUntil: (end) => `bis ${end}`,
      atLast: (times, runs, when) => `${times}, ${runs ? "jetzt" : "zuletzt"} ${when}`,
      unchanged: "In den letzten 24 Stunden unverändert", noPast: "Verlauf nicht verfügbar",
      room: {
        heater: "Heizung", cooler: "Kühlung", never: (is) => `in den letzten 24 Stunden nicht ${is}`, always: (is) => `seit über 24 Stunden ${is}`,
        now: (is, stamp) => `seit ${stamp} ${is}`, last: (is, stamp) => `zuletzt bis ${stamp} ${is}`,
        once: (day, at, long) => `${day ? `${day} ` : ""}um ${at} ${long ? `für ${long}` : "kurz"} offen`, until: (stamp) => `bis ${stamp} offen`,
        often: (times, all) => (all ? `${times} offen, insgesamt ${all}` : `${times} kurz offen`), warmth: (range) => `Raumtemperatur ${range}`,
        cooled: (from, to, stamp, runs) => `${stamp ? `${runs ? "Seit" : "Ab"} ${stamp} von` : "Von"} ${from} auf ${to} abgekühlt`,
        over: (time) => `seit über ${time}`, since: (time) => `seit ${time}`,
      },
    },
    en: {
      briefly: "Briefly", hoursMinutes: (h, m) => `${h} h ${m} min`, times: (n) => ["Once", "Twice"][n - 1] ?? `${n} times`,
      lastHours: (n) => `Last ${n} h`, noHistory: "No history yet", steady: (value) => `Steady at ${value}`,
      joined: (first, second) => `${first} ${second}`,
      spanFrom: (day, start, end) => `from ${start} to ${end}${day ? ` ${day}` : ""}`, spanUntil: (end) => `until ${end}`,
      atLast: (times, runs, when) => `${times}, ${runs ? "again" : "last"} ${when}`,
      unchanged: "Unchanged in the last 24 hours", noPast: "History not available",
      room: {
        heater: "Heating", cooler: "Cooling", never: (is) => `not ${is} in 24 hours`, always: (is) => `${is} for over 24 hours`,
        now: (is, stamp) => `${is} since ${stamp}`, last: (is, stamp) => `last ${is} until ${stamp}`,
        once: (day, at, long) => `open ${long ? "" : "briefly "}${day ? `${day} ` : ""}at ${at}${long ? ` for ${long}` : ""}`, until: (stamp) => `open until ${stamp}`,
        often: (times, all) => (all ? `Open ${times.toLowerCase()}, ${all} in all` : `Open briefly ${times.toLowerCase()}`), warmth: (range) => `${range} in the room`,
        cooled: (from, to, stamp, runs) => `Cooled from ${from} to ${to}${!stamp ? "" : runs ? ` since ${stamp}` : ` from ${stamp} on`}`,
        over: (time) => `for over ${time}`, since: (time) => `for ${time}`,
      },
    },
  });

  const HOURS = 24;
  const MINUTE = 6e4;
  const limit = (value, low, high) => Math.min(Math.max(value, low), high);

  const lasting = (milliseconds) => {
    const minutes = Math.round(milliseconds / 60000);
    if (minutes < 1) return T.briefly;
    if (minutes < 60) return T.minutes(minutes);
    const hours = Math.floor(minutes / 60);
    const rest = minutes % 60;
    return rest && hours < 10 ? T.hoursMinutes(hours, rest) : T.hours(Math.round(minutes / 60));
  };
  const SIMPLE = new Set(["opening", "binary", "light", "fan"]);
  const spoken = (format, state, attributes) => (SIMPLE.has(format) ? FORMATS[format]({ state, attributes: attributes || {} }) : word(state));

  const formatOf = (entity) => {
    const unit = entity.attributes.unit_of_measurement;
    return unit === "°C" || unit === "°F" ? "temp" : unit === "%" ? "pct" : "unit";
  };
  const AXIS = `<div class="axis"><span></span><span></span><span>${esc(T.now)}</span></div>`;
  // The area under a line fades out downwards, in a gradient of its own chart.
  let fades = 0;
  const FRAMES = {
    line: (value) => {
      const fade = `malu-fade-${(fades += 1)}`;
      return `<div class="head"><span class="value">${value}</span><span class="range"></span>`
        + `<span class="scrub" aria-hidden="true"><span class="at-value"></span><span class="at-time"></span></span></div>`
        + `<svg viewBox="0 0 300 96" preserveAspectRatio="none" aria-hidden="true"><defs><linearGradient id="${fade}" x1="0" y1="0" x2="0" y2="1">`
        + `<stop class="top" offset="0"/><stop class="bottom" offset="1"/></linearGradient></defs>`
        + `<path class="area" fill="url(#${fade})"/><path class="line"/></svg>${AXIS}`
        + `<span class="scrub-line" aria-hidden="true"><span class="scrub-dot"></span></span>`;
    },
    band: () => `<div class="head"><span class="value">–</span><span class="range">${esc(T.lastHours(HOURS))}</span></div>`
      + `<div class="band"><svg viewBox="0 0 1000 14" preserveAspectRatio="none" aria-hidden="true"></svg></div>${AXIS}<p class="changes"></p>`,
    list: (value) => `<div class="head"><span class="value">${value}</span><span class="range"></span></div><p class="changes"></p>`,
  };
  function frameChart(holder) {
    const { chart: id, attribute, kind } = holder.dataset;
    holder.dataset.kind = Object.hasOwn(FRAMES, kind) ? kind : "line";
    holder.dataset.format ||= holder.dataset.kind === "line" ? formatOf(ha.entity(id)) : "state";
    holder.innerHTML = FRAMES[holder.dataset.kind](live(attribute ? `${id}:${attribute}` : id, holder.dataset.format));
  }

  // The numbers of a past, each { at, value }, up to now, or null without any. One stamped after now, by a server clock ahead of
  // the phone's, counts as now's.
  function readingsOf(points, { from, to }) {
    const readings = points.map(({ state, at }) => ({ at: limit(at, from, to), value: number(state) })).filter(({ value }) => value !== null);
    return readings.length ? [...readings, { at: to, value: readings.at(-1).value }] : null;
  }
  const readingAt = (readings, at) => readings.findLast((reading) => reading.at <= at) ?? readings[0];

  // How a finger reads each chart: a function of the finger's place on the page.
  const readers = new WeakMap();
  function drawLine(chart, points, day) {
    const { from, to } = day;
    const readings = readingsOf(points, day);
    const line = chart.querySelector(".line");
    const area = chart.querySelector(".area");
    if (!readings) {
      line.removeAttribute("d");
      area.removeAttribute("d");
      readers.delete(chart);
      return T.noHistory;
    }
    let drawn = readings;
    if (readings.length > 360) {
      const buckets = new Map();
      for (const point of readings) {
        const slot = Math.floor(((point.at - from) / (to - from)) * 180);
        const bucket = buckets.get(slot) || { at: 0, value: 0, n: 0 };
        bucket.at += point.at;
        bucket.value += point.value;
        bucket.n += 1;
        buckets.set(slot, bucket);
      }
      drawn = [...buckets.values()].map((bucket) => ({ at: bucket.at / bucket.n, value: bucket.value / bucket.n }));
      drawn.unshift(readings[0]);
      drawn.push(readings[readings.length - 1]);
    }
    const low = Math.min(...readings.map((point) => point.value));
    const high = Math.max(...readings.map((point) => point.value));
    const pad = (high - low) * 0.2 || Math.max(Math.abs(high) * 0.05, 1);
    const x = (at) => (((at - from) / (to - from)) * 300).toFixed(1);
    const y = (v) => (96 - ((v - (low - pad)) / (high - low + 2 * pad)) * 96).toFixed(1);
    const path = drawn.map((point, i) => `${i ? "L" : "M"}${x(point.at)} ${y(point.value)}`).join(" ");
    line.setAttribute("d", path);
    area.setAttribute("d", `${path} L300 96 L${x(drawn[0].at)} 96 Z`);
    readers.set(chart, (spot) => scrub(chart, spot, { from, to, low: low - pad, span: high - low + 2 * pad, readings, drawn }));
    const entity = ha.entity(chart.dataset.chart) || { attributes: {} };
    const format = FORMATS[chart.dataset.format] || FORMATS.unit;
    return low === high ? T.steady(format(entity, low)) : T.range(format(entity, low), format(entity, high));
  }

  // Each time an entity was in a state that counts. One that still runs ends now, and none begins after its end; one that ran
  // as the hours began is cut, and its id is 0. An entity that goes missing and is the same afterwards, as when Home Assistant
  // starts, was so all along.
  function spansOf(points, { from, to }, counts) {
    const spans = [];
    let start = null;
    let missing = null;
    const close = (end, running = false) => {
      const cut = start < from + MINUTE;
      if (start !== null && end > from) spans.push({ id: cut ? 0 : Math.round(start / 1000), start: limit(start, from, end), end, running, cut });
      start = null;
    };
    for (const { state, at } of points) {
      if (GONE.has(state)) {
        missing ??= at;
        continue;
      }
      if (counts(state)) start ??= at;
      else close(missing ?? at);
      missing = null;
    }
    close(missing ?? to, missing === null);
    return spans;
  }
  const length = ({ start, end }) => end - start;
  const spent = (spans) => spans.reduce((sum, span) => sum + length(span), 0);

  const wordOf = (chart) => chart.dataset.word ?? T.onWord;
  function drawBand(chart, points, day) {
    const states = chart.dataset.states?.split(" ");
    const spans = spansOf(points, day, states ? (state) => states.includes(state) : ha.active);
    const x = (at) => ((at - day.from) / (day.to - day.from)) * 1000;
    chart.querySelector(".band svg").innerHTML = spans.map(({ start, end }) => `<rect x="${x(start).toFixed(1)}" width="${Math.max(x(end) - x(start), 4).toFixed(1)}" height="14"/>`).join("");
    const total = spent(spans);
    setText(chart.querySelector(".value"), total ? T.joined(lasting(total), wordOf(chart)) : points.length ? chart.dataset.none ?? T.alwaysOff : "–");
    setText(chart.querySelector(".changes"), spansSaid(chart, spans, points, day));
    return T.lastHours(HOURS);
  }

  // Since when a chart's entity is as it is. What it was as the day began, it has been for longer than the past tells, unless
  // the entity itself reports when it changed.
  function sinceWhen(chart, at, { from }) {
    const changed = (!chart.dataset.attribute && Date.parse(ha.entity(chart.dataset.chart)?.last_changed)) || Infinity;
    return at < from + MINUTE && changed >= at ? T.room.over(T.hours(HOURS)) : T.sinceThen(stamp(Math.min(at, changed)));
  }
  // A band in words: its last span, one that runs on since it began, after how many there were, and then what the entity is
  // since, where that came after it.
  const dayWord = (at) => (isDay(at) ? "" : isDay(at, -1) ? T.yesterday : null);
  function spansSaid(chart, spans, points, today) {
    if (!points.length) return T.noHistory;
    const { state, at } = points.at(-1);
    const said = [];
    const last = spans.at(-1);
    if (last) {
      const { start, end, running, cut } = last;
      const day = dayWord(start);
      const when = running ? sinceWhen(chart, start, today)
        : cut ? T.spanUntil(stamp(end))
          : day !== null && day === dayWord(end) ? T.spanFrom(day, clock.format(start), clock.format(end))
            : T.spanFrom("", stamp(start), stamp(end));
      said.push(spans.length > 1 ? T.atLast(T.times(spans.length), running, when) : `${capital(wordOf(chart))} ${when}`);
    }
    if (!last || (!last.running && at > last.end + MINUTE)) {
      said.push(T.joined(spoken(chart.dataset.format || "state", state, ha.entity(chart.dataset.chart)?.attributes), sinceWhen(chart, at, today)));
    }
    return said.map((each) => each.replace(/\.?$/, ".")).join(" ");
  }

  function drawChanges(chart, points, day) {
    const changes = [];
    for (const point of points) {
      if (point.at < day.from && point !== points.at(-1)) continue;
      if (!changes.length || changes[changes.length - 1].state !== point.state) changes.push(point);
    }
    const format = chart.dataset.format || "state";
    const attributesOf = (ha.entity(chart.dataset.chart) || {}).attributes;
    const recent = changes.slice(-3).reverse().filter((point) => !GONE.has(point.state) || changes.length < 2);
    const text = recent.map(({ state, at }, i) => T.joined(spoken(format, state, attributesOf), i ? stamp(at) : sinceWhen(chart, at, day))).join(" · ");
    setText(chart.querySelector(".changes"), text || (points.length ? T.unchanged : T.noHistory));
    return "";
  }

  // The past hours of a source, which is an entity or id:attribute for one of its attributes: its readings, each { state, at }.
  // Undefined means not told yet, and null that nobody can tell.
  const told = answers("past", (source) => {
    const [id, attribute] = source.split(":");
    return ha.history(id, HOURS, attribute).then((past) => past[id]);
  }, { fresh: HOUR / 2 });
  // An attribute's value as the app gives its past.
  const attributeState = (entity, attribute) => {
    const value = entity.attributes[attribute];
    if (value === undefined || value === null) return entity.state === "unavailable" ? "unavailable" : "unknown";
    return typeof value === "object" ? JSON.stringify(value) : String(value);
  };
  // What the entity does now joins its past, but for one of which Home Assistant keeps none: a past always begins with what
  // the entity was as its hours began.
  function pastOf(source) {
    const points = told(source);
    const [id, attribute] = source.split(":");
    const last = points?.at(-1);
    const entity = ha.entity(id);
    if (!last || !entity) return points;
    const state = attribute ? attributeState(entity, attribute) : entity.state;
    if (last.state === state) return points;
    const at = Date.parse(attribute ? entity.last_updated : entity.last_changed) || Date.now();
    points.push({ state, at: Math.max(at, last.at + 1) });
    return points;
  }

  const KINDS = { line: drawLine, band: drawBand, list: drawChanges };
  function drawChart(chart) {
    const { chart: id, attribute } = chart.dataset;
    if (!exists(id)) return;
    if (!chart.firstElementChild) frameChart(chart);
    if (!chart.checkVisibility()) return;
    const to = Date.now();
    const from = to - HOURS * HOUR;
    const [start, middle] = chart.querySelectorAll(":scope > .axis > span");
    setText(start, clock.format(from));
    setText(middle, clock.format(to - (HOURS / 2) * HOUR));
    const points = pastOf(attribute ? `${id}:${attribute}` : id);
    const said = points ? KINDS[chart.dataset.kind](chart, points, { from, to }) : points === null ? T.noPast : null;
    if (said !== null) setText(chart.querySelector(".range"), said);
  }
  const chartsAgain = draw("[data-chart]", drawChart);

  function chartAt(scale, share) {
    const { from, to, low, span, readings, drawn } = scale;
    const at = Math.max(from + Math.min(1, Math.max(0, share)) * (to - from), drawn[0].at);
    const next = Math.max(drawn.findIndex((point) => point.at >= at), 0);
    const [a, b] = [drawn[Math.max(next - 1, 0)], drawn[next]];
    const value = b.at > a.at ? a.value + ((b.value - a.value) * (at - a.at)) / (b.at - a.at) : b.value;
    return { at, value: readingAt(readings, at).value, height: (value - low) / span };
  }
  function scrub(chart, x, scale) {
    const svg = chart.querySelector(":scope > svg");
    const box = svg.getBoundingClientRect();
    const card = chart.getBoundingClientRect();
    const { at, value, height } = chartAt(scale, (x - box.left) / (box.width || 1));
    const line = chart.querySelector(".scrub-line");
    line.style.left = `${(box.left - card.left + ((at - scale.from) / (scale.to - scale.from)) * box.width).toFixed(1)}px`;
    line.style.top = `${(box.top - card.top).toFixed(1)}px`;
    line.style.height = `${box.height.toFixed(1)}px`;
    line.firstElementChild.style.top = `${((1 - height) * box.height).toFixed(1)}px`;
    const format = FORMATS[chart.dataset.format] || FORMATS.unit;
    return [String(format(ha.entity(chart.dataset.chart) || { attributes: {} }, value)), at];
  }

  // A finger on a line reads it: a thin line follows the finger, a dot sits on the line, and the head says what it was and
  // when. The reading starts once the finger rests a moment or moves sideways; a scroll before that ends it.
  const READ = { rest: 120, aside: 6 };
  let reading = null;
  function read({ chart, x }) {
    const [value, at] = readers.get(chart)(x);
    setText(chart.querySelector(".at-value"), value);
    setText(chart.querySelector(".at-time"), capital(stamp(at)));
  }
  const startReading = () => {
    if (!reading || reading.live) return;
    clearTimeout(reading.timer);
    reading.live = true;
    reading.chart.classList.add("scrubbing");
    read(reading);
  };
  const doneReading = (event) => {
    if (!reading || event.pointerId !== reading.pointer) return;
    clearTimeout(reading.timer);
    reading.chart.classList.remove("scrubbing");
    reading = null;
  };
  addEventListener("pointerdown", (event) => {
    const chart = event.target.closest?.(".chart > :is(svg, .course)")?.parentElement;
    if (!readers.has(chart) || event.button > 0 || !event.isPrimary || atEdge(event)) return;
    reading = { chart, pointer: event.pointerId, x: event.clientX, from: event.clientX, top: event.clientY, live: false };
    reading.timer = setTimeout(startReading, event.pointerType === "mouse" ? 0 : READ.rest);
  });
  addEventListener("pointermove", (event) => {
    if (!reading || event.pointerId !== reading.pointer) return;
    const across = Math.abs(event.clientX - reading.from);
    const along = Math.abs(event.clientY - reading.top);
    if (!reading.live && along > READ.aside && along > across) return doneReading(event);
    reading.x = event.clientX;
    if (reading.live) read(reading);
    else if (across > READ.aside) startReading();
  });
  addEventListener("pointerup", doneReading);
  addEventListener("pointercancel", doneReading);

  // The climate of a room in one drawing: its temperature over these hours, each time its door or window was open, and when it
  // was heated or cooled. A heater's more-info view shows all of it, that of a door or a window what the room did meanwhile.
  const least = (things, of) => things.reduce((best, next) => (of(next) < of(best) ? next : best));
  const rangeOf = (readings) => [1, -1].map((sign) => least(readings, ({ value }) => sign * value));
  const warmthOf = (source, day) => {
    const points = source ? pastOf(source) : null;
    return points && readingsOf(points, day);
  };
  const timesOf = (source, states, day) => {
    const points = pastOf(source);
    return points && (points.some(({ state }) => !GONE.has(state)) ? spansOf(points, day, (state) => states.includes(state)) : null);
  };
  const openingsOf = (id, day) => timesOf(id, ["on"], day);

  // The drawing has the day from left to right; x tells where a moment lies.
  function dayIn(chart) {
    const to = Date.now();
    const from = to - HOURS * HOUR;
    const width = chart.querySelector(".hours").clientWidth;
    return { from, to, width, x: (at) => ((at - from) / (to - from)) * width };
  }
  // As many elements in a holder as there are things to show, each painted with its thing. Gives them.
  function show(holder, things, markup, paint) {
    while (holder.childElementCount > things.length) holder.lastElementChild.remove();
    while (holder.childElementCount < things.length) holder.append(made(markup));
    things.forEach((thing, i) => paint(holder.children[i], thing, i));
    return [...holder.children];
  }
  const place = (element, spot) => {
    for (const [name, value] of Object.entries(spot)) element.style.setProperty(name, `${value.toFixed(1)}px`);
  };
  // The size of a label, whose box keeps a distance around its words: at an edge the words are flush with it. A drawing
  // measures all it needs before it places anything, so that the browser lays it out once.
  const sizeOf = (label) => ({ w: label.offsetWidth, h: label.offsetHeight, pad: parseFloat(getComputedStyle(label).paddingLeft) || 0 });

  // The temperature every five minutes, each [moment, value], smooth: a moment goes by the readings around it, the nearer the
  // more, and the line bends to pass some of them as they were.
  const SOFT = 25 * MINUTE;
  function smoothed(readings, passed) {
    const [from, to] = [readings[0].at, readings.at(-1).at];
    const steps = Math.max(Math.round((to - from) / (5 * MINUTE)), 1);
    const step = (to - from) / steps;
    const known = [];
    for (let i = 0, last = 0; i <= steps; i += 1) {
      while (readings[last + 1]?.at <= from + i * step) last += 1;
      known.push(readings[last].value);
    }
    const reach = Math.min(Math.ceil((3 * SOFT) / step), steps);
    const shares = Array.from({ length: reach + 1 }, (_, i) => Math.exp(-(((i * step) / SOFT) ** 2)));
    const around = (i, act) => {
      for (let j = Math.max(i - reach, 0); j <= Math.min(i + reach, steps); j += 1) act(j, shares[Math.abs(i - j)]);
    };
    const values = known.map((_, i) => {
      let [sum, all] = [0, 0];
      around(i, (j, share) => {
        sum += share * known[j];
        all += share;
      });
      return sum / all;
    });
    for (let round = 0; round < 8; round += 1) {
      for (const { at, value } of passed) {
        const spot = Math.round((at - from) / (step || 1));
        const off = value - values[spot];
        around(spot, (i, share) => { values[i] += off * share; });
      }
    }
    return values.map((value, i) => [from + i * step, value]);
  }
  // The height of such a line at an x, once its points are [x, y].
  function heightAt(line, x) {
    const [first, last] = [line[0][0], line.at(-1)[0]];
    const spot = limit((x - first) / (last - first || 1), 0, 1) * (line.length - 1);
    const i = Math.min(Math.floor(spot), line.length - 2);
    return line[i][1] + (line[i + 1][1] - line[i][1]) * (spot - i);
  }

  // How much a label's box would hide of the line, of the rings and labels before it and of the pale lines on its side of the
  // line, and how far its words would leave the drawing, which counts most.
  function hides({ left, top, w, h }, { width, pad, line, places, side, taken }) {
    const [right, middle] = [left + w, top + h / 2];
    let sum = 1000 * Math.max(0, -pad - left, right - pad - width);
    for (let x = left; x <= right; x += 3) sum += Math.max(0, h / 2 - Math.abs(heightAt(line, x) - middle));
    for (const other of taken) {
      const across = Math.min(right, other.left + other.w) - Math.max(left, other.left);
      const along = Math.min(top + h, other.top + other.h) - Math.max(top, other.top);
      if (across > 0 && along > 0) sum += across * along;
    }
    return sum + places.filter((x) => x > left && x < right && (middle - heightAt(line, x)) * side > 0).length;
  }

  // The temperature: its line, a ring at the highest and at the lowest reading and a dot at now's, their values and the
  // target, as far as the chart has a place for them. Where the room cooled, the rings lie at both ends of that instead. Pale
  // lines run from it to the strokes at places, down where side is 1 and up where it is -1. Gives the line.
  const LEAST = 1; // the degrees from the foot of the drawing to its top, at least: a steady room draws a calm line
  const DOT = 9;
  const ALONG = [0, 1, 1 / 2, 1 / 4, 3 / 4, 1 / 8, 3 / 8, 5 / 8, 7 / 8];
  function drawCourse(chart, readings, day, places, { side = 1, goal = null, cooled = null } = {}) {
    const course = chart.querySelector(".course");
    if (!course) return null;
    course.hidden = readings === null;
    course.classList.toggle("empty", !readings);
    if (!readings) return null;

    const now = readings.at(-1);
    const [bottom, top] = rangeOf(readings);
    const points = { high: cooled?.from ?? top, low: cooled?.to ?? bottom, now };
    const { high, low } = points;
    const words = { high: temp(high.value), low: temp(low.value), now: temp(now.value), goal: T.target(temp(goal)) };
    const [labels, marks] = [".label", ".mark"].map((look) => [...course.querySelectorAll(look)]);
    for (const label of labels) setText(label, words[label.dataset.of]);
    const sizes = labels.map(sizeOf);
    const [{ h, pad }] = sizes;
    const tall = course.clientHeight - 2 * h;
    const [foot, head] = [Math.min(bottom.value, goal ?? bottom.value), Math.max(top.value, goal ?? top.value)];
    const y = (value) => h + (0.5 - (value - (foot + head) / 2) / Math.max(head - foot, LEAST)) * tall;

    // A target that is none has no line, and a room that was as warm all day says so once. Now's dot stands for the ring of a
    // reading that it would touch, and now's value for that one's where the chart says it.
    const saysNow = labels.some((label) => label.dataset.of === "now");
    const even = words.low === words.high;
    const none = { goal: goal === null, low: even, high: even && saysNow };
    const isNow = ({ at, value }) => Math.hypot(day.x(now.at) - day.x(at), y(now.value) - y(value)) < DOT;
    const covers = (name) => none[name] || (name !== "now" && name in points && isNow(points[name]));
    const taken = [];
    const passed = [];
    for (const mark of marks) {
      const name = mark.dataset.of;
      const [left, top] = [day.x(points[name].at), y(points[name].value)];
      place(mark, { left, top });
      mark.classList.toggle("covered", covers(name));
      if (covers(name)) continue;
      passed.push(points[name]);
      taken.push({ left: left - DOT / 2, top: top - DOT / 2, w: DOT, h: DOT });
    }
    const line = smoothed(readings, passed).map(([at, value]) => [day.x(at), y(limit(value, bottom.value, top.value))]);
    course.querySelector("path").setAttribute("d", `M${line.map((point) => point.map((part) => part.toFixed(2)).join(" ")).join("L")}`);
    const target = course.querySelector(".goal");
    if (target) place(target, { top: y(goal ?? foot) });
    target?.classList.toggle("covered", none.goal);

    // A value stands beside its ring, above the line at the highest and below it at the lowest, now's at the edge, and the
    // target along its own line: each at the spot where it hides least.
    const drawn = { width: day.width, pad, line, places, side, taken };
    for (const [i, label] of labels.entries()) {
      const name = label.dataset.of;
      const covered = saysNow ? covers(name) : Boolean(none[name]);
      label.classList.toggle("covered", covered);
      if (covered) continue;
      const { w } = sizes[i];
      const spots = {
        high: [0, w].map((back) => [day.x(high.at) - back, y(high.value) - h]),
        low: [0, w].map((back) => [day.x(low.at) - back, y(low.value)]),
        now: [-h - DOT / 2, DOT / 2].map((shift) => [day.width - w + pad, y(now.value) + shift]),
        goal: ALONG.flatMap((share) => [-h, 0].map((shift) => [share * (day.width - w + 2 * pad) - pad, y(goal) + shift])),
      }[name];
      const spot = least(spots.map(([left, top]) => ({ left, top, w, h })), (box) => hides(box, drawn));
      taken.push(spot);
      place(label, { left: spot.left, top: spot.top });
    }
    return line;
  }

  // An opening is a stroke with a distance to the next: those that would stand closer move apart, each as little as it takes,
  // and none leaves the drawing. Where strokes grow, the one of an open door stands at the right edge.
  const STROKE = 3;
  const APART = 4;
  function placesOf(openings, { x, width }, grow = false) {
    const step = Math.min(STROKE + APART, (width - STROKE) / Math.max(openings.length - 1, 1));
    const groups = [];
    openings.forEach(({ start, running }, i) => {
      groups.push([(grow && running ? Infinity : x(start)) - i * step]);
      while (groups.length > 1 && mean(groups.at(-2)) > mean(groups.at(-1))) groups.push(groups.splice(-2).flat());
    });
    const last = width - STROKE / 2 - (openings.length - 1) * step;
    return groups.flatMap((group) => group.map(() => limit(mean(group), STROKE / 2, last))).map((at, i) => at + i * step);
  }
  // A pale line joins each stroke to the temperature's.
  function drawOpenings(holder, openings, places, line, markup, paint = () => {}) {
    holder.classList.toggle("alone", !line);
    show(holder, openings, markup, (stroke, opening, i) => {
      place(stroke, { "--x": places[i], "--line": line ? heightAt(line, places[i]) : 0 });
      paint(stroke, opening);
    });
  }

  // The axis says every sixth hour and now, from now back: an hour whose word would touch the one after it stays unsaid.
  function drawHours(chart, { from, to, width, x }) {
    const sixths = Array.from({ length: 10 }, (_, i) => new Date(from).setHours(6 * i, 0, 0, 0)).filter((at) => at >= from && at < to);
    const moments = [to, ...sixths.reverse()];
    const labels = show(chart.querySelector(".hours"), moments, "<span></span>", (label, at) => setText(label, at === to ? T.now : clock.format(at)));
    let free = Infinity;
    labels.map(sizeOf).forEach(({ w, pad }, i) => {
      const left = limit(x(moments[i]) - w / 2, -pad, width - w + pad);
      const covered = left + w > free;
      place(labels[i], { left });
      labels[i].classList.toggle("covered", covered);
      if (!covered) free = left;
    });
  }

  // The openings in a row up to the last one, less than two hours between one and the next, and how the room cooled as they
  // began, if it did noticeably: from the reading of that moment to now's, or to the lowest one within half an hour after the
  // last of them.
  const PAUSE = 2 * HOUR;
  const rowOf = (openings) => openings.slice(openings.findLastIndex(({ start }, i) => !i || start - openings[i - 1].end >= PAUSE));
  function coolingOf(row, readings) {
    if (!row.length || !readings) return null;
    const [{ start }, { end, running }] = [row[0], row.at(-1)];
    const from = { at: start, value: readingAt(readings, start).value };
    const to = running ? readings.at(-1) : least([from, ...readings.filter(({ at }) => at > start && at <= end + HOUR / 2)], ({ value }) => value);
    return from.value - to.value >= 0.3 ? { from, to } : null;
  }

  // What is said below a drawing, one thing to a line, as short as it goes. In a heater's chart: since when a door stands open
  // or the heater is on, or until when it was so last.
  function lately(spans, is) {
    const last = spans.at(-1);
    return !last ? T.room.never(is) : last.cut && last.running ? T.room.always(is) : T.room[last.running ? "now" : "last"](is, stamp(last.running ? last.start : last.end));
  }
  // In that of a door or a window: how often it was open and how long in all, or when it was open once.
  const isBrief = (time) => time < MINUTE / 2;
  function saidOfOne(opening) {
    const { start, end, running, cut } = opening;
    if (running) return capital(lately([opening], T.openWord));
    if (cut) return capital(T.room.until(stamp(end)));
    return capital(T.room.once(isDay(start) ? "" : T.yesterday, clock.format(start), isBrief(end - start) ? "" : lasting(end - start)));
  }
  function saidOfAll(openings) {
    if (openings.length < 2) return openings.length ? saidOfOne(openings[0]) : capital(T.room.never(T.openWord));
    const all = spent(openings);
    return T.room.often(T.times(openings.length), isBrief(all) ? "" : lasting(all));
  }
  // And how the room cooled meanwhile, else between what temperatures it was.
  function saidOfRoom(row, readings, cooled) {
    if (!readings) return "";
    if (!cooled) {
      const [low, high] = rangeOf(readings).map(({ value }) => temp(value));
      return T.room.warmth(low === high ? low : T.range(low, high));
    }
    return T.room.cooled(temp(cooled.from.value), temp(cooled.to.value), row[0].cut ? "" : stamp(row[0].start), row.at(-1).running);
  }
  // Since when it is as it is. A start of Home Assistant counts as a change of the entity, so the past goes first.
  function sinceSaid({ state, last_changed: changed }, openings, { from, to }) {
    const open = state === "on";
    const last = openings?.at(-1);
    let since = Date.parse(changed) || to;
    if (openings && !GONE.has(state)) {
      if (last && !(open && last.cut)) since = open ? last.start : last.end;
      else if (since > from) return T.room.over(T.hours(HOURS));
    }
    return open && since > from ? T.room.since(lasting(Math.max(to - since, MINUTE))) : T.sinceThen(stamp(since));
  }

  // A line of words behind a name, which has the color of its row.
  const lineFor = (tint) => `<p><b class="${tint}"></b> <span></span></p>`;
  const spansFor = (look, names) => names.map((name) => `<span class="${look}" data-of="${name}"></span>`).join("");
  const courseOf = (labels, marks, under = "", over = "") => `<div class="course" aria-hidden="true">${under}<svg><path/></svg>${over}`
    + `${spansFor("label", labels)}${spansFor("mark", marks)}</div>`;
  const AXIS_OF_HOURS = '<div class="hours" aria-hidden="true"></div>';
  // Works names what a heater reports to do: "heat", "cool" for one that keeps the room cool, or nothing.
  const WORKS = { heat: ["heat", "heater", ["heating", "preheating"]], cool: ["air", "cooler", ["cooling"]] };
  const heaterChart = (id, warmth, openings, works = "") => {
    const [tint = "heat"] = WORKS[works] ?? [];
    const lines = `${openings.length ? lineFor("air") : ""}${works ? lineFor(tint) : ""}`;
    return `<div class="chart room-chart ${tint}"${attributes({ "data-heater": id, "data-warmth": warmth, "data-openings": openings.join(" "), "data-works": works })}>`
      + `<div class="head"><span class="value">${live(warmth, "temp")}</span><span class="range"></span>`
      + '<span class="scrub" aria-hidden="true"><span class="at-value"></span><span class="at-time"></span></span></div>'
      + courseOf(["high", "low", "goal"], ["high", "low", "now"], '<span class="goal"></span>', '<span class="scrub-line"><span class="scrub-dot"></span></span>')
      + `${openings.length ? '<div class="openings" aria-hidden="true"></div>' : ""}${works ? '<div class="phases" aria-hidden="true"></div>' : ""}${AXIS_OF_HOURS}`
      + `${lines && `<div class="said">${lines}</div>`}</div>`;
  };
  const openingChart = (id, warmth) => `<div class="chart room-chart air"${attributes({ "data-entity": id, "data-opening": id, "data-warmth": warmth })}>`
    + `<div class="head"><span class="value">${live(id, "binary")}</span><span class="range"></span></div>`
    + `<div class="openings"><div class="strokes"></div><span class="label" aria-hidden="true"></span></div>${warmth ? courseOf(["now", "high", "low"], ["high", "low", "now"]) : ""}`
    + `${AXIS_OF_HOURS}<div class="said"><p></p>${warmth ? "<p></p>" : ""}</div></div>`;

  function drawHeater(chart) {
    const { heater, warmth, openings: listed, works } = chart.dataset;
    const day = dayIn(chart);
    if (!day.width) return;
    drawHours(chart, day);
    const doors = listOf(listed).map((id) => ({ id, openings: openingsOf(id, day) })).filter(({ openings }) => openings !== null);
    const openings = doors.flatMap((door) => door.openings ?? []).sort((a, b) => a.start - b.start);
    const places = placesOf(openings, day);
    const readings = warmthOf(warmth, day);
    const goal = ha.state(heater) === "off" ? null : number(ha.attr(heater, "temperature"));
    const line = drawCourse(chart, readings, day, places, { goal });
    if (line) readers.set(chart, (spot) => follow(chart, spot, { readings, line, day }));
    else readers.delete(chart);
    const strokes = chart.querySelector(".openings");
    if (strokes) drawOpenings(strokes, openings, places, line, "<i></i>");
    const [, name, states] = WORKS[works] ?? [];
    const phases = states ? timesOf(`${heater}:hvac_action`, states, day) : null;
    const band = chart.querySelector(".phases");
    if (band) {
      band.hidden = phases === null;
      show(band, phases ?? [], "<i></i>", (phase, { start, end }) => place(phase, { "--x": day.x(start), width: day.x(end) - day.x(start) }));
    }

    // Of several doors and windows the words name the one that was open last.
    setText(chart.querySelector(".range"), readings || phases || readings === undefined || doors.length ? T.lastHours(HOURS) : T.noPast);
    if ([readings, phases, ...doors.map((door) => door.openings)].includes(undefined)) return;
    const door = doors.length ? least(doors, (some) => -(some.openings.at(-1)?.end ?? 0)) : null;
    const lines = [
      ...(listed ? [door ? [nameOf(door.id), lately(door.openings, T.openWord)] : ["", ""]] : []),
      phases ? [T.room[name], lately(phases, T.onWord)] : ["", ""],
    ];
    chart.querySelectorAll(".said > p").forEach((said, i) => [...said.children].forEach((part, j) => setText(part, lines[i][j])));
  }
  function follow(chart, spot, { readings, line, day }) {
    const x = limit(spot - chart.querySelector(".course").getBoundingClientRect().left, line[0][0], day.width);
    const at = day.from + (x / day.width) * (day.to - day.from);
    place(chart.querySelector(".scrub-line"), { left: x });
    place(chart.querySelector(".scrub-dot"), { top: heightAt(line, x) });
    return [temp(readingAt(readings, at).value), at];
  }

  // The opening whose stroke was tapped, by its id: then the chart tells of that one alone.
  let picked = null;
  function drawOpening(chart) {
    const { opening: id, warmth } = chart.dataset;
    const day = dayIn(chart);
    if (!day.width) return;
    drawHours(chart, day);
    const openings = openingsOf(id, day);
    const strokes = openings ?? [];
    const places = placesOf(strokes, day, true);
    const readings = warmthOf(warmth, day);
    const one = strokes.find((opening) => String(opening.id) === picked);
    const row = one ? [one] : rowOf(strokes);
    const cooled = coolingOf(row, readings);
    const line = drawCourse(chart, readings, day, places, { side: -1, cooled });
    drawOpenings(chart.querySelector(".strokes"), strokes, places, line, '<button type="button"></button>', (stroke, opening) => {
      stroke.style.setProperty("--minutes", (length(opening) / MINUTE).toFixed(2));
      stroke.setAttribute("aria-label", saidOfOne(opening));
      stroke.setAttribute("aria-pressed", String(opening === one));
      stroke.value = opening.id;
    });
    // The longest stroke says how long.
    const label = chart.querySelector(".openings > .label");
    const longest = strokes.length ? least(strokes, (opening) => -length(opening)) : null;
    setText(label, longest ? lasting(length(longest)) : "");
    if (longest) {
      const { w, pad } = sizeOf(label);
      label.style.setProperty("--minutes", (length(longest) / MINUTE).toFixed(2));
      place(label, { left: limit(places[strokes.indexOf(longest)] - w / 2, -pad, day.width - w + pad) });
    }

    setText(chart.querySelector(".range"), sinceSaid(ha.entity(id), openings, day));
    if (openings === undefined || readings === undefined) return;
    const lines = [one ? saidOfOne(one) : openings ? saidOfAll(openings) : T.noPast, saidOfRoom(row, readings, cooled)];
    chart.querySelectorAll(".said > p").forEach((part, i) => setText(part, lines[i]));
  }
  // A tap picks the stroke it falls closest to, and another tap, wherever it falls, lets go of it.
  const REACH = 24;
  addEventListener("click", ({ target, clientX, clientY }) => {
    const strokes = target.closest?.("[data-opening] > :is(.openings, .course)") ? [...target.closest("[data-opening]").querySelectorAll(".strokes > button")] : [];
    const away = (stroke) => {
      const { left, width, top } = stroke.getBoundingClientRect();
      return stroke === target ? 0 : Math.hypot(left + width / 2 - clientX, Math.max(top - clientY, 0));
    };
    const stroke = strokes.length ? least(strokes, away) : null;
    const next = stroke && away(stroke) <= REACH && stroke.value !== picked ? stroke.value : null;
    if (next === picked) return;
    picked = next;
    openingsAgain();
  });
  addEventListener("malu-view", () => { picked = null; });

  const heatersAgain = draw(".room-chart[data-heater]", drawHeater);
  const openingsAgain = draw(".room-chart[data-opening]", drawOpening);
  // How tall a drawing with the strokes of a door becomes, its past decides. So the tile of a door or a window asks for it as
  // its room opens, and its view is complete at once.
  draw(".tile[data-info][data-entity^='binary_sensor.']:not([data-fav])", ({ dataset: { entity: id } }) => {
    if (isOpening(id)) pastOf(id);
  });
  // Charts in a fold or a popup show once it opens.
  const again = () => [chartsAgain, heatersAgain, openingsAgain].forEach((each) => each());
  document.addEventListener("toggle", again, true);
  addEventListener("resize", again);
  // The tiles that name the doors may come into the page after a chart.
  addEventListener("malu-modules", heatersAgain);

  // The tile of a door or a window lists the sensor of its room's temperature.
  const { binary_sensor: binaryBlocks } = BUILDERS;
  BUILDERS.binary_sensor = (state, entity) => {
    const [id, ...others] = state.ids;
    return isOpening(id) ? [block("", openingChart(id, others.find(isWarmth)), "history")] : binaryBlocks(state, entity);
  };
  share({ heaterChart });
});
