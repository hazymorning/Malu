let favorites = initial.favorites ?? null;

let idsRead = null;

const isId = (id) => typeof id === "string" && ENTITY_ID.test(id);
const asList = (ids) => (Array.isArray(ids) ? ids : [ids]);

function checkId(id) {
  if (!isId(id)) throw withCode(new TypeError(`Not an entity ID: ${id}`), "entity_id", id);
  requestEntity(id);
  idsRead?.add(id);
  return id;
}

window.ha = Object.freeze({
  state: (id) => currentEntity(checkId(id))?.state,
  attr: (id, name) => currentEntity(checkId(id))?.attributes[name],
  entity: (id) => currentEntity(checkId(id)) ?? null,
  // Whether text is an entity's ID, and whether Home Assistant knows no such entity, other than one it has not told of yet.
  valid: isId,
  missing: (id) => !isId(id) || missingIds.has(checkId(id)),
  active: isActive,
  // malu-live on window says that it changed.
  get live() {
    return live;
  },
  // Runs draw and gives the IDs of the entities it read, so that a script draws again once one of them changes.
  reads(draw) {
    const outer = idsRead;
    const ids = new Set();
    idsRead = ids;
    try {
      draw();
    } finally {
      idsRead = outer;
    }
    return ids;
  },
  address: (text) => (/^https?:$/.test(schemeOf(text)) ? String(text) : ""),
  act: (element) => invokeAction(element, true),
  async call(action, data, target) {
    if (typeof action !== "string" || !ACTION_ID.test(action)) throw withCode(new TypeError(`Not an action: ${action}`), "action", action);
    // The prediction keeps a copy of its own, so that freezing it leaves the script's data alone.
    const own = splitTarget(isRecord(data) ? JSON.parse(JSON.stringify(data)) : {});
    return runAction(action, own.data, target ?? own.target);
  },
  areas: () => requestRead("areas"),
  async history(ids, hours, attribute) {
    const list = asList(ids).map(checkId);
    const past = await requestRead("history", { ids: list, hours, attribute });
    const change = ({ s, lu }) => ({ state: String(s), at: Math.round(lu * 1000) });
    return Object.fromEntries(list.map((id) => [id, (past[id] ?? []).map(change)]));
  },
  async scene(id) {
    if (!checkId(id).startsWith("scene.")) throw withCode(new TypeError(`Not a scene: ${id}`), "entity_id", id);
    return requestRead("scene", { scene: id }, id);
  },
  on(ids, callback) {
    const list = asList(ids).map((id) => (id === "*" ? id : checkId(id)));
    for (const id of list) {
      if (!listeners.has(id)) listeners.set(id, new Set());
      listeners.get(id).add(callback);
    }
    return () => list.forEach((id) => listeners.get(id).delete(callback));
  },
  // Runs a script of a card, or a function of one's own, once the style is there. The style gives it draw, which has what it
  // is given run now and again whenever something changes that this read through ha, an ha that answers a question asked
  // again and again only once in a while, and the card.
  script(run, id) {
    follow();
    (window.maluStyle ??= []).push((style) => style.script(run, id));
  },
  // What such a script looks for in the document: in the card of the module that has the ID first, then on every page, also on
  // one that is not in the document yet.
  page: (id) => finders(id),
  // A word at the top of the page that stays until someone taps it.
  note: (text) => (window.maluStyle ??= []).push((style) => style.note(String(text))),
  startView,
  // The favorites the user chose on the page, as entity IDs in their order, null until then. The app keeps them with the
  // dashboard and its backups.
  favorites: () => favorites && [...favorites],
  setFavorites(ids) {
    favorites = ids.filter(isId);
    send({ t: "favorites", ids: favorites });
  },
  haptic() {
    if (!editing) send({ t: "tap" });
  },
  refuse: (element) => flagError(element, "failed"),
  back: goBack,
});
