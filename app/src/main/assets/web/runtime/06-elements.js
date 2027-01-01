const ECHO_GRACE = 1500;

// Hooks hold for every element, the scripts' own too: data-entity shows its entity's state, data-action acts on a tap,
// popovertarget opens the popup of its own module.
const HOOKED_ELEMENTS = `[data-entity], [data-action], [popovertarget], ${SETTINGS_SELECTOR}`;
const entityOf = (element) => (element.getAttribute("data-entity") ?? "").trim();

function hookElement(element) {
  if (element.hasAttribute("data-entity")) hookEntity(element);
  if (element.hasAttribute("data-action")) makeOperable(element);
  if (element.hasAttribute("popovertarget")) linkPopover(element);
  trackSettingsElement(element);
}

function hookTree(top) {
  hookElement(top);
  for (const element of top.querySelectorAll(HOOKED_ELEMENTS)) hookElement(element);
}

function hookEntity(element) {
  const id = entityOf(element);
  if (id) {
    requestEntity(id);
    showState(element, id);
  } else {
    element.removeAttribute("data-state");
    element.removeAttribute("data-active");
  }
}

function refreshElements(entities) {
  for (const id of entities.keys()) for (const binding of bindingsByEntity.get(id) ?? []) updateBinding(binding);
  for (const element of document.querySelectorAll("[data-entity]")) {
    const id = entityOf(element);
    if (entities.has(id)) showState(element, id);
  }
}

function showState(element, id) {
  const entity = currentEntity(id);
  const state = entity ? entity.state : isMissing(id) ? "missing" : null;
  if (state === null) element.removeAttribute("data-state");
  else if (element.getAttribute("data-state") !== state) element.setAttribute("data-state", state);
  element.toggleAttribute("data-active", isActive(state) && !CHOICE.test(id));
  if (entity) syncFromState(element, entity.state);
  markPressed(element, state);
}

// A toggle says whether it is on; one with data-match says itself whether its match holds.
function markPressed(element, state) {
  if (isControl(element) || element.hasAttribute("data-match") || !/\.toggle$/.test(element.getAttribute("data-action"))) return;
  if (state === "on" || state === "off") element.setAttribute("aria-pressed", String(state === "on"));
  else element.removeAttribute("aria-pressed");
}

function makeOperable(element) {
  if (isNativelyInteractive(element)) return;
  if (!element.hasAttribute("role")) element.setAttribute("role", "button");
  if (!element.hasAttribute("tabindex")) element.setAttribute("tabindex", "0");
}

const isNativelyInteractive = (element) => element.matches("button, input, select, textarea, a[href], summary");

function isControl(element) {
  if (element instanceof HTMLInputElement) return !["button", "submit", "reset", "image", "hidden"].includes(element.type);
  return element instanceof HTMLSelectElement || element instanceof HTMLTextAreaElement;
}

// What someone enters is the state of these alone. That of any other entity, such as a list, is no text to type over.
const ENTERED = /^(?:(?:input_)?(?:datetime|number|select|text)|date|time)\./;

function syncFromState(element, state) {
  if (!isControl(element)) return;
  if (TEXT_INPUT_TYPES.has(element.type) && element.hasAttribute("data-action") && !ENTERED.test(entityOf(element))) return;
  const property = element.type === "checkbox" || element.type === "radio" ? "checked" : "value";
  if (bindingsOf(element).some((binding) => binding.name === property)) return;
  if (element.type === "checkbox") syncControl(element, property, !INACTIVE.has(String(state).toLowerCase()));
  else syncControl(element, property, element.type === "radio" ? element.value === state : state);
}

const LIMIT_ATTRIBUTES = new Set(["min", "max", "step"]);

function resync(element) {
  const valueBinding = bindingsOf(element).find((binding) => binding.name === "value");
  if (valueBinding) syncControl(element, "value", valueBinding.rendered);
  const entity = currentEntity(entityOf(element));
  if (entity) syncFromState(element, entity.state);
}

// A control shows the state, but never while someone is using it.
const locks = new WeakMap();

function syncControl(element, property, value) {
  if (!isControl(element)) return;
  if (isLocked(element)) {
    element.maluDeferred = true;
    return;
  }
  const noNumber = element.type === "range" && (value === "" || Number.isNaN(Number(value)));
  const shown = noNumber ? element.min || "0" : value;
  if (element[property] !== shown) element[property] = shown;
}

const isLocked = (element) => locks.get(element) > performance.now();

function lockControl(element, duration) {
  const lockedUntil = performance.now() + duration;
  const current = locks.get(element);
  if (current !== Infinity && current > lockedUntil) return;
  locks.set(element, lockedUntil);
  if (duration !== Infinity) setTimeout(() => unlockControl(element), duration + 20);
}

function unlockControl(element) {
  if (isLocked(element)) return;
  locks.delete(element);
  if (!element.maluDeferred) return;
  element.maluDeferred = false;
  for (const node of [element, ...element.childNodes]) bindingsOf(node).forEach(updateBinding);
  const id = entityOf(element);
  if (id) showState(element, id);
}

let pressedControl = null;
document.addEventListener("pointerdown", (event) => {
  const control = event.target instanceof Element && event.target.closest("input, select, textarea");
  if (control && isControl(control)) {
    pressedControl = control;
    lockControl(control, Infinity);
  }
}, true);
const releasePressedControl = () => {
  if (!pressedControl) return;
  const control = pressedControl;
  pressedControl = null;
  if (document.activeElement === control && control.type !== "range" && control.type !== "checkbox") return;
  lockControl(control, ECHO_GRACE);
};
document.addEventListener("pointerup", releasePressedControl, true);
document.addEventListener("pointercancel", releasePressedControl, true);
document.addEventListener("focusin", (event) => {
  if (isControl(event.target)) lockControl(event.target, Infinity);
});
document.addEventListener("focusout", (event) => {
  if (isControl(event.target) && event.target !== pressedControl) lockControl(event.target, ECHO_GRACE);
});
