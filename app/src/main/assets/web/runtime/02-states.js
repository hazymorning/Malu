// Home Assistant's entity ID format. One invalid ID would make it refuse the whole subscription.
const ENTITY_ID = /^(?!.+__)(?!_)[\da-z_]+(?<!_)\.(?!_)[\da-z_]+(?<!_)$/;
// The states that count as on, in any case, marked by data-active on each element of their entity unless the entity
// holds a choice or text, whose words are no on-state; a checkbox is checked unless its entity's state counts as off.
const ACTIVE = new Set(["on", "playing", "heat", "cool", "heat_cool", "auto", "dry", "fan_only", "cleaning", "returning",
  "home", "open", "run"]);
const INACTIVE = new Set(["off", "closed", "locked", "idle", "standby", "paused", "docked", "not_home",
  "disarmed", "unavailable", "unknown", "false", "0", ""]);
const CHOICE = /^(?:input_)?(?:select|text)\./;
const isActive = (state) => ACTIVE.has(String(state).toLowerCase());

const entities = new Map();
const missingIds = new Set(initial.missing);
// What an action is expected to bring, which the page shows until Home Assistant reports it.
const predictions = new Map();
// The attributes a device had when it was last on, which it returns to when switched on again.
const lastOnAttributes = new Map();
const currentEntity = (id) => (predictions.has(id) ? predictions.get(id).entity : entities.get(id));
const isMissing = (id) => !ENTITY_ID.test(id) || missingIds.has(id);

for (const [id, entity] of Object.entries(initial.states)) storeEntity(id, entity);

function storeEntity(id, reported) {
  const entity = deepFreeze(reported);
  entities.set(id, entity);
  if (entity.state === "on") lastOnAttributes.set(id, entity.attributes);
  return entity;
}

// Scripts read the runtime's own entities, so that none can change what another one reads.
function deepFreeze(value) {
  if (value !== null && typeof value === "object" && !Object.isFrozen(value)) {
    Object.freeze(value);
    for (const inner of Object.values(value)) deepFreeze(inner);
  }
  return value;
}

const requestedIds = new Set();
const requestQueue = [];

function requestEntity(id) {
  if (requestedIds.has(id) || !ENTITY_ID.test(id)) return;
  requestedIds.add(id);
  if (requestQueue.push(id) === 1) queueMicrotask(() => requestQueue.length && send({ t: "need", ids: requestQueue.splice(0) }));
}

// Whether the states are those of now: false until Home Assistant has answered, and while it is out of reach.
let live = false;

function applyStates(message) {
  const wasLive = live;
  live = message.live ?? live;
  const previousEntities = new Map();
  for (const [id, reported] of Object.entries(message.changed ?? {})) {
    previousEntities.set(id, entities.get(id));
    const entity = storeEntity(id, reported);
    const prediction = predictions.get(id);
    if (prediction && isConfirmed(prediction, entity)) {
      clearTimeout(prediction.timer);
      predictions.delete(id);
    }
  }
  for (const id of message.removed ?? []) {
    previousEntities.set(id, entities.get(id));
    entities.delete(id);
  }
  if (message.missing) {
    const nowMissing = new Set(message.missing);
    for (const id of [...missingIds, ...nowMissing]) {
      if (missingIds.has(id) !== nowMissing.has(id) && !previousEntities.has(id)) previousEntities.set(id, null);
    }
    missingIds.clear();
    for (const id of nowMissing) missingIds.add(id);
  }
  publishChanges(previousEntities);
  if (live !== wasLive) dispatchEvent(new Event("malu-live"));
}

// A report that still carries the value from before an action, such as the target one step below, confirms nothing.
function isConfirmed(prediction, entity) {
  const expected = prediction.entity.state;
  const numeric = [expected, entity.state].every((state) => state !== "" && !Number.isNaN(Number(state)));
  if (numeric ? !roughlyEqual("state", Number(expected), Number(entity.state)) : expected !== entity.state) return false;
  return Object.entries(prediction.expected).every(([key, value]) => roughlyEqual(key, value, entity.attributes[key]));
}

// Devices round what they are sent: a brightness to whole steps of 255, a color temperature to whole mireds. Any other
// number comes back as it was sent, but for the last digits of a float. A lamp shows a color in whichever mode it has for it.
function roughlyEqual(key, expected, actual) {
  if (key === "color_mode") return (expected === "color_temp") === (actual === "color_temp");
  if (Array.isArray(expected) && Array.isArray(actual) && expected.length === actual.length) {
    return expected.every((value, index) => roughlyEqual(key, value, actual[index]));
  }
  if (typeof expected !== "number" || typeof actual !== "number") return asText(actual) === asText(expected);
  const rounding = key === "brightness" ? 1 : key === "color_temp_kelvin" ? (expected * actual) / 1e6 : Math.abs(expected) * 1e-6;
  return Math.abs(actual - expected) <= rounding;
}

const listeners = new Map();

// A callback that fails at each entity says so once: the app drops what comes after too much, taps included.
function publishChanges(previousEntities) {
  tellAwaited(previousEntities.keys());
  refreshElements(previousEntities);
  const failed = new Set();
  for (const [id, previous] of previousEntities) {
    const entity = currentEntity(id) ?? null;
    for (const key of [id, "*"]) {
      for (const callback of listeners.get(key) ?? []) {
        try {
          callback(entity, previous ?? null, id);
        } catch (error) {
          if (!failed.has(callback)) reportError(error);
          failed.add(callback);
        }
      }
    }
  }
}
