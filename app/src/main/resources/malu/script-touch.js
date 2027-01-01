// Malu script: touch. Sliders, holding, keys that step, the question before a tap, and surfaces that a finger pulls down.
(window.maluStyle ??= []).push((style) => {
  const {
    html, refuse, valid, exists, domainOf, friendly, set, setText, made, esc, svg, atEdge, number, percent, word, draw, redraw,
    isLit, tintOf, tile: tileMarkup, T, share,
  } = style;

  // What a slider sets, by its data-drag. The level is an attribute of its entity, out of most, and goes out as the data of an
  // action; a kind of a part tells its level itself, as a share, and may take a new one with set. Minus and plus move it by
  // its stride, a percent unless it names one, and zero is the word for none. A kind with paint draws a share itself, or that
  // there is none, in place of the second line, and one with a rim goes to where the finger is: it begins and ends that far
  // from its sides.
  const DRAG = {
    light: { attribute: "brightness", most: 255, action: "light.turn_on", data: (share) => ({ brightness_pct: Math.round(share * 100) }),
      zero: () => word("off") },
    volume: { attribute: "volume_level", most: 1, action: "media_player.volume_set", data: (share) => ({ volume_level: Math.round(share * 100) / 100 }) },
    fan: { attribute: "percentage", most: 100, action: "fan.set_percentage", data: (share) => ({ percentage: Math.round(share * 100) }),
      zero: () => word("off"), stride: (id) => (number(ha.attr(id, "percentage_step")) || 1) / 100 },
    cover: { attribute: "current_position", most: 100, action: "cover.set_cover_position", data: (share) => ({ position: Math.round(share * 100) }),
      zero: () => word("closed") },
  };
  const dragAs = (kind, how) => {
    DRAG[kind] = how;
  };
  // What a finger or a key moves: a slider, the level of an entity, or both; null where nothing sets it.
  function leverOf(slider, id = slider?.dataset.entity) {
    const how = slider ? DRAG[slider.dataset.drag] : Object.values(DRAG).find(({ action }) => action?.startsWith(`${domainOf(id)}.`));
    return how && (how.level || (exists(id) && ha.state(id) !== "unavailable")) ? { how, id, slider, key: how.level ? slider : id } : null;
  }
  const levelOf = ({ how, id, slider }) => (how.level ? how.level(slider) : number(ha.attr(id, how.attribute)));
  draw("[data-drag]", (slider) => {
    const fill = slider.querySelector(":scope > .fill");
    const how = DRAG[slider.dataset.drag];
    const id = slider.dataset.entity;
    if (!fill || !how || !(how.level || valid(id))) return;
    const level = levelOf({ how, id, slider });
    for (const [name, value] of [["--level", level], ["--max", how.most ?? 1]]) {
      const text = value === null ? "" : String(value);
      if (fill.style.getPropertyValue(name) !== text) fill.style.setProperty(name, text);
    }
    how.paint?.(slider, level === null ? null : level / (how.most ?? 1));
  });

  // A slider between the two keys that move it, which are called less and more.
  const stepKey = (direction, label) => `<button class="step-key" data-step="${direction}" aria-label="${esc(label)}">${svg(direction < 0 ? "minus" : "plus")}</button>`;
  const levelRow = ([less, more], options) => `<div class="level-row">${stepKey(-1, less)}${tileMarkup({ ...options, wide: true })}${stepKey(1, more)}</div>`;

  // A slider says its second line to screen readers, and what it says once the others have drawn that line.
  const announce = (slider) => {
    const status = slider.querySelector(".status");
    if (status) set(slider, "aria-valuetext", status.textContent);
  };
  draw("[role='slider']", announce, { last: true });

  // The shares set last, by the entity or else the slider, until they have settled: they show meanwhile, and what comes
  // next goes on from them, even while Home Assistant reports the steps between.
  const SETTLE = 1500;
  const ahead = new Map();
  const shareNow = (lever) => {
    const level = levelOf(lever);
    return ahead.get(lever.key)?.share ?? (level === null ? null : Math.min(1, level / (lever.how.most ?? 1)));
  };
  function setShare(lever, share) {
    const { how, slider, key } = lever;
    clearTimeout(ahead.get(key)?.timer);
    ahead.set(key, { lever, share });
    if (!slider) return;
    slider.toggleAttribute("data-held", true);
    slider.style.setProperty("--drag", share);
    if (how.paint) how.paint(slider, share);
    else setText(slider.querySelector(".status [data-show]") ?? slider.querySelector(".status"), share > 0 || !how.zero ? percent(share * 100) : how.zero());
    announce(slider);
  }
  function settled({ slider, key }) {
    clearTimeout(ahead.get(key)?.timer);
    ahead.delete(key);
    slider?.removeAttribute("data-held");
    slider?.style.removeProperty("--drag");
    redraw();
  }
  const settle = (lever) => {
    ahead.get(lever.key).timer = setTimeout(settled, SETTLE, lever);
  };
  // A tap that does something else with the entity, such as switching it off, shows at once.
  addEventListener("click", (event) => {
    const id = event.target.closest?.("[data-action]")?.dataset.entity;
    if (id) for (const { lever } of [...ahead.values()]) if (lever.id === id) settled(lever);
  });

  // A drag moves a level by as much as the finger moves, or takes it along; a slanted drag stays a scroll. While the finger
  // slides its level goes out four times a second, where it rests as well, and the last once more as it lifts.
  const PACE = 250;
  let drag = null;
  function sendDrag(last) {
    const { how, id, slider, share } = drag;
    clearTimeout(drag.timer);
    const wait = last ? 0 : drag.sent + PACE - performance.now();
    if (wait > 0) {
      drag.timer = setTimeout(sendDrag, wait, false);
      return;
    }
    drag.sent = performance.now();
    if (how.set) return how.set(share, slider, last);
    const data = how.data(share, slider);
    const told = JSON.stringify(data);
    if (told !== drag.told) ha.call(how.action, data, { entity_id: id }).catch(() => refuse(slider));
    drag.told = told;
  }
  function beginDrag() {
    const { slider, how: { rim } } = drag;
    const width = slider.offsetWidth;
    Object.assign(drag, rim === undefined ? { from: shareNow(drag) ?? 0, width }
      : { from: 0, x: slider.getBoundingClientRect().left + rim, width: width - 2 * rim });
    slider.classList.add("sliding");
  }
  function slide(event, last) {
    drag.share = Math.min(1, Math.max(0, drag.from + (event.clientX - drag.x) / drag.width));
    setShare(drag, drag.share);
    sendDrag(last);
  }
  function endDrag() {
    drag.slider.classList.remove("sliding");
    settle(drag);
    drag = null;
  }

  // The click that follows a gesture does nothing where the gesture was.
  const GUARD = 400;
  const guards = new Set();
  function suppressClick(within) {
    const guard = { within };
    guards.add(guard);
    setTimeout(() => guards.delete(guard), GUARD);
  }
  addEventListener("click", (event) => {
    if (![...guards].some(({ within }) => within.contains(event.target))) return;
    event.stopPropagation();
    event.preventDefault();
  }, true);

  // What holding a finger does: a function gets the element under it and gives what to do with the pointer, or nothing.
  const HOLD = 480;
  const holders = [];
  const onHold = (find) => holders.push(find);
  let press = null;
  let pressed = false;
  function letGo() {
    clearTimeout(press?.timer);
    press = null;
  }
  function longPress() {
    const { act, pointer } = press;
    press = null;
    drag = null;
    pressed = true;
    ha.haptic();
    act(pointer);
  }
  addEventListener("pointerdown", (event) => {
    if (!event.isPrimary) return;
    drag = null;
    pressed = false;
    letGo();
    if (event.button > 0 || atEdge(event)) return;
    const slider = event.target.closest?.("[data-drag]");
    const lever = slider && leverOf(slider);
    if (lever) drag = { ...lever, x: event.clientX, y: event.clientY, moving: false, sent: -Infinity };
    const act = holders.map((find) => find(event.target)).find(Boolean);
    if (act) press = { act, pointer: event.pointerId, x: event.clientX, y: event.clientY, timer: setTimeout(longPress, HOLD) };
  }, { passive: true });
  addEventListener("pointermove", (event) => {
    if (!event.isPrimary) return;
    if (press && Math.hypot(event.clientX - press.x, event.clientY - press.y) > 8) letGo();
    if (!drag) return;
    const dx = event.clientX - drag.x;
    const dy = event.clientY - drag.y;
    if (!drag.moving) {
      if (Math.abs(dy) >= 8 && Math.abs(dy) * 2 > Math.abs(dx)) {
        drag = null;
        return;
      }
      if (Math.abs(dx) < 12 || Math.abs(dx) < Math.abs(dy) * 2) return;
      drag.moving = true;
      beginDrag();
      letGo();
    }
    slide(event, false);
  }, { passive: true });
  addEventListener("pointerup", (event) => {
    if (!event.isPrimary) return;
    letGo();
    if (pressed) suppressClick(html);
    pressed = false;
    if (!drag?.moving) {
      drag = null;
      return;
    }
    slide(event, true);
    suppressClick(drag.slider);
    endDrag();
  }, true);
  addEventListener("pointercancel", (event) => {
    if (!event.isPrimary) return;
    letGo();
    pressed = false;
    if (drag?.moving) {
      sendDrag(true);
      endDrag();
    }
    drag = null;
  }, true);
  addEventListener("scroll", letGo, { capture: true, passive: true });
  // A tap takes a level along as well. The click of assistive technology comes without a pointer, and so without a place.
  addEventListener("click", (event) => {
    const slider = event.pointerType && event.target.closest?.("[data-drag]");
    const lever = slider && leverOf(slider);
    if (!lever || lever.how.rim === undefined) return;
    drag = { ...lever, sent: -Infinity };
    ha.haptic();
    beginDrag();
    slide(event, true);
    endDrag();
  });
  // As in a native app, a long press opens no menu, except in text fields.
  const FIELD = "input, textarea, [contenteditable]:not([contenteditable='false'])";
  addEventListener("contextmenu", (event) => {
    if (press || pressed || !event.target.closest?.(FIELD)) event.preventDefault();
  });

  // The next whole step of a value; one a quarter of a step off counts as there, as Home Assistant rounds.
  const nextStep = (value, by, down) => (down ? Math.ceil(value / by - 0.25) - 1 : Math.floor(value / by + 0.25) + 1) * by;
  // Minus and plus move the slider beside them at once, or the level of the entity they name, and so do the keys of a keyboard.
  // Shares of an entity go out as whole percents, rounded down as Home Assistant counts the speeds of a fan: two of three are 66.
  function step(lever, by, key) {
    const from = lever && (shareNow(lever) ?? (lever.how.rim === undefined ? null : 0));
    if (from === null || !by) return refuse(key);
    const { how, id, slider } = lever;
    const next = nextStep(from, (how.stride?.(id) ?? 0.01) * Math.abs(by), by < 0);
    const share = Math.min(1, Math.max(0, how.level ? next : Math.floor(next * 100 + 1e-6) / 100));
    if (share === from) return refuse(key);
    ha.haptic();
    setShare(lever, share);
    settle(lever);
    if (how.set) return how.set(share, slider, true);
    if (how === DRAG.volume && share > from && ha.attr(id, "is_volume_muted") === true) {
      ha.call("media_player.volume_mute", { is_volume_muted: false }, { entity_id: id }).catch(() => {});
    }
    ha.call(how.action, how.data(share, slider), { entity_id: id }).catch(() => {
      settled(lever);
      refuse(key);
    });
  }
  addEventListener("click", (event) => {
    const key = event.target.closest?.("[data-step]");
    if (!key) return;
    const words = key.dataset.step.trim().split(/\s+/);
    const slider = key.parentElement?.querySelector(":scope > [data-drag]") ?? null;
    step(leverOf(slider, words.length > 1 ? words[0] : slider?.dataset.entity), Math.sign(Number(words.at(-1))), key);
  });
  const KEYS = { ArrowUp: 1, ArrowRight: 1, PageUp: 10, End: Infinity, ArrowDown: -1, ArrowLeft: -1, PageDown: -10, Home: -Infinity };
  addEventListener("keydown", (event) => {
    const slider = event.target.closest?.("[role='slider'][data-drag]");
    if (!slider || !KEYS[event.key]) return;
    event.preventDefault();
    step(leverOf(slider), KEYS[event.key], slider);
  });

  const actionOf = (tile) => (tile.getAttribute("data-action") || "").trim();

  // Whether a tile asks before it acts; yes taps it again. A rule gets the tile and the word for what a tap on it does,
  // such as "turnOn", or "run" for a command, and answers true, false, or nothing where it leaves that to the rules before
  // it. By the first, whatever switches or starts something asks, but for a lamp, which the next tap turns back. A command,
  // such as a key of a remote, asks on the start page and among the favorites, where fingers pass by.
  const STARTS = /^(?:script\.(?!turn_off$)\w+|scene\.(?:turn_on|apply)|(?:input_)?button\.press|automation\.trigger|vacuum\.(?:start|clean_spot)|lawn_mower\.start_mowing)$/;
  const rules = [(tile, does) => !tile.matches(".lamp") && (does !== "run"
    || (!tile.closest(".info, .sheet, [popover]") && (html.classList.contains("at-start") || Boolean(tile.closest("[data-favorites]")))))];
  const asks = (rule) => rules.unshift(rule);
  // Scripts written for Malu 0.2 turn ASK.everywhere on to have lamps ask as well.
  const ASK = {
    set everywhere(on) {
      asks((tile, does) => (on && does !== "run" ? true : undefined));
    },
  };
  let asking = null;
  let answered = null;
  // A tile that switches through a script on the page has aria-pressed in place of data-action.
  document.addEventListener("click", (event) => {
    const tile = event.target instanceof Element ? event.target.closest("[data-action], .tile[aria-pressed]") : null;
    if (!tile?.matches(".tile:not([aria-disabled='true'])") || tile === answered) return;
    const does = answerOf(tile);
    if (!rules.map((rule) => rule(tile, does)).find((first) => first !== undefined)) return;
    event.preventDefault();
    ask(tile);
  }, true);

  // The word for what a tap on a tile does: "run" where it sends a command or sets a value, any other where it switches
  // something or starts it.
  const ANSWERS = { "lock.lock": "lock", "lock.unlock": "unlock", "lock.open": "open", "cover.open_cover": "open", "cover.close_cover": "close",
    "vacuum.return_to_base": "dock" };
  function answerOf(tile) {
    const action = actionOf(tile);
    if (!action) return tile.getAttribute("aria-pressed") === "true" ? "turnOff" : "turnOn";
    const id = tile.getAttribute("data-entity") || "";
    const [domain, service] = action.split(".");
    const active = exists(id) && ha.active(ha.state(id));
    if (ANSWERS[action]) return ANSWERS[action];
    if (domain === "cover" && service === "toggle") return active ? "close" : "open";
    if (domain === "scene") return "turnOn";
    if (service === "turn_off") return "turnOff";
    if (service === "turn_on" && domain !== "script") return "turnOn";
    if (service === "toggle" || (domain === "script" && exists(id) && domainOf(id) !== "script")) return active ? "turnOff" : "turnOn";
    return STARTS.test(action) ? "start" : "run";
  }

  const isOpen = (element) => element.matches(":popover-open");
  const closeSheet = (sheet) => {
    if (isOpen(sheet)) sheet.hidePopover();
  };
  function askSheet() {
    const known = document.getElementById("malu-ask");
    if (known) return known;
    const sheet = document.createElement("div");
    sheet.id = "malu-ask";
    sheet.className = "sheet ask";
    sheet.tabIndex = -1;
    sheet.setAttribute("popover", "");
    sheet.setAttribute("role", "dialog");
    sheet.setAttribute("aria-labelledby", "malu-ask-name");
    sheet.innerHTML = `<div class="what"><span class="sign"></span><span class="text"><span class="name" id="malu-ask-name"></span>`
      + `<span class="status"></span></span></div><div class="answers"><button type="button" class="answer" data-answer="no">${esc(T.cancel)}</button>`
      + `<button type="button" class="answer yes" data-answer="yes"></button></div>`;
    sheet.addEventListener("click", (event) => {
      const answer = event.target.closest("[data-answer]");
      if (!answer || !asking) return;
      const tile = asking;
      closeSheet(sheet);
      if (answer.dataset.answer !== "yes" || !tile.isConnected) return;
      answered = tile;
      tile.click();
      answered = null;
    });
    // In a popover, what lies around the question waits until it closes. The focus goes back to the tile: the browser gives
    // it back only for the first popover of a stack.
    sheet.addEventListener("beforetoggle", (event) => {
      const host = sheet.parentElement;
      const opening = event.newState === "open";
      if (host !== document.body) for (const child of host.children) child.inert = opening && child !== sheet;
      if (opening) return;
      asking.focus({ preventScroll: true });
      asking = null;
    });
    document.body.append(sheet);
    return sheet;
  }
  function ask(tile) {
    const sheet = askSheet();
    asking = tile;
    tell(sheet, tile);
    if (!isOpen(sheet)) {
      // Inside a popover the question nests in it, as one auto popover closes the others outside it.
      const host = tile.closest("[popover]") ?? document.body;
      if (sheet.parentElement !== host) host.append(sheet);
      sheet.showPopover();
    }
    sheet.focus({ preventScroll: true });
    suppressClick(sheet);
  }
  function tell(sheet, tile) {
    const id = tile.getAttribute("data-entity") || "";
    const on = isLit(tile);
    const icon = tile.querySelector(".icon") ?? made(svg("play"));
    const sign = sheet.querySelector(".sign");
    const signClass = `sign ${tintOf(tile, id)}${on ? " on" : ""}`;
    if (sign.className !== signClass) sign.className = signClass;
    if (!sign.firstElementChild?.isEqualNode(icon)) sign.replaceChildren(icon.cloneNode(true));
    setText(sheet.querySelector(".name"), tile.querySelector(".name")?.textContent.trim() || tile.getAttribute("aria-label") || String(friendly(id)));
    setText(sheet.querySelector(".status"), tile.querySelector(".status")?.textContent.trim() || "");
    const yes = sheet.querySelector(".yes");
    yes.classList.toggle("on", on);
    // A tile whose action does not tell what it does names it in data-yes.
    setText(yes, tile.dataset.yes || T[answerOf(tile)]);
  }
  draw("#malu-ask", (sheet) => asking && tell(sheet, asking), { last: true });

  // A surface follows a finger that pulls it down and closes once let go far enough or quickly. Sliders, fields and a
  // popover nested in the surface keep their touches, a finger at a side edge means back, and a surface scrolled away from
  // its top scrolls first. element takes the touches, moved follows the finger, scroller is what scrolls, and ready says
  // whether a pull may start.
  const PULL = { start: 8, far: 0.22, quick: 0.55, flick: 24 };
  const PULL_KEEPS = "[role='slider'], [data-drag], input, textarea, select";
  function pullable(element, { moved = element, scroller = moved, ready = () => true, close }) {
    let pull = null;
    const place = (shift) => {
      moved.style.translate = shift ? `0 ${shift.toFixed(1)}px` : "";
      moved.style.setProperty("--pull", Math.min(1, shift / Math.max(moved.offsetHeight, 1)).toFixed(3));
    };
    element.addEventListener("touchstart", (event) => {
      pull = null;
      const touch = event.touches[0];
      if (event.touches.length !== 1 || scroller.scrollTop > 0 || event.target.closest?.(PULL_KEEPS)
        || event.target.closest?.("[popover]") !== element.closest("[popover]") || atEdge(touch) || !ready()) return;
      pull = { x: touch.clientX, y: touch.clientY, shift: 0, claimed: false, last: touch.clientY, at: event.timeStamp, speed: 0 };
    }, { passive: true });
    element.addEventListener("touchmove", (event) => {
      if (!pull || event.touches.length !== 1) return;
      const { clientX, clientY } = event.touches[0];
      const dx = clientX - pull.x;
      const dy = clientY - pull.y;
      if (!pull.claimed) {
        if (!dx && !dy) return;
        if (dy <= 0 || Math.abs(dx) >= dy || !event.cancelable) {
          pull = null;
          return;
        }
        pull.claimed = true;
        moved.classList.add("pulled");
      }
      event.preventDefault();
      const time = event.timeStamp - pull.at;
      if (time > 0) pull.speed = 0.6 * ((clientY - pull.last) / time) + 0.4 * pull.speed;
      pull.last = clientY;
      pull.at = event.timeStamp;
      pull.shift = Math.max(0, dy - PULL.start);
      place(pull.shift);
    }, { passive: false });
    const letGoOf = (event) => {
      const done = pull;
      pull = null;
      if (!done?.claimed) return;
      const closing = event.type === "touchend"
        && (done.shift > Math.min(moved.offsetHeight, innerHeight) * PULL.far || (done.speed > PULL.quick && done.shift > PULL.flick));
      moved.classList.remove("pulled");
      for (const property of ["translate", "--pull"]) moved.style.removeProperty(property);
      if (!closing) return;
      ha.haptic();
      close();
    };
    element.addEventListener("touchend", letGoOf, { passive: true });
    element.addEventListener("touchcancel", letGoOf, { passive: true });
  }
  const pulled = new WeakSet();
  document.addEventListener("beforetoggle", (event) => {
    const sheet = event.target;
    if (event.newState !== "open" || !sheet.classList?.contains("sheet") || pulled.has(sheet)) return;
    pulled.add(sheet);
    pullable(sheet, { close: () => closeSheet(sheet) });
  }, true);

  share({ DRAG, dragAs, levelRow, SETTLE, onHold, asks, ASK, closeSheet, pullable });
});
