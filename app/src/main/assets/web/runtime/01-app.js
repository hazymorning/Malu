const pageMarks = [["origin", performance.timeOrigin]];
const pageMark = (what) => pageMarks.push([what, Math.round(performance.now())]);
pageMark("runtime");
const html = document.documentElement;
const native = window.maluNative;
const loadMeta = document.querySelector('meta[name="malu-load"]');
const loadNumber = Number(loadMeta.content);
const send = (message) => native.postMessage(JSON.stringify({ ...message, load: loadNumber }));

const withTimeLimit = (time, work) => Promise.race([work, new Promise((resolve) => setTimeout(resolve, time))]);

// A preview reads what the dashboard keeps on the phone, such as favorites, but what it changes there ends with it.
if (loadMeta.dataset.preview !== undefined) {
  Object.assign(sessionStorage, localStorage);
  Object.defineProperty(window, "localStorage", { value: sessionStorage });
}

const initial = JSON.parse(document.getElementById("malu-boot").textContent);

// A failed request carries the app's code; one that a script leaves unhandled reaches the app as a problem.
const failures = new WeakMap();
const pendingCalls = new Map();
let callId = 0;

function withCode(error, code, detail, message = "") {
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

function settleRequest(message) {
  const pending = pendingCalls.get(message.id);
  if (!pending) return;
  pendingCalls.delete(message.id);
  if (message.ok) pending.resolve(message.response ?? null);
  else pending.reject(withCode(new Error(`${pending.detail}: ${message.error}`), message.code, pending.detail, message.error));
}

const requestRead = (what, details, detail = what) => request({ t: "read", what, ...details }, detail);

addEventListener("error", ({ error, message, filename, lineno }) => {
  const failure = failures.get(error);
  if (failure) send({ t: "problem", ...failure });
  else send({ t: "error", source: filename, line: lineno, message: String(error?.message ?? error ?? message) });
});
addEventListener("unhandledrejection", (event) => reportError(event.reason));
