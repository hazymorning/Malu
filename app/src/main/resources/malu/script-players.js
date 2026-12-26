// Malu script: players. What a speaker or a TV plays, and which player of Music Assistant plays for it.
(window.maluStyle ??= []).push((style) => {
  const {
    all, valid, exists, domainOf, friendly, setText, made, esc, svg, setPicture, cover, capital, number, word, FORMATS, draw,
    redraw, supports, live, grid, chips, tile: tileMarkup, chip, block, BUILDERS, T, texts, share,
  } = style;

  texts({
    de: {
      volume: "Lautstärke", volumeOf: (name) => `Lautstärke ${name}`, quieter: "Leiser", louder: "Lauter", source: "Quelle",
      previous: "Vorheriger Titel", playPause: "Wiedergabe oder Pause", next: "Nächster Titel",
      apps: {
        home: "Startbildschirm", screensaver: "Bildschirmschoner", settings: "Einstellungen", setup: "Einrichtung",
        installer: "App-Installation", permissions: "Berechtigungen", keyboard: "Tastatur", speech: "Sprachausgabe",
        remote: "Fernbedienung", notifications: "Benachrichtigungen", calendar: "Kalender", services: "Google-Dienste", system: "System",
      },
    },
    en: {
      volume: "Volume", volumeOf: (name) => `Volume of ${name}`, quieter: "Quieter", louder: "Louder", source: "Source",
      previous: "Previous", playPause: "Play or pause", next: "Next",
      apps: {
        home: "Home screen", screensaver: "Screensaver", settings: "Settings", setup: "Setup", installer: "App installer",
        permissions: "Permissions", keyboard: "Keyboard", speech: "Text-to-speech", remote: "Remote", notifications: "Notifications",
        calendar: "Calendar", services: "Google services", system: "System",
      },
    },
  });

  // Android reports an app by its package, such as com.netflix.ninja: APPS names it, keyed in lower case, and a process
  // after a colon counts as the app. Else the last word of the package that says something names it.
  const APPS = {
    "de.exaring.waipu": "Waipu TV", "de.swr.avp.ard.tv": "ARD Mediathek", "com.zdf.android.mediathek": "ZDF Mediathek",
    "tv.arte.plus7": "ARTE", "de.rtli.tvnow": "RTL+", "de.prosiebensat1digital.seventv": "Joyn", "tv.pluto.android": "Pluto TV",
    "com.netflix.ninja": "Netflix", "com.netflix.mediaclient": "Netflix", "com.netflix.tokenmanager": "Netflix",
    "com.amazon.amazonvideo.livingroom": "Prime Video", "com.amazon.avod.thirdpartyclient": "Prime Video",
    "com.disney.disneyplus": "Disney+", "de.sky.online": "WOW", "de.sky.bw": "Sky Go", "com.cbs.ca": "Paramount+",
    "com.cbs.ott": "Paramount+", "com.wbd.stream": "Max", "com.apple.atve.androidtv.appletv": "Apple TV", "com.dazn": "DAZN",
    "com.crunchyroll.crunchyroid": "Crunchyroll", "com.google.android.videos": "Google TV",
    "com.google.android.youtube": "YouTube", "com.google.android.youtube.tv": "YouTube",
    "com.google.android.youtube.tv.recommendations": "YouTube", "com.google.android.youtube.tvkids": "YouTube Kids",
    "com.google.android.youtube.tvmusic": "YouTube Music", "com.liskovsoft.smarttubetv": "YouTube",
    "com.liskovsoft.smarttubetv.beta": "YouTube", "com.spotify.music": "Spotify", "com.apple.android.music": "Apple Music",
    "com.amazon.mp3": "Amazon Music", "com.plexapp.android": "Plex", "tv.emby.embyatv": "Emby", "org.videolan.vlc": "VLC",
    "com.stremio.one": "Stremio", "com.valvesoftware.steamlink": "Steam Link", "com.limelight": "Moonlight",
    "com.google.android.apps.mediashell": "Google Cast", "com.android.vending": "Play Store",
    "com.google.android.katniss": "Google Assistant", "com.dolby.android.audio.service": "Dolby Audio",
  };
  // Google TV's own parts and services go by what they are.
  for (const [part, packages] of Object.entries({
    home: ["google tv launcher", "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.leanbacklauncher"],
    screensaver: ["com.google.android.apps.tv.dreamx"],
    settings: ["com.android.tv.settings"],
    setup: ["com.google.android.tungsten.setupwraith", "com.google.android.partnersetup"],
    installer: ["com.google.android.packageinstaller"],
    permissions: ["com.google.android.permissioncontroller"],
    keyboard: ["com.google.android.inputmethod.latin"],
    speech: ["com.google.android.tts"],
    remote: ["com.google.android.tv.remote.service", "com.google.android.tv.remotecontrol.logging", "com.google.android.tv.dfuservice"],
    notifications: ["de.cyberdream.androidtv.notifications.google"],
    calendar: ["com.google.android.syncadapters.calendar", "com.android.providers.calendar"],
    services: ["com.google.android.gms", "com.google.process.gapps", "com.google.process.gservices", "com.google.android.adservices.api",
      "com.google.android.configupdater", "com.google.android.rkpdapp"],
    system: ["com.android.systemui", "com.android.providers.tv", "com.google.android.audioproxy", "com.google.android.ext.services",
      "com.google.android.devicelockcontroller", "com.google.android.providers.media.module", "com.google.android.tv.axel",
      "com.mediatek.nfxservice", "android.process.media", "android.process.acore"],
  })) packages.forEach((name) => { APPS[name] = T.apps[part]; });
  const VAGUE = new Set(["com", "de", "org", "net", "io", "tv", "app", "apps", "android", "androidtv", "mobile", "client",
    "player", "ott", "service", "services", "google", "beta", "release", "prod", "main"]);
  const PACKAGE = /^[a-z][a-z0-9_]*(\.[a-z0-9_]+)+$/i;
  function appName(reported) {
    const text = String(reported ?? "").trim();
    const key = text.toLowerCase();
    const app = key.split(":")[0];
    const named = (Object.hasOwn(APPS, key) && APPS[key]) || (Object.hasOwn(APPS, app) && APPS[app]);
    if (named || !PACKAGE.test(app)) return named || text;
    const last = app.split(".").reverse().find((part) => !VAGUE.has(part) && /[a-z]/.test(part));
    return last ? capital(last) : text;
  }
  // A speaker can have a twin, Music Assistant's player of the same device, which its row among the speakers names with
  // data-twin. While the twin plays from its queue, the twin is what plays; the device keeps its volume and sources.
  let twins = null;
  const pairs = () => {
    if (twins) return twins;
    twins = { of: new Map(), device: new Map() };
    for (const row of all("[data-speaker][data-twin]")) {
      const { speaker, twin } = row.dataset;
      if (!valid(speaker) || !valid(twin) || speaker === twin) continue;
      twins.of.set(speaker, twin);
      twins.device.set(twin, speaker);
    }
    return twins;
  };
  const deviceOf = (id) => pairs().device.get(id) ?? id;
  // The card with those rows goes in before the page appears, so that a speaker shows what plays from the first frame on.
  dispatchEvent(new CustomEvent("malu-place", { detail: { selector: "[data-speaker][data-twin]" } }));
  // A card may bring who plays for whom, or have left with it.
  addEventListener("malu-modules", (event) => {
    const { modules } = event.detail;
    if (modules.length && !modules.some((module) => module.querySelector("[data-twin]"))) return;
    twins = null;
    redraw();
  });

  const SOUNDING = new Set(["playing", "paused", "buffering"]);
  function controlOf(id) {
    const device = deviceOf(id);
    const twin = pairs().of.get(device);
    if (!twin || !SOUNDING.has(ha.state(twin))) return device;
    const app = ha.attr(twin, "app_id");
    const source = ha.attr(twin, "source");
    const queue = (app === undefined && source === undefined) || app === "music_assistant" || /^music assistant/i.test(String(source ?? ""));
    return queue ? twin : device;
  }

  // What plays goes without a word for it; what only rests has one.
  const PLAYING = new Set(["playing", "paused"]);
  FORMATS.media = (entity) => {
    const { state, attributes } = ha.entity(controlOf(entity.entity_id)) ?? entity;
    const { media_title: title, media_artist: artist, app_name: app, source } = attributes;
    if (PLAYING.has(state) && title) return (state === "paused" ? [word(state), title] : [title, artist]).filter(Boolean).join(" · ");
    return ["playing", "on"].includes(state) && (app || source) ? appName(app || source) : word(state);
  };

  const stepKey = (direction) => `<button class="step-key" data-step="${direction}"`
    + ` aria-label="${esc(direction < 0 ? T.quieter : T.louder)}">${svg(direction < 0 ? "minus" : "plus")}</button>`;
  const levelRow = (options) => `<div class="level-row">${stepKey(-1)}${tileMarkup({ ...options, wide: true })}${stepKey(1)}</div>`;

  const PLAYER_KEYS = {
    previous: [["previous"], "media_previous_track", T.previous, svg("prev")],
    playPause: [["pause", "play"], "media_play_pause", T.playPause, svg("play", "when-paused") + svg("pause", "when-playing")],
    next: [["next"], "media_next_track", T.next, svg("next")],
  };
  function playerKey(id, kind, look) {
    const [features, action, label, icons] = PLAYER_KEYS[kind];
    if (!features.some((feature) => supports(id, feature))) return "";
    return `<button class="${look}" data-entity="${esc(id)}" data-action="media_player.${action}" aria-label="${esc(label)}">${icons}</button>`;
  }

  function mediaLines(entity) {
    const a = entity.attributes;
    const name = String(friendly(entity.entity_id));
    const app = a.app_name && appName(a.app_name);
    const title = String(a.media_title || app || a.source || name);
    const second = [a.media_title && (a.media_artist || a.media_album_artist || a.media_series_title), app, a.source, name]
      .map((text) => String(text || "").trim()).find((text) => text && text !== title);
    return [title, second || word(entity.state)];
  }
  function nowPlaying(now) {
    const id = now.dataset.now;
    const entity = valid(id) ? ha.entity(id) : null;
    const [title, second] = entity ? mediaLines(entity) : ["–", String(friendly(id))];
    setText(now.querySelector(".title"), title);
    setText(now.querySelector(".status"), second);
    setPicture(now.querySelector(".cover img"), entity && cover(entity.attributes));
  }
  draw("[data-now]", nowPlaying);

  // A part can give a player another icon and other keys in place of those it says it has.
  function mediaBlocks(state, entity, { icon, keys } = {}) {
    const [id, ...listed] = state.ids;
    const device = deviceOf(id);
    const control = controlOf(device);
    const a = ha.entity(device)?.attributes ?? entity.attributes;
    const transport = keys ?? playerKey(control, "previous", "round") + playerKey(control, "playPause", "round main") + playerKey(control, "next", "round");
    const parts = [block("", `<div class="now" data-now="${esc(control)}"><span class="cover">${svg(icon ?? (a.device_class === "tv" ? "tv" : "music"))}<img alt=""></span>`
      + `<span class="text"><span class="title"></span><span class="status"></span></span></div>`
      + `<div class="progress" data-playback="${esc(control)}" data-idle><span></span></div><div class="times" data-idle><span></span><span></span></div>`
      + (transport ? `<div class="transport">${transport}</div>` : ""), "now")];
    if (supports(device, "turnOn") || supports(device, "turnOff")) {
      parts.push(block("", grid([tileMarkup({ id: device, action: "media_player.toggle", tint: "media", icon: "power", name: T.power, status: live(device, "state") })]), "power"));
    }
    // A player can name the one that sets its volume, such as a sound bar for a TV, among its data-info; the row then
    // bears that player's name.
    const volume = listed.findLast((each) => domainOf(each) === "media_player" && number(ha.attr(each, "volume_level")) !== null)
      ?? (number(a.volume_level) !== null ? device : null);
    if (volume) {
      const own = volume === device;
      const name = own ? T.volume : String(friendly(volume));
      parts.push(block(T.volume, grid([levelRow({
        id: volume, tint: "media", icon: "volume", name, status: live(volume, "volume"), meter: true,
        drag: "volume", fill: true, extra: { "aria-label": own ? name : T.volumeOf(name) },
      })]), "volume"));
    }
    const sources = a.source_list;
    if (Array.isArray(sources) && sources.length > 1) {
      parts.push(block(T.source, chips(sources.map((source) => chip({ id: device, action: "media_player.select_source", params: { source }, label: source, match: { attribute: "source", value: source } }))), "sources"));
    }
    return parts;
  }
  BUILDERS.media_player = mediaBlocks;

  const playtime = (seconds) => {
    const total = Math.max(0, Math.floor(seconds));
    const hours = Math.floor(total / 3600);
    const minutes = Math.floor((total % 3600) / 60);
    const rest = String(total % 60).padStart(2, "0");
    return hours ? `${hours}:${String(minutes).padStart(2, "0")}:${rest}` : `${minutes}:${rest}`;
  };
  function timeline(id) {
    if (!valid(id)) return null;
    const state = ha.state(id);
    const duration = number(ha.attr(id, "media_duration"));
    let position = number(ha.attr(id, "media_position"));
    if (!(duration > 0) || position === null || !PLAYING.has(state)) return null;
    const since = Date.parse(ha.attr(id, "media_position_updated_at"));
    if (state === "playing" && since) position += (Date.now() - since) / 1000;
    position = Math.min(duration, Math.max(0, position));
    return { duration, position, running: state === "playing" };
  }
  // A playback bar, and the times beside it, move on each second while the title plays and they are in sight. Gliding, the
  // bar would have the whole page drawn in every frame for a pixel or two a second.
  const ticks = new WeakMap();
  function progress(bar) {
    const line = timeline(bar.dataset.playback);
    clearTimeout(ticks.get(bar));
    bar.toggleAttribute("data-idle", !line);
    bar.firstElementChild.style.transform = line ? `scaleX(${(line.position / line.duration).toFixed(4)})` : "";
    const times = bar.nextElementSibling?.matches(".times") ? bar.nextElementSibling : null;
    times?.toggleAttribute("data-idle", !line);
    if (!line) return;
    setText(times?.firstElementChild, playtime(line.position));
    setText(times?.lastElementChild, playtime(line.duration));
    if (line.running) ticks.set(bar, setTimeout(progressAgain, 1000 - (line.position % 1) * 1000, bar));
  }
  const progressAgain = draw("[data-playback]", progress);

  // A playing speaker's tile shows its cover: small in the place of its icon, and faintly over the whole tile. Sliders,
  // source keys and the more-info view's own tiles stay as they are.
  function tileCover(tile) {
    const id = tile.dataset.entity;
    const control = controlOf(id);
    const picture = exists(control) && ha.state(control) === "playing" ? cover(ha.entity(control).attributes) ?? cover(ha.entity(id)?.attributes ?? {}) : null;
    let thumb = tile.querySelector(":scope > .thumb");
    if (picture && !thumb) {
      thumb = made('<span class="thumb" aria-hidden="true"><img alt=""></span>');
      tile.prepend(thumb);
    }
    if (!thumb) return;
    setPicture(thumb.firstElementChild, picture);
    const shown = thumb.firstElementChild.getAttribute("src");
    const look = shown ? `url(${JSON.stringify(new URL(shown, location.href).href)})` : "";
    if (tile.style.getPropertyValue("--cover") !== look) tile.style.setProperty("--cover", look);
  }
  draw(".tile[data-entity^='media_player.']:not([data-drag], [data-match], .info *)", tileCover);

  share({ appName, deviceOf, controlOf, SOUNDING, levelRow, playerKey });
});
