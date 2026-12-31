// A card's block: its name and handles above the card, and air on the other sides.
const NAME_ROOM = 64;
const FRAME_ROOM = 24;
const HOLD_TO_DRAG = 380;
const SCROLL_EDGE = 72;
const EASING = "cubic-bezier(0.2, 0, 0, 1)";
let editing = null;

function setEditing({ on, selected }) {
  if (!on) return stopEditing();
  if (!editing) startEditing();
  if (selected && selected !== editing.selected) bringIntoView(selected);
  editing.selected = selected;
  updateFrames();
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
  document.addEventListener("touchmove", (event) => editing.heldCard?.lifted && event.preventDefault(), { passive: false, signal });
  // Insets change the body's content box or, on a page taller than the screen, the border box of the whole page.
  const resizes = new ResizeObserver(updateFramesSoon);
  resizes.observe(html, { box: "border-box" });
  resizes.observe(document.body);
  for (const section of sectionsInPage()) resizes.observe(section, { box: "border-box" });
  editing = {
    layer, listening, resizes, frames: new Map(), checked: new WeakSet(), animations: new Map(), heldCard: null, frameRequest: 0,
  };
  html.append(layer);
  html.classList.add("malu-editing");
  document.body.inert = true;
  getSelection().removeAllRanges();
}

function stopEditing() {
  if (!editing) return;
  releaseHeldCard();
  for (const animation of editing.animations.values()) animation.cancel();
  cancelAnimationFrame(editing.frameRequest);
  editing.listening.abort();
  editing.resizes.disconnect();
  editing.layer.remove();
  for (const element of document.querySelectorAll(".malu-unpinned, .malu-boxed")) element.classList.remove("malu-unpinned", "malu-boxed");
  editing = null;
  html.classList.remove("malu-editing");
  document.body.inert = false;
}

// A card still held goes back to its place in the order the app keeps.
function releaseHeldCard() {
  const held = editing?.heldCard;
  if (!held) return;
  editing.heldCard = null;
  clearTimeout(held.timer);
  if (!held.lifted) return;
  held.section.classList.remove("malu-lifted", "malu-binned");
  held.section.style.translate = "";
  sortSections();
  send({ t: "drag", phase: "end" });
}

function bringIntoView(id) {
  if (document.hidden) {
    document.addEventListener("visibilitychange", () => editing?.selected === id && bringIntoView(id), { once: true });
    return;
  }
  const section = sectionOf(id);
  const box = section && moduleBounds(section);
  if (!box || fixedToScreen(section.firstElementChild ?? section)) return;
  const top = innerHeight * 0.16 + NAME_ROOM;
  if (box.top >= top * 0.5 && box.bottom <= innerHeight * 0.45) return;
  scrollBy({ top: box.top - top, behavior: "smooth" });
}

function rebuildFrames() {
  if (!editing) return;
  editing.layer.replaceChildren();
  editing.frames.clear();
  updateFramesSoon();
  // Until the cards lie still, each still measures where it came from.
  Promise.allSettled(Array.from(editing.animations.values(), (animation) => animation.finished))
    .then(() => editing?.selected && bringIntoView(editing.selected));
}

function updateFramesSoon() {
  if (!editing.frameRequest) editing.frameRequest = requestAnimationFrame(updateOnFrame);
}

function updateOnFrame() {
  editing.frameRequest = 0;
  const held = editing.heldCard;
  if (held?.lifted && (scrollAtEdge(held) || held.dirty)) {
    held.dirty = false;
    positionHeldCard(held);
  }
  updateFrames();
  if (held?.lifted || areCardsMoving()) updateFramesSoon();
}

function areCardsMoving() {
  for (const [section, animation] of editing.animations) if (animation.playState !== "running") editing.animations.delete(section);
  return editing.animations.size > 0;
}

// Every box is read before a frame moves, or each would have the page laid out anew.
function updateFrames() {
  const boxes = sectionsInPage().map((section) => {
    const box = moduleBounds(section);
    if (!box || editing.checked.has(section)) return [section, box];
    editing.checked.add(section);
    return [section, unpin(section) ? moduleBounds(section) : box];
  });
  const [pageX, pageY] = [scrollX, scrollY];
  for (const [section, box] of boxes) {
    const id = moduleIdOf(section);
    const frame = editing.frames.get(id) ?? (box && addFrame(id, section.dataset.module));
    if (frame) frame.hidden = !box;
    if (!box) continue;
    const x = box.left + (box.fixed ? 0 : pageX) - FRAME_ROOM;
    const y = box.top + (box.fixed ? 0 : pageY) - NAME_ROOM;
    frame.classList.toggle("malu-fixed", box.fixed);
    frame.classList.toggle("malu-selected", id === editing.selected);
    frame.classList.toggle("malu-above", section.classList.contains("malu-lifted"));
    frame.style.transform = `translate(${x}px, ${y}px)`;
    frame.style.width = `${box.width + 2 * FRAME_ROOM}px`;
    frame.style.height = `${box.height + NAME_ROOM + FRAME_ROOM}px`;
  }
}

