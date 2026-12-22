"use strict";
(() => {
  // Home Assistant's entity ID format. One invalid ID would make it refuse the whole subscription.
  const ENTITY_ID = /^(?!.+__)(?!_)[\da-z_]+(?<!_)\.(?!_)[\da-z_]+(?<!_)$/;
  const ACTION = ENTITY_ID;
  const SEGMENT = /^[\w-]+$/;
  const PLACEHOLDER = /\{\{\s*([^{}]*?)\s*\}\}/g;
  // The states that count as on, in any case, marked by data-active on each element of their entity unless the entity
  // holds a choice or text, whose words are no on-state; a checkbox is checked unless its entity's state counts as off.
  const ACTIVE = new Set(["on", "playing", "heat", "cool", "heat_cool", "auto", "dry", "fan_only", "cleaning", "returning",
    "home", "open", "run"]);
  const INACTIVE = new Set(["off", "closed", "locked", "idle", "standby", "paused", "docked", "not_home",
    "disarmed", "unavailable", "unknown", "false", "0", ""]);
  const CHOICE = /^(?:input_)?(?:select|text)\./;
  const isActive = (state) => ACTIVE.has(String(state).toLowerCase());
  const SLIDER_INTERVAL = 250;
  const ECHO_GRACE = 1500;
  const OPTIMISTIC_TIMEOUT = 5000;
  // A slow device may report its new state seconds after Home Assistant ran the action.
  const CONFIRM_WAIT = 6000;
  const ERROR_FLAG_TIME = 2500;
  const PENDING_LIMIT = 10000;
  const IDLE_LEFT = 4;
  const IDLE_WAIT = 600;
  const PICTURE_WAIT = 150;

  const html = document.documentElement;
  const native = window.maluNative;
  const mark = document.querySelector('meta[name="malu-load"]');
  const load = Number(mark.content);
  const opening = mark.dataset.opening !== undefined;
  const send = (message) => native.postMessage(JSON.stringify({ ...message, load }));

  // A preview reads what the dashboard keeps on the phone, such as favorites, but what it changes there ends with it.
  if (mark.dataset.preview !== undefined) {
    Object.assign(sessionStorage, localStorage);
    Object.defineProperty(window, "localStorage", { value: sessionStorage });
  }

  const initial = JSON.parse(document.getElementById("malu-boot").textContent);
  let favorites = initial.favorites ?? null;

  const isRecord = (value) => value !== null && typeof value === "object" && !Array.isArray(value);

  // Scripts read the runtime's own entities, so that none can change what another one reads.
  function frozen(value) {
    if (value !== null && typeof value === "object" && !Object.isFrozen(value)) {
      Object.freeze(value);
      for (const inner of Object.values(value)) frozen(inner);
    }
    return value;
  }

  const states = new Map(Object.entries(initial.states || {}).map(([id, entity]) => [id, frozen(entity)]));
  const missing = new Set(initial.missing || []);
  const overlays = new Map();
  const requested = new Set();
  const templates = new Map();
  const bindingsOf = new WeakMap();
  const listeners = new Map();
  const locks = new WeakMap();
  const pendingCalls = new Map();
  const modules = [];
  let callId = 0;
  let root = null;
  let editing = null;
  let lookSent = null;

  const current = (id) => (overlays.has(id) ? overlays.get(id).entity : states.get(id));
  // The attributes a device had when it was last on, which it returns to when switched on again.
  const lastOn = new Map();
  const remember = (id, entity) => {
    if (entity && entity.state === "on") lastOn.set(id, entity.attributes);
  };
  for (const [id, entity] of states) remember(id, entity);
  const absent = (id) => !ENTITY_ID.test(id) || missing.has(id);

  // What a placeholder names: an entity, or the way to one of its attributes; null where it names neither.
  function refOf(source) {
    const [domain, name, ...path] = source.split(".");
    return SEGMENT.test(domain) && SEGMENT.test(name ?? "") && !path.includes("") ? { id: `${domain}.${name}`, path, source } : null;
  }

  function parse(source) {
    const parts = [];
    const ids = new Set();
    let last = 0;
    for (const match of source.matchAll(PLACEHOLDER)) {
      const ref = refOf(match[1]);
      if (!ref) continue;
      if (match.index > last) parts.push(source.slice(last, match.index));
      parts.push(ref);
      ids.add(ref.id);
      last = match.index + match[0].length;
    }
    if (!ids.size) return null;
    if (last < source.length) parts.push(source.slice(last));
    return { source, parts, ids };
  }

  function format(value) {
    if (value === undefined || value === null) return "";
    return typeof value === "object" ? JSON.stringify(value) : String(value);
  }

  function lookup(ref) {
    const entity = current(ref.id);
    if (!ref.path.length) return entity.state;
    let value = entity.attributes;
    for (const key of ref.path) {
      if (value === undefined || value === null) break;
      value = value[key];
    }
    return value;
  }

  function resolve(ref) {
    if (!current(ref.id)) return absent(ref.id) ? `⚠ ${ref.source}` : "";
    return format(lookup(ref));
  }

  const render = (template) => template.parts.map((part) => (typeof part === "string" ? part : resolve(part))).join("");

  // A value in a style is one number, length, percentage or color: it neither ends its declaration nor loads anything.
  const NUMERIC = /^[+-]?(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?(?:%|[a-z]+)?$/i;
  const COLOR = /^(?:#[\da-f]+|[a-z]+|(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\([^()]*\))$/i;
  const styled = (value) => (NUMERIC.test(value) || (COLOR.test(value) && CSS.supports("color", value)) ? value : "");
  const renderStyle = (template) =>
    template.parts.map((part) => (typeof part === "string" ? part : styled(resolve(part)))).join("");

  // In an action's parameters each value stays one value, so a name cannot add a key such as entity_id; a number in a
  // state, such as "21.5", is still a number.
  const LITERAL = /^(?:-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?|true|false|null)$/;

  function renderParams(template) {
    return fillJson(template.source, PLACEHOLDER, (whole, path) => (refOf(path) ? resolve(refOf(path)) : whole), (whole, path) => {
      const ref = refOf(path);
      const value = ref && current(ref.id) ? lookup(ref) : undefined;
      if (value === undefined) return ref ? resolve(ref) : whole;
      return typeof value === "string" && LITERAL.test(value) ? value : JSON.stringify(value) ?? "null";
    });
  }

  // Fills each mark in a piece of JSON: within a string with a text that becomes part of it, elsewhere with a value.
  function fillJson(source, mark, textOf, valueOf) {
    return source.replace(new RegExp(`"(?:[^"\\\\]|\\\\.)*"|${mark.source}`, "gs"), (found) => (found.startsWith('"')
      ? found.replace(mark, (...match) => JSON.stringify(textOf(...match)).slice(1, -1)) : found.replace(mark, valueOf)));
  }

  // Entity values may come from anyone, such as a feed's link: they never become script, a bound address leads only to
  // the web, to mail or to a phone, and a value never names the server of an address, as in "https://{{ … }}".
  const SCRIPTED = /^(?:on|srcdoc$)/i;
  const URL_ATTRIBUTES = new Set(["href", "xlink:href", "src", "action", "formaction", "data"]);
  const LINKS = new Set(["http:", "https:", "mailto:", "tel:"]);
  const SERVER = /\/\/[^/?#\s]*$/;
  const namesServer = (template) => template.parts.some((part, index) => typeof part !== "string"
    && SERVER.test(template.parts.slice(0, index).map((before) => (typeof before === "string" ? before : "x")).join("")));

  function schemeOf(address) {
    try {
      return new URL(address, document.baseURI).protocol;
    } catch {
      return "";
    }
  }

  // Placeholders count where an author wrote them: in a module's markup, bound once as the module goes into the page.
  // What scripts write is never bound, and a value a script puts in place of a rendered one stays the script's. The
  // section's own attributes are the app's.
  const TEMPLATES = ".//text()[contains(., '{{')] | .//*/@*[contains(., '{{')]";

  function bindTemplates(section) {
    const found = document.evaluate(TEMPLATES, section, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
    for (let index = 0; index < found.snapshotLength; index += 1) {
      const node = found.snapshotItem(index);
      if (node.nodeType === Node.ATTRIBUTE_NODE) {
        if (!SCRIPTED.test(node.name)) bind({ node: node.ownerElement, name: node.name, url: URL_ATTRIBUTES.has(node.name) }, node.value);
      } else if (node.parentNode.localName !== "script") {
        bind({ node }, node.data);
      }
    }
  }

  function bind(binding, source) {
    const template = parse(source);
    if (!template || (binding.url && namesServer(template))) return;
    binding.template = template;
    for (const id of template.ids) {
      if (!templates.has(id)) templates.set(id, new Set());
      templates.get(id).add(binding);
      need(id);
    }
    if (!bindingsOf.has(binding.node)) bindingsOf.set(binding.node, []);
    bindingsOf.get(binding.node).push(binding);
    update(binding);
  }

  function drop(binding) {
    for (const id of binding.template.ids) templates.get(id).delete(binding);
    const list = bindingsOf.get(binding.node);
    list.splice(list.indexOf(binding), 1);
  }

  function update(binding) {
    const node = binding.node;
    if (!binding.name) {
      if (binding.rendered !== undefined && node.data !== binding.rendered) return drop(binding);
      const parent = node.parentNode;
      const sheet = parent?.localName === "style";
      const text = sheet ? renderStyle(binding.template) : render(binding.template);
      binding.rendered = text;
      if (node.data !== text) {
        node.data = text;
        if (sheet) lookLater();
      }
      if (parent?.localName === "textarea") syncControl(parent, "value", text);
      return;
    }
    if (binding.rendered !== undefined && !holds(binding)) return drop(binding);
    const name = binding.name;
    const text = name === "data-params" ? renderParams(binding.template)
      : name === "style" ? renderStyle(binding.template) : render(binding.template);
    const value = binding.url && !LINKS.has(schemeOf(text)) ? "" : text;
    writeAttribute(binding, value);
    if (name === "data-entity") hookEntity(node);
    else if (name === "value") syncControl(node, "value", value);
    else if (LIMITS.has(name)) resync(node);
  }

  // Scripts may add classes and style properties of their own; only the template's part is compared and written.
  const tokens = (value) => value.split(/\s+/).filter(Boolean);

  function declarations(value) {
    const style = document.createElement("div").style;
    style.cssText = value;
    const found = new Map();
    for (let index = 0; index < style.length; index += 1) {
      const property = style.item(index);
      found.set(property, [style.getPropertyValue(property), style.getPropertyPriority(property)]);
    }
    return found;
  }

  function holds(binding) {
    const element = binding.node;
    const value = element.getAttribute(binding.name);
    if (value === binding.rendered) return true;
    if (value === null) return false;
    if (binding.name === "class") return tokens(binding.rendered).every((token) => element.classList.contains(token));
    if (binding.name !== "style") return false;
    return [...declarations(binding.rendered)].every(([property, [text, priority]]) =>
      element.style.getPropertyValue(property) === text && element.style.getPropertyPriority(property) === priority);
  }

  function writeAttribute(binding, value) {
    const element = binding.node;
    const before = binding.rendered;
    binding.rendered = value;
    const attribute = element.getAttribute(binding.name);
    if (before === undefined || attribute === before || (binding.name !== "class" && binding.name !== "style")) {
      if (attribute !== value) element.setAttribute(binding.name, value);
    } else if (binding.name === "class") {
      const next = tokens(value);
      const gone = tokens(before).filter((token) => !next.includes(token) && element.classList.contains(token));
      const added = next.filter((token) => !element.classList.contains(token));
      if (gone.length) element.classList.remove(...gone);
      if (added.length) element.classList.add(...added);
    } else {
      const next = declarations(value);
      for (const property of declarations(before).keys()) if (!next.has(property)) element.style.removeProperty(property);
      for (const [property, [text, priority]] of next) {
        if (element.style.getPropertyValue(property) !== text || element.style.getPropertyPriority(property) !== priority) {
          element.style.setProperty(property, text, priority);
        }
      }
    }
  }

  const hasTemplate = (element, name) => (bindingsOf.get(element) || []).some((binding) => binding.name === name);

  // Hooks hold for every element, the scripts' own too: data-entity shows its entity's state, data-action acts on a tap,
  // popovertarget opens the popup of its own module.
  const HOOKS = "[data-entity], [data-action], [popovertarget]";
  const entityOf = (element) => (element.getAttribute("data-entity") || "").trim();

  function hook(element) {
    if (element.hasAttribute("data-entity")) hookEntity(element);
    if (element.hasAttribute("data-action")) makeOperable(element);
    if (element.hasAttribute("popovertarget")) linkPopover(element);
  }

  function hookTree(top) {
    hook(top);
    for (const element of top.querySelectorAll(HOOKS)) hook(element);
  }

  function hookEntity(element) {
    const id = entityOf(element);
    if (!id) {
      element.removeAttribute("data-state");
      element.removeAttribute("data-active");
      return;
    }
    need(id);
    showState(element, id);
  }

  function showState(element, id) {
    const entity = current(id);
    const state = entity ? entity.state : absent(id) ? "missing" : null;
    if (state === null) element.removeAttribute("data-state");
    else if (element.getAttribute("data-state") !== state) element.setAttribute("data-state", state);
    const active = isActive(state) && !CHOICE.test(id);
    if (element.hasAttribute("data-active") !== active) element.toggleAttribute("data-active");
    if (entity) syncFromState(element, entity.state);
    markPressed(element, state);
  }

  // A toggle says whether it is on; one with data-match says itself whether its match holds.
  function markPressed(element, state) {
    if (isControl(element) || element.hasAttribute("data-match") || !/\.toggle$/.test(element.getAttribute("data-action") || "")) return;
    if (state === "on" || state === "off") element.setAttribute("aria-pressed", String(state === "on"));
    else element.removeAttribute("aria-pressed");
  }

  function makeOperable(element) {
    if (isNativelyInteractive(element)) return;
    if (!element.hasAttribute("role")) element.setAttribute("role", "button");
    if (!element.hasAttribute("tabindex")) element.setAttribute("tabindex", "0");
  }

  function isControl(element) {
    if (element instanceof HTMLInputElement) return !["button", "submit", "reset", "image", "hidden"].includes(element.type);
    return element instanceof HTMLSelectElement || element instanceof HTMLTextAreaElement;
  }

  function isNativelyInteractive(element) {
    return element instanceof HTMLButtonElement || element instanceof HTMLInputElement ||
      element instanceof HTMLSelectElement || element instanceof HTMLTextAreaElement ||
      (element instanceof HTMLAnchorElement && element.hasAttribute("href")) || element.nodeName === "SUMMARY";
  }

  function syncFromState(element, state) {
    if (!isControl(element)) return;
    const checkable = element.type === "checkbox" || element.type === "radio";
    if (hasTemplate(element, checkable ? "checked" : "value")) return;
    if (element.type === "checkbox") syncControl(element, "checked", !INACTIVE.has(String(state).toLowerCase()));
    else if (element.type === "radio") syncControl(element, "checked", element.value === state);
    else syncControl(element, "value", state);
  }

  const LIMITS = new Set(["min", "max", "step"]);

  function resync(element) {
    if (!isControl(element)) return;
    for (const binding of bindingsOf.get(element) || []) {
      if (binding.name === "value") syncControl(element, "value", binding.rendered);
    }
    const entity = current(entityOf(element));
    if (entity) syncFromState(element, entity.state);
  }

  // A control shows the state, but never while someone is using it.
  function syncControl(element, property, value) {
    if (!isControl(element)) return;
    if (isLocked(element)) {
      element.maluDeferred = true;
      return;
    }
    if (property === "checked") {
      if (element.checked !== value) element.checked = value;
      return;
    }
    if (element.type === "range" && (value === "" || Number.isNaN(Number(value)))) value = element.min || "0";
    if (element.value !== value) element.value = value;
  }

  function isLocked(element) {
    const until = locks.get(element);
    return until !== undefined && until > performance.now();
  }

  function lock(element, duration) {
    const until = duration === Infinity ? Infinity : performance.now() + duration;
    const held = locks.get(element);
    if (held !== undefined && held !== Infinity && held > until) return;
    locks.set(element, until);
    if (duration !== Infinity) setTimeout(() => release(element), duration + 20);
  }

  function release(element) {
    if (isLocked(element)) return;
    locks.delete(element);
    if (!element.maluDeferred) return;
    element.maluDeferred = false;
    for (const binding of [...(bindingsOf.get(element) || [])]) update(binding);
    for (const child of element.childNodes) for (const binding of [...(bindingsOf.get(child) || [])]) update(binding);
    const id = entityOf(element);
    if (id) showState(element, id);
  }

  let pressed = null;
  document.addEventListener("pointerdown", (event) => {
    const control = event.target instanceof Element && event.target.closest("input, select, textarea");
    if (control && isControl(control)) {
      pressed = control;
      lock(control, Infinity);
    }
  }, true);
  const lift = () => {
    if (!pressed) return;
    const control = pressed;
    pressed = null;
    if (document.activeElement === control && control.type !== "range" && control.type !== "checkbox") return;
    lock(control, ECHO_GRACE);
  };
  document.addEventListener("pointerup", lift, true);
  document.addEventListener("pointercancel", lift, true);
  document.addEventListener("focusin", (event) => {
    if (isControl(event.target)) lock(event.target, Infinity);
  });
  document.addEventListener("focusout", (event) => {
    if (isControl(event.target) && event.target !== pressed) lock(event.target, ECHO_GRACE);
  });

  function valueOf(element) {
    if (element instanceof HTMLInputElement) {
      if (element.type === "checkbox") return element.checked;
      if (element.type === "range" || element.type === "number") {
        return Number.isNaN(element.valueAsNumber) ? null : element.valueAsNumber;
      }
      return element.value;
    }
    if ("value" in element && typeof element.value === "string") return element.value;
    return undefined;
  }

  const substituteValue = (source, value) => fillJson(source, /\$value/g, () => String(value), () => JSON.stringify(value));

  function readParams(element) {
    const source = element.getAttribute("data-params");
    if (source === null || source.trim() === "") return { params: {} };
    const value = valueOf(element);
    if (value === undefined && source.includes("$value")) return { problem: "params_value" };
    let params;
    try {
      params = JSON.parse(substituteValue(source, value));
    } catch (error) {
      return { problem: "params_json" };
    }
    return isRecord(params) ? { params } : { problem: "params_object" };
  }

  // An element whose action failed says so for a moment.
  function refuse(element, code) {
    element.setAttribute("data-error", code);
    clearTimeout(element.maluErrorTimer);
    element.maluErrorTimer = setTimeout(() => element.removeAttribute("data-error"), ERROR_FLAG_TIME);
  }

  function problem(element, code, detail, message) {
    refuse(element, code);
    send({ t: "problem", code, detail: String(detail), message: message === undefined ? "" : String(message) });
  }

  function invoke(element, tapped) {
    if (editing) return;
    const action = (element.getAttribute("data-action") || "").trim();
    if (!ACTION.test(action)) return problem(element, "action", action);
    const read = readParams(element);
    if (read.problem) return problem(element, read.problem, action);
    const id = entityOf(element);
    if (id && absent(id)) return problem(element, "entity", id);
    const { data, target } = aim(read.params, id ? { entity_id: id } : null);
    for (const each of named(data, target)) {
      if (missing.has(each)) return problem(element, "entity", each);
      if (current(each)?.state === "unavailable") return problem(element, "unavailable", each);
    }
    if (tapped) send({ t: "tap" });
    const done = busy(element);
    run(action, data, target).then(done, (error) => {
      done();
      problem(element, error.code, action, failures.get(error).message);
    });
  }

  // What an action is aimed at, which Home Assistant takes apart from its data: the target its parameters name, else the
  // element's own entity. A target that is a text or a list, as notify's actions have one, is data like any other.
  function aim(params, own = null) {
    const { target, ...data } = params;
    if (isRecord(target)) return { data, target };
    return { data: params, target: "entity_id" in params || "target" in params ? null : own };
  }

  // The entities an action names in its target or its data, where Home Assistant also takes "all" and "none".
  const named = (data, target) => [target?.entity_id ?? data.entity_id].flat().filter((id) => typeof id === "string");

  // Runs an action. Every entity it names shows its expected state meanwhile, such as all lights off after "all off".
  function run(action, data, target) {
    const undos = named(data, target).filter((id) => ENTITY_ID.test(id)).map((id) => predict(id, action, data)).filter(Boolean);
    return request({ t: "call", action, data, target }, action).then(
      (response) => {
        undos.forEach((undo) => undo.settle());
        return response;
      },
      (error) => {
        undos.forEach((undo) => undo.revert());
        throw error;
      },
    );
  }

  function busy(element) {
    element.maluBusy = (element.maluBusy || 0) + 1;
    element.setAttribute("data-pending", "");
    let open = true;
    let limit = 0;
    const done = () => {
      if (!open) return;
      open = false;
      clearTimeout(limit);
      element.maluBusy -= 1;
      if (element.maluBusy <= 0) element.removeAttribute("data-pending");
    };
    limit = setTimeout(done, PENDING_LIMIT);
    return done;
  }

  // The expected entity after an action whose outcome is plain: switching, choosing a mode or an option, setting a level,
  // muting, shuffle and repeat. Other actions show nothing ahead of Home Assistant.
  function expect(entity, action, params) {
    const [domain, service] = action.split(".");
    const state = entity.state;
    const number = (key) => typeof params[key] === "number";
    const flag = (key) => typeof params[key] === "boolean";
    if ((state === "on" || state === "off") && ["toggle", "turn_on", "turn_off"].includes(service)) {
      let next = service === "toggle" ? (state === "on" ? "off" : "on") : service === "turn_on" ? "on" : "off";
      // Home Assistant turns a light off when asked for a brightness of 0.
      if (service === "turn_on" && (params.brightness === 0 || params.brightness_pct === 0)) next = "off";
      const attributes = next === "on" ? { ...params } : {};
      if (next === "on" && number("brightness_pct")) attributes.brightness = Math.round(params.brightness_pct * 2.55);
      return { state: next, attributes, restore: next === "on" && state === "off" };
    }
    if (service === "set_hvac_mode" && typeof params.hvac_mode === "string") return { state: params.hvac_mode, attributes: {} };
    if (service === "select_option" && typeof params.option === "string") return { state: params.option, attributes: {} };
    if (service === "set_value" && (domain === "input_number" || domain === "number") && number("value")) {
      return { state: String(params.value), attributes: {} };
    }
    if (service === "set_temperature") {
      const targets = ["temperature", "target_temp_low", "target_temp_high"].filter(number);
      return { state, attributes: Object.fromEntries(targets.map((key) => [key, params[key]])) };
    }
    if (domain === "fan" && service === "set_percentage" && number("percentage")) {
      return { state: params.percentage > 0 ? "on" : "off", attributes: { percentage: params.percentage } };
    }
    if (domain === "media_player") {
      if (service === "volume_set" && number("volume_level")) return { state, attributes: { volume_level: params.volume_level } };
      if (service === "volume_mute" && flag("is_volume_muted")) return { state, attributes: { is_volume_muted: params.is_volume_muted } };
      if (service === "shuffle_set" && flag("shuffle")) return { state, attributes: { shuffle: params.shuffle } };
      if (service === "repeat_set" && typeof params.repeat === "string") return { state, attributes: { repeat: params.repeat } };
      if (service === "select_source" && typeof params.source === "string") return { state, attributes: { source: params.source } };
      const playing = state === "playing";
      if (service === "media_play_pause" && (playing || state === "paused")) {
        return { state: playing ? "paused" : "playing", attributes: {} };
      }
    }
    return null;
  }

  // Shows the expected state at once and keeps it until Home Assistant reports it. Only a failed action, or a device
  // that stays silent too long, ends it early.
  function predict(id, action, params) {
    const entity = current(id);
    const outcome = entity && expect(entity, action, params);
    if (!outcome) return null;
    const attributes = { ...entity.attributes };
    // A light that comes back on shows its last brightness and color at once, as the device will.
    if (outcome.restore) {
      for (const [key, value] of Object.entries(lastOn.get(id) || {})) {
        if (attributes[key] === null || attributes[key] === undefined) attributes[key] = value;
      }
    }
    const expected = {};
    for (const [key, value] of Object.entries(outcome.attributes)) {
      if (!(key in attributes)) continue;
      attributes[key] = value;
      expected[key] = value;
    }
    const overlay = { entity: frozen({ ...entity, state: outcome.state, attributes }), expected, timer: 0 };
    const drop = () => {
      if (overlays.get(id) !== overlay) return;
      overlays.delete(id);
      changed(new Set([id]));
      notify(id, overlay.entity);
    };
    overlay.timer = setTimeout(drop, OPTIMISTIC_TIMEOUT);
    overlays.set(id, overlay);
    changed(new Set([id]));
    // Scripts see the expected state as the page shows it.
    notify(id, entity);
    return {
      settle() {
        clearTimeout(overlay.timer);
        overlay.timer = setTimeout(drop, CONFIRM_WAIT);
      },
      revert() {
        clearTimeout(overlay.timer);
        drop();
      },
    };
  }

  // A failed request carries the app's code; one that a script leaves unhandled reaches the app as a problem.
  const failures = new WeakMap();

  function refused(error, code, detail, message = "") {
    failures.set(error, { code, detail: String(detail), message: String(message) });
    return Object.assign(error, { code });
  }

  function request(message, detail) {
    return new Promise((resolve, reject) => {
      const id = ++callId;
      pendingCalls.set(id, { resolve, reject, detail });
      send({ ...message, id });
    });
  }

  function settle(message) {
    const pending = pendingCalls.get(message.id);
    if (!pending) return;
    pendingCalls.delete(message.id);
    if (message.ok) pending.resolve(message.response ?? null);
    else pending.reject(refused(new Error(`${pending.detail}: ${message.error}`), message.code, pending.detail, message.error));
  }

  const read = (what, details, detail = what) => request({ t: "read", what, ...details }, detail);

  const sliders = new WeakMap();

  function slide(element) {
    let slider = sliders.get(element);
    if (!slider) {
      slider = { last: -Infinity, timer: 0, sent: undefined };
      sliders.set(element, slider);
    }
    const now = performance.now();
    const fire = () => {
      slider.timer = 0;
      slider.last = performance.now();
      slider.sent = element.value;
      invoke(element);
    };
    if (now - slider.last >= SLIDER_INTERVAL) fire();
    else if (!slider.timer) slider.timer = setTimeout(fire, SLIDER_INTERVAL - (now - slider.last));
  }

  function settleSlider(element) {
    const slider = sliders.get(element);
    if (slider) {
      clearTimeout(slider.timer);
      slider.timer = 0;
      if (slider.sent === element.value) return;
      slider.sent = element.value;
    }
    invoke(element);
  }

  // Listeners on the document and below hear a tap first, so that a script can stop it with preventDefault.
  addEventListener("click", (event) => {
    if (event.defaultPrevented) return;
    const element = event.target instanceof Element && event.target.closest("[data-action]");
    if (!element || isControl(element)) return;
    if (element instanceof HTMLAnchorElement || element.type === "submit") event.preventDefault();
    invoke(element, true);
  });
  document.addEventListener("keydown", (event) => {
    const element = event.target;
    if (!(element instanceof Element) || !element.hasAttribute("data-action") || isNativelyInteractive(element)) return;
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      element.click();
    }
  });
  document.addEventListener("input", (event) => {
    const element = event.target;
    if (element instanceof HTMLInputElement && element.type === "range" && element.hasAttribute("data-action")) {
      slide(element);
    }
  });
  // Someone who pressed Enter in a text field may go on typing; the field stays theirs until they leave it.
  const TYPED = new Set(["text", "search", "email", "tel", "url", "password", "number"]);
  const typed = (element) => element instanceof HTMLTextAreaElement ||
    (element instanceof HTMLInputElement && TYPED.has(element.type));

  document.addEventListener("change", (event) => {
    const element = event.target;
    if (!(element instanceof Element) || !element.hasAttribute("data-action") || !isControl(element)) return;
    if (!typed(element) || document.activeElement !== element) lock(element, ECHO_GRACE);
    if (element.type === "range") settleSlider(element);
    else invoke(element, element.type === "checkbox" || element.type === "radio");
  });
  document.addEventListener("submit", (event) => event.preventDefault());

  // An element with the ID or class malu-settings opens the app's settings; while the page has one, also in a module
  // still to come, the app shows no settings button of its own.
  const SETTINGS = "#malu-settings, .malu-settings";
  let ownSettings = null;
  let settingsElement = null;

  function hasOwnSettings() {
    settingsElement = [document.body, ...modules.filter(pending).map((module) => module.fragment)]
      .map((scope) => scope.querySelector(SETTINGS)).find(Boolean) || null;
    return Boolean(settingsElement);
  }

  const kept = (element) => document.body.contains(element) || modules.some((module) => pending(module) && module.fragment.contains(element));

  function touchesSettings(records) {
    const found = settingsElement;
    if (found) return !(kept(found) && found.matches(SETTINGS));
    const brings = (node) => node.nodeType === Node.ELEMENT_NODE && (node.matches(SETTINGS) || Boolean(node.querySelector(SETTINGS)));
    return records.some((record) => (record.type === "childList"
      ? [...record.addedNodes].some(brings)
      : (record.attributeName === "class" || record.attributeName === "id") && record.target.matches(SETTINGS)));
  }

  function reportSettings() {
    const own = hasOwnSettings();
    if (own === ownSettings) return;
    ownSettings = own;
    send({ t: "settings", own });
  }

  document.addEventListener("click", (event) => {
    const trigger = event.target instanceof Element && event.target.closest(SETTINGS);
    if (!trigger) return;
    event.preventDefault();
    if (!editing) send({ t: "settings", open: true });
  }, true);

  // A duplicated module repeats the IDs of its popups; its buttons open its own popups, not the first ones.
  function popoverTarget(invoker, id) {
    const own = id && invoker.closest("[data-module]")?.querySelector(`#${CSS.escape(id)}`);
    return own || document.getElementById(id);
  }

  function linkPopover(invoker) {
    const id = invoker.getAttribute("popovertarget");
    const own = popoverTarget(invoker, id);
    if (own && own !== document.getElementById(id)) invoker.popoverTargetElement = own;
  }

  // The buttons that open a popup, or name it in aria-controls, say whether it is open. A button that linkPopover pointed
  // at its own module's popup has an empty popovertarget, so the browser's popoverTargetElement tells which one it opens.
  function markInvokers(event) {
    const popup = event.target;
    if (!(popup instanceof Element) || !popup.hasAttribute("popover")) return;
    const open = String(event.newState === "open");
    const opens = (invoker) => invoker.popoverTargetElement === popup && !invoker.matches('[popovertargetaction="hide" i]');
    const names = (invoker) => Boolean(popup.id) && invoker.getAttribute("aria-controls")?.split(/\s+/).includes(popup.id)
      && popoverTarget(invoker, popup.id) === popup;
    for (const invoker of document.querySelectorAll("[popovertarget], [aria-controls]")) {
      if (opens(invoker) || names(invoker)) invoker.setAttribute("aria-expanded", open);
    }
  }

  // While a popup that closes on a tap beside it is open, base.css spreads the shield over the page to take that tap.
  const shield = document.createElement("malu-shield");
  let popupsOpen = false;

  function reportPopups() {
    const open = document.querySelector(":popover-open") !== null;
    if (open === popupsOpen) return;
    popupsOpen = open;
    send({ t: "popups", open });
  }

  function closePopups() {
    for (const popup of document.querySelectorAll(":popover-open")) popup.hidePopover();
    reportPopups();
  }

  document.addEventListener("toggle", reportPopups, true);
  document.addEventListener("toggle", markInvokers, true);

  // The app's own screens, such as its settings, take the colors and card radius the page declares on :root.
  const LOOK_COLORS = [
    ["page", "--malu-page"], ["surface", "--malu-surface"], ["raised", "--malu-raised"],
    ["ink", "--malu-ink"], ["inkMuted", "--malu-ink-muted"],
  ];
  // Inks and the page must be opaque, or text may be unreadable on them.
  const LOOK_INKS = new Set(["ink", "inkMuted"]);
  const WHOLE = 0.99;
  const LOOK_SETTLE = 200;
  const SHEETS = "style, link";
  const darkScheme = matchMedia("(prefers-color-scheme: dark)");
  let lookTimer = 0;
  let canvas = null;

  function reportLook() {
    clearTimeout(lookTimer);
    lookTimer = 0;
    const look = readLook();
    const dark = darkScheme.matches;
    const text = JSON.stringify([dark, look]);
    if (text === lookSent) return;
    lookSent = text;
    send({ t: "look", dark, look });
  }

  function lookLater() {
    if (lookSent !== null && !lookTimer) lookTimer = setTimeout(reportLook, LOOK_SETTLE);
  }

  // A change made through the CSSOM alone, or a stylesheet a script adds or removes, is read with the next of these.
  function watchLook() {
    darkScheme.addEventListener("change", reportLook);
    const restyled = new MutationObserver(lookLater);
    restyled.observe(html, { attributes: true });
    restyled.observe(document.body, { attributes: true, attributeFilter: ["class", "style"] });
    document.addEventListener("load", (event) => {
      if (event.target instanceof Element && event.target.matches(SHEETS)) lookLater();
    }, true);
  }

  function readLook() {
    const declared = getComputedStyle(html);
    const names = [...LOOK_COLORS, ["radius", "--malu-radius"]];
    const values = new Map(names.map(([key, name]) => [key, declared.getPropertyValue(name).trim()]));
    if (![...values.values()].some(Boolean)) return null;
    const probe = document.createElement("malu-probe");
    probe.style.cssText = "display:none!important;transition:none!important;animation:none!important";
    html.append(probe);
    const look = {};
    let page = null;
    for (const [key] of LOOK_COLORS) {
      let color = colorOf(probe, values.get(key));
      if (!color) continue;
      const alpha = color[3];
      if (alpha < WHOLE) {
        if (!page || LOOK_INKS.has(key)) continue;
        const over = color;
        color = page.map((under, index) => (index < 3 ? over[index] * alpha + under * (1 - alpha) : 1));
      }
      if (key === "page") page = color;
      look[key] = `#${color.slice(0, 3).map((channel) => Math.round(channel).toString(16).padStart(2, "0")).join("")}`;
    }
    const radius = pixelsOf(probe, values.get("radius"));
    if (radius !== null) look.radius = radius;
    probe.remove();
    return Object.keys(look).length ? look : null;
  }

  // The engine resolves the declared value, and painting it reads it in whatever color space it is written.
  function colorOf(probe, text) {
    if (!text) return null;
    probe.style.removeProperty("color");
    probe.style.setProperty("color", text, "important");
    if (!probe.style.getPropertyValue("color")) return null;
    canvas ??= Object.assign(document.createElement("canvas"), { width: 1, height: 1 }).getContext("2d", { willReadFrequently: true });
    canvas.clearRect(0, 0, 1, 1);
    canvas.fillStyle = getComputedStyle(probe).color;
    canvas.fillRect(0, 0, 1, 1);
    const [r, g, b, a] = canvas.getImageData(0, 0, 1, 1).data;
    return [r, g, b, a / 255];
  }

  function pixelsOf(probe, text) {
    if (!text) return null;
    probe.style.removeProperty("width");
    probe.style.setProperty("width", text, "important");
    if (!probe.style.getPropertyValue("width")) return null;
    const width = getComputedStyle(probe).width;
    return width.endsWith("px") ? Math.round(parseFloat(width) * 100) / 100 : null;
  }

  // The app hears of all the entities asked for in one go at once.
  const needed = [];

  function need(id) {
    if (requested.has(id) || !ENTITY_ID.test(id)) return;
    requested.add(id);
    if (needed.push(id) === 1) queueMicrotask(() => needed.length && send({ t: "need", ids: needed.splice(0) }));
  }

  function changed(ids) {
    for (const id of ids) for (const binding of templates.get(id) || []) update(binding);
    for (const element of document.querySelectorAll("[data-entity]")) {
      const id = entityOf(element);
      if (ids.has(id)) showState(element, id);
    }
  }

  function apply(message) {
    const touched = new Set();
    const before = new Map();
    for (const [id, reported] of Object.entries(message.changed || {})) {
      const entity = frozen(reported);
      before.set(id, states.get(id));
      states.set(id, entity);
      remember(id, entity);
      const overlay = overlays.get(id);
      if (overlay && agrees(overlay, entity)) {
        clearTimeout(overlay.timer);
        overlays.delete(id);
      }
      touched.add(id);
    }
    for (const id of message.removed || []) {
      before.set(id, states.get(id));
      states.delete(id);
      touched.add(id);
    }
    if (message.missing) {
      const next = new Set(message.missing);
      for (const id of missing) if (!next.has(id)) touched.add(id);
      for (const id of next) if (!missing.has(id)) touched.add(id);
      missing.clear();
      for (const id of next) missing.add(id);
    }
    changed(touched);
    const failed = new Set();
    for (const id of touched) notify(id, before.get(id), failed);
  }

  // A report that still carries the value from before an action, such as the target one step below, does not agree.
  function agrees(overlay, entity) {
    const expected = overlay.entity.state;
    const numeric = expected !== "" && entity.state !== "" && !Number.isNaN(Number(expected)) && !Number.isNaN(Number(entity.state));
    if (numeric ? !near("state", Number(expected), Number(entity.state)) : expected !== entity.state) return false;
    return Object.entries(overlay.expected).every(([key, value]) => near(key, value, entity.attributes[key]));
  }

  // Devices round what they are sent: a brightness to whole steps of 255, a color temperature to whole mireds. Any other
  // number comes back as it was sent, but for the last digits of a float.
  function near(key, expected, actual) {
    if (Array.isArray(expected) && Array.isArray(actual) && expected.length === actual.length) {
      return expected.every((value, index) => near(key, value, actual[index]));
    }
    if (typeof expected !== "number" || typeof actual !== "number") return format(actual) === format(expected);
    const rounding = key === "brightness" ? 1 : key === "color_temp_kelvin" ? (expected * actual) / 1e6 : Math.abs(expected) * 1e-6;
    return Math.abs(actual - expected) <= rounding;
  }

  // A callback that fails at each entity of a message says so once: the app drops what comes after too much, taps included.
  function notify(id, previous, failed = new Set()) {
    const entity = current(id) ?? null;
    for (const key of [id, "*"]) {
      for (const callback of listeners.get(key) || []) {
        try {
          callback(entity, previous ?? null, id);
        } catch (error) {
          if (!failed.has(callback)) reportError(error);
          failed.add(callback);
        }
      }
    }
  }

  // Edit mode: the page is inert, and a frame over each module chooses it with a tap.
  const OUTSET = 8;
  const NAME_ROOM = 32;
  const HOLD_TO_DRAG = 380;
  const EDGE = 72;
  const EASE = "cubic-bezier(0.2, 0, 0, 1)";

  function edit(message) {
    if (!message.on) return stopEditing();
    if (!editing) startEditing();
    const selected = message.selected || null;
    if (selected && selected !== editing.selected) bringIntoView(selected);
    editing.selected = selected;
    follow();
  }

  function startEditing() {
    closePopups();
    const layer = document.createElement("div");
    layer.id = "malu-edit";
    layer.addEventListener("pointerdown", holdCard);
    // A pointer chooses a frame as it lifts; a click without one comes from a key or from assistive technology.
    layer.addEventListener("click", (event) => {
      const frame = event.target.closest("[data-frame]");
      if (frame && !event.pointerType) chooseModule(frame.dataset.frame);
    });
    layer.addEventListener("keydown", (event) => {
      if ((event.key === "Enter" || event.key === " ") && event.target.dataset.frame) {
        event.preventDefault();
        event.target.click();
      }
    });
    const listening = new AbortController();
    const signal = listening.signal;
    addEventListener("pointermove", moveCard, { signal });
    addEventListener("pointerup", (event) => dropCard(event, false), { signal });
    addEventListener("pointercancel", (event) => dropCard(event, true), { signal });
    addEventListener("contextmenu", (event) => event.preventDefault(), { signal });
    document.addEventListener("selectstart", (event) => event.preventDefault(), { signal });
    document.addEventListener("touchmove", holdScroll, { passive: false, signal });
    // Insets change the body's content box or, on a page taller than the screen, the border box of the whole page.
    const resizes = new ResizeObserver(followLater);
    resizes.observe(html, { box: "border-box" });
    resizes.observe(document.body);
    for (const section of sectionsInPage()) resizes.observe(section, { box: "border-box" });
    editing = { layer, listening, resizes, frames: new Map(), selected: null, unpinned: new Set(), checked: new WeakSet(), moves: new Map(), grab: null, step: 0 };
    html.append(layer);
    html.classList.add("malu-editing");
    document.body.inert = true;
    getSelection().removeAllRanges();
  }

  function stopEditing() {
    if (!editing) return;
    letGo();
    for (const move of editing.moves.values()) move.cancel();
    cancelAnimationFrame(editing.step);
    editing.listening.abort();
    editing.resizes.disconnect();
    editing.layer.remove();
    for (const element of editing.unpinned) element.classList.remove("malu-unpinned");
    editing = null;
    html.classList.remove("malu-editing");
    document.body.inert = false;
  }

  // A card still held goes back to its place in the order the app keeps.
  function letGo() {
    const held = editing.grab;
    if (!held) return;
    editing.grab = null;
    clearTimeout(held.timer);
    if (!held.lifted) return;
    held.section.classList.remove("malu-lifted", "malu-binned");
    held.section.style.translate = "";
    putInOrder();
    send({ t: "drag", phase: "end" });
  }

  function bringIntoView(id) {
    if (document.hidden) {
      document.addEventListener("visibilitychange", () => editing && editing.selected === id && bringIntoView(id), { once: true });
      return;
    }
    const section = document.getElementById(`module-${id}`);
    const box = section && bounds(section);
    if (!box || getComputedStyle(section.firstElementChild || section).position === "fixed") return;
    const top = innerHeight * 0.16 + NAME_ROOM;
    if (box.top >= top * 0.5 && box.bottom <= innerHeight * 0.45) return;
    scrollBy({ top: box.top - top, behavior: "smooth" });
  }

  function followLater() {
    if (!editing.step) editing.step = requestAnimationFrame(followFrame);
  }

  function followFrame() {
    editing.step = 0;
    const held = editing.grab;
    if (held?.lifted && (glide(held) || held.dirty)) {
      held.dirty = false;
      placeCard(held);
    }
    follow();
    if (held?.lifted || moving()) followLater();
  }

  function moving() {
    for (const [section, move] of editing.moves) if (move.playState !== "running") editing.moves.delete(section);
    return editing.moves.size > 0;
  }

  function follow() {
    const boxes = [];
    for (const section of sectionsInPage()) {
      let box = bounds(section);
      if (box && !editing.checked.has(section)) {
        editing.checked.add(section);
        if (unpin(section)) box = bounds(section);
      }
      boxes.push([section, box]);
    }
    const scrolledX = scrollX;
    const scrolledY = scrollY;
    for (const [section, box] of boxes) {
      const id = section.id.replace(/^module-/, "");
      let frame = editing.frames.get(id);
      if (!box) {
        if (frame) frame.hidden = true;
        continue;
      }
      if (!frame) {
        frame = document.createElement("div");
        frame.className = "malu-frame";
        frame.dataset.frame = id;
        frame.setAttribute("role", "button");
        frame.setAttribute("tabindex", "0");
        frame.setAttribute("aria-label", section.dataset.module);
        const label = document.createElement("span");
        label.textContent = section.dataset.module;
        frame.append(label);
        editing.layer.append(frame);
        editing.frames.set(id, frame);
      }
      const x = (box.fixed ? box.left : box.left + scrolledX) - OUTSET;
      const y = (box.fixed ? box.top : box.top + scrolledY) - OUTSET;
      frame.hidden = false;
      frame.classList.toggle("malu-fixed", box.fixed);
      frame.classList.toggle("malu-selected", id === editing.selected);
      frame.style.transform = `translate(${x}px, ${y}px)`;
      frame.style.width = `${box.width + 2 * OUTSET}px`;
      frame.style.height = `${box.height + 2 * OUTSET}px`;
    }
  }

  const fixedToScreen = (element) => getComputedStyle(element).position === "fixed";

  // While editing, a fixed or sticky module or child, such as a bar at the bottom, lies in the page flow.
  const PINNED = new Set(["fixed", "sticky"]);

  function unpin(section) {
    let any = false;
    for (const element of [section, ...section.children]) {
      if (element.hasAttribute("popover") || !PINNED.has(getComputedStyle(element).position)) continue;
      element.classList.add("malu-unpinned");
      editing.unpinned.add(element);
      any = true;
    }
    return any;
  }

  function bounds(section) {
    const own = section.getBoundingClientRect();
    if (own.width && own.height) {
      return { left: own.left, top: own.top, right: own.right, bottom: own.bottom, width: own.width, height: own.height, fixed: fixedToScreen(section) };
    }
    let left = Infinity;
    let top = Infinity;
    let right = -Infinity;
    let bottom = -Infinity;
    let fixed = true;
    for (const child of section.children) {
      if (child.hasAttribute("popover")) continue;
      const box = child.getBoundingClientRect();
      if (!box.width || !box.height) continue;
      left = Math.min(left, box.left);
      top = Math.min(top, box.top);
      right = Math.max(right, box.right);
      bottom = Math.max(bottom, box.bottom);
      fixed = fixed && fixedToScreen(child);
    }
    return left === Infinity ? null : { left, top, right, bottom, width: right - left, height: bottom - top, fixed };
  }

  // Links to the page's views are listed by name in the app's module actions, and an edited page follows one only from there.
  const LEADS = "a[href^='#'], [data-view-link]";

  // Links hidden from view or from assistive technology are not offered.
  const shown = (element) => element.checkVisibility() && !element.closest("[aria-hidden='true']");

  function leadsOf(section) {
    const found = [];
    const seen = new Set();
    for (const lead of section.querySelectorAll(LEADS)) {
      if (lead.hasAttribute("data-action") || lead.closest(SETTINGS) || !shown(lead)) continue;
      const to = lead.dataset.viewLink ?? lead.getAttribute("href");
      const text = lead.innerText ?? lead.textContent;
      const name = (lead.getAttribute("aria-label") || lead.title || text.split("\n").map((line) => line.trim()).find(Boolean) || "").trim();
      if (!name || seen.has(to)) continue;
      seen.add(to);
      found.push({ lead, name });
    }
    return found;
  }

  function chooseModule(id) {
    const section = document.getElementById(`module-${id}`);
    send({ t: "module", id, leads: section ? leadsOf(section).map((each) => each.name) : [] });
  }

  function lead(message) {
    const section = editing && document.getElementById(`module-${message.id}`);
    const chosen = section && leadsOf(section)[message.index];
    chosen?.lead.click();
  }

  const inset = (side) => parseFloat(getComputedStyle(html).getPropertyValue(`--malu-inset-${side}`)) || 0;
  const binTop = () => innerHeight - inset("bottom");

  function holdCard(event) {
    const frame = event.target.closest("[data-frame]");
    if (!frame || editing.grab || !event.isPrimary || event.button > 0) return;
    const held = { frame, id: frame.dataset.frame, pointer: event.pointerId, x: event.clientX, y: event.clientY };
    held.timer = setTimeout(() => liftCard(held), HOLD_TO_DRAG);
    editing.grab = held;
  }

  function liftCard(held) {
    const section = document.getElementById(`module-${held.id}`);
    editing.moves.get(section)?.cancel();
    const box = section.getBoundingClientRect();
    if (!box.width || !box.height) {
      editing.grab = null;
      return;
    }
    Object.assign(held, {
      section, lifted: true, moved: false, bin: false, dirty: false, dx: 0, dy: 0,
      offsetX: held.x - box.left, offsetY: held.y - box.top,
    });
    section.classList.add("malu-lifted");
    getSelection().removeAllRanges();
    held.frame.setPointerCapture(held.pointer);
    send({ t: "tap" });
    send({ t: "drag", phase: "start" });
    followLater();
  }

  function moveCard(event) {
    const held = editing.grab;
    if (!held || event.pointerId !== held.pointer) return;
    if (held.lifted) {
      held.x = event.clientX;
      held.y = event.clientY;
      held.dirty = true;
    } else if (Math.hypot(event.clientX - held.x, event.clientY - held.y) > 10) {
      clearTimeout(held.timer);
      editing.grab = null;
    }
  }

  function cardAt(x, y, dragged) {
    const wide = root.clientWidth * 0.6;
    for (const section of sectionsInPage()) {
      if (section === dragged) continue;
      const box = section.getBoundingClientRect();
      if (!box.width || !box.height || x < box.left || x > box.right || y < box.top || y > box.bottom) continue;
      return { section, after: box.width > wide ? y > box.top + box.height / 2 : x > box.left + box.width / 2 };
    }
    return null;
  }

  // While editing, the cards that a change moves glide to their new place, but for the one that is held.
  function glideCards(change, held = null) {
    if (!editing) return change();
    const cards = sectionsInPage().filter((section) => section !== held);
    const from = new Map(cards.map((section) => [section, section.getBoundingClientRect()]));
    for (const section of cards) editing.moves.get(section)?.cancel();
    change();
    for (const section of sectionsInPage()) {
      const was = from.get(section);
      if (!was) continue;
      const now = section.getBoundingClientRect();
      const dx = was.left - now.left;
      const dy = was.top - now.top;
      if (dx || dy) editing.moves.set(section, section.animate([{ translate: `${dx}px ${dy}px` }, { translate: "0 0" }], { duration: 200, easing: EASE }));
    }
  }

  // The card's box includes its own shift, which is taken out to find where the page lays it.
  function placeCard(held) {
    const section = held.section;
    const target = cardAt(held.x, held.y, section);
    if (target) {
      const before = target.after ? target.section.nextElementSibling : target.section;
      if (before !== section && section.nextElementSibling !== before) {
        glideCards(() => root.insertBefore(section, before), section);
        held.moved = true;
      }
    }
    const box = section.getBoundingClientRect();
    held.dx += held.x - held.offsetX - box.left;
    held.dy += held.y - held.offsetY - box.top;
    section.style.translate = `${held.dx}px ${held.dy}px`;
    const bin = held.y > binTop();
    if (bin !== held.bin) {
      held.bin = bin;
      section.classList.toggle("malu-binned", bin);
      send({ t: "drag", phase: "over", bin });
    }
  }

  // A card held near the top or bottom edge scrolls the page.
  function glide(held) {
    const top = inset("top") + EDGE;
    const bottom = binTop() - EDGE;
    let speed = 0;
    if (held.y < top) speed = -Math.ceil((top - held.y) / 5);
    else if (held.y > bottom && !held.bin) speed = Math.ceil((held.y - bottom) / 5);
    if (!speed) return false;
    const before = scrollY;
    scrollBy(0, speed);
    return scrollY !== before;
  }

  function dropCard(event, cancelled) {
    const held = editing.grab;
    if (!held || event.pointerId !== held.pointer) return;
    editing.grab = null;
    clearTimeout(held.timer);
    if (!held.lifted) {
      if (!cancelled) chooseModule(held.id);
      return;
    }
    const section = held.section;
    section.classList.remove("malu-lifted", "malu-binned");
    section.style.translate = "";
    if (held.bin && !cancelled) {
      glideCards(() => (section.hidden = true), section);
      send({ t: "remove", id: held.id });
    } else {
      if (held.dx || held.dy) {
        editing.moves.set(section, section.animate([{ translate: `${held.dx}px ${held.dy}px` }, { translate: "0 0" }], { duration: 180, easing: EASE }));
      }
      if (held.moved) send({ t: "order", ids: sectionsInPage().map((each) => each.id.replace(/^module-/, "")) });
    }
    send({ t: "drag", phase: "end" });
    followLater();
  }

  const holdScroll = (event) => {
    if (editing.grab?.lifted) event.preventDefault();
  };

  native.onmessage = (event) => {
    const message = JSON.parse(event.data);
    if (message.t === "states") {
      apply(message);
      answered();
    } else if (message.t === "cards") {
      arrange(message.cards);
    } else if (message.t === "insets") {
      document.getElementById("malu-insets").textContent = message.css;
      html.classList.toggle("keyboard", message.keyboard);
    } else if (message.t === "result") settle(message);
    else if (message.t === "editing") edit(message);
    else if (message.t === "close") closePopups();
    else if (message.t === "back") back();
    else if (message.t === "lead") lead(message);
  };

  // The app's back key returns to the start, unless a script takes malu-back first.
  function back() {
    if (dispatchEvent(new Event("malu-back", { cancelable: true }))) location.replace("#");
  }

  // Whatever a script throws comes here through the browser, which knows the script and the line.
  addEventListener("error", ({ error, message, filename, lineno }) => {
    const failure = failures.get(error);
    if (failure) send({ t: "problem", ...failure });
    else send({ t: "error", source: filename, line: lineno, message: String(error?.message ?? error ?? message) });
  });
  addEventListener("unhandledrejection", (event) => reportError(event.reason));

  // The IDs that scripts have read since ha.reads set out to note them.
  let reading = null;

  const isId = (id) => typeof id === "string" && ENTITY_ID.test(id);

  function checkId(id) {
    if (!isId(id)) throw refused(new TypeError(`Not an entity ID: ${id}`), "entity_id", id);
    need(id);
    reading?.add(id);
    return id;
  }

  window.ha = Object.freeze({
    state(id) {
      return current(checkId(id))?.state;
    },
    attr(id, name) {
      return current(checkId(id))?.attributes[name];
    },
    entity(id) {
      return current(checkId(id)) ?? null;
    },
    // Whether text is an entity's ID, and whether Home Assistant knows no such entity, other than one it has not told of yet.
    valid(id) {
      return isId(id);
    },
    missing(id) {
      return !isId(id) || missing.has(checkId(id));
    },
    active(state) {
      return isActive(state);
    },
    // Runs draw and gives the IDs of the entities it read, so that a script draws again once one of them changes.
    reads(draw) {
      const outer = reading;
      const ids = new Set();
      reading = ids;
      try {
        draw();
      } finally {
        reading = outer;
      }
      return ids;
    },
    // An address for src or href, if it leads to the web.
    address(text) {
      const value = String(text);
      const scheme = schemeOf(value);
      return scheme === "https:" || scheme === "http:" ? value : "";
    },
    act(element) {
      invoke(element, true);
    },
    call(action, data, target) {
      if (typeof action !== "string" || !ACTION.test(action)) {
        return Promise.reject(refused(new TypeError(`Not an action: ${action}`), "action", action));
      }
      // The prediction keeps a copy of its own, so that freezing it leaves the script's data alone.
      const aimed = aim(isRecord(data) ? JSON.parse(JSON.stringify(data)) : {});
      return run(action, aimed.data, target ?? aimed.target);
    },
    areas() {
      return read("areas").then((areas) => (Array.isArray(areas) ? areas : []));
    },
    history(ids, hours, attribute) {
      const list = (Array.isArray(ids) ? ids : [ids]).map(checkId);
      return read("history", { ids: list, hours, attribute }).then((answer) => {
        const past = {};
        for (const id of list) {
          past[id] = (Array.isArray(answer && answer[id]) ? answer[id] : []).map((entry) => ({
            state: String(entry.s ?? entry.state ?? ""),
            at: Math.round(Number(entry.lu ?? entry.lc ?? 0) * 1000),
          }));
        }
        return past;
      });
    },
    scene(id) {
      if (!checkId(id).startsWith("scene.")) return Promise.reject(refused(new TypeError(`Not a scene: ${id}`), "entity_id", id));
      return read("scene", { scene: id }, id)
        .then((entities) => (isRecord(entities) ? entities : null));
    },
    on(ids, callback) {
      const list = (Array.isArray(ids) ? ids : [ids]).map((id) => (id === "*" ? id : checkId(id)));
      for (const id of list) {
        if (!listeners.has(id)) listeners.set(id, new Set());
        listeners.get(id).add(callback);
      }
      return () => list.forEach((id) => listeners.get(id)?.delete(callback));
    },
    // The name of the view the page starts with, null on a page without views.
    startView,
    // The favorites the user chose on the page, as entity IDs in their order, null until then. The app keeps them with the
    // dashboard and its backups.
    favorites() {
      return favorites && [...favorites];
    },
    setFavorites(ids) {
      favorites = ids.filter(isId);
      send({ t: "favorites", ids: favorites });
    },
    // For buttons that the page's own script handles: the haptic tick of a tap, and the shake of an element whose action
    // failed.
    haptic() {
      if (!editing) send({ t: "tap" });
    },
    refuse(element) {
      refuse(element, "failed");
    },
    // Goes back as the app's back key does.
    back() {
      back();
    },
  });

  // Each module is parsed on its own, so that an unclosed comment or tag cannot swallow the modules after it. A module
  // whose first child with data-view names views other than the one shown stays out of the page until one of its views
  // is shown or the page is idle.
  const lessMotion = matchMedia("(prefers-reduced-motion: reduce)");
  let view;
  let focus = null;
  const pending = (module) => module.fragment !== null;
  const shows = (module, name) => name === null || !module.views || module.views.includes(name);

  const sectionsInPage = () => Array.from(root.querySelectorAll(":scope > [data-module]"));

  function parseModules() {
    const sections = sectionsInPage();
    (initial.modules || []).forEach((source, index) => {
      const section = sections[index];
      if (!section) return;
      const range = document.createRange();
      range.selectNodeContents(section);
      const fragment = range.createContextualFragment(source);
      const tagged = Array.from(fragment.children).find((child) => child.hasAttribute("data-view"));
      modules.push({ section, source, fragment, views: tagged ? tagged.dataset.view.split(/\s+/) : null });
    });
    focus = modules[initial.focus] ?? null;
  }

  // The app tells the cards anew when it only moved, renamed or took away some, which needs no new page.
  function arrange(cards) {
    if (editing) letGo();
    const gone = new Map(modules.splice(0).map((module) => [module.section.id, module]));
    for (const [id, name] of cards) {
      const module = gone.get(`module-${id}`);
      if (!module) continue;
      gone.delete(module.section.id);
      module.section.dataset.module = name;
      modules.push(module);
    }
    glideCards(() => {
      for (const { section } of gone.values()) section.remove();
      putInOrder();
    });
    showView();
    send({ t: "view", away: away() });
    reportScrolled();
    lookLater();
    dispatchEvent(new CustomEvent("malu-modules", { detail: { modules: [] } }));
    if (!editing) return;
    editing.layer.replaceChildren();
    editing.frames.clear();
    followLater();
    // Until the cards lie still, each still measures where it came from.
    Promise.allSettled(Array.from(editing.moves.values(), (move) => move.finished))
      .then(() => editing?.selected && bringIntoView(editing.selected));
  }

  // Moves only what lies elsewhere, as a card that moves in the page loses what it is scrolled to and loads its frames anew.
  function putInOrder() {
    const sections = sectionsInPage();
    modules.forEach(({ section }, index) => {
      if (sections[index] === section) return;
      root.insertBefore(section, sections[index]);
      sections.splice(sections.indexOf(section), 1);
      sections.splice(index, 0, section);
    });
  }

  // Listeners of malu-modules find the new modules bound and hooked. Chromium takes no fragment as the context of an
  // XPath query, so the markup is bound once it is in its section.
  function place(module) {
    module.section.append(module.fragment);
    module.fragment = null;
    if (module.source.includes("{{")) bindTemplates(module.section);
    hookChanges(observer.takeRecords());
    markView(module.section);
    if (module.section.querySelector(SHEETS)) lookLater();
  }

  function announce(list) {
    if (list.length) dispatchEvent(new CustomEvent("malu-modules", { detail: { modules: list.map((module) => module.section) } }));
  }

  // A script that draws the view in sight from a module of another view asks for that module with malu-place and a
  // selector of what it needs; the modules that hold it go in at once.
  addEventListener("malu-place", (event) => {
    const selector = event.detail?.selector;
    if (typeof selector !== "string") return;
    const due = modules.filter((module) => pending(module) && module.fragment.querySelector(selector));
    due.forEach(place);
    announce(due);
  });

  function insertWhenIdle() {
    if (!modules.some(pending)) return;
    requestIdleCallback((deadline) => {
      const due = [];
      for (const module of modules.filter(pending)) {
        place(module);
        due.push(module);
        if (deadline.timeRemaining() < IDLE_LEFT) break;
      }
      announce(due);
      insertWhenIdle();
    }, { timeout: IDLE_WAIT });
  }

  // Links lead to the views, also those in cards still to come.
  const viewLinks = () => [
    ...modules.flatMap(({ fragment, section }) => Array.from((fragment ?? section).querySelectorAll("[data-view-link]"))),
    ...document.querySelectorAll("[data-view-link]"),
  ];

  // The page starts with the view of the link to "#", else of the first link, wherever the cards lie.
  function startView() {
    const links = viewLinks();
    return (links.find((link) => link.getAttribute("href") === "#") ?? links[0])?.dataset.viewLink ?? null;
  }

  // #name picks a view that a link or a card names, else the start shows.
  function viewInSight() {
    let name = location.hash.slice(1);
    try {
      name = decodeURIComponent(name);
    } catch {
      name = "";
    }
    const known = viewLinks().some((link) => link.dataset.viewLink === name) || modules.some((module) => module.views?.includes(name));
    return name && known ? name : startView();
  }

  function markView(scope) {
    for (const element of scope.querySelectorAll("[data-in]")) {
      const hide = !element.dataset.in.split(/\s+/).includes(view);
      if (element.hidden !== hide) element.hidden = hide;
    }
    for (const link of scope.querySelectorAll("[data-view-link]")) {
      if (link.dataset.viewLink === view) link.setAttribute("aria-current", "page");
      else link.removeAttribute("aria-current");
    }
  }

  function showView() {
    const name = viewInSight();
    html.classList.toggle("at-start", name === startView());
    if (name === view) return;
    const previous = view;
    view = name;
    closePopups();
    if (name === null) delete html.dataset.view;
    else html.dataset.view = name;
    for (const module of modules) {
      const hide = focus ? module !== focus : !shows(module, name);
      if (module.section.hidden !== hide) module.section.hidden = hide;
    }
    markView(document);
    const due = modules.filter((module) => pending(module) && shows(module, name));
    due.forEach(place);
    announce(due);
    reportScrolled();
    if (previous !== undefined) dispatchEvent(new CustomEvent("malu-view", { detail: { view: name, previous } }));
  }

  const away = () => viewInSight() !== startView();
  addEventListener("hashchange", () => {
    send({ t: "view", away: away() });
    if (viewInSight() === view) return;
    if (editing || lessMotion.matches) showView();
    // A tap that follows at once skips a transition, which then rejects ready although its view came all the same.
    else document.startViewTransition(showView).ready.catch(() => {});
  });

  // The app keeps the first view as the picture for its next start only while it looks as a new load shows it, so the
  // page tells whether a part in sight, such as a row, is scrolled from its start. A hidden part keeps its place for when
  // it shows again. The page's own scroll the app reads itself.
  const scrolledParts = new Set();
  let partsScrolled = false;

  function reportScrolled() {
    let scrolled = false;
    for (const part of scrolledParts) {
      if (part.scrollLeft !== 0 || part.scrollTop !== 0) scrolled = true;
      else if (!part.isConnected || part.checkVisibility()) scrolledParts.delete(part);
    }
    if (scrolled === partsScrolled) return;
    partsScrolled = scrolled;
    send({ t: "scrolled", on: scrolled });
  }

  document.addEventListener("scroll", (event) => {
    if (!(event.target instanceof Element)) return;
    scrolledParts.add(event.target);
    reportScrolled();
  }, { capture: true, passive: true });

  // Hooks what comes into the page or changes there, from a card as from a script.
  function hookChanges(records) {
    for (const record of records) {
      if (record.type === "attributes") {
        if (record.attributeName === "data-entity") hookEntity(record.target);
        else if (record.attributeName === "data-action") makeOperable(record.target);
        else if (record.attributeName === "popovertarget") linkPopover(record.target);
        continue;
      }
      for (const node of record.addedNodes) if (node.nodeType === Node.ELEMENT_NODE && node.isConnected) hookTree(node);
      const select = record.target.closest("select");
      if (select) resync(select);
    }
    if (ownSettings !== null && touchesSettings(records)) reportSettings();
    // An open popup that leaves the page closes without a toggle event.
    if (popupsOpen) reportPopups();
  }
  const observer = new MutationObserver(hookChanges);

  // The editor's preview of a card names it in focus: the page shows the card alone, in its view as if the dashboard
  // went there, with the rest of the dashboard in the page for what the card draws on, such as icons.
  function openFocusView() {
    const shownIn = focus?.views?.[0];
    if (shownIn && shownIn !== startView() && location.hash.length <= 1) {
      history.replaceState(history.state, "", `#${encodeURIComponent(shownIn)}`);
    }
  }

  function start() {
    root = document.querySelector("[data-malu-root]");
    html.append(shield);
    parseModules();
    observer.observe(document.body, {
      childList: true, subtree: true, attributes: true, attributeFilter: ["data-entity", "data-action", "popovertarget", "class", "id"],
    });
    openFocusView();
    showView();
    for (const module of modules.filter(pending)) {
      for (const id of parse(module.source)?.ids || []) need(id);
      for (const element of module.fragment.querySelectorAll("[data-entity]")) need(entityOf(element));
    }
    // The page can take the app's messages now, and the app answers with what it holds, the states last.
    send({ t: "hello", ids: needed.splice(0) });
  }

  // The first look stands still. Whatever comes after it glides into place, also moments after the start, as a card that
  // jumps in sight looks broken.
  function settleTransitions(again = true) {
    for (const animation of document.getAnimations()) {
      if (animation instanceof CSSTransition && (opening || animation.effect?.target !== root)) animation.finish();
    }
    if (again) requestAnimationFrame(() => settleTransitions(false));
  }

  function picturesInSight() {
    return Array.from(document.images).filter((picture) => {
      if (picture.complete) return false;
      const box = picture.getBoundingClientRect();
      return box.width > 0 && box.height > 0 && box.bottom > 0 && box.right > 0 && box.top < innerHeight && box.left < innerWidth;
    });
  }

  let answered;
  const answer = new Promise((resolve) => (answered = resolve));

  // The page appears with the states the app holds and with the pictures in sight, or a moment later without those.
  async function reveal() {
    await answer;
    const arrivals = picturesInSight().map((picture) => new Promise((resolve) => {
      for (const type of ["load", "error"]) picture.addEventListener(type, resolve, { once: true });
    }));
    await Promise.race([Promise.all(arrivals), new Promise((resolve) => setTimeout(resolve, PICTURE_WAIT))]);
    appear();
  }

  function appear() {
    html.classList.add("malu-ready");
    settleTransitions();
    ownSettings = hasOwnSettings();
    send({ t: "ready", away: away(), settings: ownSettings });
    reportLook();
    watchLook();
    insertWhenIdle();
  }

  // The modules go in before the page's deferred scripts run, and the page appears once they ran.
  document.addEventListener("readystatechange", start, { once: true });
  document.addEventListener("DOMContentLoaded", reveal, { once: true });
})();
