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
  // Answers of Home Assistant beyond the states, such as the past of an entity. The function that answers returns gives the
  // last answer to a question at once, to everything that shows it, and asks again once that is older than fresh, where may
  // allows it; told hears when a question ends. Without an answer it gives undefined, or null while it waits after a failure.
  // With kept the phone keeps the answers, under the same name, for the next start; kept gives what of one may still show.
  function answers(name, ask, { fresh = HOUR, kept = null, told }) {
    const known = new Map();
    const asked = new Set();
    for (const [question, { answer, until } = {}] of Object.entries((kept && readJSON(localStorage, name, (value) => value instanceof Object)) ?? {})) {
      const usable = kept(answer);
      if (usable !== undefined) known.set(question, { answer: usable, until });
    }
    return (question, may = true) => {
      const { answer, until = 0 } = known.get(question) ?? {};
      const key = `${name} ${question}`;
      if (may && until <= Date.now() && !asked.has(question) && !waiting(key)) {
        asked.add(question);
        ask(question).then((next) => {
          recovered(key);
          known.set(question, { answer: next, until: Date.now() + fresh });
          if (kept) localStorage.setItem(name, JSON.stringify(Object.fromEntries(known)));
        }, () => failed(key)).finally(() => {
          asked.delete(question);
          told();
        });
      }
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
  // A picture goes by its address without what changes with each request, a token or a camera's count, so that one that
  // failed waits whatever its next address is.
  const pictureName = (source) => source.replace(/([?&])(?:token|t)=[^&#]*/g, "$1");
  const pictureSource = (picture) => {
    const source = picture ? throughApp(String(picture)) : null;
    return source && !waiting(pictureName(source)) ? source : null;
  };
  const pictures = new WeakMap();
  const setPicture = (image, picture) => {
    const source = pictureSource(picture);
    if (!image || image.getAttribute("src") === source) return;
    if (source) {
      pictures.set(image, pictureName(source));
      image.src = source;
    } else {
      image.removeAttribute("src");
    }
  };

  // A picture drawn eight by eight, once for each address, or null where the page may not read it.
  const sampled = new Map();
  let sampler = null;
  const samples = (image) => {
    const name = pictures.get(image);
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
  const flat = (image) => {
    const data = samples(image);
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
  const cover = (a) => [a.entity_picture_local, a.entity_picture]
    .find((picture) => onServer(picture) && !judged.get(pictureName(picture)) && !STAND_INS.some((stand) => stand.test?.(picture)));
  document.addEventListener("load", ({ target: image }) => {
    const name = pictures.get(image);
    if (!name) return;
    recovered(name);
    if (!image.closest(".cover, .thumb, .art")) return;
    if (!judged.has(name)) judged.set(name, STAND_INS.some((stand) => typeof stand === "function" && stand(image)));
    if (!judged.get(name)) return;
    image.removeAttribute("src");
    redraw();
  }, true);
  // Pictures that others put into the page stay theirs.
  document.addEventListener("error", ({ target: image }) => {
    if (!pictures.has(image)) return;
    failed(pictures.get(image));
    image.removeAttribute("src");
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
        auto: "Automatik", docked: "Angedockt", cleaning: "Saugt", returning: "Fährt zurück", open: "Offen",
        closed: "Geschlossen", opening: "Öffnet", closing: "Schließt", locked: "Verriegelt", unlocked: "Entriegelt",
        locking: "Verriegelt gerade", unlocking: "Entriegelt gerade", jammed: "Klemmt", error: "Fehler", home: "Zuhause",
        not_home: "Unterwegs", active: "Läuft", unavailable: "Nicht erreichbar", unknown: "Unbekannt", sunny: "Sonnig",
        "clear-night": "Klar", partlycloudy: "Teils bewölkt", cloudy: "Bewölkt", rainy: "Regen", pouring: "Starkregen",
        snowy: "Schnee", "snowy-rainy": "Schneeregen", fog: "Nebel", hail: "Hagel", lightning: "Gewitter",
        "lightning-rainy": "Gewitter", windy: "Windig", "windy-variant": "Windig", exceptional: "Ungewöhnlich",
        inactive: "Aus", ready: "Bereit", delayedstart: "Startet später", run: "Läuft", pause: "Pausiert",
        actionrequired: "Bitte nachsehen", finished: "Fertig", aborting: "Bricht ab", charging: "Lädt",
        backed_up: "Gesichert", pending: "Ausstehend", backing_up: "Sichert",
      },
      presets: {
        none: "Keins", eco: "Eco", away: "Abwesend", boost: "Boost", comfort: "Komfort", home: "Zuhause", sleep: "Schlafen",
        activity: "Aktiv", manual: "Manuell", schedule: "Zeitplan", normal: "Normal", natural: "Natürlich", smart: "Smart",
        breeze: "Brise", quiet: "Leise", silent: "Still", balanced: "Ausgewogen", standard: "Standard", strong: "Stark",
        max_plus: "Max+", gentle: "Sanft", custom: "Eigene",
      },
      today: "Heute", tomorrow: "Morgen", yesterday: "gestern", minutesAgo: (n) => `vor ${n} Min.`,
      hoursAgo: (n) => `vor ${n} Std.`, daysAgo: (n) => `vor ${n} Tagen`, minutesLeft: (n) => `noch ${n} Min.`,
      almostDone: "Gleich fertig", last: (when) => `Zuletzt ${when}`, never: "Noch nie", since: (stamp) => `Seit ${stamp}`,
      target: (degrees) => `Ziel ${degrees}`,
      binary: {
        detection: ["Erkannt", "Frei"], connectivity: ["Verbunden", "Getrennt"], plug: ["Eingesteckt", "Ausgesteckt"],
        lock: ["Entriegelt", "Verriegelt"], battery: ["Schwach", "Normal"], battery_charging: ["Lädt", "Lädt nicht"],
        moisture: ["Nass", "Trocken"], cold: ["Kalt", "Normal"], heat: ["Heiß", "Normal"], light: ["Hell", "Dunkel"],
        moving: ["In Bewegung", "In Ruhe"], running: ["Läuft", "Läuft nicht"], safety: ["Unsicher", "Sicher"], problem: ["Problem", "OK"],
      },
      noEvents: "Keine Termine", muted: "Stumm", count: (n) => `${n} aktiv`, allOff: "Alles aus",
      countLabel: (label, n) => `${label}, ${n} aktiv`, history: "Verlauf", run: "Ausführen", power: "Ein und aus",
      classes: {
        temperature: "Temperatur", humidity: "Luftfeuchte", power: "Leistung", energy: "Energie", battery: "Akku",
        illuminance: "Helligkeit", pressure: "Luftdruck", carbon_dioxide: "CO₂", pm25: "Feinstaub", voltage: "Spannung",
        current: "Stromstärke", moisture: "Feuchte", speed: "Geschwindigkeit",
      },
      onWord: "an", alwaysOff: "Die ganze Zeit aus", pause: "Pause", dock: "Zur Station", turnOn: "Einschalten", turnOff: "Ausschalten",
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
        home: "Home", not_home: "Away", active: "Running", unavailable: "Unavailable", unknown: "Unknown", sunny: "Sunny",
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
      almostDone: "Almost done", last: (when) => `Last ${when}`, never: "Never", since: (stamp) => `Since ${stamp}`,
      target: (degrees) => `Target ${degrees}`,
      binary: {
        detection: ["Detected", "Clear"], connectivity: ["Connected", "Disconnected"], plug: ["Plugged in", "Unplugged"],
        lock: ["Unlocked", "Locked"], battery: ["Low", "Normal"], battery_charging: ["Charging", "Not charging"],
        moisture: ["Wet", "Dry"], cold: ["Cold", "Normal"], heat: ["Hot", "Normal"], light: ["Light", "Dark"],
        moving: ["Moving", "Still"], running: ["Running", "Not running"], safety: ["Unsafe", "Safe"], problem: ["Problem", "OK"],
      },
      noEvents: "No events", muted: "Muted", count: (n) => `${n} on`, allOff: "All off",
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

  // Numbers as the page's language writes them, with a true minus sign.
  const numbers = (maximumFractionDigits) => {
    const written = new Intl.NumberFormat(LOCALE, { maximumFractionDigits });
    return { format: (value) => written.format(value).replace("-", "\u2212") };
  };
  const decimal = numbers(1);
  const whole = numbers(0);
  const date = new Intl.DateTimeFormat(LOCALE, { weekday: "short", day: "numeric", month: "short" });
  const clock = new Intl.DateTimeFormat(LOCALE, { hour: "2-digit", minute: "2-digit" });
  const listed = new Intl.ListFormat(LOCALE, { type: "conjunction" });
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
  // Whether a moment falls on today, or on the day that many days from it.
  const isDay = (at, ahead = 0) => {
    const day = new Date();
    day.setDate(day.getDate() + ahead);
    return new Date(at).toDateString() === day.toDateString();
  };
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
  // What on and off mean for a binary sensor, by its device class.
  const binaryWords = ({ device_class: kind }) => (OPENINGS.has(kind) ? [word("open"), word("closed")]
    : T.binary[DETECTIONS.has(kind) ? "detection" : kind] ?? [word("on"), word("off")]);

  const FORMATS = {
    raw: (entity, value) => value ?? "–",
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
    last: (entity, value) => (value && !isNaN(moment(value)) ? T.last(when(value)) : T.never),
    light: (entity) => {
      if (entity.state !== "on") return word(entity.state);
      const brightness = entity.attributes.brightness;
      return number(brightness) === null ? word("on") : percent((brightness / 255) * 100);
    },
    fan: (entity) => {
      if (entity.state !== "on") return word(entity.state);
      const share = number(entity.attributes.percentage);
      return share === null || share === 0 ? word("on") : `${word("on")} · ${percent(share)}`;
    },
    thermostat: (entity) => {
      const a = entity.attributes;
      const now = temp(a.current_temperature);
      if (entity.state === "off") return `${now} · ${word("off")}`;
      const doing = ["heating", "cooling"].includes(a.hvac_action) ? ` · ${word(a.hvac_action)}` : "";
      const range = number(a.temperature) === null && number(a.target_temp_low) !== null;
      return `${now} · ${T.target(range ? T.range(temp(a.target_temp_low), temp(a.target_temp_high)) : temp(a.temperature))}${doing}`;
    },
    heating: (entity) => {
      const a = entity.attributes;
      if (entity.state === "off") return `${temp(a.current_temperature)} · ${word("off")}`;
      return number(a.temperature) === null ? `${temp(a.current_temperature)} · ${word(entity.state)}` : `${temp(a.current_temperature)} → ${temp(a.temperature)}`;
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
    opening: (entity) => (entity.state === "on" ? word("open") : entity.state === "off" ? word("closed") : word(entity.state)),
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
      return message ? `${message} · ${when(start, allDay === true)}` : T.noEvents;
    },
  };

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
  }

  // Groups count by their members, each device once; an entity followed by >n counts while its number is above n.
  function counted(list) {
    const seen = new Set();
    let total = 0;
    const visit = (id, above) => {
      if (seen.has(id) || !valid(id)) return;
      seen.add(id);
      const members = ha.attr(id, "entity_id");
      if (Array.isArray(members) && members.length) return members.forEach((member) => visit(member, above));
      const state = ha.state(id);
      if (above === undefined ? ha.active(state) : number(state) !== null && Number(state) > Number(above)) total++;
    };
    for (const item of String(list ?? "").split(/\s+/)) {
      const [, id, above] = item.match(/^([^>]+)(?:>(-?\d+(?:\.\d+)?))?$/) || [];
      visit(id, above);
    }
    return total;
  }

  // A menu key without a label of its own is named by what it holds, its count included.
  const labelOf = (key) => (key.dataset.label ??= key.getAttribute("aria-label") ?? "");

  function count(element) {
    const n = counted(element.dataset.count);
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
      setText(element, n ? (element.dataset.unit ? `${n} ${element.dataset.unit}` : T.count(n)) : element.dataset.none || T.allOff);
      element.closest(".room")?.classList.toggle("on", n > 0);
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
  // The entities that anything in sight has read. A change of any other needs no pass.
  const known = new Set();
  // The entities changed since the last pass, or null to draw everything.
  let changed = null;
  // Whether elements came or went, or a step finds others, since they were last looked up.
  let moved = true;
  let started = false;
  let frame = 0;
  function draw(selector, how, { last = false } = {}) {
    const step = { selector, how, last, drawn: new Map() };
    steps.push(step);
    moved = true;
    if (started) watch();
    schedule();
    return (element) => {
      for (const each of element instanceof Element ? [element] : step.drawn.keys()) if (step.drawn.has(each)) step.drawn.set(each, null);
      schedule();
    };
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
  const watch = () => changes.observe(document.body, {
    childList: true, subtree: true, attributeOldValue: true,
    attributeFilter: [...new Set(steps.map(({ selector }) => selector).join().match(/data-[\w-]+/g))],
  });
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
        const ids = ha.reads(() => attempt(() => step.how(element)));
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
  const isLit = (tile) => tile.matches(".on, [data-active]:not([data-match])");
  // What shows a choice is lit while the choice holds, and a button that makes it says so to screen readers; one that opens
  // a more-info view does not switch anything.
  const showChosen = (element, on) => {
    element.classList.toggle("on", on);
    if (element.matches(`:is(button, [role='button']):not(${OPENS})`)) element.setAttribute("aria-pressed", String(on));
  };

  // The keys of a choice, one for each option its entity offers.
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
      pause: 1, volume: 4, mute: 8, previous: 16, next: 32, turnOn: 128, turnOff: 256, source: 2048, play: 16384,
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

  function nameOf(id, where) {
    const card = all(`[data-entity="${CSS.escape(id)}"]`).find((element) => !element.closest(".info, .sheet") && element.querySelector(".name"));
    const own = card?.querySelector(".name")?.textContent.trim();
    if (own) return own;
    const text = String(friendly(id));
    const shorter = where ? text.replace(new RegExp(where.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "i"), " ").replace(/\s+/g, " ").trim() : text;
    return shorter || text;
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
  // that count as on, word and none for what a band says of them, and bars with its own attribute and states for an entity
  // whose hours stand as bars behind a line.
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
  draw(".menu-bar :is(a, button)", labelOf);

  ha.on("*", (entity, previous, id) => mark(id));
  // Every value moves on with the clock, and reads that failed are tried again after their wait.
  setInterval(redraw, 30000);
  const again = () => {
    if (document.visibilityState !== "visible") return;
    failures.clear();
    redraw();
  };
  document.addEventListener("visibilitychange", again);
  addEventListener("online", again);

  // The first pass comes once every part is there, right before the page appears.
  document.addEventListener("DOMContentLoaded", () => {
    started = true;
    watch();
    pass();
  }, { capture: true, once: true });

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
    share, texts, html, all, editing, goBack, refuse, valid, exists, domainOf, friendly, listOf, setText, fill, made, esc, svg, lessMotion,
    still, MOVE, readJSON, atEdge, failed, waiting, recovered, HOUR, answers, onServer, pictureSource, setPicture, samples,
    STAND_INS, cover, LOCALE, T, decimal, whole, clock, listed, capital, mean, WEATHER, OPENINGS, DETECTIONS, number,
    temp, percent, word, named, isDate, moment, isDay, dayOf, when, left, stamp, FORMATS, attempt, draw, redraw, unveil,
    OPENS, isLit, showChosen, supports, TINTS, TINT_OF, tintOf, attributes, live, grid, chips, nameOf, tile: tileMarkup,
    chip, chart, GONE, offered, TIMED, step, drawing,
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
