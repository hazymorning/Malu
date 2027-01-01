// Malu script: players. What a speaker or a TV plays, and which player of Music Assistant plays for it.
(window.maluStyle ??= []).push((style) => {
  const {
    all, valid, exists, domainOf, friendly, set, setText, made, esc, svg, setPicture, fadeIn, cover, capital, number, word, FORMATS, draw,
    redraw, refuse, supports, attributes, live, grid, chips, tile: tileMarkup, chip, block, BUILDERS, T, texts, share,
  } = style;

  texts({
    de: {
      volume: "Lautstärke", volumeOf: (name) => `Lautstärke ${name}`, quieter: "Leiser", louder: "Lauter", source: "Quelle",
      previous: "Vorheriger Titel", playPause: "Abspielen oder pausieren", next: "Nächster Titel",
      back: "10 Sekunden zurück", ahead: "30 Sekunden vor",
      remote: ["Hoch", "Links", "OK", "Rechts", "Runter", "Zurück", "Startbildschirm"],
      apps: {
        home: "Startbildschirm", screensaver: "Bildschirmschoner", settings: "Einstellungen", setup: "Einrichtung",
        installer: "App-Installation", permissions: "Berechtigungen", keyboard: "Tastatur", speech: "Sprachausgabe",
        remote: "Fernbedienung", notifications: "Benachrichtigungen", calendar: "Kalender", services: "Google-Dienste", system: "System",
      },
    },
    en: {
      volume: "Volume", volumeOf: (name) => `Volume of ${name}`, quieter: "Quieter", louder: "Louder", source: "Source",
      previous: "Previous", playPause: "Play or pause", next: "Next", back: "Back 10 seconds", ahead: "Forward 30 seconds",
      remote: ["Up", "Left", "OK", "Right", "Down", "Back", "Home screen"],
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

  // A book or an episode is one long title, which another title would end: there the keys jump some seconds, as those of Music
  // Assistant do.
  const SPOKEN = /(^|:\/\/)(audiobook|podcast)/;
  const isSpoken = (id) => supports(id, "seek") && ["media_content_type", "media_content_id"].some((name) => SPOKEN.test(ha.attr(id, name)));
  const PLAYER_KEYS = {
    previous: { needs: ["previous"], action: "media_player.media_previous_track", label: T.previous, icon: "prev" },
    playPause: { needs: ["pause", "play"], action: "media_player.media_play_pause", label: T.playPause },
    next: { needs: ["next"], action: "media_player.media_next_track", label: T.next, icon: "next" },
  };
  const JUMP_KEYS = {
    previous: { needs: ["seek"], jump: -10, label: T.back, icon: "back-10" },
    next: { needs: ["seek"], jump: 30, label: T.ahead, icon: "forward-30" },
  };
  const keyOf = (id, kind) => (isSpoken(id) && JUMP_KEYS[kind]) || PLAYER_KEYS[kind];
  function playerKey(id, kind, look) {
    const { needs, action, jump, label, icon } = keyOf(id, kind);
    if (!needs.some((feature) => supports(id, feature))) return "";
    return `<button class="${look}"${attributes({ "data-entity": id, "data-action": action, "data-jump": jump, "aria-label": label })}>`
      + `${icon ? svg(icon) : svg("play", "when-paused") + svg("pause", "when-playing")}</button>`;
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
  // What a player plays is known until its title ends; for a radio, which has no end, and for a pause, ten minutes count.
  const OPEN_END = 6e5;
  function knownUntil(id) {
    const entity = valid(id) ? ha.entity(id) : null;
    if (!SOUNDING.has(entity?.state)) return Infinity;
    const { media_duration: duration, media_position: position, media_position_updated_at: since } = entity.attributes;
    const left = entity.state !== "paused" && duration > 0 ? (duration - (number(position) ?? 0)) * 1000 : OPEN_END;
    return Date.parse(since ?? entity.last_updated) + left;
  }
  const isOver = (id) => ha.live === false && Date.now() > knownUntil(id);
  // Shows in a holder what a player plays: its picture and, in the same moment, its words. Once that is over, both stay empty
  // until Home Assistant tells what plays now, and the picture the app opens with leaves them out.
  function setPlaying(holder, id, picture, say) {
    const over = isOver(id);
    const until = knownUntil(id);
    const parts = all(".cover, .text, .art, .words", holder);
    for (const part of parts) set(part, "data-passing", until < Infinity ? String(until) : null);
    setPicture(holder.querySelector(".cover img, .art img"), over ? null : picture, () => {
      say();
      if (holder.hasAttribute("data-over") && !over) parts.forEach(fadeIn);
      holder.toggleAttribute("data-over", over);
    });
  }
  const redrawn = [];
  addEventListener("malu-live", () => redrawn.forEach((again) => again()));

  function nowPlaying(now) {
    const id = now.dataset.now;
    const entity = valid(id) ? ha.entity(id) : null;
    setPlaying(now, id, entity && cover(entity.attributes), () => {
      const [title, second] = entity ? mediaLines(entity) : ["–", String(friendly(id))];
      setText(now.querySelector(".title"), title);
      setText(now.querySelector(".status"), second);
    });
  }
  redrawn.push(draw("[data-now]", nowPlaying));

  // The keys of the remote that the card of a TV names in data-remote, with its commands for up, left, OK, right, down, back
  // and home, as far as it has them: the arrows around OK, and the two others beside them.
  const REMOTE_ICONS = ["up", "left", "", "right", "down", "return", "home"];
  function remotePad(named = "") {
    const [remote, ...commands] = named.trim().split(/\s+/);
    if (!valid(remote) || commands.length < 5) return "";
    const [up, left, ok, right, down, back = "", home = ""] = REMOTE_ICONS.map((icon, i) => commands[i] && `<button class="tile key${icon ? "" : " main"}"`
      + `${attributes({ "data-action": "remote.send_command", "data-params": { entity_id: remote, command: commands[i] }, "aria-label": icon && T.remote[i] })}>${icon ? svg(icon) : esc(T.remote[i])}</button>`);
    return `<div class="pad-corners">${back}<div class="pad">${up}${left}${ok}${right}${down}</div>${home}</div>`;
  }

  // A part can give a player another icon, other keys and another action for its power, in place of those it says it has.
  function mediaBlocks(state, entity, { icon, keys, power } = {}) {
    const [id, ...listed] = state.ids;
    const device = deviceOf(id);
    const control = controlOf(device);
    const a = ha.entity(device)?.attributes ?? entity.attributes;
    const switches = power || supports(device, "turnOn") || supports(device, "turnOff");
    const transport = keys ?? playerKey(control, "previous", "round") + playerKey(control, "playPause", "round main") + playerKey(control, "next", "round");
    const parts = [block("", `<div class="now" data-now="${esc(control)}"><span class="cover">${svg(icon ?? (a.device_class === "tv" ? "tv" : "music"))}<img alt=""></span>`
      + `<span class="text"><span class="title"></span><span class="status"></span></span>${switches ? `<button class="tile key media"${attributes({
        "data-entity": device, "data-action": power ?? "media_player.toggle", "aria-label": T.power })}>${svg("power")}</button>` : ""}</div>`
      + `<div class="progress" data-playback="${esc(control)}" data-idle><span></span></div><div class="times" data-idle><span></span><span></span></div>`
      + (transport ? `<div class="transport">${transport}</div>` : ""), "now")];
    // A player can name the one that sets its volume, such as a sound bar for a TV, among its data-info; the row then
    // bears that player's name.
    const volume = listed.findLast((each) => domainOf(each) === "media_player" && number(ha.attr(each, "volume_level")) !== null)
      ?? (number(a.volume_level) !== null ? device : null);
    if (volume) {
      const own = volume === device;
      const name = own ? T.volume : String(friendly(volume));
      parts.push(block("", grid([levelRow({
        id: volume, tint: "media", icon: "volume", name, status: live(volume, "volume"), meter: true,
        drag: "volume", fill: true, extra: { "aria-label": own ? name : T.volumeOf(name) },
      })]), "volume"));
    }
    const pad = remotePad(state.remote);
    if (pad) parts.push(block("", pad, "remote"));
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
  // Where a jump led shows at once, and the next one counts from there, until the player has had the time to tell its place.
  const JUMP_WAIT = 4000;
  let jumped = null;
  function timeline(id) {
    if (!valid(id)) return null;
    const state = ha.state(id);
    const duration = number(ha.attr(id, "media_duration"));
    const jump = jumped?.id === id && jumped.title === ha.attr(id, "media_title") && Date.now() - jumped.at < JUMP_WAIT ? jumped : null;
    let position = jump ? jump.position : number(ha.attr(id, "media_position"));
    if (!(duration > 0) || position === null || !PLAYING.has(state)) return null;
    const since = jump ? jump.at : Date.parse(ha.attr(id, "media_position_updated_at"));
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
  document.addEventListener("click", (event) => {
    const key = event.target.closest?.("[data-jump]");
    if (!key || event.defaultPrevented) return;
    const id = key.dataset.entity;
    const line = timeline(id);
    if (!line) return refuse(key);
    const position = Math.round(Math.min(line.duration, Math.max(0, line.position + Number(key.dataset.jump))));
    jumped = { id, title: ha.attr(id, "media_title"), position, at: Date.now() };
    progressAgain();
    ha.haptic();
    ha.call("media_player.media_seek", { seek_position: position }, { entity_id: id }).catch(() => {
      jumped = null;
      progressAgain();
      refuse(key);
    });
  });

  // A playing speaker's tile shows its cover: small in the place of its icon, and faintly over the whole tile. Sliders,
  // source keys and the more-info view's own tiles stay as they are.
  function tileCover(tile) {
    const id = tile.dataset.entity;
    const control = controlOf(id);
    const plays = exists(control) && ha.state(control) === "playing" && !isOver(control);
    const picture = plays ? cover(ha.entity(control).attributes) ?? cover(ha.entity(id)?.attributes ?? {}) : null;
    let thumb = tile.querySelector(":scope > .thumb");
    if (picture && !thumb) {
      thumb = made('<span class="thumb" aria-hidden="true"><img alt=""></span>');
      tile.prepend(thumb);
    }
    const image = thumb?.firstElementChild;
    if (image) setPicture(image, picture, () => {
      const look = image.hasAttribute("src") ? `url(${JSON.stringify(image.src)})` : "";
      if (tile.style.getPropertyValue("--cover") !== look) tile.style.setProperty("--cover", look);
    });
  }
  redrawn.push(draw(".tile[data-entity^='media_player.']:not([data-drag], [data-match], .info *)", tileCover));

  share({ appName, deviceOf, controlOf, SOUNDING, levelRow, isSpoken, keyOf, playerKey, setPlaying });
});
