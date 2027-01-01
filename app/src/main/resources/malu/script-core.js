// Malu script: core. What the other parts build on: words and numbers, pictures, the drawing of values, and the markup of tiles.
(() => {
  const html = document.documentElement;
  const all = (selector, root = document) => [...root.querySelectorAll(selector)];
  const editing = () => html.classList.contains("malu-editing");
  const { back: goBack, refuse, valid } = ha;
  const exists = (id) => valid(id) && ha.state(id) !== undefined;
  const domainOf = (id) => String(id).split(".")[0];
  const friendly = (id) => (valid(id) && ha.attr(id, "friendly_name")) || id;
  const listOf = (text) => String(text ?? "").split(/\s+/).filter(valid);
  const GONE = new Set(["unavailable", "unknown"]);
  // Text changes within its node: a new node in its place has the engine look up the style of everything around it again.
  const setText = (element, text) => {
    if (!element || element.textContent === text) return;
    const own = element.firstChild;
    if (text && own === element.lastChild && own?.nodeType === Node.TEXT_NODE) own.data = text;
    else element.textContent = text;
  };
  const set = (element, name, value) => {
    if (value === null) element.removeAttribute(name);
    else if (element.getAttribute(name) !== value) element.setAttribute(name, value);
  };
  // Markup goes into an element only when it is another than the last; tells whether it did.
  const filled = new WeakMap();
  const fill = (element, markup) => {
    if (filled.get(element) === markup) return false;
    filled.set(element, markup);
    element.innerHTML = markup;
    return true;
  };
  const made = (markup) => {
    const template = document.createElement("template");
    template.innerHTML = markup;
    return template.content.firstElementChild;
  };
  const esc = (text) => String(text ?? "").replace(/\0/g, "\ufffd").replace(/[&<>"']/g, (char) => `&#${char.charCodeAt(0)};`);
  const svg = (name, extra = "") => `<svg class="icon${extra ? ` ${extra}` : ""}"><use href="#${esc(name)}"/></svg>`;
  const lessMotion = matchMedia("(prefers-reduced-motion: reduce)");
  const still = () => editing() || lessMotion.matches;
  // What only a script can move goes as the stylesheet's --time-move and --ease-enter have everything else go.
  const MOVE = { duration: 300, easing: "cubic-bezier(.2, 0, 0, 1)" };
  const readJSON = (storage, key, check) => {
    try {
      const value = JSON.parse(storage.getItem(key));
      return check(value) ? value : null;
    } catch {
      return null;
    }
  };
  // With gesture navigation a finger put down at a side edge means back: no gesture starts there.
  const atEdge = (event) => {
    const style = getComputedStyle(html);
    const edge = (side) => parseFloat(style.getPropertyValue(`--malu-edge-${side}`)) || 0;
    return event.clientX < edge("left") || event.clientX > innerWidth - edge("right");
  };

  // A failed read waits 30 seconds, then 5 and 15 minutes; the first full pass after its wait tries it again.
  const WAITS = [3e4, 3e5, 9e5];
  const failures = new Map();
  const failed = (key) => {
    const tries = (failures.get(key)?.tries ?? 0) + 1;
    failures.set(key, { tries, until: Date.now() + WAITS[Math.min(tries, WAITS.length) - 1] });
  };
  const waiting = (key) => failures.get(key)?.until > Date.now();
  const recovered = (key) => failures.delete(key);

  const HOUR = 36e5;
  // Has the element drawn right now drawn again.
  let asker = null;
  // Answers of Home Assistant beyond the states, such as the past of an entity. The function that answers returns gives the
  // last answer to a question at once, to everything that shows it, and asks again once that is older than fresh, where may
  // allows it. What draw drew without an answer, or with the one before, is drawn again once it comes, and nothing else.
  // Without an answer it gives undefined, or null while it waits after a failure. With kept the phone keeps the answers,
  // under the same name, for the next start; kept gives what of one may still show.
  function answers(name, ask, { fresh = HOUR, kept = null } = {}) {
    const known = new Map();
    const asked = new Map();
    for (const [question, { answer, until } = {}] of Object.entries((kept && readJSON(localStorage, name, (value) => value instanceof Object)) ?? {})) {
      const usable = kept(answer);
      if (usable !== undefined) known.set(question, { answer: usable, until });
    }
    return (question, may = true) => {
      const { answer, until = 0 } = known.get(question) ?? {};
      const key = `${name} ${question}`;
      if (may && until <= Date.now() && !asked.has(question) && !waiting(key)) {
        asked.set(question, new Set());
        ask(question).then((next) => {
          recovered(key);
          known.set(question, { answer: next, until: Date.now() + fresh });
          if (kept) localStorage.setItem(name, JSON.stringify(Object.fromEntries(known)));
        }, () => failed(key)).finally(() => {
          const askers = asked.get(question);
          asked.delete(question);
          askers.forEach((drawAgain) => drawAgain());
        });
      }
      if (asker) asked.get(question)?.add(asker);
      return answer ?? (waiting(key) ? null : undefined);
    };
  }

  // Home Assistant's own pictures load from its server; any other picture on the web comes through the app.
  const throughApp = (url) => {
    let target;
    try {
      target = new URL(url.trim(), location.href);
    } catch {
      return null;
    }
    if (target.origin === location.origin) {
      const path = `${target.pathname}${target.search}`;
      return path.startsWith("//") || /[{}]/.test(path) ? null : path;
    }
    return /^https?:$/.test(target.protocol) ? `/_malu/image?url=${encodeURIComponent(target.href)}` : null;
  };
  const onServer = (picture) => typeof picture === "string" && /^\/(?![/\\]|_malu\/)[^\s"'\\{}%?]*(\?[^\s"'\\{}]*)?$/.test(picture)
    && throughApp(picture) === picture;
  // A picture goes by its address without the token, which changes whenever Home Assistant starts. One that failed waits
  // whatever its next address is, so the count of a camera's pictures is no part of its name either.
  const without = (source, part) => source.replace(new RegExp(`([?&])${part}=[^&#]*(&?)`), (_, before, after) => after && before);
  const pictureName = (source) => without(without(source, "token"), "t");
  const pictureSource = (picture) => {
    const source = picture ? throughApp(String(picture)) : null;
    return source && !waiting(pictureName(source)) ? source : null;
  };

  const ready = () => html.classList.contains("malu-ready");
  const fadeIn = (element) => {
    if (ready() && !still()) element.animate([{ opacity: 0 }, { opacity: 1 }], MOVE);
  };
  const isCover = (image) => Boolean(image.closest(".cover, .thumb, .art"));

  // Every picture comes the same way. The one that is there stays until the next has loaded, for HOLD at most, and what
  // belongs to that one, such as its title, is said in the same moment. One that comes where none is fades in if it takes
  // longer than SWIFT. The same picture under another token is left alone, a camera's next one takes the place of its last.
  const HOLD = 500;
  const SWIFT = 100;
  const pictures = new WeakMap();
  const isThere = (image) => image.hasAttribute("src") && !image.classList.contains("coming");
  function setPicture(image, picture, say = () => {}) {
    if (!image) return say();
    const source = pictureSource(picture);
    const name = source && pictureName(source);
    const address = source && without(source, "token");
    const before = pictures.get(image) ?? { name: image.hasAttribute("src") ? "" : null };
    if (before.name === name) {
      if (source && before.address !== address) image.src = source;
      before.address = address;
      if (before.timer) before.say = say;
      else say();
      return;
    }
    clearTimeout(before.timer);
    const next = { name, address, say, timer: null, since: performance.now() };
    pictures.set(image, next);
    if (!source || !isThere(image) || !ready()) {
      place(image, source);
      return say();
    }
    const arrive = (arrived) => {
      if (!next.timer || pictures.get(image) !== next) return;
      clearTimeout(next.timer);
      next.timer = null;
      place(image, arrived);
      next.say();
    };
    next.timer = setTimeout(arrive, HOLD, source);
    const loader = new Image();
    loader.src = source;
    loader.decode().then(() => {
      if (!isCover(image) || !standsIn(loader, name)) return arrive(source);
      arrive(null);
      redraw();
    }, () => arrive(source));
  }
  // A cover fades out over the one that takes its place.
  function place(image, source) {
    if (isThere(image) && isCover(image) && ready() && !still()) {
      const old = image.cloneNode();
      image.after(old);
      old.animate([{ opacity: 1 }, { opacity: 0 }], { ...MOVE, fill: "forwards" }).finished.finally(() => old.remove());
    }
    // Drawn with all around it, never a frame later.
    image.decoding = "sync";
    if (source) image.src = source;
    else image.removeAttribute("src");
    image.classList.toggle("coming", Boolean(source) && !image.complete);
  }

  // A picture drawn eight by eight, once for each address, or null where the page may not read it.
  const sampled = new Map();
  let sampler = null;
  const samples = (image, name = pictures.get(image)?.name) => {
    if (sampled.has(name)) return sampled.get(name);
    sampler ??= Object.assign(document.createElement("canvas"), { width: 8, height: 8 }).getContext("2d", { willReadFrequently: true });
    try {
      sampler.clearRect(0, 0, 8, 8);
      sampler.drawImage(image, 0, 0, 8, 8);
      sampled.set(name, sampler.getImageData(0, 0, 8, 8).data);
    } catch {
      sampled.set(name, null);
    }
    return sampled.get(name);
  };
  const flat = (image, name) => {
    const data = samples(image, name);
    return Boolean(data) && [0, 1, 2, 3].every((channel) => {
      const values = data.filter((_, i) => i % 4 === channel);
      return Math.max(...values) - Math.min(...values) <= 4;
    });
  };
  // Covers load only from Home Assistant, never from an address a player names itself. A picture that stands in where a
  // title has no cover counts as none, and its icon shows in its place. STAND_INS tells them, by a pattern of the address or
  // by a function that looks at the picture once it has loaded: one flat color, such as the black frame a TV sends for an
  // app, and the logo that WiiM players send, known by its key in Home Assistant and any other release of it by its size.
  const STAND_INS = [flat, /[?&]cache=87e43ad50dd158ae(?:&|$)/, (image) => image.naturalWidth === 256 && image.naturalHeight === 257];
  const judged = new Map();
  const standsIn = (image, name) => {
    if (!judged.has(name)) judged.set(name, STAND_INS.some((stand) => typeof stand === "function" && stand(image, name)));
    return judged.get(name);
  };
  const cover = (a) => [a.entity_picture_local, a.entity_picture]
    .find((picture) => onServer(picture) && !judged.get(pictureName(picture)) && !STAND_INS.some((stand) => stand.test?.(picture)));
  document.addEventListener("load", ({ target: image }) => {
    const { name, since } = pictures.get(image) ?? {};
    if (!name) return;
    recovered(name);
    if (isCover(image) && standsIn(image, name)) {
      place(image, null);
      redraw();
    } else if (image.classList.contains("coming")) {
      image.classList.remove("coming");
      if (performance.now() - since > SWIFT) fadeIn(image);
    }
  }, true);
  // Pictures that others put into the page stay theirs. Until Home Assistant answers, one that the phone lacks has not failed.
  document.addEventListener("error", ({ target: image }) => {
    const name = pictures.get(image)?.name;
    if (!name) return;
    if (ha.live !== false) failed(name);
    pictures.delete(image);
    place(image, null);
  }, true);

  // The page speaks German or English; its numbers and dates go by its own locale, such as en-GB. Each part adds its words.
  const LANG = /^de(-|$)/i.test(html.lang) ? "de" : "en";
  const LOCALE = html.lang && html.lang.toLowerCase().startsWith(LANG) ? html.lang : LANG;
  const T = {};
  const texts = (words) => Object.assign(T, words[LANG]);
  texts({
    de: {
      words: {
        on: "An", off: "Aus", playing: "Läuft", paused: "Pausiert", idle: "Bereit", standby: "Bereit", buffering: "Lädt",
        heat: "Heizen", cool: "Kühlen", heat_cool: "Heizen und Kühlen", dry: "Entfeuchten", fan_only: "Lüften",
        heating: "Heizt", preheating: "Heizt vor", cooling: "Kühlt", drying: "Entfeuchtet", fan: "Lüftet", defrosting: "Taut ab",
        auto: "Automatik", docked: "In der Station", cleaning: "Saugt", returning: "Fährt zurück", open: "Offen",
        closed: "Geschlossen", opening: "Wird geöffnet", closing: "Wird geschlossen", locked: "Verriegelt", unlocked: "Entriegelt",
        locking: "Wird verriegelt", unlocking: "Wird entriegelt", jammed: "Klemmt", error: "Fehler", home: "Zu Hause",
        not_home: "Unterwegs", active: "Läuft", unavailable: "Offline", unknown: "Unbekannt", sunny: "Sonnig",
        "clear-night": "Klar", partlycloudy: "Teils bewölkt", cloudy: "Bewölkt", rainy: "Regen", pouring: "Starkregen",
        snowy: "Schnee", "snowy-rainy": "Schneeregen", fog: "Nebel", hail: "Hagel", lightning: "Gewitter",
        "lightning-rainy": "Gewitter", windy: "Windig", "windy-variant": "Windig", exceptional: "Außergewöhnlich",
        inactive: "Aus", ready: "Bereit", delayedstart: "Startet später", run: "Läuft", pause: "Pausiert",
        actionrequired: "Bitte nachsehen", finished: "Fertig", aborting: "Wird abgebrochen", charging: "Lädt",
        backed_up: "Gesichert", pending: "Ausstehend", backing_up: "Wird gesichert",
      },
      presets: {
        none: "Keins", eco: "Eco", away: "Abwesend", boost: "Boost", comfort: "Komfort", home: "Zu Hause", sleep: "Schlafen",
        activity: "Aktiv", manual: "Manuell", schedule: "Zeitplan", normal: "Normal", natural: "Natürlich", smart: "Smart",
        breeze: "Brise", quiet: "Leise", silent: "Leise", balanced: "Ausgewogen", standard: "Standard", strong: "Stark",
        max_plus: "Max+", gentle: "Sanft", custom: "Individuell",
      },
      today: "Heute", tomorrow: "Morgen", yesterday: "gestern", minutesAgo: (n) => `vor ${n} Min.`,
      hoursAgo: (n) => `vor ${n} Std.`, daysAgo: (n) => `vor ${n} Tagen`, minutesLeft: (n) => `noch ${n} Min.`,
      hoursLeft: (hours, minutes) => `noch ${hours}:${minutes} Std.`, lasts: (length) => `seit ${length}`,
      minutes: (n) => `${n} Min.`, hours: (n) => `${n} Std.`, days: (n) => `${n} Tage`, sinceThen: (when) => `seit ${when}`,
      forDays: (n) => `seit ${n} Tagen`,
      almostDone: "Gleich fertig", last: (when) => `Zuletzt ${when}`, never: "Noch nie", since: (stamp) => `Seit ${stamp}`,
      target: (degrees) => `Ziel ${degrees}`, towards: (doing, degrees) => `${doing} auf ${degrees}`,
      opened: { window: "Fenster offen", door: "Tür offen", garage_door: "Tor offen", opening: "Kontakt offen" },
      stands: (name) => `${name} offen`,
      binary: {
        detection: ["Erkannt", "Nichts erkannt"], connectivity: ["Verbunden", "Getrennt"], plug: ["Eingesteckt", "Ausgesteckt"],
        lock: ["Entriegelt", "Verriegelt"], battery: ["Schwach", "Normal"], battery_charging: ["Lädt", "Lädt nicht"],
        moisture: ["Nass", "Trocken"], cold: ["Kalt", "Normal"], heat: ["Heiß", "Normal"], light: ["Hell", "Dunkel"],
        moving: ["Bewegt sich", "Bewegt sich nicht"], running: ["Läuft", "Läuft nicht"], safety: ["Unsicher", "Sicher"], problem: ["Problem", "OK"],
      },
      noEvents: "Keine Termine", muted: "Stumm", count: (n) => `${n} aktiv`, allOff: "Alles aus",
      lampsOn: (n) => (n > 1 ? `${n} Lampen an` : "Licht an"), inRooms: (says, n) => `${says} · ${n} Räume`,
      musicOn: "Musik läuft", tvOn: "Fernseher an",
      deviceOn: (name) => `${name} an`, devicesOn: (n) => `${n} ${n > 1 ? "Geräte" : "Gerät"} an`, presentAre: (who) => `${who} zu Hause`,
      countLabel: (label, n) => `${label}, ${n} aktiv`, history: "Verlauf", run: "Ausführen", power: "Ein/Aus",
      classes: {
        temperature: "Temperatur", humidity: "Luftfeuchte", power: "Leistung", energy: "Energie", battery: "Akku",
        illuminance: "Helligkeit", pressure: "Luftdruck", carbon_dioxide: "CO₂", pm25: "Feinstaub", voltage: "Spannung",
        current: "Stromstärke", moisture: "Feuchtigkeit", speed: "Geschwindigkeit",
      },
      onWord: "an", alwaysOff: "Durchgehend aus", pause: "Pause", dock: "Zur Station", turnOn: "Einschalten", turnOff: "Ausschalten",
      now: "Jetzt", start: "Starten", cancel: "Abbrechen", showMore: "Mehr anzeigen", showLess: "Weniger anzeigen",
      open: "Öffnen", close: "Schließen", lock: "Verriegeln", unlock: "Entriegeln",
      range: (low, high) => `${low} bis ${high}`, openItems: (n) => `${n} offen`, allDone: "Alles erledigt",
    },
    en: {
      words: {
        on: "On", off: "Off", playing: "Playing", paused: "Paused", idle: "Idle", standby: "Standby", buffering: "Buffering",
        heat: "Heat", cool: "Cool", heat_cool: "Heat and cool", dry: "Dry", fan_only: "Fan", auto: "Auto", docked: "Docked",
        heating: "Heating", preheating: "Preheating", cooling: "Cooling", drying: "Drying", fan: "Fan", defrosting: "Defrosting",
        cleaning: "Cleaning", returning: "Returning", open: "Open", closed: "Closed", opening: "Opening", closing: "Closing",
        locked: "Locked", unlocked: "Unlocked", locking: "Locking", unlocking: "Unlocking", jammed: "Jammed", error: "Error",
        home: "Home", not_home: "Away", active: "Running", unavailable: "Offline", unknown: "Unknown", sunny: "Sunny",
        "clear-night": "Clear", partlycloudy: "Partly cloudy", cloudy: "Cloudy", rainy: "Rain", pouring: "Heavy rain",
        snowy: "Snow", "snowy-rainy": "Sleet", fog: "Fog", hail: "Hail", lightning: "Thunderstorm",
        "lightning-rainy": "Thunderstorm", windy: "Windy", "windy-variant": "Windy", exceptional: "Unusual",
        inactive: "Off", ready: "Ready", delayedstart: "Delayed start", run: "Running", pause: "Paused",
        actionrequired: "Action required", finished: "Finished", aborting: "Aborting", charging: "Charging",
        backed_up: "Backed up", pending: "Pending", backing_up: "Backing up",
      },
      presets: {
        none: "None", eco: "Eco", away: "Away", boost: "Boost", comfort: "Comfort", home: "Home", sleep: "Sleep",
        activity: "Activity", manual: "Manual", schedule: "Schedule", normal: "Normal", natural: "Natural", smart: "Smart",
        breeze: "Breeze", quiet: "Quiet", silent: "Silent", balanced: "Balanced", standard: "Standard", strong: "Strong",
        max_plus: "Max+", gentle: "Gentle", custom: "Custom",
      },
      today: "Today", tomorrow: "Tomorrow", yesterday: "yesterday", minutesAgo: (n) => `${n} min ago`,
      hoursAgo: (n) => `${n} h ago`, daysAgo: (n) => `${n} days ago`, minutesLeft: (n) => `${n} min left`,
      hoursLeft: (hours, minutes) => `${hours}:${minutes} h left`, lasts: (length) => `for ${length}`,
      minutes: (n) => `${n} min`, hours: (n) => `${n} h`, days: (n) => `${n} days`, sinceThen: (when) => `since ${when}`,
      forDays: (n) => `for ${n} days`,
      almostDone: "Almost done", last: (when) => `Last ${when}`, never: "Never", since: (stamp) => `Since ${stamp}`,
      target: (degrees) => `Target ${degrees}`, towards: (doing, degrees) => `${doing} to ${degrees}`,
      opened: { window: "Window open", door: "Door open", garage_door: "Garage open", opening: "Contact open" },
      stands: (name) => `${name} open`,
      binary: {
        detection: ["Detected", "Clear"], connectivity: ["Connected", "Disconnected"], plug: ["Plugged in", "Unplugged"],
        lock: ["Unlocked", "Locked"], battery: ["Low", "Normal"], battery_charging: ["Charging", "Not charging"],
        moisture: ["Wet", "Dry"], cold: ["Cold", "Normal"], heat: ["Hot", "Normal"], light: ["Light", "Dark"],
        moving: ["Moving", "Still"], running: ["Running", "Not running"], safety: ["Unsafe", "Safe"], problem: ["Problem", "OK"],
      },
      noEvents: "No events", muted: "Muted", count: (n) => `${n} on`, allOff: "All off",
      lampsOn: (n) => (n > 1 ? `${n} lights on` : "Light on"), inRooms: (says, n) => `${says} in ${n} rooms`,
      musicOn: "Music playing", tvOn: "TV on",
      deviceOn: (name) => `${name} on`, devicesOn: (n) => `${n} ${n > 1 ? "devices" : "device"} on`, presentAre: (who) => `${who} at home`,
      countLabel: (label, n) => `${label}, ${n} on`, history: "History", run: "Run", power: "On and off",
      classes: {
        temperature: "Temperature", humidity: "Humidity", power: "Power", energy: "Energy", battery: "Battery",
        illuminance: "Illuminance", pressure: "Pressure", carbon_dioxide: "CO₂", pm25: "Particulates", voltage: "Voltage",
        current: "Current", moisture: "Moisture", speed: "Speed",
      },
      onWord: "on", alwaysOff: "Off all the time", pause: "Pause", dock: "Dock", turnOn: "Turn on", turnOff: "Turn off", now: "Now",
      start: "Start", cancel: "Cancel", showMore: "Show more", showLess: "Show less", open: "Open", close: "Close",
      lock: "Lock", unlock: "Unlock", range: (low, high) => `${low} to ${high}`, openItems: (n) => `${n} open`,
      allDone: "All done",
    },
  });

  // Numbers, moments and lists as the page's language writes them. Making a formatter takes a while, so each is made with
  // the first text it writes.
  const formatter = (Format, options) => {
    let made = null;
    return { format: (value) => (made ??= new Format(LOCALE, options)).format(value) };
  };
  const numbers = (maximumFractionDigits) => {
    const written = formatter(Intl.NumberFormat, { maximumFractionDigits });
    return { format: (value) => written.format(value).replace("-", "\u2212") };
  };
  const decimal = numbers(1);
  const whole = numbers(0);
  const date = formatter(Intl.DateTimeFormat, { weekday: "short", day: "numeric", month: "short" });
  const clock = formatter(Intl.DateTimeFormat, { hour: "2-digit", minute: "2-digit" });
  const listed = formatter(Intl.ListFormat, { type: "conjunction" });
  const capital = (text) => String(text).charAt(0).toUpperCase() + String(text).slice(1);
  const mean = (values) => (values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : NaN);

  const WEATHER = {
    sunny: "sun", "clear-night": "moon", partlycloudy: "partly", cloudy: "cloud", rainy: "rain", pouring: "rain",
    snowy: "snow", "snowy-rainy": "snow", fog: "fog", hail: "snow", lightning: "storm", "lightning-rainy": "storm",
    windy: "wind", "windy-variant": "wind", exceptional: "warning",
  };
  const OPENINGS = new Set(["door", "window", "opening", "garage_door"]);
  const DETECTIONS = new Set(["motion", "occupancy", "presence", "smoke", "gas", "carbon_monoxide", "sound", "vibration", "tamper"]);

  const number = (value) => (value === null || value === undefined || value === "" || isNaN(value) ? null : Number(value));
  const temp = (value) => (number(value) === null ? "–" : `${decimal.format(value)}°`);
  const percent = (value) => (number(value) === null ? "–" : `${whole.format(value)} %`);
  // A number without a unit may be a year or a code, which keeps its digits.
  const digits = (value) => (/^-?(?:0|[1-9]\d*)\.\d+$/.test(value) ? decimal.format(value) : String(value));
  const word = (value) => T.words[value] ?? T.words[String(value).toLowerCase()] ?? value ?? "–";
  const named = (value) => T.presets[value] ?? T.words[value] ?? (value ? capital(value) : "–");
  // Home Assistant tells a moment as a time, which is today's, as a date, which begins at midnight where the phone is, or as
  // both. A date alone shows without a time.
  const isDate = (value) => /^\d{4}-\d{2}-\d{2}$/.test(value);
  const moment = (value) => {
    const text = String(value ?? "");
    if (isDate(text)) return new Date(`${text}T00:00`);
    if (!/^\d{1,2}:\d{2}(:\d{2})?$/.test(text)) return new Date(text.replace(" ", "T"));
    const [hours, minutes] = text.split(":").map(Number);
    const at = new Date();
    at.setHours(hours, minutes, 0, 0);
    return at;
  };
  // How many midnights ago a moment was, and whether it falls on today or on the day that many days from it.
  const daysAgo = (at) => Math.round((new Date().setHours(0, 0, 0, 0) - new Date(at).setHours(0, 0, 0, 0)) / (24 * HOUR));
  const isDay = (at, ahead = 0) => daysAgo(at) === -ahead;
  const dayOf = (at, format) => (isDay(at) ? T.today : isDay(at, 1) ? T.tomorrow : format.format(at));
  const when = (value, allDay = isDate(value)) => {
    const at = moment(value);
    if (isNaN(at)) return value ?? "–";
    return allDay ? dayOf(at, date) : `${dayOf(at, date)}, ${clock.format(at)}`;
  };
  const ago = (value) => {
    const minutes = Math.round((Date.now() - moment(value)) / 60000);
    if (isNaN(minutes)) return value ?? "–";
    if (minutes < 60) return T.minutesAgo(Math.max(minutes, 1));
    if (minutes < 48 * 60) return T.hoursAgo(Math.round(minutes / 60));
    return T.daysAgo(Math.round(minutes / 1440));
  };
  const left = (until) => {
    const minutes = Math.ceil((moment(until) - Date.now()) / 60000);
    return isNaN(minutes) ? null : minutes > 0 ? T.minutesLeft(minutes) : T.almostDone;
  };
  const stamp = (at) => (isDay(at) ? clock.format(at) : isDay(at, -1) ? `${T.yesterday} ${clock.format(at)}` : `${date.format(at)}, ${clock.format(at)}`);
  // A length of time at a glance: from an hour on in half hours, and from two days on in days.
  const lengthOf = (milliseconds) => {
    const minutes = Math.max(1, Math.round(milliseconds / 60000));
    const halves = Math.round(minutes / 30);
    return minutes < 60 ? T.minutes(minutes) : halves < 96 ? T.hours(`${Math.floor(halves / 2)}${halves % 2 ? "½" : ""}`) : T.days(Math.round(minutes / 1440));
  };
  // When an entity became what it is, or null where nobody knows: as Home Assistant starts, it reports everything as new. The
  // sensors of STARTS tell when that was, by their state or as they changed with it.
  const STARTS = ["sensor.uptime"];
  function sinceOf(id) {
    const at = Date.parse(ha.entity(id)?.last_changed);
    const started = STARTS.some((start) => [ha.state(start), ha.entity(start)?.last_changed].some((then) => Math.abs(at - moment(then)) < 3e5));
    return isNaN(at) || started ? null : at;
  }
  // What on and off mean for a binary sensor, by its device class.
  const binaryWords = ({ device_class: kind }) => (OPENINGS.has(kind) ? [word("open"), word("closed")]
    : T.binary[DETECTIONS.has(kind) ? "detection" : kind] ?? [word("on"), word("off")]);

  // What the tile of an element lists besides its own entity.
  function besides(element) {
    const { info, sensors } = element?.closest("[data-info], [data-sensors]")?.dataset ?? {};
    return listOf(sensors ?? info);
  }
  const isPower = (id) => ha.attr(id, "device_class") === "power" || ["W", "kW"].includes(ha.attr(id, "unit_of_measurement"));
  const isOpening = (id) => domainOf(id) === "binary_sensor" && OPENINGS.has(ha.attr(id, "device_class"));
  const isWarmth = (id) => ha.attr(id, "device_class") === "temperature" || ["°C", "°F"].includes(ha.attr(id, "unit_of_measurement"));
  // What stands open goes by its name where that says what it is, such as a balcony door, as many contacts call every window
  // a door. A tile has room for the kind alone.
  const KINDS = /\p{L}*(fenster|tür)(?!\p{L})|\b(?:window|garage(?= door)|door)\b/iu;
  function opened(id, brief) {
    const [name, kind = name] = String(friendly(id)).match(KINDS) ?? [];
    return name ? T.stands(capital(brief ? kind : name)) : T.opened[ha.attr(id, "device_class")];
  }
  // A heater rests while a window is open among what its tile lists. An automation may have turned it off for that; one that
  // was off before is just off.
  function pausedBy({ state, attributes: { hvac_action: action }, last_changed: since }, listed, brief) {
    if (GONE.has(state) || !["idle", "off"].includes(action ?? "idle")) return "";
    const open = listed.map(ha.entity).find((each) => each?.state === "on" && OPENINGS.has(each.attributes.device_class)
      && !(state === "off" && Date.parse(since) < Date.parse(each.last_changed)));
    return open ? opened(open.entity_id, brief) : "";
  }

  // What an event is about, in a word or two: without the details that a sign sets off in its title, and without the words that
  // no longer fit or lead to those, such as "with".
  function topicOf(title) {
    const [topic] = title.trim().split(/(?<=.)(?:\s*[>|([•·]|[,;:]\s|\s[-–—/@]\s)/u);
    if (topic.length <= 16) return topic;
    const words = topic.slice(0, 17).match(/.*(?=\s)/u)?.[0] ?? topic.split(/\s/)[0];
    return words.replace(/(?:\s+(?:\p{Ll}\S*|\S+\.))+$/u, "");
  }

  const FORMATS = {
    raw: (entity, value) => value ?? "–",
    digits: (entity, value) => digits(value),
    temp: (entity, value) => temp(value),
    pct: (entity, value) => percent(value),
    unit: (entity, value) => {
      if (number(value) === null) return word(value);
      const unit = entity.attributes.unit_of_measurement;
      return unit ? `${decimal.format(value)} ${unit}` : decimal.format(value);
    },
    state: (entity, value) => word(value),
    when: (entity, value) => when(value),
    ago: (entity, value) => ago(value),
    last: (entity, value) => {
      const at = moment(value);
      if (isNaN(at)) return T.never;
      return isDay(at) ? T.last(clock.format(at)) : isDay(at, -1) ? T.last(T.yesterday) : capital(T.daysAgo(daysAgo(at)));
    },
    light: (entity) => {
      if (entity.state !== "on") return word(entity.state);
      const brightness = entity.attributes.brightness;
      return number(brightness) === null ? word("on") : percent((brightness / 255) * 100);
    },
    fan: (entity) => (entity.state === "on" && number(entity.attributes.percentage) ? percent(entity.attributes.percentage) : word(entity.state)),
    // What a device draws: by its power sensor, or by the one that the tile of its switch lists, while that is on.
    power: (entity, value, element) => {
      const { entity_id: id, state } = entity;
      const sensor = isPower(id) ? id : state === "on" ? besides(element).find(isPower) : null;
      const power = sensor ? ha.state(sensor) : null;
      if (number(power) === null) return word(state);
      const draws = `${(power < 10 ? decimal : whole).format(power)} ${ha.attr(sensor, "unit_of_measurement") ?? "W"}`;
      return sensor === id ? draws : `${word("on")} · ${draws}`;
    },
    thermostat: (entity) => {
      const a = entity.attributes;
      const now = temp(a.current_temperature);
      if (entity.state === "off") return `${now} · ${word("off")}`;
      const doing = ["heating", "cooling"].includes(a.hvac_action) ? ` · ${word(a.hvac_action)}` : "";
      const range = number(a.temperature) === null && number(a.target_temp_low) !== null;
      return `${now} · ${T.target(range ? T.range(temp(a.target_temp_low), temp(a.target_temp_high)) : temp(a.temperature))}${doing}`;
    },
    heating: (entity, value, element) => {
      const { hvac_action: action, current_temperature: now, temperature: target } = entity.attributes;
      if (GONE.has(entity.state)) return word(entity.state);
      const paused = pausedBy(entity, besides(element), true);
      if (paused) return paused;
      if (entity.state === "off" || number(target) === null) return `${temp(now)} · ${word(entity.state)}`;
      return ["heating", "cooling"].includes(action) ? T.towards(word(action), temp(target)) : `${temp(now)} → ${temp(target)}`;
    },
    volume: (entity) => {
      if (entity.attributes.is_volume_muted === true) return T.muted;
      return number(entity.attributes.volume_level) === null ? word(entity.state) : percent(entity.attributes.volume_level * 100);
    },
    cover: (entity) => {
      const position = number(entity.attributes.current_position);
      return entity.state === "open" && position !== null && position < 100 ? `${word("open")} · ${percent(position)}` : word(entity.state);
    },
    timer: (entity) => (entity.state === "active" ? left(entity.attributes.finishes_at) ?? word("active") : word(entity.state === "paused" ? "paused" : "off")),
    // What stands open says for how long.
    opening: ({ entity_id: id, state }) => {
      const at = state === "on" && id ? sinceOf(id) : null;
      return state === "off" ? word("closed") : state !== "on" ? word(state) : at === null ? word("open") : `${word("open")} · ${lengthOf(Date.now() - at)}`;
    },
    // What an entity is and since when, but for one that is off.
    stays: ({ entity_id: id, state }) => {
      const at = GONE.has(state) || state === "off" ? null : sinceOf(id);
      const days = daysAgo(at);
      return at === null ? word(state) : `${word(state)} ${days < 1 ? T.sinceThen(clock.format(at)) : days < 2 ? T.sinceThen(T.yesterday) : T.forDays(days)}`;
    },
    binary: (entity) => {
      const [on, off] = binaryWords(entity.attributes);
      return entity.state === "on" ? on : entity.state === "off" ? off : word(entity.state);
    },
    yes: (entity, value) => (value === true ? word("on") : value === false ? word("off") : "–"),
    since: (entity) => (Date.parse(entity.last_changed) ? T.since(stamp(Date.parse(entity.last_changed))) : ""),
    todo: (entity) => (number(entity.state) === null ? word(entity.state) : Number(entity.state) ? T.openItems(entity.state) : T.allDone),
    weather: (entity) => `${temp(entity.attributes.temperature)} · ${word(entity.state)}`,
    wind: (entity) => {
      const speed = number(entity.attributes.wind_speed);
      return speed === null ? "–" : `${decimal.format(speed)} ${entity.attributes.wind_speed_unit ?? "km/h"}`;
    },
    pressure: (entity) => {
      const pressure = number(entity.attributes.pressure);
      return pressure === null ? "–" : `${whole.format(pressure)} ${entity.attributes.pressure_unit ?? "hPa"}`;
    },
    event: (entity) => {
      const { message, start_time: start, all_day: allDay } = entity.attributes;
      return message ? `${topicOf(message)} · ${when(start, allDay === true)}` : T.noEvents;
    },
  };

  // What is out of reach gives way until it is back, such as a fan that is unplugged all winter. A plug may drop out for a
  // moment, and as Home Assistant starts nothing is in reach yet: so what was there stays for a while, and what had given way
  // stays away.
  const DROPOUT = 120000;
  const away = new Set();
  function isAway(id) {
    const { state, last_changed: since } = (valid(id) && ha.entity(id)) || {};
    const isOut = state === "unavailable" && (away.has(id) || Date.now() - Date.parse(since) > DROPOUT);
    if (isOut) away.add(id);
    else if (state && !GONE.has(state)) away.delete(id);
    return isOut;
  }
  // In a line of values, one out of reach goes and takes the point along that sets it apart. If all are, the first says so.
  const points = new WeakSet();
  const dropped = new WeakSet();
  function closeUp(line) {
    const nodes = [...line.childNodes];
    for (const node of nodes) if (node.nodeType === Node.TEXT_NODE && node.data.trim() === "·") points.add(node);
    if (!nodes.some((node) => points.has(node))) return;
    const values = nodes.filter((node) => node.nodeType === Node.ELEMENT_NODE && !node.hidden);
    const left = values.filter((value) => !dropped.has(value));
    if (!left.length) left.push(values[0]);
    let point = null;
    for (const node of nodes) {
      if (points.has(node)) {
        node.data = "";
        point ??= node;
      } else if (left.includes(node)) {
        if (point && node !== left[0]) point.data = " · ";
        point = null;
      }
    }
    for (const value of values) value.toggleAttribute("data-gone", !left.includes(value));
  }

  // Entities joined by commas show as one number: their mean, or with low or high after the format their lowest or
  // highest. One without a number does not count; with none, the first shows its state. Where Home Assistant knows none of
  // them, the first is named, as a placeholder does.
  const COMBINE = {
    mean,
    low: (values) => Math.min(...values),
    high: (values) => Math.max(...values),
  };
  function show(element) {
    const [source, format = "state", how = "mean"] = element.dataset.show.trim().split(/\s+/);
    const [list, attribute] = source.split(":");
    const ids = list.split(",");
    const valueOf = (entity) => (attribute ? entity.attributes[attribute] : entity.state);
    const entities = ids.filter(valid).map((id) => ha.entity(id)).filter(Boolean);
    const read = ids.length > 1 ? entities.filter((entity) => number(valueOf(entity)) !== null) : [];
    const entity = read[0] ?? entities[0];
    if (!entity) {
      if (ids.every(ha.missing)) setText(element, `⚠ ${ids[0]}`);
      return;
    }
    const combine = Object.hasOwn(COMBINE, how) ? COMBINE[how] : COMBINE.mean;
    const value = read.length ? combine(read.map((each) => Number(valueOf(each)))) : valueOf(entity);
    setText(element, String((FORMATS[format] || FORMATS.state)(entity, value, element)));
    const isDropped = !read.length && isAway(entity.entity_id);
    if (isDropped === dropped.has(element)) return;
    dropped[isDropped ? "add" : "delete"](element);
    closeUp(element.parentNode);
  }

  // What a card in the short form says of an entity: the line of a tile all there is to it, a text only a word or a value, as
  // the text says the rest.
  const FORMAT_OF = {
    light: "light", fan: "fan", cover: "cover", vacuum: "vacuum", weather: "weather", timer: "timer", media_player: "media", climate: "heating",
    switch: "power", calendar: "event", todo: "todo", person: "stays", device_tracker: "stays", input_select: "raw", select: "raw", counter: "raw",
    input_datetime: "when", scene: "last", button: "last", input_button: "last",
  };
  const isTime = (value) => typeof value === "string" && /^\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}|$)/.test(value);
  function formatOf({ entity_id: id, state, attributes: { unit_of_measurement: unit, device_class: kind, state_class: measured } }) {
    const domain = domainOf(id);
    if (domain === "binary_sensor") return OPENINGS.has(kind) ? "opening" : "binary";
    if (!["sensor", "number", "input_number"].includes(domain)) return FORMAT_OF[domain] ?? "state";
    if (isTime(state)) return "when";
    return isWarmth(id) ? "temp" : unit === "%" ? "pct" : isPower(id) ? "power" : unit || measured ? "unit" : number(state) !== null ? "digits" : "state";
  }
  const VALUES = new Set(["temp", "pct", "power", "unit", "digits", "when", "last", "event", "raw", "timer"]);
  const readable = (text) => (/^[a-z\d]+(?:_[a-z\d]+)+$/.test(text) ? capital(text.replaceAll("_", " ")) : text);
  function inText(entity, value, attribute) {
    if (value === undefined || value === null) return "–";
    if (attribute) {
      if (isTime(value)) return when(value);
      if (typeof value === "boolean") return word(value ? "on" : "off");
      if (number(value) !== null) return /temp/.test(attribute) ? temp(value) : digits(value);
      return readable(String(word(value)));
    }
    const format = formatOf(entity);
    if (VALUES.has(format)) return FORMATS[format](entity, value);
    if (domainOf(entity.entity_id) === "binary_sensor") return FORMATS.binary(entity);
    return readable(String(word(value === "off" ? value : entity.attributes.hvac_action ?? value)));
  }
  // The moment that a value is about: the one it names, when a timer ends or an event begins, else when the entity became what
  // it is. A length of time leads to the one that lies so far ahead, or behind.
  const LENGTHS = { s: 1000, min: 60000, h: HOUR, d: 24 * HOUR };
  function momentOf({ attributes, last_changed: since }, value, way) {
    if (isTime(value) || /^\d{1,2}:\d{2}(?::\d{2})?$/.test(value)) return moment(value);
    const length = number(value) * LENGTHS[attributes.unit_of_measurement];
    if (length) return new Date(Date.now() + (["ago", "since"].includes(way) ? -length : length));
    return moment(attributes.finishes_at ?? attributes.next_event ?? attributes.start_time ?? since);
  }
  const DAY = { day: formatter(Intl.DateTimeFormat, { weekday: "long" }), date: formatter(Intl.DateTimeFormat, { day: "numeric", month: "long" }), time: clock };
  const WAYS = {
    when: (at, value) => when(at.toISOString(), isDate(value)),
    ago: (at) => ago(at.toISOString()),
    left: (at) => {
      const minutes = Math.ceil((at - Date.now()) / 60000);
      if (minutes < 0) return ago(at.toISOString());
      return minutes < 60 ? left(at.toISOString()) : T.hoursLeft(Math.floor(minutes / 60), String(minutes % 60).padStart(2, "0"));
    },
    since: (at) => (daysAgo(at) > 1 ? T.forDays(daysAgo(at)) : T.lasts(lengthOf(Date.now() - at))),
    ...Object.fromEntries(Object.entries(DAY).map(([name, format]) => [name, (at) => format.format(at)])),
  };
  const rounds = [0, 1, 2, 3].map((digits) => formatter(Intl.NumberFormat, { minimumFractionDigits: digits, maximumFractionDigits: digits }));
  function said(element) {
    const [source, way = "", ...more] = element.dataset.say.split(" ");
    if (source === "now") return way in DAY ? DAY[way].format(new Date()) : `${DAY.day.format(new Date())}, ${DAY.date.format(new Date())}`;
    const [domain, name, ...path] = source.split(".");
    const id = `${domain}.${name}`;
    const entity = valid(id) ? ha.entity(id) : null;
    if (!entity) return ha.missing(id) ? `⚠ ${id}` : "";
    const value = path.length ? path.reduce((at, key) => at?.[key], entity.attributes) : entity.state;
    if (way === "volume") return FORMATS.volume(entity);
    if (way === "tile") return domain === "script" ? FORMATS.last(entity, entity.attributes.last_triggered) : (FORMATS[formatOf(entity)] ?? FORMATS.state)(entity, value, element);
    // A ring or a drawing has no room for the word.
    if (GONE.has(value) && element.closest("ring, svg")) return "–";
    if (GONE.has(value) || !way) return inText(entity, value, path.at(-1));
    if (way in WAYS) {
      if (way === "left" && domain === "timer" && value !== "active" && !path.length) return FORMATS.timer(entity);
      const at = momentOf(entity, value, way);
      return isNaN(at) ? "–" : WAYS[way](at, value);
    }
    if (number(value) === null) return inText(entity, value, path.at(-1));
    // Without its unit, for a card that writes that small beside it.
    const unit = path.length || [way, ...more].includes("number") ? "" : entity.attributes.unit_of_measurement ?? "";
    return `${(rounds[way.slice(-1)] ?? decimal).format(value)}${/^°[CF]$/.test(unit) ? "°" : unit && ` ${unit}`}`;
  }

  // What is on of a list: groups count by their members, each device once, and a heater while it heats. An entity followed by
  // >n counts itself while its number is above n, and one followed by =a|b in those of its states.
  const isOn = (id) => {
    const action = ha.attr(id, "hvac_action");
    if (action) return !["idle", "off"].includes(action);
    // The words of a choice or a text say nothing of on.
    return !/^(?:input_)?(?:select|text)\./.test(id) && ha.active(ha.state(id));
  };
  const itemsOf = (list) => String(list ?? "").split(/\s+/).map((item) => {
    const [, id, above, states] = item.match(/^([^>=]+)(?:>(-?\d+(?:\.\d+)?)|=(.+))?$/) ?? [];
    const among = states?.toLowerCase().split("|");
    return { id, test: above ? (each) => (number(ha.state(each)) ?? NaN) > above
      : among ? (each) => among.includes(String(ha.state(each)).toLowerCase()) : isOn };
  }).filter(({ id }) => valid(id));
  function counted(list) {
    const seen = new Set();
    const on = [];
    const visit = (id, test) => {
      if (seen.has(id) || !valid(id)) return;
      seen.add(id);
      const members = test === isOn ? ha.attr(id, "entity_id") : null;
      if (Array.isArray(members) && members.length) members.forEach((member) => visit(member, test));
      else if (test(id)) on.push(id);
    };
    itemsOf(list).forEach(({ id, test }) => visit(id, test));
    return on;
  }
  // While nothing is known of any entity of a list, none may be called off: the word for that instead.
  function lost(list) {
    const states = itemsOf(list).map(({ id }) => ha.state(id));
    return states.length && states.every((state) => GONE.has(state)) ? word(states[0]) : "";
  }
  // The rooms that entities are on in go by the cards that count them, which another view may hold. In one of these rooms
  // itself there is nothing to say.
  function roomsOf(ids, place) {
    dispatchEvent(new CustomEvent("malu-place", { detail: { selector: ".room" } }));
    const rooms = all(".room").map((card) => [card.querySelector(".name")?.textContent, card.querySelector("[data-count]")?.dataset.count]);
    if (rooms.some(([name]) => name === place)) return [];
    return rooms.filter(([name, list]) => name && counted(list).some((id) => ids.includes(id))).map(([name]) => name);
  }
  function lampsOn(ids, place) {
    const says = T.lampsOn(ids.length);
    const rooms = place ? roomsOf(ids, place) : [];
    return !rooms.length ? says : rooms.length > 2 ? T.inRooms(says, rooms.length) : `${says} · ${listed.format(rooms)}`;
  }
  // What is on in few words, the most telling first: each row tests an entity and says what is on of those that pass, which
  // the rows below no longer get. Only a line under the name of its place, which say gets then, has the room to name a
  // device or where the lamps are. A script puts rows of its own before these, and what one says "" of is off here.
  const TELLS = [
    [(id) => domainOf(id) === "light", lampsOn],
    [(id) => ha.attr(id, "device_class") === "tv", () => T.tvOn],
    [(id) => domainOf(id) === "media_player" && ha.state(id) === "playing", ([id]) => style.music?.says(id) ?? T.musicOn],
    [(id) => ["switch", "input_boolean", "fan", "humidifier", "media_player"].includes(domainOf(id)),
      ([id, ...more], place) => (more.length || !place ? T.devicesOn(more.length + 1) : T.deviceOn(nameOf(id, place)))],
    [(id) => domainOf(id) === "person", (ids) => T.presentAre(ids.length > 2 ? ids.length : listed.format(ids.map(friendly)))],
    [(id) => OPENINGS.has(ha.attr(id, "device_class")), ([id], place) => opened(id, !place)],
    [(id) => domainOf(id) === "climate", ([id]) => word(ha.attr(id, "hvac_action") ?? ha.state(id))],
    [() => true, ({ length }) => T.count(length)],
  ];
  // What a heater of the line rests for goes before all of it.
  function inWords(list, ids, place) {
    const all = listOf(list);
    const heaters = all.filter((id) => domainOf(id) === "climate").map(ha.entity).filter(Boolean);
    let rest = ids;
    const words = TELLS.map(([test, say]) => {
      const these = rest.filter(test);
      rest = rest.filter((id) => !these.includes(id));
      return these.length ? say(these, place) : "";
    });
    return [...new Set([...heaters.map((heater) => pausedBy(heater, all, !place)), ...words])].filter(Boolean);
  }

  // A menu key without a label of its own is named by what it holds, its count included.
  const labelOf = (key) => (key.dataset.label ??= key.getAttribute("aria-label") ?? "");

  // The card of a room says the first of it, any other line the first two.
  function count(element) {
    const on = counted(element.dataset.count);
    const n = on.length;
    if (element.classList.contains("badge")) {
      setText(element, n ? String(n) : "");
      const link = element.closest("a, button");
      if (!link) return;
      const name = labelOf(link);
      const label = n ? T.countLabel(name, n) : name;
      if (name && link.getAttribute("aria-label") !== label) link.setAttribute("aria-label", label);
    } else if (element.hasAttribute("data-mark")) {
      element.classList.toggle("on", n > 0);
    } else {
      const { count: list, unit, none } = element.dataset;
      const room = element.closest(".room");
      const place = element.closest("header")?.querySelector("h1")?.textContent;
      const words = !n ? "" : unit ? `${n} ${unit}` : inWords(list, on, place).slice(0, room ? 1 : 2).join(" · ");
      setText(element, words || lost(list) || none || T.allOff);
      room?.classList.toggle("on", words !== "" && on.some((id) => !["binary_sensor", "climate"].includes(domainOf(id))));
    }
  }

  const attempt = (act) => {
    try {
      act();
    } catch (error) {
      reportError(error);
    }
  };

  // draw(selector, how) has how draw each element of the selector: once it is in the page and its view shows, and again as
  // soon as an entity changes that it read through ha, or an attribute that the selector names. Every element is drawn again
  // as a view opens, as the app comes back, and every 30 seconds for what reads the clock. Where an element shows anything
  // else, the function that draw returns asks for all of them again, or for the one it is given. With last, an element is
  // drawn at the end of every pass, as it reads what the others drew.
  const steps = [];
  const known = new Set();
  let changed = null;
  let moved = true;
  let started = false;
  let frame = 0;
  function draw(selector, how, { last = false } = {}) {
    const again = (element) => {
      for (const each of element instanceof Element ? [element] : step.drawn.keys()) if (step.drawn.has(each)) step.drawn.set(each, null);
      schedule();
    };
    const step = { selector, how, last, again, drawn: new Map() };
    steps.push(step);
    moved = true;
    if (started) watch();
    schedule();
    return again;
  }
  function schedule() {
    if (started) frame ||= requestAnimationFrame(pass);
  }
  const redraw = () => {
    changed = null;
    schedule();
  };
  const mark = (id) => {
    if (!known.has(id)) return;
    changed?.add(id);
    schedule();
  };

  // What comes into the page, also from a script, is drawn before the page shows again.
  const changes = new MutationObserver((records) => {
    if (noted(records)) pass();
  });
  const drawnBy = () => [...new Set(steps.map(({ selector }) => selector).join().match(/data-[\w-]+/g))];
  const watch = () => changes.observe(document.body, { childList: true, subtree: true, attributeOldValue: true, attributeFilter: drawnBy() });
  function noted(records) {
    for (const { type, target, attributeName, oldValue, addedNodes, removedNodes } of records) {
      if (type === "childList") {
        moved ||= [...addedNodes, ...removedNodes].some((node) => node.nodeType === Node.ELEMENT_NODE);
      } else if (target.getAttribute(attributeName) !== oldValue) {
        moved = true;
        for (const { drawn } of steps) if (drawn.has(target)) drawn.set(target, null);
      }
    }
    return moved;
  }
  function find() {
    moved = false;
    for (const step of steps) step.drawn = new Map(all(step.selector).map((element) => [element, step.drawn.get(element)]));
  }

  // What stands in another view, or in a tile that a finger holds, rests; opening the view or letting go draws it.
  const RESTS = "[data-module][hidden], [data-held]";
  function run(last, due) {
    for (const step of steps) {
      if (step.last !== last) continue;
      for (const [element, reads] of step.drawn) {
        if (!due(reads) || !element.isConnected || element.closest(RESTS)) continue;
        asker = () => step.again(element);
        const ids = ha.reads(() => attempt(() => step.how(element)));
        asker = null;
        step.drawn.set(element, ids);
        ids.forEach((id) => known.add(id));
      }
    }
  }
  function pass() {
    cancelAnimationFrame(frame);
    frame = 0;
    let ids = changed && [...changed];
    changed = new Set();
    if (!ids) known.clear();
    noted(changes.takeRecords());
    // What a step adds to the page is drawn in the same pass.
    do {
      if (moved) find();
      run(false, (reads) => !reads || !ids || ids.some((id) => reads.has(id)));
      ids = [];
    } while (noted(changes.takeRecords()));
    run(true, () => true);
    if (noted(changes.takeRecords())) schedule();
  }

  // A view shows complete, from its top: everything is drawn once every listener of the change has run, before the
  // transition takes its picture.
  function unveil() {
    changed = null;
    queueMicrotask(() => {
      pass();
      scrollTo({ top: 0, behavior: "instant" });
    });
  }
  addEventListener("malu-view", () => {
    html.classList.add("navigated");
    unveil();
  });
  // A back key goes back as the app's own does: a view that takes malu-back goes its own way, else the start view shows.
  document.addEventListener("click", (event) => {
    if (!event.target.closest?.("[data-back]") || event.defaultPrevented) return;
    event.preventDefault();
    goBack();
  });

  // A tap on what has data-info opens its more-info view, unless it has an action too: then the tap acts, and holding opens.
  const OPENS = "[data-info]:not([data-action])";
  // What a tile looks like: lit while on, by its match where it has one. The stylesheet asks the same.
  const isLit = (tile) => tile.matches(".on, [data-active]:not([data-match], [data-on])");
  // What shows a choice is lit while the choice holds, and a button that makes it says so to screen readers; one that opens
  // a more-info view does not switch anything.
  const showChosen = (element, on) => {
    element.classList.toggle("on", on);
    if (element.matches(`:is(button, [role='button']):not(${OPENS})`)) element.setAttribute("aria-pressed", String(on));
  };

  draw("[data-options]", (holder) => {
    const id = holder.dataset.options;
    const options = valid(id) ? ha.attr(id, "options") : null;
    fill(holder, (Array.isArray(options) ? options : []).map((option) => chip({
      id, action: `${domainOf(id)}.select_option`, params: { option }, label: option, match: { state: option },
    })).join(""));
  });

  // As Home Assistant reads them, an entity that names no supported_features supports none.
  const FEATURES = {
    cover: { open: 1, close: 2, position: 4, stop: 8 },
    lock: { open: 1 },
    media_player: {
      pause: 1, seek: 2, volume: 4, mute: 8, previous: 16, next: 32, turnOn: 128, turnOff: 256, source: 2048, play: 16384,
      shuffle: 32768, repeat: 262144, group: 524288,
    },
    todo: { create: 1, delete: 2, update: 4 },
    vacuum: { pause: 4, home: 16, fanSpeed: 32, start: 8192 },
    weather: { daily: 1 },
  };
  const supports = (id, feature) => (Number(ha.attr(id, "supported_features")) & FEATURES[domainOf(id)]?.[feature]) > 0;

  const TINTS = ["lamp", "media", "air", "heat", "life"];
  const TINT_OF = {
    light: "lamp", scene: "lamp", media_player: "media", camera: "media", calendar: "media", climate: "heat", fan: "air",
    humidifier: "air", weather: "air", sensor: "air", binary_sensor: "air", vacuum: "life", person: "life", cover: "life",
    lock: "life", switch: "life", input_boolean: "life", script: "life", automation: "life", todo: "life", remote: "media",
  };
  const tintOf = (element, id) => TINTS.find((tint) => element.classList.contains(tint)) || TINT_OF[domainOf(id)] || "media";

  const attributes = (map) => Object.entries(map)
    .filter(([, v]) => v !== undefined && v !== null && v !== false && v !== "")
    .map(([key, v]) => (v === true ? ` ${key}` : ` ${key}="${esc(typeof v === "object" ? JSON.stringify(v) : v)}"`))
    .join("");
  const live = (source, format = "state") => `<span data-show="${esc(`${source} ${format}`)}"></span>`;
  // Cards or keys, side by side. What does not fit at a glance waits under a fold, which the browser opens.
  const GLANCE = 12;
  const rows = (look) => (list) => {
    const items = list.filter(Boolean);
    const box = (some) => (some.length ? `<div class="${look}">${some.join("")}</div>` : "");
    return box(items.slice(0, GLANCE)) + (items.length > GLANCE
      ? `<details class="more"><summary data-press><span>${esc(T.showMore)}</span><span>${esc(T.showLess)}</span>${svg("down")}</summary>${box(items.slice(GLANCE))}</details>`
      : "");
  };
  const grid = rows("grid");
  const chips = rows("chips");

  // A fold lays out its cards at once, and what lies around it glides from its old place to the new one, as far as it shows.
  const FOLD = { opens: 220, closes: 160, shadow: 24 };
  let gliding = [];
  function around(fold) {
    const parts = [fold.firstElementChild];
    for (let at = fold; at.parentElement && !at.matches(".board, .sheet"); at = at.parentElement) {
      parts.push(...[...at.parentElement.children].filter((part) => part !== at));
    }
    return parts;
  }
  document.addEventListener("click", (event) => {
    const fold = event.target.closest?.(".more > summary")?.parentElement;
    if (!fold || event.defaultPrevented || still()) return;
    event.preventDefault();
    const cards = fold.lastElementChild;
    const parts = around(fold);
    const places = () => parts.map((part) => part.getBoundingClientRect());
    const shows = ({ top, bottom, height }) => height > 0 && bottom > 0 && top < innerHeight;
    const before = places();
    const tall = cards.offsetHeight;
    gliding.forEach((each) => each.cancel());
    fold.open = !fold.open;
    const after = places();
    const timing = { ...MOVE, duration: fold.open ? FOLD.opens : FOLD.closes };
    gliding = parts.flatMap((part, i) => {
      const way = before[i].top - after[i].top;
      return way && (shows(before[i]) || shows(after[i])) ? part.animate({ translate: [`0 ${way}px`, "0 0"] }, timing) : [];
    });
    const [shut, wide] = [`inset(-${FOLD.shadow}px -${FOLD.shadow}px ${tall || cards.offsetHeight}px)`, `inset(-${FOLD.shadow}px)`];
    gliding.push(cards.animate({ clipPath: fold.open ? [shut, wide] : [wide, shut] }, timing));
  });

  // The name of an entity without that of the place it stands in, such as "Ceiling" for "Kitchen ceiling" in the kitchen.
  function shortName(id, place) {
    const name = String(friendly(id));
    if (!place) return name;
    const itself = new RegExp(`(^|\\s)${place.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?=[\\s:,·–-]|$)`, "iu");
    const left = name.replace(itself, " ").replace(/\s+/g, " ").replace(/^[\s:,·–-]+|[\s:,·–-]+$/g, "");
    return left && left !== name ? capital(left) : name;
  }
  function nameOf(id, where) {
    const card = all(`[data-entity="${CSS.escape(id)}"]`).find((element) => !element.closest(".info, .sheet") && element.querySelector(".name"));
    return card?.querySelector(".name")?.textContent.trim() || shortName(id, where);
  }

  // A tile acts on a tap, opens the more-info view of its entity with info, or only shows. Its name is text, its status
  // markup.
  function tileMarkup({ id, action, params, tint, icon, name, status, wide = true, fill, drag: dragged, meter, where, info, press: pressable, extra = {} }) {
    const tag = action || pressable || info ? "button" : "div";
    const classes = ["tile", tint, wide && "wide", meter && "meter"].filter(Boolean).join(" ");
    return `<${tag} class="${esc(classes)}"${attributes({ "data-entity": id, "data-action": action, "data-params": params, "data-drag": dragged, "data-where": where, "data-info": info, role: meter && dragged ? "slider" : null, ...extra })}>`
      + `${fill ? '<span class="fill"></span>' : ""}${svg(icon || "dots")}`
      + `<span class="text"><span class="name">${esc(name)}</span><span class="status">${status}</span></span></${tag}>`;
  }
  const chip = ({ id, action, params, label, icon, dot, match, extra = {} }) => `<button class="chip"${attributes({ "data-entity": id, "data-action": action, "data-params": params, "data-match": match, ...extra })}>`
    + `${dot ? `<span class="dot" style="--dot: ${esc(dot)}"></span>` : ""}${icon ? svg(icon) : ""}<span class="label">${esc(label)}</span></button>`;

  // A chart is a holder that is filled once it shows, an empty element of the class chart whose data-chart names the entity:
  // with the kind "line" its numbers, with "band" the hours it was on, with "list" its last changes. The other options are
  // data attributes of the same names: attribute for one in place of the state, format for its values, states for those
  // that count as on, and word and none for what a band says of them.
  const chart = (id, kind, tint, options = {}) => `<div class="chart ${esc(tint)}"${attributes({
    "data-chart": id, "data-kind": kind, ...Object.fromEntries(Object.entries(options).map(([name, value]) => [`data-${name}`, value])),
  })}></div>`;
  // A key or tile with data-match is on while its entity, or the one "of" names, is as the match says: in a state, with the
  // value of an attribute, or a number near it, or both. A list means any of its values, and words match in any case. A
  // match that does not parse never holds. Where "of" names another entity than the element's own, the element shows that
  // entity missing or unavailable.
  const matchOf = (element) => {
    try {
      const match = JSON.parse(element.dataset.match);
      return Array.isArray(match) ? {} : match ?? {};
    } catch {
      return {};
    }
  };
  const lower = (value) => (["string", "number", "boolean"].includes(typeof value) ? String(value).toLowerCase() : value);
  function holds({ state, attribute, value, near }, entity) {
    const any = (list, test) => [list].flat().some(test);
    if (state === undefined && attribute === undefined) return false;
    if (state !== undefined && !any(state, (each) => lower(each) === lower(entity.state))) return false;
    if (attribute === undefined) return true;
    const now = entity.attributes[attribute];
    return any(value, (each) => (near === undefined ? lower(each) === lower(now) : number(now) !== null && Math.abs(now - each) <= near));
  }
  // What an element of a card asks for: data-when shows it only while all of it holds, data-on lights it up and data-alert has
  // it warn. With nothing in it data-on goes by the element's own device.
  const COMPARE = { "<": (a, b) => a < b, "<=": (a, b) => a <= b, ">": (a, b) => a > b, ">=": (a, b) => a >= b };
  function isMet({ not, id, test, value }) {
    const [domain, name, attribute] = id.split(".");
    const of = `${domain}.${name}`;
    const state = !valid(of) ? undefined : attribute ? ha.attr(of, attribute) : ha.state(of);
    if (state === undefined) return false;
    const met = test in COMPARE ? COMPARE[test](Number(state), Number(value))
      : value.split("|").some((each) => lower(each) === lower(state) || (each === "on" && !attribute && isOn(of)));
    return met !== not;
  }
  const allMet = (asked) => JSON.parse(asked).every(isMet);
  draw("[data-when]", (element) => element.toggleAttribute("hidden", !allMet(element.dataset.when)));
  draw("[data-on]", (element) => showChosen(element, element.dataset.on ? allMet(element.dataset.on) : isOn(element.dataset.entity)));
  draw("[data-alert]", (element) => element.classList.toggle("alert", allMet(element.dataset.alert)));
  draw("[data-say]", (element) => setText(element, said(element)));
  // The strip behind the phone's status bar goes on with the color that a page of its own begins with from edge to edge, unless
  // a card stands above the page.
  draw(".own.bare", (page) => {
    if (scrollY && document.body.style.backgroundColor) return;
    const { top, width } = page.getBoundingClientRect();
    const colorAtTop = (element) => {
      const box = element.getBoundingClientRect();
      if (box.top > top + 1 || box.bottom <= top + 1 || box.width < Math.floor(width)) return "";
      const own = getComputedStyle(element).backgroundColor;
      return [...element.children].reduce((color, child) => colorAtTop(child) || color, /^rgba|\//.test(own) ? "" : own);
    };
    const first = [...page.closest("[data-malu-root]").children].find((module) => module.offsetHeight);
    document.body.style.backgroundColor = first?.contains(page) ? colorAtTop(page) : "";
  }, { last: true });
  addEventListener("malu-view", () => document.body.style.removeProperty("background-color"));
  draw("[data-match]", (element) => {
    const match = matchOf(element);
    const id = match.of || element.dataset.entity;
    const entity = valid(id) ? ha.entity(id) : null;
    showChosen(element, Boolean(entity) && holds(match, entity));
    if (!match.of || element.hasAttribute("data-entity")) return;
    const state = !entity ? "missing" : entity.state === "unavailable" ? "unavailable" : null;
    if (state === null) element.removeAttribute("data-state");
    else if (element.getAttribute("data-state") !== state) element.setAttribute("data-state", state);
  });
  draw("[data-show]", show);
  draw("[data-count]", count);

  // The card of a device that is out of reach gives way, unless it works something else, such as the script that turns a TV on,
  // or the view is about the device itself. While the dashboard is edited, every card shows.
  const CARDS = ":is(.grid, .chips, section) > :is([data-entity], [data-chart], [data-join]), .grid > .level-row, [data-speaker]";
  function isGone(card) {
    const { entity, chart: charted, join, speaker, action } = (card.matches(".level-row") ? card.querySelector("[data-entity]") : card)?.dataset ?? {};
    const id = entity ?? charted ?? join ?? speaker;
    const elsewhere = action && !["homeassistant", domainOf(id)].includes(domainOf(action));
    return !elsewhere && card.closest("[data-about]")?.dataset.about !== id && isAway(id);
  }
  draw(CARDS, (card) => card.toggleAttribute("data-gone", isGone(card)));
  // With all of its cards goes what held them, such as a grid or a fold, with all that stands under it a title, and in the end
  // the module.
  const TITLES = ".section-head, h3";
  const BESIDES = `${TITLES}, [hidden], .when-on:not(.on), .hint, summary, template, style, script, [popover]`;
  function isEmpty(part) {
    if (part.matches(CARDS)) return part.hasAttribute("data-gone");
    const parts = part.querySelector("[data-gone]:not(span)") ? [...part.children] : [];
    const left = parts.filter((each) => !each.matches(BESIDES) && !isEmpty(each));
    for (const title of parts.filter((each) => each.matches(TITLES))) {
      const after = parts.slice(parts.indexOf(title) + 1);
      const next = after.findIndex((each) => each.matches(title.matches("h3") ? TITLES : ".section-head"));
      const under = after.slice(0, next < 0 ? undefined : next);
      title.toggleAttribute("data-gone", under.some((each) => each.hasAttribute("data-gone")) && !under.some((each) => left.includes(each)));
    }
    return part.toggleAttribute("data-gone", parts.length > 0 && !left.length);
  }
  draw("[data-module], .sheet.details", isEmpty, { last: true });
  draw(".menu-bar :is(a, button)", labelOf);

  ha.on("*", (entity, previous, id) => mark(id));
  // Every value moves on with the clock, as its minute begins, and reads that failed are tried again after their wait.
  const HALF = 30000;
  const onTheClock = () => setTimeout(() => {
    redraw();
    onTheClock();
  }, HALF - (Date.now() % HALF));
  onTheClock();
  const again = () => {
    if (document.visibilityState !== "visible") return;
    failures.clear();
    redraw();
  };
  document.addEventListener("visibilitychange", again);
  addEventListener("online", again);

  // A view is drawn only as it opens, but complete: what its cards name is asked for as soon as they lie in the page, as
  // what came later would push the rest down.
  addEventListener("malu-modules", ({ detail }) => {
    const cards = [...drawnBy(), "data-info"].map((name) => `[${name}]`).join();
    for (const { dataset: { action, params, ...named } } of detail.modules.flatMap((module) => all(cards, module))) {
      Object.values(named).join(" ").match(/[a-z_]+\.\w+/g)?.filter(valid).forEach(ha.state);
    }
  });

  // The first pass comes once every part is there, right before the page appears.
  document.addEventListener("DOMContentLoaded", () => {
    started = true;
    watch();
    pass();
  }, { capture: true, once: true });

  // The script of a card, or a function of one's own, which has the page for its card. A question that it asks each time it
  // draws goes out again after a minute, or once an entity that the question names has changed.
  const MINUTE = 60000;
  const answered = new Map();
  function onceIn(name, question, ask) {
    const named = (JSON.stringify(question).match(/[a-z_]+\.\w+/g) ?? []).filter(valid).map((id) => ha.entity(id)?.last_updated);
    const key = JSON.stringify([name, question, named]).replace(/([T ]\d\d:\d\d)[^"]*/g, "$1");
    for (const [old, { at }] of answered) if (Date.now() - at > MINUTE) answered.delete(old);
    if (!answered.has(key)) {
      const answer = ask();
      answered.set(key, { at: Date.now(), answer });
      answer.catch(() => answered.delete(key));
    }
    return answered.get(key).answer;
  }
  function script(run, id) {
    const section = document.getElementById(id ?? "");
    const card = section?.querySelector(":scope > .own") ?? document.querySelector("[data-malu-root]");
    const draws = [];
    const redrawAll = () => draws.forEach((again) => again());
    // What it reads outside of a draw, such as after an answer it waited for, has all it draws drawn again, too.
    const read = new Set();
    const reading = (name) => (of, ...rest) => {
      if (!asker && valid(of) && !read.has(of)) {
        read.add(of);
        redrawAll();
      }
      return ha[name](of, ...rest);
    };
    // So does an answer, once the script went on with it, unless a draw waits for it itself.
    const seen = new WeakSet();
    let questions = null;
    let waits = 0;
    const drawAfter = (answer) => {
      if (seen.has(answer)) return;
      seen.add(answer);
      answer.then(() => setTimeout(redrawAll), () => {});
    };
    const asking = (name) => (...question) => {
      if (name === "call" && !/\.get_\w+$/.test(question[0])) return ha.call(...question);
      const answer = onceIn(name, question, () => ha[name](...question));
      if (questions) questions.push(answer);
      else if (!waits) drawAfter(answer);
      return answer;
    };
    const own = Object.fromEntries([
      ...["state", "attr", "entity"].map((name) => [name, { value: reading(name) }]), ...["call", "history"].map((name) => [name, { value: asking(name) }]),
    ]);
    run((how) => {
      let notes = [];
      const again = draw(section ? `#${CSS.escape(id)}` : "[data-malu-root]", () => {
        read.forEach((of) => ha.state(of));
        const texts = new Set();
        saying = texts;
        questions = [];
        try {
          const drawing = how();
          if (drawing instanceof Promise) {
            waits += 1;
            drawing.finally(() => { waits -= 1; });
          } else {
            questions.forEach(drawAfter);
          }
        } finally {
          questions = null;
          saying = null;
          notes = told(texts, notes);
        }
      });
      draws.push(again);
      return again;
    }, Object.create(ha, own), card);
  }

  // Words at the top of the page until someone taps them. What a draw says every time stands there once, with the numbers of
  // the last, and is back after a tap only when the draw had nothing of the kind to say in between.
  let saying = null;
  const note = (text) => void (saying ? saying.add(text) : raised(text));
  const shapeOf = (text) => text.replace(/\d+(?:[.,:]\d+)*/g, "#");
  function told(texts, before) {
    const found = new Map();
    for (const like of [String, shapeOf]) {
      for (const text of texts) {
        const known = before.find((each) => !found.has(text) && ![...found.values()].includes(each) && like(each.textContent) === like(text));
        if (known) found.set(text, known);
      }
    }
    return Array.from(texts, (text) => {
      const said = found.get(text) ?? raised(text);
      setText(said, text);
      return said;
    });
  }
  function raised(text) {
    const notes = document.querySelector(".notes") ?? document.body.appendChild(made('<div class="notes" role="status"></div>'));
    const same = all(".note", notes).find((each) => each.textContent === text);
    if (same) return same;
    const said = made(`<button class="note">${esc(text)}</button>`);
    said.addEventListener("click", () => said.remove());
    notes.append(said);
    return said;
  }

  // What the parts give each other and scripts of one's own, each name once.
  const style = {};
  const share = (names) => {
    for (const [name, value] of Object.entries(names)) Object.defineProperty(style, name, { value, enumerable: true });
  };

  // Scripts written for Malu 0.2 name in TIMED the formats that read the clock; every value moves on with it now. Their steps
  // go through the whole page, and drawing() told them which elements were due; a step now runs only when it is due itself,
  // and then draws them all, as null has always asked for. What another part had for them they got from offered().
  const TIMED = new Set();
  const step = (act) => draw("html", () => act(null));
  const drawing = () => () => true;
  const offered = (name) => style[name];

  share({
    share, texts, html, all, editing, goBack, refuse, valid, exists, domainOf, friendly, listOf, set, setText, fill, made, esc, svg, lessMotion,
    still, MOVE, fadeIn, readJSON, atEdge, failed, waiting, recovered, HOUR, answers, onServer, setPicture, samples,
    STAND_INS, cover, LOCALE, T, formatter, decimal, whole, clock, listed, capital, mean, WEATHER, OPENINGS, DETECTIONS, number,
    temp, percent, word, named, isDate, moment, daysAgo, isDay, dayOf, when, left, stamp, lengthOf, STARTS, sinceOf, besides, isPower, isWarmth, isOpening, pausedBy, FORMATS, TELLS,
    topicOf, attempt, draw, redraw, unveil, OPENS, isLit, showChosen, supports, TINTS, TINT_OF, tintOf, attributes, live, grid, chips, nameOf, tile: tileMarkup,
    chip, chart, GONE, isGone, offered, TIMED, step, drawing, script, note,
  });

  // A part that comes before the core waits in window.maluStyle; one that comes later has the page drawn again.
  const queued = Array.isArray(window.maluStyle) ? window.maluStyle : [];
  window.maluStyle = Object.freeze({
    push: (part) => {
      attempt(() => part(style));
      redraw();
    },
  });
  queued.forEach(window.maluStyle.push);
})();
