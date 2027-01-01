const SEGMENT = /^[\w-]+$/;
const PLACEHOLDER = /\{\{\s*([^{}]*?)\s*\}\}/g;
const bindingsByEntity = new Map();
const bindingsByNode = new WeakMap();
const bindingsOf = (node) => bindingsByNode.get(node) ?? [];

function parseReference(source) {
  const [domain, name, ...path] = source.split(".");
  return SEGMENT.test(domain) && SEGMENT.test(name ?? "") && !path.includes("") ? { id: `${domain}.${name}`, path, source } : null;
}

function parseTemplate(source) {
  const parts = [];
  const ids = new Set();
  let last = 0;
  for (const match of source.matchAll(PLACEHOLDER)) {
    const ref = parseReference(match[1]);
    if (!ref) continue;
    parts.push(source.slice(last, match.index), ref);
    ids.add(ref.id);
    last = match.index + match[0].length;
  }
  return ids.size ? { source, parts: [...parts, source.slice(last)], ids } : null;
}

function asText(value) {
  if (value === undefined || value === null) return "";
  return typeof value === "object" ? JSON.stringify(value) : String(value);
}

function referencedValue({ id, path }) {
  const entity = currentEntity(id);
  return path.length ? path.reduce((value, key) => (value == null ? value : value[key]), entity.attributes) : entity.state;
}

function referencedText(ref) {
  if (!currentEntity(ref.id)) return isMissing(ref.id) ? `⚠ ${ref.source}` : "";
  return asText(referencedValue(ref));
}

const renderTemplate = (template, convert = (value) => value) =>
  template.parts.map((part) => (typeof part === "string" ? part : convert(referencedText(part)))).join("");

