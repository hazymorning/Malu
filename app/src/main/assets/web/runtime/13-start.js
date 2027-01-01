const PICTURE_WAIT = 150;
const RETURN_TIME = 500;
const opening = loadMeta.dataset.opening !== undefined;
// A page that loads again goes back to where it stood, but not one that opens at what is new.
history.scrollRestoration = Number.isInteger(initial.shows) ? "manual" : "auto";

let resolveStates;
const firstStates = new Promise((resolve) => (resolveStates = resolve));
let returnedAt = -Infinity;

const messageHandlers = {
  states(message) {
    applyStates(message);
    if (performance.now() - returnedAt < RETURN_TIME) skipTransitions();
    resolveStates();
  },
  cards: ({ cards }) => applyCardOrder(cards),
  insets({ css, keyboard }) {
    document.getElementById("malu-insets").textContent = css;
    html.classList.toggle("keyboard", keyboard);
  },
  result: settleRequest,
  editing: setEditing,
  picking: setPicking,
  close: closePopups,
  back: goBack,
  lead: openViewLink,
  passing: () => send({ t: "passing", boxes: passingBoxes() }),
};

native.onmessage = ({ data }) => {
  const message = JSON.parse(data);
  messageHandlers[message.t](message);
};

// The app's back key returns to the start, unless a script takes malu-back first.
function goBack() {
  if (dispatchEvent(new Event("malu-back", { cancelable: true }))) location.replace("#");
}

const ATTRIBUTE_HOOKS = {
  "data-entity": hookEntity, "data-action": makeOperable, popovertarget: linkPopover, class: trackSettingsElement, id: trackSettingsElement,
};

function hookChanges(records) {
  for (const { type, target, attributeName, addedNodes } of records) {
    if (type === "attributes") {
      ATTRIBUTE_HOOKS[attributeName](target);
      continue;
    }
    for (const node of addedNodes) {
      if (node.nodeType !== Node.ELEMENT_NODE || !node.isConnected) continue;
      if (followed) unfoldInserted(node);
      hookTree(node);
    }
    const select = target.closest("select");
    if (select) resync(select);
  }
  if (ownSettings !== null) reportSettings();
  // An open popup that leaves the page closes without a toggle event.
  if (popupsOpen) reportPopups();
}
const observer = new MutationObserver(hookChanges);
const watchPage = () => observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: Object.keys(ATTRIBUTE_HOOKS) });

// The editor's preview of a card names it in focus: the page shows the card alone, in its view as if the dashboard
// went there, with the rest of the dashboard in the page for what the card draws on, such as icons. A preview on the
// dashboard names what is new in shows instead, and the page opens there with all that is around it.
function openViewOf(module) {
  const shownIn = module?.views?.[0];
  if (shownIn && (module !== focusedModule || location.hash.length <= 1) && !belongsToView(module, requestedView())) {
    history.replaceState(history.state, "", `#${encodeURIComponent(shownIn)}`);
  }
}

// What is new goes to where the first card of a page is, unless its end is in sight, clear of what lies over the page. So it
// does as it grows with what it still loads, until someone touches the page.
function scrollToNew() {
  const section = modules[initial.shows]?.section;
  if (!section || section.hidden) return;
  const board = section.parentElement;
  section.style.scrollMarginTop = `${board.offsetTop + parseFloat(getComputedStyle(board).paddingTop)}px`;
  const growth = new ResizeObserver(() => {
    const { left, width, bottom } = section.getBoundingClientRect();
    if (!section.contains(document.elementFromPoint(left + width / 2, bottom - 1))) section.scrollIntoView({ behavior: "instant" });
  });
  growth.observe(section);
  addEventListener("pointerdown", () => growth.disconnect(), { once: true });
}

function start() {
  html.append(shield);
  parseModules();
  watchPage();
  openViewOf(focusedModule ?? modules[initial.shows]);
  showView();
  for (const { source, fragment } of modules.filter(isPending)) {
    parseTemplate(source)?.ids.forEach(requestEntity);
    for (const element of fragment.querySelectorAll("[data-entity]")) requestEntity(entityOf(element));
  }
  // The page can take the app's messages now, and the app answers with what it holds, the states last.
  send({ t: "hello", ids: requestQueue.splice(0) });
}

// The first look stands still. Whatever comes after it glides into place, also moments after the start, as a card that
// jumps in sight looks broken.
function finishTransitions() {
  for (const animation of document.getAnimations()) {
    if (animation instanceof CSSTransition && (opening || animation.effect?.target !== root)) animation.finish();
  }
}

// Scripts draw what changed by the next frame.
function skipTransitions() {
  finishTransitions();
  requestAnimationFrame(finishTransitions);
}

const isInSight = ({ width, height, top, right, bottom, left }) =>
  width > 0 && height > 0 && bottom > 0 && right > 0 && top < innerHeight && left < innerWidth;

// The picture that shows first at the next start leaves out what is over by then, such as the song that played: whatever tells
// in data-passing until when it holds, with what sticks out of it. In its place comes the color of the card it lies on.
const PASSING_EDGE = 4;
function passingBoxes() {
  return Array.from(document.querySelectorAll("[data-passing]"), (element) => {
    const box = element.getBoundingClientRect();
    const color = isInSight(box) && colorBelow(element);
    if (!color) return null;
    const [left, top, right, bottom] = [box.left - PASSING_EDGE, box.top - PASSING_EDGE, box.right + PASSING_EDGE, box.bottom + PASSING_EDGE];
    return { left, top, right, bottom, color, until: Number(element.dataset.passing) };
  }).filter(Boolean);
}

function colorBelow(element) {
  for (let card = element.parentElement; card; card = card.parentElement) {
    const [alpha, ...color] = colorChannels(getComputedStyle(card).backgroundColor);
    if (alpha >= OPAQUE) return hexColor(color);
  }
  return null;
}

// The page appears with the states the app holds and with the pictures in sight, or a moment later without those.
async function reveal() {
  await firstStates;
  const pictures = Array.from(document.images).filter((picture) => !picture.complete && isInSight(picture.getBoundingClientRect()));
  await withTimeLimit(PICTURE_WAIT, Promise.all(pictures.map((picture) => new Promise((resolve) => {
    picture.addEventListener("load", resolve);
    picture.addEventListener("error", resolve);
  }))));
  html.classList.add("malu-ready");
  scrollToNew();
  skipTransitions();
  ownSettings = hasOwnSettings();
  send({ t: "ready", ...place(), settings: ownSettings });
  reportLook();
  watchLook();
  insertWhenIdle();
}

// What changed while the user was away is as it is once they are back, while the app still opens. Scripts that listen on the
// document draw first.
addEventListener("visibilitychange", () => {
  if (document.hidden) return;
  returnedAt = performance.now();
  skipTransitions();
});

// The modules go in before the page's deferred scripts run, and the page appears once they ran.
document.addEventListener("readystatechange", start, { once: true });
document.addEventListener("DOMContentLoaded", reveal, { once: true });