function addFrame(id, name) {
  const frame = document.createElement("div");
  frame.className = "malu-frame";
  frame.dataset.frame = id;
  frame.setAttribute("role", "button");
  frame.setAttribute("tabindex", "0");
  frame.setAttribute("aria-label", name);
  const head = document.createElement("header");
  head.append(document.createElement("i"), Object.assign(document.createElement("span"), { textContent: name }), document.createElement("b"));
  frame.append(head);
  editing.layer.append(frame);
  editing.frames.set(id, frame);
  return frame;
}

const fixedToScreen = (element) => getComputedStyle(element).position === "fixed";

// While editing, a fixed or sticky module or child, such as a bar at the bottom, lies in the page flow, and a module that
// leaves its place to its children has a box, or nobody could lift it.
const PINNED_POSITIONS = new Set(["fixed", "sticky"]);

function unpin(section) {
  const pinned = [section, ...section.children]
    .filter((element) => !element.hasAttribute("popover") && PINNED_POSITIONS.has(getComputedStyle(element).position));
  for (const element of pinned) element.classList.add("malu-unpinned");
  const boxless = getComputedStyle(section).display === "contents";
  section.classList.toggle("malu-boxed", boxless);
  return pinned.length > 0 || boxless;
}

// Where a module lies: its own box or, where it has none, the one around its children.
function moduleBounds(section) {
  const visibleBoxes = (elements) => elements.map((element) => ({ element, box: element.getBoundingClientRect() }))
    .filter(({ box }) => box.width && box.height);
  const own = visibleBoxes([section]);
  const parts = own.length ? own : visibleBoxes(Array.from(section.children).filter((child) => !child.hasAttribute("popover")));
  if (!parts.length) return null;
  const left = Math.min(...parts.map(({ box }) => box.left));
  const top = Math.min(...parts.map(({ box }) => box.top));
  const right = Math.max(...parts.map(({ box }) => box.right));
  const bottom = Math.max(...parts.map(({ box }) => box.bottom));
  return { left, top, bottom, width: right - left, height: bottom - top, fixed: parts.every(({ element }) => fixedToScreen(element)) };
}

// Links to the page's views are listed by name in the app's module actions, and an edited page follows one only from there.
const VIEW_LINKS = "a[href^='#'], [data-view-link]";

// Links hidden from view or from assistive technology are not offered.
const isShown = (element) => element.checkVisibility() && !element.closest("[aria-hidden='true']");

function viewLinksOf(section) {
  const found = [];
  const seen = new Set();
  for (const link of section.querySelectorAll(VIEW_LINKS)) {
    if (link.hasAttribute("data-action") || link.closest(SETTINGS_SELECTOR) || !isShown(link)) continue;
    const view = link.dataset.viewLink ?? link.getAttribute("href");
    const text = link.innerText ?? link.textContent;
    const name = (link.getAttribute("aria-label") || link.title || text.split("\n").map((line) => line.trim()).find(Boolean) || "").trim();
    if (!name || seen.has(view)) continue;
    seen.add(view);
    found.push({ link, name });
  }
  return found;
}

function chooseModule(id) {
  const section = sectionOf(id);
  send({ t: "module", id, leads: section ? viewLinksOf(section).map((each) => each.name) : [] });
}

function openViewLink({ id, index }) {
  const section = editing && sectionOf(id);
  if (section) viewLinksOf(section)[index]?.link.click();
}

const inset = (side) => parseFloat(getComputedStyle(html).getPropertyValue(`--malu-inset-${side}`)) || 0;
const binTop = () => innerHeight - inset("bottom");

function holdCard(event) {
  const frame = event.target.closest("[data-frame]");
  if (!frame || editing.heldCard || !event.isPrimary || event.button > 0) return;
  const held = { frame, id: frame.dataset.frame, pointer: event.pointerId, x: event.clientX, y: event.clientY };
  held.byHandle = event.target.matches(".malu-frame > header > i");
  held.timer = setTimeout(() => liftCard(held), HOLD_TO_DRAG);
  editing.heldCard = held;
}

function liftCard(held) {
  const section = sectionOf(held.id);
  editing.animations.get(section)?.cancel();
  const box = section.getBoundingClientRect();
  Object.assign(held, {
    section, lifted: true, moved: false, bin: false, dirty: false, dx: 0, dy: 0, at: held.y + scrollY, down: true,
    offsetX: held.x - box.left, offsetY: held.y - box.top,
  });
  section.classList.add("malu-lifted");
  getSelection().removeAllRanges();
  held.frame.setPointerCapture(held.pointer);
  send({ t: "tap" });
  send({ t: "drag", phase: "start" });
  updateFramesSoon();
}

function moveCard(event) {
  const held = editing.heldCard;
  if (!held || event.pointerId !== held.pointer) return;
  const way = Math.hypot(event.clientX - held.x, event.clientY - held.y);
  if (!held.lifted && way <= (held.byHandle ? 4 : 10)) return;
  if (!held.lifted) {
    clearTimeout(held.timer);
    if (held.byHandle) liftCard(held);
    else editing.heldCard = null;
  }
  if (held.lifted) {
    held.x = event.clientX;
    held.y = event.clientY;
    held.dirty = true;
  }
}

