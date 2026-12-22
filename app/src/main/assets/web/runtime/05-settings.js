// An element with the ID or class malu-settings opens the app's settings; while the page has one, also in a module
// still to come, the app shows no settings button of its own.
const SETTINGS_SELECTOR = "#malu-settings, .malu-settings";
const settingsElements = new Set();
let ownSettings = null;

function trackSettingsElement(element) {
  if (element.matches(SETTINGS_SELECTOR)) settingsElements.add(element);
}

function hasOwnSettings() {
  for (const element of settingsElements) if (!element.isConnected || !element.matches(SETTINGS_SELECTOR)) settingsElements.delete(element);
  return settingsElements.size > 0 || modules.some((module) => isPending(module) && module.fragment.querySelector(SETTINGS_SELECTOR));
}

function reportSettings() {
  const own = hasOwnSettings();
  if (own === ownSettings) return;
  ownSettings = own;
  send({ t: "settings", own });
}

document.addEventListener("click", (event) => {
  const trigger = event.target instanceof Element && event.target.closest(SETTINGS_SELECTOR);
  if (!trigger) return;
  event.preventDefault();
  if (!editing) send({ t: "settings", open: true });
}, true);
