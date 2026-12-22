const SLIDER_INTERVAL = 250;
const ERROR_FLAG_TIME = 2500;
const PENDING_LIMIT = 10000;

function controlValue(element) {
  if (element.type === "checkbox") return element.checked;
  if (element.type === "range" || element.type === "number") return Number.isNaN(element.valueAsNumber) ? null : element.valueAsNumber;
  return typeof element.value === "string" ? element.value : undefined;
}

function readParams(element) {
  const source = element.getAttribute("data-params") ?? "";
  if (source.trim() === "") return { params: {} };
  const value = controlValue(element);
  if (value === undefined && source.includes("$value")) return { errorCode: "params_value" };
  try {
    const params = JSON.parse(fillJson(source, /\$value/g, () => String(value), () => JSON.stringify(value)));
    return isRecord(params) ? { params } : { errorCode: "params_object" };
  } catch {
    return { errorCode: "params_json" };
  }
}

function flagError(element, code) {
  element.setAttribute("data-error", code);
  clearTimeout(element.maluErrorTimer);
  element.maluErrorTimer = setTimeout(() => element.removeAttribute("data-error"), ERROR_FLAG_TIME);
}

function reportProblem(element, code, detail, message = "") {
  flagError(element, code);
  send({ t: "problem", code, detail, message });
}

function invokeAction(element, tapped) {
  if (editing) return;
  const action = (element.getAttribute("data-action") ?? "").trim();
  if (!ACTION_ID.test(action)) return reportProblem(element, "action", action);
  const { params, errorCode } = readParams(element);
  if (errorCode) return reportProblem(element, errorCode, action);
  const id = entityOf(element);
  if (id && isMissing(id)) return reportProblem(element, "entity", id);
  const { data, target } = splitTarget(params, id ? { entity_id: id } : null);
  for (const each of targetedIds(data, target)) {
    if (missingIds.has(each)) return reportProblem(element, "entity", each);
    if (currentEntity(each)?.state === "unavailable") return reportProblem(element, "unavailable", each);
  }
  if (tapped) send({ t: "tap" });
  const outcome = runAction(action, data, target);
  showPending(element, outcome);
  outcome.catch((error) => reportProblem(element, error.code, action, failures.get(error).message));
}

async function showPending(element, outcome) {
  element.maluBusy = (element.maluBusy ?? 0) + 1;
  element.setAttribute("data-pending", "");
  await withTimeLimit(PENDING_LIMIT, outcome.catch(() => {}));
  element.maluBusy -= 1;
  if (!element.maluBusy) element.removeAttribute("data-pending");
}

const sliderStates = new WeakMap();

function sendWhileSliding(element) {
  const state = sliderStates.get(element) ?? { sentAt: -Infinity, timer: 0 };
  sliderStates.set(element, state);
  const sendValue = () => {
    clearTimeout(state.timer);
    Object.assign(state, { sentAt: performance.now(), timer: 0, sentValue: element.value });
    invokeAction(element);
  };
  const wait = state.sentAt + SLIDER_INTERVAL - performance.now();
  if (wait <= 0) sendValue();
  else if (!state.timer) state.timer = setTimeout(sendValue, wait);
}

function sendFinalValue(element) {
  const state = sliderStates.get(element);
  sliderStates.delete(element);
  clearTimeout(state?.timer);
  if (state?.sentValue !== element.value) invokeAction(element);
}

// Listeners on the document and below hear a tap first, so that a script can stop it with preventDefault.
addEventListener("click", (event) => {
  if (event.defaultPrevented) return;
  const element = event.target instanceof Element && event.target.closest("[data-action]");
  if (!element || isControl(element)) return;
  if (element instanceof HTMLAnchorElement || element.type === "submit") event.preventDefault();
  invokeAction(element, true);
});
document.addEventListener("keydown", (event) => {
  const element = event.target;
  if (!(element instanceof Element) || !element.hasAttribute("data-action") || isNativelyInteractive(element)) return;
  if (event.key === "Enter" || event.key === " ") {
    event.preventDefault();
    // Shapes of an SVG have no click().
    element.dispatchEvent(new PointerEvent("click", { bubbles: true, cancelable: true, composed: true }));
  }
});
document.addEventListener("input", (event) => {
  const element = event.target;
  if (element instanceof HTMLInputElement && element.type === "range" && element.hasAttribute("data-action")) sendWhileSliding(element);
});
// Someone who pressed Enter in a text field may go on typing; the field stays theirs until they leave it.
const TEXT_INPUT_TYPES = new Set(["text", "search", "email", "tel", "url", "password", "number", "textarea"]);
document.addEventListener("change", (event) => {
  const element = event.target;
  if (!isControl(element) || !element.hasAttribute("data-action")) return;
  if (!TEXT_INPUT_TYPES.has(element.type) || document.activeElement !== element) lockControl(element, ECHO_GRACE);
  if (element.type === "range") sendFinalValue(element);
  else invokeAction(element, element.type === "checkbox" || element.type === "radio");
});
document.addEventListener("submit", (event) => event.preventDefault());
