// The app's own screens, such as its settings, take the colors and card radius the page declares on :root.
const LOOK_COLORS = {
  page: "--malu-page", surface: "--malu-surface", raised: "--malu-raised", ink: "--malu-ink", inkMuted: "--malu-ink-muted",
};
// Inks and the page must be opaque, or text may be unreadable on them.
const LOOK_INKS = new Set(["ink", "inkMuted"]);
const OPAQUE = 0.99;
const LOOK_DELAY = 200;
const STYLESHEETS = "style, link";
const darkScheme = matchMedia("(prefers-color-scheme: dark)");
let lookTimer = 0;
let sentLook = null;
let canvas = null;

function reportLook() {
  clearTimeout(lookTimer);
  lookTimer = 0;
  const look = readLook();
  const dark = darkScheme.matches;
  const text = JSON.stringify([dark, look]);
  if (text === sentLook) return;
  sentLook = text;
  send({ t: "look", dark, look });
}

function reportLookSoon() {
  if (sentLook !== null && !lookTimer) lookTimer = setTimeout(reportLook, LOOK_DELAY);
}

// A change made through the CSSOM alone, or a stylesheet a script adds or removes, is read with the next of these.
function watchLook() {
  darkScheme.addEventListener("change", reportLook);
  const restyled = new MutationObserver(reportLookSoon);
  restyled.observe(html, { attributes: true });
  restyled.observe(document.body, { attributes: true, attributeFilter: ["class", "style"] });
  document.addEventListener("load", (event) => {
    if (event.target instanceof Element && event.target.matches(STYLESHEETS)) reportLookSoon();
  }, true);
}

function readLook() {
  const declared = getComputedStyle(html);
  const probe = document.createElement("malu-probe");
  probe.style.cssText = "display:none!important;transition:none!important;animation:none!important";
  html.append(probe);
  const computedValue = (name, property) => {
    probe.style.removeProperty(property);
    probe.style.setProperty(property, declared.getPropertyValue(name).trim(), "important");
    return probe.style.getPropertyValue(property) && getComputedStyle(probe)[property];
  };
  const look = {};
  let page = null;
  for (const [key, name] of Object.entries(LOOK_COLORS)) {
    const text = computedValue(name, "color");
    if (!text) continue;
    let [alpha, ...color] = colorChannels(text);
    if (alpha < OPAQUE) {
      if (!page || LOOK_INKS.has(key)) continue;
      color = color.map((over, index) => over * alpha + page[index] * (1 - alpha));
    }
    if (key === "page") page = color;
    look[key] = hexColor(color);
  }
  const radius = computedValue("--malu-radius", "width");
  if (radius.endsWith("px")) look.radius = Math.round(parseFloat(radius) * 100) / 100;
  // A page of its own goes on behind the phone's status bar, whose symbols have to be readable there.
  const strip = document.body.style.backgroundColor;
  if (strip) look.strip = hexColor(colorChannels(strip).slice(1));
  probe.remove();
  return Object.keys(look).length ? look : null;
}

const hexColor = (channels) => `#${channels.map((channel) => Math.round(channel).toString(16).padStart(2, "0")).join("")}`;

// Painting a color reads it in whatever color space it is written.
function colorChannels(color) {
  canvas ??= Object.assign(document.createElement("canvas"), { width: 1, height: 1 }).getContext("2d", { willReadFrequently: true });
  canvas.clearRect(0, 0, 1, 1);
  canvas.fillStyle = color;
  canvas.fillRect(0, 0, 1, 1);
  const [r, g, b, alpha] = canvas.getImageData(0, 0, 1, 1).data;
  return [alpha / 255, r, g, b];
}
