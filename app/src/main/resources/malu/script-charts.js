// Malu script: charts. What a device did in the last 24 hours, as a line, a band or a list.
(window.maluStyle ??= []).push((style) => {
  const {
    exists, setText, esc, atEdge, HOUR, answers, clock, listed, capital, number, word, isDay, stamp, FORMATS, draw, live,
    GONE, T, texts,
  } = style;

  texts({
    de: {
      briefly: "Kurz", minutes: (n) => `${n} Min.`, hours: (n) => `${n} Std.`, hoursMinutes: (h, m) => `${h} Std. ${m} Min.`,
      lastHours: (n) => `Letzte ${n} Std.`, noHistory: "Noch kein Verlauf", steady: (value) => `Gleichbleibend ${value}`,
      joined: (first, second) => `${first} ${second}`, changedSince: (word, stamp) => `${word} seit ${stamp}`,
      spanFrom: (day, start, end) => `${day ? `${day} ` : ""}von ${start} bis ${end}`, spanUntil: (end) => `bis ${end}`,
      spanSince: (start, again) => `${again ? "wieder " : ""}seit ${start}`,
      unchanged: "In den letzten 24 Stunden unverändert", noPast: "Verlauf nicht verfügbar",
    },
    en: {
      briefly: "Briefly", minutes: (n) => `${n} min`, hours: (n) => `${n} h`, hoursMinutes: (h, m) => `${h} h ${m} min`,
      lastHours: (n) => `Last ${n} h`, noHistory: "No history yet", steady: (value) => `Steady at ${value}`,
      joined: (first, second) => `${first} ${second}`, changedSince: (word, stamp) => `${word} since ${stamp}`,
      spanFrom: (day, start, end) => `from ${start} to ${end}${day ? ` ${day}` : ""}`, spanUntil: (end) => `until ${end}`,
      spanSince: (start, again) => `${again ? "again " : ""}since ${start}`, unchanged: "Unchanged in the last 24 hours",
      noPast: "History not available",
    },
  });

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

  const HOURS = 24;
  const formatOf = (entity) => {
    const unit = entity.attributes.unit_of_measurement;
    return unit === "°C" || unit === "°F" ? "temp" : unit === "%" ? "pct" : "unit";
  };
  const AXIS = `<div class="axis"><span></span><span></span><span>${esc(T.now)}</span></div>`;
  // The area under a line fades out downwards, in a gradient of its own chart.
  let fades = 0;
  const FRAMES = {
    line: (value, bars) => {
      const fade = `malu-fade-${(fades += 1)}`;
      return `<div class="head"><span class="value">${value}</span><span class="range"></span>`
        + `<span class="scrub" aria-hidden="true"><span class="at-value"></span><span class="at-time"></span></span></div>`
        + `<svg viewBox="0 0 300 96" preserveAspectRatio="none" aria-hidden="true"><defs><linearGradient id="${fade}" x1="0" y1="0" x2="0" y2="1">`
        + `<stop class="top" offset="0"/><stop class="bottom" offset="1"/></linearGradient></defs>`
        + `${bars ? `<path class="bars"/>` : ""}<path class="area" fill="url(#${fade})"/><path class="line"/></svg>`
        + `${AXIS}${bars ? `<p class="note"><span class="key" hidden></span><span class="spent"></span></p>` : ""}`
        + `<span class="scrub-line" aria-hidden="true"><span class="scrub-dot"></span></span>`;
    },
    band: () => `<div class="head"><span class="value">–</span><span class="range">${esc(T.lastHours(HOURS))}</span></div>`
      + `<div class="band"><svg viewBox="0 0 1000 14" preserveAspectRatio="none" aria-hidden="true"></svg></div>${AXIS}<p class="changes"></p>`,
    list: (value) => `<div class="head"><span class="value">${value}</span><span class="range"></span></div><p class="changes"></p>`,
  };
  function frameChart(holder) {
    const { chart: id, attribute, bars, kind } = holder.dataset;
    holder.dataset.kind = Object.hasOwn(FRAMES, kind) ? kind : "line";
    holder.dataset.format ||= holder.dataset.kind === "line" ? formatOf(ha.entity(id)) : "state";
    holder.innerHTML = FRAMES[holder.dataset.kind](live(attribute ? `${id}:${attribute}` : id, holder.dataset.format), bars);
  }

  // A line chart keeps its scale: the hours it spans, the value at its foot and the values it spans upwards.
  const scales = new WeakMap();
  // A reading stamped after now, by a server clock ahead of the phone's, is drawn at now.
  function drawLine(chart, points, from, to) {
    const readings = points.map((point) => ({ at: Math.min(Math.max(point.at, from), to), value: number(point.state) }))
      .filter((point) => point.value !== null);
    const line = chart.querySelector(".line");
    const area = chart.querySelector(".area");
    if (!readings.length) {
      line.removeAttribute("d");
      area.removeAttribute("d");
      scales.delete(chart);
      return T.noHistory;
    }
    readings.push({ at: to, value: readings[readings.length - 1].value });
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
    scales.set(chart, { from, to, low: low - pad, span: high - low + 2 * pad, readings, drawn });
    const entity = ha.entity(chart.dataset.chart) || { attributes: {} };
    const format = FORMATS[chart.dataset.format] || FORMATS.unit;
    return low === high ? T.steady(format(entity, low)) : T.range(format(entity, low), format(entity, high));
  }

  function spansOf(points, from, to, states) {
    const on = (state) => (states ? states.includes(state) : ha.active(state));
    const spans = [];
    points.forEach((point, i) => {
      const start = Math.max(point.at, from);
      const end = Math.min(i + 1 < points.length ? points[i + 1].at : to, to);
      if (end > start && on(point.state)) spans.push([start, end]);
    });
    return spans;
  }
  const spent = (spans) => spans.reduce((sum, [start, end]) => sum + end - start, 0);

  const wordOf = (chart) => chart.dataset.word ?? T.onWord;
  function drawBand(chart, points, from, to) {
    const spans = spansOf(points, from, to, chart.dataset.states?.split(" "));
    const x = (at) => ((at - from) / (to - from)) * 1000;
    chart.querySelector(".band svg").innerHTML = spans.map(([start, end]) => `<rect x="${x(start).toFixed(1)}" width="${Math.max(x(end) - x(start), 4).toFixed(1)}" height="14"/>`).join("");
    const total = spent(spans);
    setText(chart.querySelector(".value"), total ? T.joined(lasting(total), wordOf(chart)) : points.length ? chart.dataset.none ?? T.alwaysOff : "–");
    setText(chart.querySelector(".changes"), spansSaid(chart, spans, points, from, to));
    return T.lastHours(HOURS);
  }

  // A band in words: its last three spans, one that runs on since it began, and then what the entity is since, where
  // that came after the last span. Spans that meet are one.
  const dayWord = (at) => (isDay(at) ? "" : isDay(at, -1) ? T.yesterday : null);
  function spansSaid(chart, spans, points, from, to) {
    if (!points.length) return T.noHistory;
    const joined = [];
    for (const [start, end] of spans) {
      if (joined.length && start <= joined[joined.length - 1][1]) joined[joined.length - 1][1] = end;
      else joined.push([start, end]);
    }
    const { state, at } = points[points.length - 1];
    const entity = ha.entity(chart.dataset.chart);
    const since = Math.min(at, (!chart.dataset.attribute && Date.parse(entity?.last_changed)) || Infinity);
    const said = joined.slice(-3).map(([start, end], i) => {
      if (end >= to) return T.spanSince(stamp(Math.min(start, since)), i > 0);
      if (start <= from) return T.spanUntil(stamp(end));
      const day = dayWord(start);
      return day !== null && day === dayWord(end) ? T.spanFrom(day, clock.format(start), clock.format(end))
        : T.spanFrom("", stamp(start), stamp(end));
    });
    const sentences = said.length ? [`${capital(wordOf(chart))} ${listed.format(said)}.`] : [];
    const ended = joined.length ? joined[joined.length - 1][1] : -Infinity;
    if (ended < to && since > ended + 6e4) {
      sentences.push(`${T.changedSince(spoken(chart.dataset.format || "state", state, entity?.attributes), stamp(since))}.`);
    }
    return sentences.join(" ");
  }

  // The drawing stretches to the chart, so the corners of a bar are scaled back.
  const STRETCHES = [5, 10, 15, 20, 30, 60, 120, 180, 240, 360, 720].map((minutes) => minutes * 6e4);
  function drawBars(chart, points, from, to) {
    const spans = spansOf(points, from, to, chart.dataset.barsStates?.split(" "));
    const box = chart.querySelector("svg").getBoundingClientRect();
    const width = box.width || 300;
    const sx = 300 / width;
    const sy = 96 / (box.height || 96);
    const length = STRETCHES.find((size) => (to - from) / size <= Math.max(6, width / 12)) ?? STRETCHES[STRETCHES.length - 1];
    const zone = new Date(from).getTimezoneOffset() * 6e4;
    const x = (at) => ((at - from) / (to - from)) * 300;
    const fix = (value) => value.toFixed(2);
    let path = "";
    for (let start = Math.floor((from - zone) / length) * length + zone; start < to; start += length) {
      const a = Math.max(start, from);
      const b = Math.min(start + length, to);
      const lit = spans.reduce((sum, [on, off]) => sum + Math.max(0, Math.min(off, b) - Math.max(on, a)), 0);
      if (!lit) continue;
      const gap = Math.min(Math.max((x(b) - x(a)) * 0.22, sx), 4 * sx);
      const near = x(a) + gap / 2;
      const far = Math.max(x(b) - gap / 2, near + sx);
      const top = 96 - Math.max((lit / (b - a)) * 96 * 0.8, 1.5 * sy);
      const rx = Math.min(2.5 * sx, (far - near) / 2);
      const ry = Math.min(2.5 * sy, 96 - top);
      path += `M${fix(near)} 96V${fix(top + ry)}Q${fix(near)} ${fix(top)} ${fix(near + rx)} ${fix(top)}H${fix(far - rx)}`
        + `Q${fix(far)} ${fix(top)} ${fix(far)} ${fix(top + ry)}V96Z`;
    }
    chart.querySelector(".bars").setAttribute("d", path);
    const total = spent(spans);
    chart.querySelector(".note .key").hidden = !total;
    setText(chart.querySelector(".note .spent"), total ? T.joined(lasting(total), wordOf(chart)) : points.length ? chart.dataset.none ?? T.alwaysOff : "");
  }

  function drawChanges(chart, points, from) {
    const changes = [];
    for (const point of points) {
      if (point.at < from && point !== points.at(-1)) continue;
      if (!changes.length || changes[changes.length - 1].state !== point.state) changes.push(point);
    }
    const format = chart.dataset.format || "state";
    const attributesOf = (ha.entity(chart.dataset.chart) || {}).attributes;
    const recent = changes.slice(-3).reverse().filter((point) => !GONE.has(point.state) || changes.length < 2);
    const text = recent.map((point, i) => (i ? T.joined : T.changedSince)(spoken(format, point.state, attributesOf), stamp(point.at))).join(" · ");
    setText(chart.querySelector(".changes"), text || (points.length ? T.unchanged : T.noHistory));
    return "";
  }

  // The past hours of an entity, or of one of its attributes: its readings, each { state, at }.
  const pastOf = answers("past", (question) => {
    const [id, attribute] = question.split(":");
    return ha.history(id, HOURS, attribute).then((past) => past[id]);
  }, { fresh: HOUR / 2, told: () => chartsAgain() });
  // An attribute's value as the app gives its past.
  const attributeState = (entity, attribute) => {
    const value = entity.attributes[attribute];
    if (value === undefined || value === null) return entity.state === "unavailable" ? "unavailable" : "unknown";
    return typeof value === "object" ? JSON.stringify(value) : String(value);
  };
  // What the entity does now joins its past, but for one of which Home Assistant keeps none: a past always begins with what
  // the entity was as its hours began.
  function pastWithNow(id, attribute) {
    const points = pastOf(attribute ? `${id}:${attribute}` : id);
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
    const { chart: id, attribute, bars, barsAttribute } = chart.dataset;
    if (!exists(id)) return;
    if (!chart.firstElementChild) frameChart(chart);
    if (!chart.checkVisibility()) return;
    const to = Date.now();
    const from = to - HOURS * HOUR;
    const [start, middle] = chart.querySelectorAll(":scope > .axis > span");
    setText(start, clock.format(from));
    setText(middle, clock.format(to - (HOURS / 2) * HOUR));
    const points = pastWithNow(id, attribute);
    const said = points ? KINDS[chart.dataset.kind](chart, points, from, to) : points === null ? T.noPast : null;
    if (said !== null) setText(chart.querySelector(".range"), said);
    const behind = bars && pastWithNow(bars, barsAttribute);
    if (behind) drawBars(chart, behind, from, to);
  }
  const chartsAgain = draw("[data-chart]", drawChart);
  // Charts in a fold or a popup show once it opens.
  document.addEventListener("toggle", chartsAgain, true);
  addEventListener("resize", chartsAgain);

  // Where a share of a chart's width falls: the time, the last reading by then, and the height of the drawn line there.
  function chartAt(scale, share) {
    const { from, to, low, span, readings, drawn } = scale;
    const at = Math.max(from + Math.min(1, Math.max(0, share)) * (to - from), drawn[0].at);
    const found = readings.findLast((point) => point.at <= at) ?? readings[0];
    const next = Math.max(drawn.findIndex((point) => point.at >= at), 0);
    const [a, b] = [drawn[Math.max(next - 1, 0)], drawn[next]];
    const value = b.at > a.at ? a.value + ((b.value - a.value) * (at - a.at)) / (b.at - a.at) : b.value;
    return { at, value: found.value, height: (value - low) / span };
  }
  // A finger on a line chart reads it: a thin line follows the finger, a dot sits on the line, and the head says what
  // it was and when. The reading starts once the finger rests a moment or moves sideways; a scroll before that ends it.
  const READ = { rest: 120, aside: 6 };
  let reading = null;
  function scrub(chart, x) {
    const scale = scales.get(chart);
    const svg = chart.querySelector(":scope > svg");
    if (!scale || !svg) return;
    const box = svg.getBoundingClientRect();
    const card = chart.getBoundingClientRect();
    const { at, value, height } = chartAt(scale, (x - box.left) / (box.width || 1));
    const line = chart.querySelector(".scrub-line");
    line.style.left = `${(box.left - card.left + ((at - scale.from) / (scale.to - scale.from)) * box.width).toFixed(1)}px`;
    line.style.top = `${(box.top - card.top).toFixed(1)}px`;
    line.style.height = `${box.height.toFixed(1)}px`;
    line.firstElementChild.style.top = `${((1 - height) * box.height).toFixed(1)}px`;
    const format = FORMATS[chart.dataset.format] || FORMATS.unit;
    setText(chart.querySelector(".at-value"), String(format(ha.entity(chart.dataset.chart) || { attributes: {} }, value)));
    setText(chart.querySelector(".at-time"), capital(stamp(at)));
  }
  const startReading = () => {
    if (!reading || reading.live) return;
    clearTimeout(reading.timer);
    reading.live = true;
    reading.chart.classList.add("scrubbing");
    scrub(reading.chart, reading.x);
  };
  const doneReading = (event) => {
    if (!reading || event.pointerId !== reading.pointer) return;
    clearTimeout(reading.timer);
    reading.chart.classList.remove("scrubbing");
    reading = null;
  };
  addEventListener("pointerdown", (event) => {
    const chart = event.target.closest?.(".chart[data-kind='line'] > svg")?.parentElement;
    if (!chart || !scales.has(chart) || event.button > 0 || !event.isPrimary || atEdge(event)) return;
    reading = { chart, pointer: event.pointerId, x: event.clientX, from: event.clientX, top: event.clientY, live: false };
    reading.timer = setTimeout(startReading, event.pointerType === "mouse" ? 0 : READ.rest);
  });
  addEventListener("pointermove", (event) => {
    if (!reading || event.pointerId !== reading.pointer) return;
    const across = Math.abs(event.clientX - reading.from);
    const along = Math.abs(event.clientY - reading.top);
    if (!reading.live && along > READ.aside && along > across) return doneReading(event);
    reading.x = event.clientX;
    if (reading.live) scrub(reading.chart, event.clientX);
    else if (across > READ.aside) startReading();
  });
  addEventListener("pointerup", doneReading);
  addEventListener("pointercancel", doneReading);
});
