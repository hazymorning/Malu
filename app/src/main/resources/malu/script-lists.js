// Malu script: lists. Forecasts, events and to-do lists.
(window.maluStyle ??= []).push((style) => {
  const {
    all, refuse, valid, friendly, fill, esc, svg, lessMotion, MOVE, readJSON, failed, waiting, recovered, answers, LOCALE,
    decimal, whole, WEATHER, number, temp, percent, word, isDate, moment, dayOf, when, draw, supports, live, grid,
    tile: tileMarkup, block, head, BUILDERS, detailsAgain, T, texts,
  } = style;

  texts({
    de: {
      nextDays: "Die nächsten Tage", wind: "Wind", clouds: "Bewölkung", nextWeeks: "Die nächsten zwei Wochen",
      event: "Termin", allDay: "ganztägig", rainChance: "Regenwahrscheinlichkeit",
      moreItems: (n) => (n === 1 ? "1 weiterer" : `${n} weitere`), addItem: "Hinzufügen", finished: "Erledigt",
      removeItem: "Löschen",
    },
    en: {
      nextDays: "Next few days", wind: "Wind", clouds: "Cloud cover", nextWeeks: "Next two weeks", event: "Event",
      allDay: "all day", rainChance: "Chance of rain", moreItems: (n) => `${n} more`, addItem: "Add item",
      finished: "Completed", removeItem: "Delete",
    },
  });

  const listKept = (list) => (Array.isArray(list) ? list : undefined);

  const DAYS = 10;
  const day = new Intl.DateTimeFormat(LOCALE, { weekday: "short" });
  const windSpeed = (value, unit) => `${(unit === "m/s" ? decimal : whole).format(value)} ${unit}`;
  const forecastOf = answers("malu.forecasts", (id) => ha.call("weather.get_forecasts", { type: "daily" }, { entity_id: id })
    .then((answer) => answer?.[id]?.forecast ?? []), { kept: listKept, told: () => forecastAgain() });
  const forecastAgain = draw("[data-forecast]", (row) => {
    const id = row.dataset.forecast;
    if (!valid(id)) return;
    const unit = ha.attr(id, "wind_speed_unit") || "km/h";
    const midnight = new Date().setHours(0, 0, 0, 0);
    const days = forecastOf(id, ha.state(id) !== "unavailable" && supports(id, "daily")) ?? [];
    fill(row, days.filter((entry) => moment(entry.datetime) >= midnight).slice(0, DAYS).map((entry) => {
      const name = dayOf(moment(entry.datetime), day);
      const temps = [entry.temperature, entry.templow].filter((value) => number(value) !== null).map((value) => temp(Math.round(value) + 0));
      const facts = [
        ["umbrella", entry.precipitation_probability, percent, T.rainChance],
        ["wind", entry.wind_speed, (value) => windSpeed(value, unit), T.wind],
        ["drop", entry.humidity, percent, T.classes.humidity],
      ].filter(([, value]) => number(value) !== null);
      const said = [name, word(entry.condition), temps.length > 1 ? T.range(temps[1], temps[0]) : temps[0],
        ...facts.map(([, value, format, label]) => `${label} ${format(value)}`)].filter(Boolean).join(", ");
      return `<div class="day" role="img" aria-label="${esc(said)}"><span class="label">${esc(name)}</span>${svg(WEATHER[entry.condition] || "cloud")}`
        + `<span class="temps">${temps.map((text) => `<span>${esc(text)}</span>`).join("")}</span>`
        + (facts.length ? `<span class="facts">${facts.map(([icon, value, format]) => `<span>${svg(icon)}${esc(format(value))}</span>`).join("")}</span>` : "")
        + "</div>";
    }).join(""));
  });

  function weatherBlocks(state) {
    const [id] = state.ids;
    return [
      head(state, { icon: "cloud", status: live(id, "weather"), extra: { "data-weather": id } }),
      block(T.nextDays, `<div class="days" data-forecast="${esc(id)}"></div>`, "forecast"),
      block(T.now, grid([
        tileMarkup({ id, tint: "air", icon: "drop", name: T.classes.humidity, status: live(`${id}:humidity`, "pct"), wide: false }),
        tileMarkup({ id, tint: "air", icon: "wind", name: T.wind, status: live(id, "wind"), wide: false }),
        tileMarkup({ id, tint: "air", icon: "partly", name: T.clouds, status: live(`${id}:cloud_coverage`, "pct"), wide: false }),
        tileMarkup({ id, tint: "air", icon: "gauge", name: T.classes.pressure, status: live(id, "pressure"), wide: false }),
      ]), "now"),
    ];
  }

  const eventsOf = answers("malu.events", (id) => ha.call("calendar.get_events", { duration: { days: 14 } }, { entity_id: id })
    .then((answer) => answer?.[id]?.events ?? []), { fresh: 5 * 6e4, kept: listKept, told: () => detailsAgain() });
  function calendarBlocks(state) {
    const [id] = state.ids;
    const events = (eventsOf(id) ?? []).filter(({ end }) => !(moment(end) <= Date.now()));
    return [
      head(state, { icon: "calendar", status: live(id, "event") }),
      block(T.nextWeeks, grid(events.map(({ start, summary }) => {
        const at = isNaN(moment(start)) ? "" : isDate(start) ? `${when(start)}, ${T.allDay}` : when(start);
        return `<div class="tile wide media">${svg("calendar")}<span class="text"><span class="name">${esc(summary || T.event)}</span><span class="status">${esc(at)}</span></span></div>`;
      })), "events"),
    ];
  }

  function todoBlocks(state) {
    return [block("", `<div class="todo" data-todo="${esc(state.ids[0])}" data-done></div>`, "list")];
  }

  Object.assign(BUILDERS, { weather: weatherBlocks, calendar: calendarBlocks, todo: todoBlocks });

  // A change to an item shows at once and holds until a read that began after its call came back; a tick holds at least
  // SHOWN long, so that it shows where it was tapped before its row moves. A change Home Assistant refuses goes at once
  // and its row shakes.
  const todos = new Map();
  const SHOWN = 1000;
  // A list is read as it shows, once the last read is a minute old or its number of open items has changed: that number, its
  // state, says nothing of an item with a new text. The phone keeps the last items for the next start.
  const FRESH = 6e4;
  const LISTS = "malu.lists";
  const itemsOf = (list) => (Array.isArray(list) ? list : []).filter((item) => item instanceof Object)
    .map(({ uid, summary, status }) => ({ uid, summary, status }));
  const lists = readJSON(localStorage, LISTS, (kept) => kept instanceof Object) ?? {};
  const todoOf = (id) => {
    if (!todos.has(id)) {
      const items = Object.hasOwn(lists, id) ? itemsOf(lists[id]) : null;
      todos.set(id, { items, state: undefined, at: -Infinity, reads: 0, seen: 0, reading: false, again: false, pending: new Set() });
    }
    return todos.get(id);
  };
  const keyOf = (item) => String(item.uid ?? item.summary ?? "");
  let editor = null;
  const fillLists = (id) => all(`[data-todo="${CSS.escape(id)}"]`).forEach(fillTodo);
  draw("[data-todo]", (holder) => {
    const id = holder.dataset.todo;
    if (!valid(id)) return;
    fillTodo(holder);
    const list = todoOf(id);
    const state = ha.state(id);
    const due = state !== undefined && (state !== list.state || Date.now() - list.at >= FRESH);
    if (due && !waiting(`todo ${id}`)) readTodo(id);
  });
  function readTodo(id) {
    const list = todoOf(id);
    if (list.reading) {
      list.again = true;
      return;
    }
    list.reading = true;
    list.state = ha.state(id);
    list.at = Date.now();
    const turn = ++list.reads;
    ha.call("todo.get_items", {}, { entity_id: id }).then((answer) => {
      list.items = itemsOf(answer?.[id]?.items);
      recovered(`todo ${id}`);
      list.seen = turn;
      settleTodo(id);
      // Last, as a full storage takes no more.
      localStorage.setItem(LISTS, JSON.stringify(Object.assign(lists, { [id]: list.items })));
    }, () => {
      list.at = -Infinity;
      failed(`todo ${id}`);
    }).finally(() => {
      list.reading = false;
      if (list.again) {
        list.again = false;
        readTodo(id);
      }
    });
  }
  function settleTodo(id) {
    const list = todoOf(id);
    for (const change of list.pending) if (change.shown && list.seen > change.turn) list.pending.delete(change);
    fillLists(id);
  }
  // to is how the item shows meanwhile: a status and the part of the list it stays in, a summary, or gone.
  function changeItem(id, key, to, action, data = {}, hold = 0) {
    const list = todoOf(id);
    const change = { key, to, turn: Infinity, shown: !hold };
    list.pending.add(change);
    if (hold) {
      setTimeout(() => {
        change.shown = true;
        settleTodo(id);
      }, hold);
    }
    fillLists(id);
    ha.call(`todo.${action}`, { item: key, ...data }, { entity_id: id }).then(() => {
      change.turn = list.reads;
    }, () => {
      list.pending.delete(change);
      fillLists(id);
      all(`[data-todo="${CSS.escape(id)}"] [data-key="${CSS.escape(key)}"]`).filter((row) => !leaving.has(row)).forEach(refuse);
    }).finally(() => readTodo(id));
  }
  const markups = new WeakMap();
  const leaving = new WeakSet();
  const fold = (row, opening) => {
    const frames = [
      { height: `${row.offsetHeight}px`, overflow: "hidden" },
      { height: 0, minHeight: 0, paddingTop: 0, paddingBottom: 0, marginTop: 0, marginBottom: `-${getComputedStyle(row.parentElement).rowGap}`, opacity: 0, overflow: "hidden" },
    ];
    return row.animate(opening ? frames.reverse() : frames, { ...MOVE, fill: opening ? "none" : "forwards" });
  };
  function put(element, markup) {
    if (markups.get(element) === markup) return;
    const calm = markups.has(element) && !lessMotion.matches;
    markups.set(element, markup);
    const name = (child) => (child.dataset.key === undefined ? child.tagName + child.className : `#${child.dataset.key}`);
    const old = new Map([...element.children].map((child) => [name(child), child]));
    const template = document.createElement("template");
    template.innerHTML = markup;
    const fresh = [];
    const children = [...template.content.children].map((child) => {
      const kind = name(child);
      const same = old.get(kind);
      old.delete(kind);
      markups.set(child, child.outerHTML);
      // A child that comes back while it folds away takes the place of its fold.
      if (same && !leaving.has(same) && markups.get(same) === markups.get(child)) return same;
      if (same) same.replaceWith(child);
      else fresh.push(child);
      return child;
    });
    for (const child of [...element.children]) {
      if (leaving.has(child) || children.includes(child)) continue;
      if (!calm) {
        child.remove();
        continue;
      }
      leaving.add(child);
      fold(child, false).finished.then(() => child.remove(), () => child.remove());
    }
    let at = element.firstElementChild;
    for (const child of children) {
      while (at && leaving.has(at)) at = at.nextElementSibling;
      // The others move around a child that holds the focus, as moving it would take the focus and the keyboard away.
      if (child === at || child.contains(document.activeElement)) at = child.nextElementSibling;
      else element.insertBefore(child, at);
    }
    if (calm) fresh.forEach((child) => fold(child, true));
  }
  function fillTodo(holder) {
    const id = holder.dataset.todo;
    const list = todoOf(id);
    if (!holder.querySelector(".todo-open")) {
      holder.innerHTML = `<div class="todo-open"></div><label class="search todo-add" hidden>${svg("plus")}`
        + `<input type="text" placeholder="${esc(T.addItem)}" enterkeyhint="enter" autocomplete="off"></label>`
        + (holder.hasAttribute("data-done") ? `<div class="todo-done"></div>` : "");
    }
    const add = holder.querySelector(".todo-add");
    add.hidden = !supports(id, "create");
    add.lastElementChild.setAttribute("aria-label", `${friendly(id)}, ${T.addItem}`);
    if (!list.items) return;
    let edited = editor?.holder === holder ? editor : null;
    // An item stays in its part of the list, and among the rows that show, while its text is edited.
    const items = list.items.map((item) => {
      const key = keyOf(item);
      const shown = { ...item, key, part: item.status };
      for (const change of list.pending) if (change.key === key) Object.assign(shown, change.to);
      if (key === edited?.key) shown.part = edited.part;
      return shown;
    }).filter((item) => !item.gone);
    if (edited && !items.some((item) => item.key === edited.key)) edited = editor = null;
    const open = items.filter((item) => item.part !== "completed");
    const finished = items.filter((item) => item.part === "completed");
    const most = Number(holder.dataset.most) || Infinity;
    const updates = supports(id, "update");
    const check = (text, off) => `<button class="check" role="checkbox" aria-checked="false" aria-label="${esc(text)}"${off ? " disabled" : ""}>${svg("check")}</button>`;
    const row = (item) => (item.key === edited?.key
      ? `<div class="todo-item editing" data-key="${esc(item.key)}">${check(edited.text)}<input class="name" type="text" value="${esc(edited.text)}"`
        + ` aria-label="${esc(edited.text)}" enterkeyhint="done" autocomplete="off"${updates ? "" : " readonly"}>`
        + `${supports(id, "delete") ? `<button class="round" aria-label="${esc(T.removeItem)}">${svg("trash")}</button>` : ""}</div>`
      : `<div class="todo-item" data-key="${esc(item.key)}">${check(item.summary, !updates)}<span class="name">${esc(item.summary)}</span></div>`);
    const listed = open.filter((item, index) => index < most || item.key === edited?.key);
    put(holder.querySelector(".todo-open"), listed.map(row).join("")
      + (open.length > listed.length ? `<button class="todo-more" data-entity="${esc(id)}" data-info data-name="${esc(friendly(id))}">${esc(T.moreItems(open.length - listed.length))}</button>` : "")
      + (open.length ? "" : `<p class="hint">${esc(T.allDone)}</p>`));
    const done = holder.querySelector(".todo-done");
    if (done) put(done, finished.length ? `<h3>${esc(T.finished)}</h3>${finished.map(row).join("")}` : "");
    const statuses = new Map(items.map((item) => [item.key, item.status]));
    for (const element of all("[data-key]", holder).filter((each) => !leaving.has(each))) {
      const checked = statuses.get(element.dataset.key) === "completed";
      element.classList.toggle("done", checked);
      element.querySelector(".check").setAttribute("aria-checked", String(checked));
    }
  }

  // An item is finished or opened again with its check and edited with a tap elsewhere on it. Enter or leaving the field,
  // also with its view, keeps a changed text; Escape does not.
  const editable = (id) => supports(id, "update") || supports(id, "delete");
  const fieldOf = ({ holder, key }) => holder.querySelector(`.todo-item.editing[data-key="${CSS.escape(key)}"] input`);
  const editedRow = (node) => {
    const row = editor && node?.closest?.(".todo-item.editing");
    return row?.isConnected && !leaving.has(row) ? row : null;
  };
  function edit(row) {
    if (editor) stopEditing(true);
    const holder = row.closest("[data-todo]");
    editor = { holder, key: row.dataset.key, text: row.querySelector(".name").textContent, part: row.closest(".todo-done") ? "completed" : "needs_action" };
    fillTodo(holder);
    const field = fieldOf(editor);
    field.focus();
    field.setSelectionRange(field.value.length, field.value.length);
  }
  function stopEditing(keep) {
    const { holder, key, text } = editor;
    const typed = fieldOf(editor)?.value.trim();
    editor = null;
    if (keep && typed && typed !== text) changeItem(holder.dataset.todo, key, { summary: typed }, "update_item", { rename: typed });
    else fillTodo(holder);
  }
  document.addEventListener("click", (event) => {
    const row = event.target.closest?.(".todo-item");
    const holder = row?.closest("[data-todo]");
    if (!holder || leaving.has(row)) return;
    const id = holder.dataset.todo;
    if (row.classList.contains("editing")) {
      if (!event.target.closest(".round")) return;
      editor = null;
      ha.haptic();
      changeItem(id, row.dataset.key, { gone: true }, "remove_item");
      return;
    }
    if (!event.target.closest(".check")) {
      if (editable(id)) edit(row);
      return;
    }
    const check = row.querySelector(".check");
    if (check.disabled) return;
    const status = check.getAttribute("aria-checked") === "true" ? "needs_action" : "completed";
    ha.haptic();
    changeItem(id, row.dataset.key, { status, part: row.closest(".todo-done") ? "completed" : "needs_action" }, "update_item", { status }, SHOWN);
  });
  document.addEventListener("focusout", (event) => {
    const row = editedRow(event.target);
    if (row && !row.contains(event.relatedTarget)) stopEditing(true);
  });
  document.addEventListener("keydown", (event) => {
    if (!editedRow(event.target) || event.isComposing) return;
    if (event.key === "Escape" || (event.key === "Enter" && event.target.matches("input"))) {
      event.preventDefault();
      stopEditing(event.key === "Enter");
    }
  });
  addEventListener("malu-view", () => {
    if (editor) stopEditing(true);
  });
  document.addEventListener("keydown", (event) => {
    const field = event.target.closest?.(".todo-add input");
    if (!field || event.key !== "Enter" || event.isComposing) return;
    event.preventDefault();
    const id = field.closest("[data-todo]").dataset.todo;
    const text = field.value.trim();
    if (!text) return;
    field.value = "";
    ha.call("todo.add_item", { item: text }, { entity_id: id }).catch(() => {
      if (!field.value) field.value = text;
    }).finally(() => readTodo(id));
  });
});