// What the held card would lie before, itself if it stays. A wide one goes to the block nearest to its leading edge, and past
// it once that has reached its middle, however large the two are and however far the finger has jumped. Among narrow ones,
// which lie beside each other, the finger decides once it is over one. Every block counts where the page lays it, not where
// it still glides.
function placeOf(held) {
  const own = held.section;
  const box = own.getBoundingClientRect();
  const [shiftX, shiftY] = [box.left - held.dx - own.offsetLeft, box.top - held.dy - own.offsetTop];
  const isWide = (width) => width > root.clientWidth * 0.6;
  const wide = isWide(box.width);
  const top = held.y - held.offsetY;
  const edge = held.down ? top + box.height + FRAME_ROOM : top - NAME_ROOM;
  const y = wide ? edge : held.y;
  let nearest = { away: wide ? Infinity : 1, before: own };
  for (const section of sectionsInPage()) {
    const { offsetWidth: width, offsetHeight: height } = section;
    const left = section.offsetLeft + shiftX - FRAME_ROOM;
    const right = left + width + 2 * FRAME_ROOM;
    const above = section.offsetTop + shiftY - NAME_ROOM;
    const below = above + NAME_ROOM + height + FRAME_ROOM;
    const away = Math.hypot(Math.max(left - held.x, 0, held.x - right), Math.max(above - y, 0, y - below));
    if (!width || !height || away >= nearest.away) continue;
    const after = wide || isWide(width) ? y > (above + below) / 2 : held.x > (left + right) / 2;
    nearest = { away, before: section !== own && after ? section.nextElementSibling : section };
  }
  return nearest.before;
}

function animateCards(change, held = null) {
  if (!editing) return change();
  const cards = sectionsInPage().filter((section) => section !== held);
  const from = new Map(cards.map((section) => [section, section.getBoundingClientRect()]));
  for (const section of cards) editing.animations.get(section)?.cancel();
  change();
  for (const section of sectionsInPage()) {
    const was = from.get(section);
    if (!was) continue;
    const now = section.getBoundingClientRect();
    animateFrom(section, was.left - now.left, was.top - now.top, 200);
  }
}

function animateFrom(section, dx, dy, duration) {
  if (!dx && !dy) return null;
  const animation = section.animate([{ translate: `${dx}px ${dy}px` }, { translate: "0 0" }], { duration, easing: EASING });
  editing.animations.set(section, animation);
  return animation;
}

// The card's box includes its own shift, which is taken out to find where the page lays it.
function positionHeldCard(held) {
  const section = held.section;
  const at = held.y + scrollY;
  if (at !== held.at) held.down = at > held.at;
  held.at = at;
  const before = placeOf(held);
  if (before !== section && before !== section.nextElementSibling) {
    animateCards(() => root.insertBefore(section, before), section);
    held.moved = true;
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
function scrollAtEdge(held) {
  const top = inset("top") + SCROLL_EDGE;
  const bottom = binTop() - SCROLL_EDGE;
  let speed = 0;
  if (held.y < top) speed = -Math.ceil((top - held.y) / 5);
  else if (held.y > bottom && !held.bin) speed = Math.ceil((held.y - bottom) / 5);
  if (!speed) return false;
  const before = scrollY;
  scrollBy(0, speed);
  return scrollY !== before;
}

function dropCard(event, cancelled) {
  const held = editing.heldCard;
  if (!held || event.pointerId !== held.pointer) return;
  editing.heldCard = null;
  clearTimeout(held.timer);
  if (!held.lifted) {
    if (!cancelled) chooseModule(held.id);
    return;
  }
  // The finger may leave before a frame has followed it.
  if (held.dirty && !cancelled) positionHeldCard(held);
  const section = held.section;
  section.classList.remove("malu-binned");
  section.style.translate = "";
  if (held.bin && !cancelled) {
    section.classList.remove("malu-lifted");
    animateCards(() => (section.hidden = true), section);
    send({ t: "remove", id: held.id });
  } else {
    layDown(section, animateFrom(section, held.dx, held.dy, 180));
    if (held.moved) send({ t: "order", ids: sectionsInPage().map(moduleIdOf) });
  }
  send({ t: "drag", phase: "end" });
  updateFramesSoon();
}

// The card lies above the others until it is back among them, unless it is lifted again on its way.
async function layDown(section, animation) {
  await animation?.finished.catch(() => {});
  if (editing?.heldCard?.section === section) return;
  section.classList.remove("malu-lifted");
  if (editing) updateFramesSoon();
}

// The editor's preview can take a tap for the element under it, whose place in the card's code the element names. The
// layer above the page keeps the tap, and a finger that drags, from working the card.
function setPicking({ on }) {
  document.getElementById("malu-pick")?.remove();
  if (!on) return;
  const layer = document.createElement("div");
  layer.id = "malu-pick";
  layer.addEventListener("click", ({ clientX, clientY }) => {
    const placed = document.elementsFromPoint(clientX, clientY).map((element) => element.closest("[data-at]")).find(Boolean);
    if (placed) send({ t: "pick", at: Number(placed.dataset.at) });
  });
  document.body.append(layer);
}
