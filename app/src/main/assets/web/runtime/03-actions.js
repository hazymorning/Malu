const ACTION_ID = ENTITY_ID;
const OPTIMISTIC_TIMEOUT = 5000;
// A slow device may report its new state seconds after Home Assistant ran the action.
const CONFIRM_WAIT = 6000;

const isRecord = (value) => value !== null && typeof value === "object" && !Array.isArray(value);

// What an action is aimed at, which Home Assistant takes apart from its data: the target its parameters name, else the
// element's own entity. A target that is a text or a list, as notify's actions have one, is data like any other.
function splitTarget(params, ownTarget = null) {
  const { target, ...data } = params;
  if (isRecord(target)) return { data, target };
  return { data: params, target: "entity_id" in params || "target" in params ? null : ownTarget };
}

// The entities an action names in its target or its data, where Home Assistant also takes "all" and "none".
const targetedIds = (data, target) => [target?.entity_id ?? data.entity_id].flat().filter((id) => typeof id === "string");

// Every entity an action names shows its expected state meanwhile, such as all lights off after "all off".
function runAction(action, data, target) {
  const predicted = targetedIds(data, target).filter((id) => ENTITY_ID.test(id)).map((id) => predict(id, action, data)).filter(Boolean);
  return request({ t: "call", action, data, target }, action).then(
    (response) => {
      predicted.forEach((prediction) => prediction.awaitReport());
      return response;
    },
    (error) => {
      predicted.forEach((prediction) => prediction.revert());
      throw error;
    },
  );
}

// The attributes that actions set to their parameter of the same name, if it has this type.
const ATTRIBUTES_SET_BY = {
  set_temperature: { temperature: "number", target_temp_low: "number", target_temp_high: "number" },
  "media_player.volume_set": { volume_level: "number" },
  "media_player.volume_mute": { is_volume_muted: "boolean" },
  "media_player.shuffle_set": { shuffle: "boolean" },
  "media_player.repeat_set": { repeat: "string" },
  "media_player.select_source": { source: "string" },
};

// The state and attributes to expect after an action whose outcome is plain. Others show nothing ahead of Home Assistant.
function expectedOutcome({ state }, action, params) {
  const [domain, service] = action.split(".");
  if ((state === "on" || state === "off") && ["toggle", "turn_on", "turn_off"].includes(service)) {
    // Home Assistant turns a light off when asked for a brightness of 0.
    const dark = service === "turn_on" && (params.brightness === 0 || params.brightness_pct === 0);
    if (dark || service === "turn_off" || (service === "toggle" && state === "on")) return { state: "off" };
    const attributes = { ...params };
    if (typeof params.brightness_pct === "number") attributes.brightness = Math.round(params.brightness_pct * 2.55);
    // A white and a color each have a mode of their own, in which the lamp is from then on.
    if ("color_temp_kelvin" in params) attributes.color_mode = "color_temp";
    else if ("hs_color" in params) attributes.color_mode = "hs";
    return { state: "on", attributes, restore: state === "off" };
  }
  const chosen = { set_hvac_mode: params.hvac_mode, select_option: params.option }[service];
  if (typeof chosen === "string") return { state: chosen };
  if (service === "set_value" && ["input_number", "number"].includes(domain) && typeof params.value === "number") {
    return { state: String(params.value) };
  }
  if (domain === "fan" && service === "set_percentage" && typeof params.percentage === "number") {
    return { state: params.percentage > 0 ? "on" : "off", attributes: { percentage: params.percentage } };
  }
  if (action === "media_player.media_play_pause" && (state === "playing" || state === "paused")) {
    return { state: state === "playing" ? "paused" : "playing" };
  }
  const types = ATTRIBUTES_SET_BY[action] ?? ATTRIBUTES_SET_BY[service] ?? {};
  const attributes = Object.entries(params).filter(([key, value]) => Object.hasOwn(types, key) && typeof value === types[key]);
  return attributes.length ? { state, attributes: Object.fromEntries(attributes) } : null;
}

// Shows the expected state at once and keeps it until Home Assistant reports it. Only a failed action, or a device
// that stays silent too long, ends it early.
function predict(id, action, params) {
  const entity = currentEntity(id);
  const outcome = entity && expectedOutcome(entity, action, params);
  if (!outcome) return null;
  const attributes = { ...entity.attributes };
  // A light that comes back on shows its last brightness and color at once, as the device will.
  if (outcome.restore) for (const [key, value] of Object.entries(lastOnAttributes.get(id) ?? {})) attributes[key] ??= value;
  const expected = Object.fromEntries(Object.entries(outcome.attributes ?? {}).filter(([key]) => key in attributes));
  const predicted = deepFreeze({ ...entity, state: outcome.state, attributes: { ...attributes, ...expected } });
  const prediction = { entity: predicted, expected, timer: 0 };
  const end = () => {
    if (predictions.get(id) !== prediction) return;
    predictions.delete(id);
    publishChanges(new Map([[id, prediction.entity]]));
  };
  const endAfter = (time) => {
    clearTimeout(prediction.timer);
    prediction.timer = setTimeout(end, time);
  };
  endAfter(OPTIMISTIC_TIMEOUT);
  predictions.set(id, prediction);
  publishChanges(new Map([[id, entity]]));
  return {
    awaitReport: () => endAfter(CONFIRM_WAIT),
    revert() {
      clearTimeout(prediction.timer);
      end();
    },
  };
}
