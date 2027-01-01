const MIN_IDLE_TIME = 4;
const MAX_IDLE_WAIT = 600;

// Each module is parsed on its own, so that an unclosed comment or tag cannot swallow the modules after it. A module
// whose first child with data-view names views other than the one shown stays out of the page until one of its views
// is shown or the page is idle.
const modules = [];
let root = null;
let currentView;
let focusedModule = null;
const isPending = (module) => module.fragment !== null;
const belongsToView = (module, name) => name === null || !module.views || module.views.includes(name);
const sectionsInPage = () => Array.from(root.querySelectorAll(":scope > [data-module]"));
const sectionOf = (id) => document.getElementById(`module-${id}`);
const moduleIdOf = (section) => section.id.replace(/^module-/, "");

function parseModules() {
  root = document.querySelector("[data-malu-root]");
  const sections = sectionsInPage();
  initial.modules.forEach((source, index) => {
    const section = sections[index];
    const range = document.createRange();
    range.selectNodeContents(section);
    const short = isShort(source);
    const fragment = range.createContextualFragment(short ? closed(source) : source);
    if (short) {
      try {
        unfold(fragment, section);
      } catch (error) {
        reportError(error);
      }
    }
    if (!fragment.querySelector(".own")) for (const style of fragment.querySelectorAll("style")) style.textContent = layered(style.textContent);
    const withView = Array.from(fragment.children).find((child) => child.hasAttribute("data-view"));
    modules.push({ section, source, fragment, short, bound: short || source.includes("{{"), views: withView?.dataset.view.split(/\s+/) });
  });
  for (const { fragment } of modules.filter(({ short }) => short)) linkPages(fragment);
  placeStyles();
  focusedModule = modules[initial.focus] ?? null;
  // What a preview is about shows also where its device is out of reach.
  (focusedModule ?? modules[initial.shows])?.section.classList.add("malu-new");
}

// The app tells the cards anew when it only moved, renamed or took away some, which needs no new page.
function applyCardOrder(cards) {
  releaseHeldCard();
  const removed = new Map(modules.splice(0).map((module) => [moduleIdOf(module.section), module]));
  for (const [id, name] of cards) {
    const module = removed.get(id);
    if (!module) continue;
    removed.delete(id);
    module.section.dataset.module = name;
    modules.push(module);
  }
  animateCards(() => {
    for (const { section } of removed.values()) section.remove();
    sortSections();
  });
  showView();
  reportView();
  reportScrolled();
  reportLookSoon();
  dispatchEvent(new CustomEvent("malu-modules", { detail: { modules: [] } }));
  rebuildFrames();
}

// Moves only what lies elsewhere, as a card that moves in the page loses what it is scrolled to and loads its frames anew.
function sortSections() {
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
function insertModule(module) {
  module.section.prepend(module.fragment);
  module.fragment = null;
  if (module.bound) bindTemplates(module.section);
  hookChanges(observer.takeRecords());
  markView(module.section);
  if (!module.section.querySelector(STYLESHEETS)) return;
  if (side) takeSide(side, module.section);
  reportLookSoon();
}

function announceModules(list) {
  if (list.length) dispatchEvent(new CustomEvent("malu-modules", { detail: { modules: list.map((module) => module.section) } }));
}

function insertModules(due) {
  due.forEach(insertModule);
  announceModules(due);
}

// A script that draws the view in sight from a module of another view asks for that module with malu-place and a
// selector of what it needs; the modules that hold it go in at once.
addEventListener("malu-place", (event) => {
  const selector = event.detail?.selector;
  if (typeof selector === "string") insertModules(modules.filter((module) => isPending(module) && module.fragment.querySelector(selector)));
});

function insertWhenIdle() {
  if (!modules.some(isPending)) return;
  requestIdleCallback((deadline) => {
    const due = [];
    for (const module of modules.filter(isPending)) {
      insertModule(module);
      due.push(module);
      if (deadline.timeRemaining() < MIN_IDLE_TIME) break;
    }
    announceModules(due);
    insertWhenIdle();
  }, { timeout: MAX_IDLE_WAIT });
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

function decoded(hash) {
  try {
    return decodeURIComponent(hash.slice(1));
  } catch {
    // The address holds a broken escape.
    return "";
  }
}

// A page has the address that its title makes in small letters, and a link may name it by either: "#Kleines Bad" leads to
// kleines-bad, "#Küche" to kueche.
const viewNamed = (name) => [name, addressOf(name)].find((view) => modules.some((module) => module.views?.includes(view)));
const SPELLED = { ä: "ae", ö: "oe", ü: "ue", ß: "ss" };
const addressOf = (name) => name.toLowerCase().replace(/[äöüß]/g, (letter) => SPELLED[letter]).normalize("NFD").replace(/\p{M}/gu, "")
  .replace(/[^\p{L}\p{N}]+/gu, "-").replace(/^-|-$/g, "");

// #name picks a view that a link or a card names, else the start shows.
function requestedView() {
  const name = decoded(location.hash);
  if (!name) return startView();
  return viewNamed(name) ?? viewLinks().find((link) => link.dataset.viewLink === name)?.dataset.viewLink ?? startView();
}

function markView(scope) {
  for (const element of scope.querySelectorAll("[data-in]")) element.hidden = !element.dataset.in.split(/\s+/).includes(currentView);
  for (const link of scope.querySelectorAll("[data-view-link]")) {
    if (link.dataset.viewLink === currentView) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
  }
}

function showView() {
  const name = requestedView();
  html.classList.toggle("at-start", name === startView());
  if (name === currentView) return;
  const previous = currentView;
  currentView = name;
  closePopups();
  if (name === null) delete html.dataset.view;
  else html.dataset.view = name;
  for (const module of modules) module.section.hidden = focusedModule ? module !== focusedModule : !belongsToView(module, name);
  // Before what is new goes in, as every change of side has all of it looked up again.
  followLook();
  markView(document);
  insertModules(modules.filter((module) => isPending(module) && belongsToView(module, name)));
  reportScrolled();
  if (previous === undefined) return;
  dispatchEvent(new CustomEvent("malu-view", { detail: { view: name, previous } }));
  // What changed in a view while another one showed is in place as it opens.
  requestAnimationFrame(finishTransitions);
}

// A new card goes into the view in sight, if there are any.
const place = () => ({ away: requestedView() !== startView(), view: requestedView() ?? "" });
const reportView = () => send({ t: "view", ...place() });
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
addEventListener("hashchange", () => {
  reportView();
  if (requestedView() === currentView) return;
  if (editing || reducedMotion.matches) showView();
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