// A value in a style is one number, length, percentage or color: it neither ends its declaration nor loads anything.
const NUMERIC = /^[+-]?(?:\d+\.?\d*|\.\d+)(?:e[+-]?\d+)?(?:%|[a-z]+)?$/i;
const COLOR = /^(?:#[\da-f]+|[a-z]+|(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\([^()]*\))$/i;
const safeStyleValue = (value) => (NUMERIC.test(value) || (COLOR.test(value) && CSS.supports("color", value)) ? value : "");

// In an action's parameters each value stays one value, so a name cannot add a key such as entity_id; a number in a
// state, such as "21.5", is still a number.
const JSON_LITERAL = /^(?:-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?|true|false|null)$/;

function renderParams({ source }) {
  const textOf = (whole, path) => (parseReference(path) ? referencedText(parseReference(path)) : whole);
  return fillJson(source, PLACEHOLDER, textOf, (whole, path) => {
    const ref = parseReference(path);
    const value = ref && currentEntity(ref.id) ? referencedValue(ref) : undefined;
    if (value === undefined) return textOf(whole, path);
    return typeof value === "string" && JSON_LITERAL.test(value) ? value : JSON.stringify(value);
  });
}

function fillJson(source, mark, textOf, valueOf) {
  return source.replace(new RegExp(`"(?:[^"\\\\]|\\\\.)*"|${mark.source}`, "gs"), (found) => (found.startsWith('"')
    ? found.replace(mark, (...match) => JSON.stringify(textOf(...match)).slice(1, -1)) : found.replace(mark, valueOf)));
}

// Entity values may come from anyone, such as a feed's link: they never become script, a bound address leads only to
// the web, to mail or to a phone, and a value never names the server of an address, as in "https://{{ … }}".
const SCRIPT_ATTRIBUTES = /^(?:on|srcdoc$)/i;
const URL_ATTRIBUTES = new Set(["href", "xlink:href", "src", "action", "formaction", "data"]);
const LINK_SCHEMES = new Set(["http:", "https:", "mailto:", "tel:"]);
const SERVER_PART = /\/\/[^/?#\s]*$/;
const namesServer = ({ parts }) => parts.some((part, index) => typeof part !== "string"
  && SERVER_PART.test(parts.slice(0, index).map((before) => (typeof before === "string" ? before : "x")).join("")));

function schemeOf(address) {
  try {
    return new URL(address, document.baseURI).protocol;
  } catch {
    return "";
  }
}

// Placeholders count where an author wrote them: in a module's markup, bound once as the module goes into the page, whose
// section has attributes of the app alone, and in what a script puts into a card of the short form.
const TEMPLATE_NODES = ".//text()[contains(., '{{')] | .//*/@*[contains(., '{{')]";

function bindTemplates(top, inserted = false) {
  const nodes = inserted ? `${TEMPLATE_NODES} | ./@*[contains(., '{{')]` : TEMPLATE_NODES;
  const found = document.evaluate(nodes, top, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
  for (let index = 0; index < found.snapshotLength; index += 1) {
    const node = found.snapshotItem(index);
    if (node.nodeType === Node.ATTRIBUTE_NODE) {
      const { name, ownerElement, value } = node;
      if (!SCRIPT_ATTRIBUTES.test(name)) bind({ node: ownerElement, name, url: URL_ATTRIBUTES.has(name), inserted }, value);
    } else if (node.parentNode.localName !== "script") {
      bind({ node, inserted }, node.data);
    }
  }
}

function bind(binding, source) {
  const template = parseTemplate(source);
  if (!template || (binding.url && namesServer(template))) return;
  binding.template = template;
  for (const id of template.ids) {
    if (!bindingsByEntity.has(id)) bindingsByEntity.set(id, new Set());
    for (const other of bindingsByEntity.get(id)) if (other.inserted && !other.node.isConnected) letGo(other);
    bindingsByEntity.get(id).add(binding);
    requestEntity(id);
  }
  bindingsByNode.set(binding.node, [...bindingsOf(binding.node), binding]);
  updateBinding(binding);
}

function unbind(binding) {
  for (const id of binding.template.ids) bindingsByEntity.get(id).delete(binding);
  bindingsByNode.set(binding.node, bindingsOf(binding.node).filter((other) => other !== binding));
}

// What a script took out of the page is bound anew if it comes back.
function letGo(binding) {
  unbind(binding);
  if (binding.name) binding.node.setAttribute(binding.name, binding.template.source);
  else binding.node.data = binding.template.source;
}

// A value that a script put in place of the rendered one stays the script's.
function updateBinding(binding) {
  if (binding.rendered !== undefined && !showsRendered(binding)) {
    unbind(binding);
  } else if (binding.name) {
    updateAttribute(binding);
  } else {
    updateText(binding);
  }
}

function updateText(binding) {
  const { node, template } = binding;
  const within = node.parentNode?.localName;
  const text = renderTemplate(template, within === "style" ? safeStyleValue : undefined);
  binding.rendered = text;
  if (node.data !== text) {
    node.data = text;
    if (within === "style") reportLookSoon();
  }
  if (within === "textarea") syncControl(node.parentNode, "value", text);
}

function updateAttribute(binding) {
  const { node, name, template, url, rendered } = binding;
  const text = name === "data-params" ? renderParams(template) : renderTemplate(template, name === "style" ? safeStyleValue : undefined);
  const value = url && !LINK_SCHEMES.has(schemeOf(text)) ? "" : text;
  if (value !== rendered) {
    binding.rendered = value;
    writeAttribute(node, name, value, rendered);
  }
  if (name === "data-entity") hookEntity(node);
  else if (name === "value") syncControl(node, "value", value);
  else if (LIMIT_ATTRIBUTES.has(name)) resync(node);
}

// Scripts may add classes and style properties of their own; only the template's part is compared and written.
const classNames = (value) => value.split(/\s+/).filter(Boolean);

function styleDeclarations(text) {
  const { style } = document.createElement("div");
  style.cssText = text;
  return new Map(Array.from(style, (property) => [property, [style.getPropertyValue(property), style.getPropertyPriority(property)]]));
}

function showsRendered({ node, name, rendered }) {
  const value = name ? node.getAttribute(name) : node.data;
  if (value === rendered) return true;
  if (value === null) return false;
  if (name === "class") return classNames(rendered).every((token) => node.classList.contains(token));
  return name === "style" && [...styleDeclarations(rendered)].every(([property, [text, priority]]) =>
    node.style.getPropertyValue(property) === text && node.style.getPropertyPriority(property) === priority);
}

function writeAttribute(element, name, value, rendered) {
  if (rendered === undefined || element.getAttribute(name) === rendered) {
    element.setAttribute(name, value);
  } else if (name === "class") {
    const next = classNames(value);
    element.classList.remove(...classNames(rendered).filter((token) => !next.includes(token)));
    element.classList.add(...next);
  } else {
    const next = styleDeclarations(value);
    for (const property of styleDeclarations(rendered).keys()) if (!next.has(property)) element.style.removeProperty(property);
    for (const [property, [text, priority]] of next) element.style.setProperty(property, text, priority);
  }
}
