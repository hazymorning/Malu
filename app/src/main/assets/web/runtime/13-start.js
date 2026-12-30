const PICTURE_WAIT = 150;
const RETURN_TIME = 500;
const opening = loadMeta.dataset.opening !== undefined;

let resolveStates;
const firstStates = new Promise((resolve) => (resolveStates = resolve));
let returnedAt = -Infinity;

const messageHandlers = {
  states(message) {
    if (pageMarks.length < 9) pageMark("states");
    applyStates(message);
    if (pageMarks.length < 9) pageMark("states applied");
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
  close: closePopups,
  back: goBack,
  lead: openViewLink,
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
    for (const node of addedNodes) if (node.nodeType === Node.ELEMENT_NODE && node.isConnected) hookTree(node);
    const select = target.closest("select");
    if (select) resync(select);
  }
  if (ownSettings !== null) reportSettings();
  // An open popup that leaves the page closes without a toggle event.
  if (popupsOpen) reportPopups();
}
const observer = new MutationObserver(hookChanges);

// The editor's preview of a card names it in focus: the page shows the card alone, in its view as if the dashboard
// went there, with the rest of the dashboard in the page for what the card draws on, such as icons.
function openFocusView() {
  const shownIn = focusedModule?.views?.[0];
  if (shownIn && shownIn !== startView() && location.hash.length <= 1) {
    history.replaceState(history.state, "", `#${encodeURIComponent(shownIn)}`);
  }
}

function start() {
  pageMark("interactive");
  html.append(shield);
  parseModules();
  observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: Object.keys(ATTRIBUTE_HOOKS) });
  openFocusView();
  showView();
  for (const { source, fragment } of modules.filter(isPending)) {
    parseTemplate(source)?.ids.forEach(requestEntity);
    for (const element of fragment.querySelectorAll("[data-entity]")) requestEntity(entityOf(element));
  }
  pageMark("hello");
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

// The page appears with the states the app holds and with the pictures in sight, or a moment later without those.
async function reveal() {
  pageMark("scripts done");
  await firstStates;
  const pictures = Array.from(document.images).filter((picture) => !picture.complete && isInSight(picture.getBoundingClientRect()));
  await withTimeLimit(PICTURE_WAIT, Promise.all(pictures.map((picture) => new Promise((resolve) => {
    picture.addEventListener("load", resolve);
    picture.addEventListener("error", resolve);
  }))));
  pageMark("pictures");
  html.classList.add("malu-ready");
  skipTransitions();
  ownSettings = hasOwnSettings();
  send({ t: "ready", away: isAway(), settings: ownSettings });
  pageMark("ready");
  send({ t: "marks", marks: pageMarks, resources: performance.getEntriesByType("resource").map((r) => [r.name.slice(-24), Math.round(r.startTime), Math.round(r.responseEnd)]), nav: performance.getEntriesByType("navigation").map((n) => [n.responseStart, n.responseEnd, n.domInteractive, n.domContentLoadedEventEnd].map(Math.round))[0] });
  requestAnimationFrame(() => requestAnimationFrame(() => { pageMark("second frame"); send({ t: "marks", marks: pageMarks.slice(-1) }); }));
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
