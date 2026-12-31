// The short form of a card: <card> holds tiles that know their device, boxes of plain HTML, and a <style> and a <script> that
// reach no further than the card. It becomes what the style draws before it goes into the page. Every element stays the one
// it was written as, so that the card's own style and script find it by its name. Its attributes and its ways to say a value
// work in a card of the long form just as well.
const SHORT_FORM = /<(?:card|page|tile|box|row|ring|chart|icon)\b|\s(?:entity|tap|info|when|on|alert|of)="|\{\{(?:[^{}]*\||\s*(?:now\b|states?[._(]))/;
const SELF_CLOSED = /<(card|page|tile|box|row|ring|chart|icon)\b((?:"[^"]*"|'[^']*'|[^"'>/]|\/(?!>))*)\/>/g;

// What a tile knows about a device by its kind: its symbol and color, what a tap does, and what a finger draws on it.
const GLYPHS = {
  light: "bulb", switch: "plug", input_boolean: "power", automation: "clock", timer: "clock", input_datetime: "clock", schedule: "clock",
  fan: "fan", cover: "blinds", lock: "lock", vacuum: "vacuum", humidifier: "drop", script: "play", scene: "play", button: "play",
  input_button: "play", climate: "heat", person: "person", weather: "cloud", calendar: "calendar", camera: "camera", todo: "list",
  media_player: "speaker", sensor: "gauge",
};
const GLYPHS_BY_CLASS = {
  temperature: "heat", humidity: "drop", moisture: "drop", battery: "battery", window: "window", door: "door", garage_door: "door",
  opening: "door", motion: "motion", occupancy: "motion", presence: "motion", timestamp: "clock", tv: "tv", power: "plug", energy: "plug",
};
const TINTS = {
  light: "lamp", scene: "lamp", media_player: "media", camera: "media", calendar: "media", climate: "heat", fan: "air", humidifier: "air",
  weather: "air", sensor: "air", binary_sensor: "air",
};
const TOGGLES = new Set(["light", "switch", "input_boolean", "automation", "siren"]);
const STARTS = { scene: "scene.turn_on", script: "script.turn_on", button: "button.press", input_button: "input_button.press" };
const SLIDERS = { light: "light", media_player: "volume", cover: "cover", fan: "fan" };
// What these say takes the width of two tiles.
const WORDY = new Set(["weather", "calendar", "person"]);
const AT_WORK = '{"attribute":"hvac_action","value":["preheating","heating","cooling","drying","fan"]}';

const domainOf = (id) => id.split(".")[0];
const every = (top, selector) => [...(top.matches?.(selector) ? [top] : []), ...top.querySelectorAll(selector)];

function make(name, attributes, ...children) {
  const element = document.createElement(name);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  element.append(...children);
  return element;
}

function take(element, name) {
  const value = element.getAttribute(name);
  element.removeAttribute(name);
  return value;
}

// What a part owes to its device, such as the symbol of a window, comes once the page has heard of the device.
const awaited = new Map();
function onceKnown(id, act) {
  requestEntity(id);
  const entity = currentEntity(id);
  act(entity?.attributes ?? {}, entity !== undefined || isMissing(id));
  if (!entity && !isMissing(id)) awaited.set(id, [...(awaited.get(id) ?? []), act]);
}

function tellAwaited(ids) {
  for (const id of awaited.size ? ids : []) {
    if (!awaited.has(id) || (!currentEntity(id) && !isMissing(id))) continue;
    awaited.get(id).forEach((act) => act(currentEntity(id)?.attributes ?? {}, true));
    awaited.delete(id);
  }
}

const isShort = (source) => SHORT_FORM.test(source);
const uncommented = (css) => css.replace(/\/\*[\s\S]*?\*\//g, "");
const closed = (source) => source.replace(SELF_CLOSED, "<$1$2></$1>");

function unfold(fragment, section) {
  const cards = fragment.querySelectorAll("card, page");
  if (cards.length) {
    const styles = Array.from(fragment.querySelectorAll("style"));
    const css = styles.map((style) => uncommented(style.textContent)).join("\n");
    const scripts = Array.from(fragment.querySelectorAll("script"));
    // A style reaches a tile, but not what the tile is made of. What stands for the whole page elsewhere is the card here.
    for (const style of styles) style.textContent = `@scope (#${CSS.escape(section.id)}) to (.tile > *) {\n${ofCard(style.textContent)}\n}`;
    for (const script of scripts) script.textContent = `ha.script((draw, ha, card) => {\n${script.textContent}\n}, ${JSON.stringify(section.id)});`;
    fragment.append(...styles, ...scripts);
    ownStyles.push(css);
    for (const card of cards) unfoldCard(card, /(?:^|[\s,>+~}.])box(?![\w-])/.test(css));
    if (scripts.length) follow(section);
  }
  for (const top of [fragment, ...Array.from(fragment.querySelectorAll("template"), ({ content }) => content)]) unfoldParts(top);
}

// A page of its own, bare, has nothing around it that it did not bring.
function unfoldCard(card, drawsBoxes) {
  const title = take(card, "title");
  const bare = card.localName === "page" || card.hasAttribute("bare");
  hasOwnPage ||= bare;
  card.classList.add("own", bare ? "bare" : "grid");
  card.toggleAttribute("data-boxes", drawsBoxes);
  if (title && !bare) card.prepend(make("div", { class: "section-head" }, make("h2", {}, title)));
}

const LONG_NAMES = { entity: "data-entity", tap: "data-action", data: "data-params", info: "data-info", match: "data-match" };
const CONDITIONS = ["when", "on", "alert"];
const LINKS = "a[href^='#']:not([href='#'], [data-view-link])";
const PARTS = `tile:not(.tile), box:not([data-look]), chart:not(.chart), ring:not(:has(> svg)), icon:not(.icon), img[of], ${LINKS}, ${
  [...Object.entries(LONG_NAMES).map(([short, long]) => `[${short}]:not([${long}])`), ...CONDITIONS.map((name) => `[${name}]`)].join()}`;

// What names a device is lit while that is on, but for a key that does one thing only, such as turning it off.
const FOLLOWS_DEVICE = "[data-entity]:not([data-on], [data-match], button[data-action]:not([data-action$='.toggle']))";

// Everything of the short form in top, whether it stood in the module or a script of the card has just written it.
function unfoldParts(top) {
  for (const tile of every(top, "tile:not(.tile)")) unfoldTile(tile);
  for (const box of every(top, "box:not([data-look])")) unfoldBox(box);
  // A style finds any of these by a class of the same name, too.
  for (const element of every(top, "card, page, box, row, ring")) element.classList.add(element.localName);
  for (const chart of every(top, "chart:not(.chart)")) unfoldChart(chart);
  for (const ring of every(top, "ring:not(:has(> svg))")) unfoldRing(ring);
  for (const icon of every(top, "icon:not(.icon)")) unfoldIcon(icon, icon.getAttribute("name") ?? icon.textContent.trim());
  for (const image of every(top, "img[of]")) {
    image.dataset.pictureOf = take(image, "of").trim();
    if (!image.hasAttribute("alt")) image.alt = "";
  }
  for (const [short, long] of Object.entries(LONG_NAMES)) {
    for (const element of every(top, `[${short}]:not([${long}])`)) element.setAttribute(long, element.getAttribute(short));
  }
  for (const element of every(top, "[tap]:not([data-entity])")) aimAtCard(element);
  for (const element of every(top, ":is(button, tile)[data-params]:not([data-match], [on])")) lightWhileChosen(element);
  for (const element of every(top, CONDITIONS.map((name) => `[${name}]`).join())) unfoldConditions(element);
  for (const link of every(top, LINKS)) link.dataset.viewLink = addressOf(decoded(link.getAttribute("href")));
  for (const element of every(top, FOLLOWS_DEVICE)) if (element.closest(".own")) element.dataset.on = "";
  for (const element of every(top, "[style*='vh']")) element.setAttribute("style", ofScreen(element.getAttribute("style")));
  unfoldValues(top);
}

function unfoldTile(tile) {
  const id = tile.getAttribute("entity")?.trim() ?? "";
  const domain = domainOf(id);
  const lit = tile.matches("[on], [match]");
  const [slider, bar, most, wide, symbol] = ["slider", "bar", "max", "wide", "icon"].map((name) => take(tile, name));
  const slides = slider === "none" ? null : slider !== null || domain === "light" ? SLIDERS[domain] : null;
  const volume = slides === "volume";
  const tap = tile.getAttribute("tap") ?? (TOGGLES.has(domain) ? `${domain}.toggle` : STARTS[domain]);
  const acts = tap !== undefined && tap !== "none" && !volume;
  const own = tile.querySelector(":scope > :is(svg, icon)");
  const line = tile.querySelector(":scope > small") ?? make("small", {}, ...(id ? [valueIn(tile, id, volume ? "volume" : "tile")] : []));
  own?.remove();
  line.remove();
  line.classList.add("status");
  const name = make("span", { class: "name" }, ...tile.childNodes);
  const called = name.textContent.trim() !== "" || name.childElementCount > 0;
  const icon = own ?? document.createElement("icon");
  if (own?.localName === "svg") own.classList.add("icon");
  tile.append(icon, make("span", { class: "text" }, name, line));

  tile.classList.add("tile", TINTS[domain] ?? "life");
  tile.classList.toggle("wide", wide === null ? WORDY.has(domain) : wide !== "no");
  tile.classList.toggle("meter", bar !== null || volume);
  tile.setAttribute("role", volume ? "slider" : "button");
  tile.setAttribute("tabindex", "0");
  if (id) tile.setAttribute("data-entity", id);
  if (acts) tile.setAttribute("data-action", tap);
  else tile.removeAttribute("tap");
  if (!acts && !tile.hasAttribute("info")) tile.setAttribute("data-info", "");
  if (volume && called) tile.setAttribute("aria-label", name.textContent.trim());
  if (bar !== null) tile.prepend(make("span", { class: "fill", style: `--level: {{ ${id} }}; --max: ${most ?? 100}` }));

  onceKnown(id, (attributes) => {
    const modes = attributes.supported_color_modes ?? [];
    const drags = slides && (slides !== "light" || slider !== null || !modes.length || modes.some((mode) => mode !== "onoff"));
    tile.toggleAttribute("data-drag", Boolean(drags));
    if (drags) tile.setAttribute("data-drag", slides);
    if (bar === null) {
      tile.querySelector(":scope > .fill")?.remove();
      if (drags) tile.prepend(make("span", { class: "fill", ...(volume && { style: "--max: 1" }) }));
    }
    if (!called) name.textContent = attributes.friendly_name ?? id;
    if (!own) unfoldIcon(icon, symbol ?? GLYPHS_BY_CLASS[attributes.device_class] ?? GLYPHS[domain] ?? "dots");
    // A thermostat is in its mode all season; its tile stands out while it does something about it.
    if ("hvac_action" in attributes && !lit) {
      tile.removeAttribute("data-on");
      tile.setAttribute("data-match", AT_WORK);
    }
  });
}

// The texts of a box lie close together, unless the card draws the box itself. Words that stand loose in it are one line with
// what stands among them, such as a value.
function unfoldBox(box) {
  const drawn = box.matches("[data-boxes] *, [class], [id], [style]");
  box.dataset.look = drawn ? "own" : "plain";
  let line = [];
  for (const node of drawn ? [] : [...box.childNodes, null]) {
    if (node?.nodeType === Node.TEXT_NODE || node?.matches?.("a, b, big, em, i, icon, small, span, strong")) {
      line.push(node);
      continue;
    }
    if (line.some((each) => each.nodeType === Node.TEXT_NODE && each.data.trim())) {
      line[0].before(make("p", {}));
      line[0].previousSibling.append(...line);
    }
    line = [];
  }
}

function unfoldChart(chart) {
  const id = take(chart, "entity")?.trim() ?? "";
  if (chart.textContent.trim()) {
    const title = make("h3", {}, ...chart.childNodes);
    if (chart.hasAttribute("when")) title.setAttribute("when", chart.getAttribute("when"));
    chart.before(title);
  }
  chart.classList.add("chart", "plain");
  onceKnown(id, ({ unit_of_measurement: unit, state_class: measured }, known) => {
    if (!known) return;
    if (unit === undefined && measured === undefined) chart.dataset.kind = "band";
    chart.dataset.chart = id;
  });
}

function unfoldRing(ring) {
  const inside = make("div", {}, ...ring.childNodes);
  const circle = '<circle cx="50" cy="50" r="46" pathLength="100"/>';
  ring.innerHTML = `<svg viewBox="0 0 100 100" aria-hidden="true">${circle}${circle}</svg>`;
  ring.append(inside);
  const [value, max] = [ring.getAttribute("value") ?? 0, ring.getAttribute("max") ?? 100];
  ring.setAttribute("style", `${ring.getAttribute("style") ?? ""}; --value: ${value}; --max: ${max}`);
}

function unfoldIcon(icon, name) {
  icon.classList.add("icon");
  icon.innerHTML = '<svg aria-hidden="true"><use/></svg>';
  icon.querySelector("use").setAttribute("href", `#${name}`);
}

// A key that names no device of its own acts on the one that it lies in, if the action is one for that.
function aimAtCard(element) {
  const id = element.parentElement?.closest("[data-entity]")?.dataset.entity;
  if (id && [domainOf(id), "homeassistant"].includes(domainOf(element.dataset.action))) element.dataset.entity = id;
}

// A key that picks an option, a mode or a value is lit while the device has it.
const CHOICES = {
  select_option: ["option"], set_hvac_mode: ["hvac_mode"], set_value: ["value"], set_preset_mode: ["preset_mode", "preset_mode"],
  select_source: ["source", "source"], set_temperature: ["temperature", "temperature"], set_percentage: ["percentage", "percentage"],
};
function lightWhileChosen(key) {
  const [field, attribute] = CHOICES[(key.dataset.action ?? "").split(".")[1]] ?? [];
  if (!field || !key.dataset.entity) return;
  try {
    const value = JSON.parse(key.dataset.params)[field];
    const near = typeof value === "number" ? { near: 0.01 } : {};
    if (value !== undefined) key.dataset.match = JSON.stringify(attribute ? { attribute, value, ...near } : { state: [String(value), `${value}.0`] });
  } catch {
    // With a placeholder in it the data is no fixed choice.
  }
}

// when="on" shows an element only while its own device is on, when="sensor.x>60" while another one is as it says; on lights it
// up, and alert has it warn. Of several conditions, parted by spaces, all must hold. An element's own device is the one it
// names, else that of what it lies in, else the first of its card.
const CONDITION = /^(!?)([a-z_]+\.\w+(?:\.\w+)?)?\s*(!?={1,2}|[<>]=?)?\s*(.*)$/s;
function unfoldConditions(element) {
  const named = element.closest("[data-entity]") ?? (element.closest(".own") ?? element.getRootNode()).querySelector("[data-entity], [data-chart]");
  const own = named?.dataset.entity ?? named?.dataset.chart ?? "";
  for (const name of CONDITIONS) {
    const text = take(element, name);
    if (text === null) continue;
    const asked = text.trim().split(/\s*(?:,|&&|\s(?:and|und)(?=\s))\s*|\s+(?=!?[a-z_]+\.\w)/).filter(Boolean).map((each) => {
      const [, not, id = own, test = "=", value] = each.match(CONDITION);
      return { not: (not === "!") !== test.startsWith("!"), id, test: test.replace(/^!?==?$/, "="), value: value.trim() || "on" };
    });
    asked.forEach(({ id }) => requestEntity(id.split(".", 2).join(".")));
    element.setAttribute(`data-${name}`, JSON.stringify(asked));
  }
}

// {{ sensor.x | when }} in a text says the value as Malu says it anywhere, in an attribute it is the plain value. What people
// know from Home Assistant's own templates means the same here.
const WAYS = /\|\s*(when|ago|left|since|time|day|date|round|number)\b(?:\(\s*(\d*)\s*\))?/;
function readValue(text) {
  const source = text.split("|")[0].trim()
    .replace(/^states\(\s*["'](.+?)["'].*\)$/, "$1")
    .replace(/^state_attr\(\s*["'](.+?)["']\s*,\s*["'](.+?)["']\s*\)$/, "$1.$2")
    .replace(/^states\.(\w+\.\w+)\.state$/, "$1");
  const [, way = "", digits = ""] = text.match(WAYS) ?? [];
  return { source, way: way === "round" ? `round${Math.min(Number(digits), 3)}` : way };
}

// Within a drawing, a part of a text is an element of the drawing.
const SVG = "http://www.w3.org/2000/svg";
const partIn = (parent) => (parent.namespaceURI === SVG ? document.createElementNS(SVG, "tspan") : document.createElement("span"));

function valueIn(parent, source, way) {
  const value = partIn(parent);
  value.dataset.say = `${source} ${way}`.trim();
  return value;
}

function unfoldValues(top) {
  const found = document.createTreeWalker(top, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
  const texts = [];
  while (found.nextNode()) {
    const node = found.currentNode;
    if (node.nodeType === Node.TEXT_NODE) {
      if (node.data.includes("{{") && !node.parentNode.closest("style, script, textarea")) texts.push(node);
      continue;
    }
    for (const { name, value } of Array.from(node.attributes)) {
      if (value.includes("{{")) node.setAttribute(name, value.replace(PLACEHOLDER, (_, inner) => `{{ ${readValue(inner).source} }}`));
    }
  }
  for (const text of texts) {
    const parts = text.data.split(/(\{\{[^{}]*\}\})/).filter(Boolean).map((part) => {
      if (!part.startsWith("{{")) return part;
      const { source, way } = readValue(part.slice(2, -2));
      const reference = parseReference(source);
      if (reference) requestEntity(reference.id);
      return reference || source === "now" ? valueIn(text.parentNode, source, way) : part;
    });
    // Words and values of one text stay one line, also where the card lays out what it holds one by one.
    const line = parts.filter((part) => part.dataset || part.trim()).length > 1 ? [partIn(text.parentNode)] : parts;
    if (line !== parts) line[0].append(...parts);
    text.replaceWith(...line);
  }
}

// The height of the screen is what the bars of the phone leave of it.
const ofScreen = (css) => css.replace(/\b100[dsl]?vh\b/g, "var(--screen)");
const ofCard = (css) => ofScreen(uncommented(css)).replace(/(?<=^|[{};,])(\s*)(?::root|html|body)(?=\s*[,{])/g, "$1:scope");

// What a script of the card writes becomes part of it before a frame shows it.
function follow(section) {
  new MutationObserver((records) => {
    for (const { type, target, attributeName, addedNodes } of records) {
      if (type === "attributes") {
        if (target.matches("ring")) target.style.setProperty(`--${attributeName}`, target.getAttribute(attributeName));
        continue;
      }
      for (const node of addedNodes) {
        if (node.nodeType === Node.ELEMENT_NODE && node.isConnected && (every(node, PARTS).length || node.textContent.includes("{{"))) unfoldParts(node);
      }
    }
  }).observe(section, { childList: true, subtree: true, attributes: true, attributeFilter: ["value", "max"] });
}

// A card may call a thing "day" or "value" although Malu does so too: Malu's look for that word then keeps away from what the
// card holds, except for what a tile or a chart is made of. The style of a whole dashboard counts as well once that has a page
// of its own.
const ownStyles = [];
let hasOwnPage = false;
const SHARED = new Set(["on", "alert", "own", "bare", "grid", "wide", "tile", "icon", "chart", "section-head", "menu-bar"]);
function keepNames() {
  const given = hasOwnPage ? Array.from(document.querySelectorAll("style[data-stylesheet]:not([data-malu])"), (style) => uncommented(style.textContent)) : [];
  const names = new Set([...given, ...ownStyles].join("\n").replace(/\{[^{}]*\}/g, "{}").match(/(?<=\.)[a-z][\w-]*/gi));
  const own = [...names].filter((name) => !SHARED.has(name));
  if (!own.length) return;
  const named = new RegExp(`\\.(?:${own.join("|")})(?![\\w-])`, "g");
  const keep = (rules) => {
    for (const rule of rules) {
      if (rule.selectorText?.match(named)) rule.selectorText = rule.selectorText.replace(named, "$&:where(:not(.own *:not(.tile *, .chart *)))");
      if (rule.cssRules?.length) keep(rule.cssRules);
    }
  };
  for (const { sheet } of document.querySelectorAll("style[data-malu]")) keep(sheet.cssRules);
}
