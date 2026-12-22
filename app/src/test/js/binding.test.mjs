import { test } from "node:test";
import assert from "node:assert/strict";
import { dashboard, light, native, plain, settle, wait } from "./page.mjs";

test("placeholders show state and attributes in text and attribute values, and stay live", async () => {
  const page = await dashboard(
    [
      `<p id="text">Inside {{ sensor.temperature }} °C, lamp {{light.kitchen.brightness}}</p>`,
      `<div id="card" class="lamp {{ light.kitchen }}" title="{{ light.kitchen.brightness }}"
            data-entity="light.kitchen">{{ light.kitchen }}</div>`,
      `<p id="other">Unrelated</p>`,
    ],
    {
      states: {
        "sensor.temperature": { entity_id: "sensor.temperature", state: "21.5", attributes: {} },
        "light.kitchen": light("on", 128),
      },
    },
  );
  const textNode = page.$("#text").firstChild;
  assert.equal(page.$("#text").textContent, "Inside 21.5 °C, lamp 128");
  assert.equal(page.$("#card").getAttribute("class"), "lamp on");
  assert.equal(page.$("#card").getAttribute("title"), "128");
  assert.equal(page.$("#card").getAttribute("data-state"), "on");
  assert.equal(page.$("#card").textContent, "on");

  const mutations = [];
  new page.window.MutationObserver((records) => mutations.push(...records)).observe(page.document.body, {
    subtree: true, childList: true, attributes: true, characterData: true,
  });
  page.push({ changed: { "light.kitchen": light("off", null) } });
  await settle();

  assert.equal(page.$("#text").textContent, "Inside 21.5 °C, lamp ");
  assert.equal(page.$("#text").firstChild, textNode, "the text node is updated in place");
  assert.equal(page.$("#card").getAttribute("class"), "lamp off");
  assert.equal(page.$("#card").getAttribute("title"), "");
  assert.equal(page.$("#card").getAttribute("data-state"), "off");
  assert.equal(page.$("#card").textContent, "off");
  assert.ok(mutations.every((record) => record.type !== "childList"), "no element is replaced");
  assert.ok(mutations.every((record) => !page.$("#other").contains(record.target)), "unaffected parts stay untouched");
});

test("each module is parsed on its own, so a broken one cannot swallow the next", async () => {
  const page = await dashboard(
    [
      `<p id="first">{{ light.kitchen }}</p><!-- never closed`,
      `<p id="second">{{ light.kitchen }}</p><textarea>never closed`,
      `<p id="third">{{ light.kitchen }}</p>`,
    ],
    { states: { "light.kitchen": light("on", 100) } },
  );
  assert.equal(page.$("#first").textContent, "on");
  assert.equal(page.$("#second").textContent, "on");
  assert.equal(page.$("#third").textContent, "on");
  assert.equal(page.document.querySelectorAll("[data-module]").length, 3);
});

test("only a module's own markup is bound; what a script writes is never bound, while its hooks still hold", async () => {
  const page = await dashboard(
    [`<div id="card" class="lamp {{ light.kitchen }}">Lamp</div><p id="level">{{ light.kitchen.brightness }}</p><div id="later"></div>`],
    {
      states: {
        "light.kitchen": light("on", 100),
        "switch.fan": { entity_id: "switch.fan", state: "off", attributes: {} },
        "lock.door": { entity_id: "lock.door", state: "locked", attributes: {} },
      },
    },
  );
  const { document } = page;
  const added = document.createElement("button");
  added.setAttribute("data-entity", "light.kitchen");
  added.setAttribute("data-action", "light.toggle");
  added.setAttribute("title", "{{ lock.door }}");
  added.textContent = "{{ light.kitchen.brightness }}";
  page.$("#later").append(added);
  page.$("#later").insertAdjacentHTML("beforeend", `<p id="written" class="{{ lock.door }}">{{ lock.door }}</p>`);
  page.$("#card").setAttribute("data-entity", "switch.fan");
  await settle();
  assert.equal(added.textContent, "{{ light.kitchen.brightness }}", "text a script writes stays as written");
  assert.equal(added.getAttribute("title"), "{{ lock.door }}");
  assert.equal(page.$("#written").outerHTML, `<p id="written" class="{{ lock.door }}">{{ lock.door }}</p>`);
  assert.ok(!page.needed().includes("lock.door"), "no entity a script names in text is read");
  assert.equal(added.getAttribute("data-state"), "on", "data-entity shows the state on an element a script adds");
  assert.ok(added.hasAttribute("data-active"));
  assert.equal(page.$("#card").getAttribute("data-state"), "off", "and follows a data-entity a script sets");

  page.$("#card").classList.add("pressed");
  page.push({ changed: { "light.kitchen": light("off", 20) } });
  await settle();
  assert.equal(page.$("#card").getAttribute("class"), "lamp pressed off", "a class a script adds sits next to the template");
  assert.equal(page.$("#level").textContent, "20");
  assert.equal(added.getAttribute("data-state"), "off");
  assert.ok(!added.hasAttribute("data-active"));

  page.$("#card").setAttribute("class", "lamp chosen-by-script");
  await settle();
  page.push({ changed: { "light.kitchen": light("on", 100) } });
  await settle();
  assert.equal(page.$("#card").getAttribute("class"), "lamp chosen-by-script", "a whole value from a script wins");
  assert.equal(added.getAttribute("data-state"), "on");
  added.click();
  assert.deepEqual(page.calls().map((call) => [call.action, call.target]), [["light.toggle", { entity_id: "light.kitchen" }]],
    "data-action acts on a tap");
});

test("module markup is bound once, as it goes into the page, and a value a script writes in place of one stays", async () => {
  const page = await dashboard(
    [`<p id="state">{{ light.kitchen }}</p><p id="level">{{ light.kitchen.brightness }}</p>`],
    { states: { "light.kitchen": light("on", 100) } },
  );
  const level = page.$("#level");
  page.$("#state").firstChild.data = "mine";
  level.remove();
  page.push({ changed: { "light.kitchen": light("off", 20) } });
  await settle();
  assert.equal(page.$("#state").textContent, "mine", "the script's text stays");
  page.$("#state").after(level);
  assert.equal(level.textContent, "20", "a bound element a script moves stays live");
  page.push({ changed: { "light.kitchen": light("on", 30) } });
  await settle();
  assert.equal(level.textContent, "30");
  assert.equal(page.$("#state").textContent, "mine");
});

test("what Home Assistant reports never becomes a placeholder, wherever a script puts it", async () => {
  const feed = (title) => ({
    entity_id: "event.feed",
    state: "2026-12-14T08:00:00+00:00",
    attributes: { title, picture: `https://pictures.example/cover.png?home={{ zone.home.latitude }}` },
  });
  const lock = { entity_id: "lock.door", state: "locked", attributes: {} };
  const zone = { entity_id: "zone.home", state: "0", attributes: { latitude: 52.52 } };
  const page = await dashboard([`<p id="title"></p><img id="cover" alt=""><p id="late"></p><p id="read"></p><div id="styled"></div>`], {
    states: { "event.feed": feed("Door {{ lock.door }}"), "lock.door": lock, "zone.home": zone },
  });
  const { ha } = page.window;
  page.$("#title").textContent = ha.attr("event.feed", "title");
  page.$("#cover").setAttribute("src", ha.attr("event.feed", "picture"));
  page.$("#styled").style.backgroundImage = `url("${ha.attr("event.feed", "picture")}")`;
  page.push({ changed: { "event.feed": feed("Later {{{{ lock.door }}") } });
  page.$("#late").innerHTML = ha.attr("event.feed", "title");
  const areas = ha.areas();
  native(page, { t: "result", id: page.sent.filter((message) => message.t === "read").at(-1).id, ok: true,
    response: [{ area_id: "hall", name: "Hall {{ lock.door }}", picture: null }] });
  page.$("#read").textContent = (await areas)[0].name;
  await settle();

  assert.equal(page.$("#title").textContent, "Door {{ lock.door }}", "the text shows as it is");
  assert.equal(page.$("#late").textContent, "Later {{{{ lock.door }}");
  assert.equal(page.$("#read").textContent, "Hall {{ lock.door }}");
  assert.equal(page.$("#cover").getAttribute("src"), "https://pictures.example/cover.png?home={{ zone.home.latitude }}");
  assert.doesNotMatch(page.$("#styled").getAttribute("style"), /52\.52/);
  assert.ok(!page.needed().includes("lock.door") && !page.needed().includes("zone.home"), "no other entity is read");
});

test("a bound address leads only to the web, to mail or to a phone, and what an entity holds never becomes script", async () => {
  const news = (link) => ({ entity_id: "event.news", state: "2026-12-13T08:00:00+00:00", attributes: { link, title: "Storm" } });
  const page = await dashboard(
    [`<a id="link" href="{{ event.news.link }}">{{ event.news.title }}</a>
      <iframe id="frame" src="{{ event.news.link }}"></iframe>
      <svg><a id="drawn" xlink:href="{{ event.news.link }}"><text>Storm</text></a></svg>
      <button id="handler" onclick="this.title = '{{ event.news.title }}'">Read</button>
      <iframe id="inline" srcdoc="<p>{{ event.news.title }}</p>"></iframe>`],
    { states: { "event.news": news("https://example.com/storm") } },
  );
  const links = () => [page.$("#link").getAttribute("href"), page.$("#frame").getAttribute("src"), page.$("#drawn").getAttribute("xlink:href")];
  assert.deepEqual(links(), Array(3).fill("https://example.com/storm"));
  assert.equal(page.$("#link").textContent, "Storm");
  assert.equal(page.$("#handler").getAttribute("onclick"), "this.title = '{{ event.news.title }}'");
  assert.equal(page.$("#inline").getAttribute("srcdoc"), "<p>{{ event.news.title }}</p>");

  for (const link of [" \u0001JaVa\tScript:ha.call('lock.unlock')", "data:text/html,<p>x</p>", "blob:https://a.example/1",
    "vbscript:x", "file:///etc/passwd", "intent://scan#Intent;end"]) {
    page.push({ changed: { "event.news": news(link) } });
    await settle();
    assert.deepEqual(links(), ["", "", ""], JSON.stringify(link));
  }
  for (const link of ["http://192.168.1.20/c.png", "mailto:ada@example.com", "tel:+491234", "/local/plan.png", "plan.png"]) {
    page.push({ changed: { "event.news": news(link) } });
    await settle();
    assert.deepEqual(links(), Array(3).fill(link), JSON.stringify(link));
  }
});

test("a placeholder may stand in the text of an address, but never as the server of a bound one", async () => {
  const page = await dashboard(
    [`<p id="router">Router: http://{{ sensor.router_ip }}/ and {{ sensor.router_ip }}</p>
      <a id="admin" href="http://{{ sensor.router_ip }}/admin">Admin</a><a id="path" href="/local/{{ sensor.router_ip }}.png">Plan</a>`],
    { states: { "sensor.router_ip": { entity_id: "sensor.router_ip", state: "192.168.1.1", attributes: {} } } },
  );
  assert.equal(page.$("#router").textContent, "Router: http://192.168.1.1/ and 192.168.1.1");
  assert.equal(page.$("#admin").getAttribute("href"), "http://{{ sensor.router_ip }}/admin", "the address is not bound");
  assert.equal(page.$("#path").getAttribute("href"), "/local/192.168.1.1.png");
});

test("a value in a style is one number, length, percentage or color: it adds no property or rule and loads nothing", async () => {
  const level = (state) => ({ changed: { "sensor.level": { entity_id: "sensor.level", state, attributes: {} } } });
  const page = await dashboard(
    [`<div id="bar" style="--level: {{ sensor.level }}; width: 10px"></div><style id="sheet">.bar { width: {{ sensor.level }}px }</style>`],
    { states: { "sensor.level": { entity_id: "sensor.level", state: "1; position: fixed; inset: 0 } body { background: url(//x.example/b)", attributes: {} } } },
  );
  assert.equal(page.$("#bar").style.position, "");
  assert.equal(page.$("#bar").style.width, "10px");
  assert.equal(page.$("#sheet").textContent, ".bar { width: px }", "the sheet keeps its one rule");

  for (const kept of ["42", "-0.5", "1e3", "12px", "50%", "#fff", "red", "rgb(1 2 3 / 50%)", "oklch(0.7 0.1 80)"]) {
    page.push(level(kept));
    await settle();
    assert.equal(page.$("#bar").style.getPropertyValue("--level").trim(), kept, kept);
  }
  assert.equal(page.$("#sheet").textContent, ".bar { width: oklch(0.7 0.1 80)px }");
  for (const refused of ["url(https://x.example/b.png)", "image-set('https://x.example/b.png' 1x)", "var(--secret)",
    "nonsense", "1px solid", "\"quoted\"", "attr(title)", "calc(1px + 2px)"]) {
    page.push(level(refused));
    await settle();
    assert.equal(page.$("#bar").style.getPropertyValue("--level").trim(), "", refused);
    assert.equal(page.$("#sheet").textContent, ".bar { width: px }", refused);
  }
});

test("a placeholder in data-params stays one value: a name can neither add a key nor turn the action elsewhere", async () => {
  const note = `x", "entity_id": "lock.door`;
  const page = await dashboard(
    [`<button id="lamp" data-entity="light.kitchen" data-action="light.turn_on"
        data-params='{"name": "{{ input_text.note }}", "brightness": {{ input_number.level }}, "flash": {{ input_text.note }},
          "rgb_color": {{ light.kitchen.rgb_color }}, "on": {{ input_boolean.party }}}'>Lamp</button>`],
    {
      states: {
        "light.kitchen": { entity_id: "light.kitchen", state: "off", attributes: { rgb_color: [255, 160, 80] } },
        "input_text.note": { entity_id: "input_text.note", state: note, attributes: {} },
        "input_number.level": { entity_id: "input_number.level", state: "42.5", attributes: {} },
        "input_boolean.party": { entity_id: "input_boolean.party", state: "true", attributes: {} },
      },
    },
  );
  page.$("#lamp").click();
  assert.deepEqual(plain(page.calls().at(-1).data), { name: note, brightness: 42.5, flash: note, rgb_color: [255, 160, 80], on: true });
  assert.deepEqual(plain(page.calls().at(-1).target), { entity_id: "light.kitchen" }, "the action stays with its entity");
});

test("an address from elsewhere passes ha.address only if it leads to the web, so that none runs in the page", async () => {
  const page = await dashboard([`<iframe id="embed"></iframe><a id="link">Read</a>`], {
    states: {
      "input_text.door_code": { entity_id: "input_text.door_code", state: "4711", attributes: {} },
      "lock.door": { entity_id: "lock.door", state: "locked", attributes: {} },
    },
  });
  const { window } = page;
  const { ha } = window;
  for (const address of ["javascript:x", " JaVaScRiPt:x", "\u0001javascript:x", "java\tscript:x", "data:text/html,x", "vbscript:x",
    "blob:https://a.example/1", "mailto:ada@example.com"]) {
    assert.equal(ha.address(address), "", JSON.stringify(address));
  }
  for (const address of ["https://feed.example/story?id=1", "http://192.168.1.20/c.png", "/local/c.png", "pictures/c.png",
    "https://feed.example/{{lock.door}}"]) {
    assert.equal(ha.address(address), address);
  }

  page.$("#embed").src = ha.address("javascript:parent.leaked=parent.ha.state('input_text.door_code')");
  page.$("#link").href = ha.address("javascript:window.ran=1;ha.call('lock.unlock',{},{entity_id:'lock.door'})");
  await wait(50);
  page.$("#link").click();
  await wait(50);

  assert.equal(window.leaked, undefined, "the embed runs nothing");
  assert.equal(window.ran, undefined, "the link runs nothing");
  assert.deepEqual(page.calls(), []);
});

test("an appliance that runs counts as on, for the page and for scripts, in whatever case it says so", async () => {
  const washer = (state) => ({ entity_id: "sensor.washer_operation_state", state, attributes: {} });
  const page = await dashboard([`<div id="washer" data-entity="sensor.washer_operation_state">Washer</div>
    <input id="running" type="checkbox" data-entity="sensor.washer_operation_state">`],
    { states: { "sensor.washer_operation_state": washer("run") } });
  assert.ok(page.$("#washer").hasAttribute("data-active"));
  assert.ok(page.window.ha.active("run") && page.window.ha.active("Run"));

  for (const [state, on] of [["Run", true], ["finished", false], ["Heat", true], ["Inactive", false], ["Off", false]]) {
    page.push({ changed: { "sensor.washer_operation_state": washer(state) } });
    await settle();
    assert.equal(page.$("#washer").getAttribute("data-state"), state);
    assert.equal(page.$("#washer").hasAttribute("data-active"), on, state);
  }
  assert.ok(!page.$("#running").checked, "a checkbox goes off for an off state in any case");
});

test("a choice or a text is never on, even where its words read like an on-state", async () => {
  const states = Object.fromEntries([
    ["input_select.house_mode", "Home"], ["select.heat_pump", "auto"], ["input_text.note", "On"], ["text.status", "open"],
    ["sensor.washer_operation_state", "Run"],
  ].map(([id, state]) => [id, { entity_id: id, state, attributes: {} }]));
  const page = await dashboard([Object.keys(states).map((id) => `<div data-entity="${id}"></div>`).join("")], { states });
  const active = [...page.document.querySelectorAll("[data-entity]")].map((element) => element.hasAttribute("data-active"));
  assert.deepEqual(active, [false, false, false, false, true]);
});

test("a toggle says whether it is on, unless it says by data-match when it is chosen", async () => {
  const kettle = (state) => ({ entity_id: "switch.kettle", state, attributes: {} });
  const page = await dashboard([`<button id="toggle" data-entity="switch.kettle" data-action="switch.toggle">Kettle</button>
    <button id="matched" data-entity="switch.kettle" data-action="switch.toggle" data-match='{"state": "off"}'>Cold</button>`],
    { states: { "switch.kettle": kettle("on") } });
  assert.equal(page.$("#toggle").getAttribute("aria-pressed"), "true");
  assert.equal(page.$("#matched").getAttribute("aria-pressed"), null);
  page.push({ changed: { "switch.kettle": kettle("off") } });
  await settle();
  assert.equal(page.$("#toggle").getAttribute("aria-pressed"), "false");
  assert.equal(page.$("#matched").getAttribute("aria-pressed"), null);
});

test("a script that fails at every entity says so once for each message", async () => {
  const page = await dashboard([`<p>{{ light.kitchen }}</p>`]);
  let heard = 0;
  page.window.ha.on("*", () => {
    heard += 1;
    throw new Error("Broken");
  });
  const errors = () => page.sent.filter((message) => message.t === "error").map((message) => message.message);
  const changed = Object.fromEntries(Array.from({ length: 300 }, (_, index) => [`sensor.s${index}`, { entity_id: `sensor.s${index}`, state: "1", attributes: {} }]));
  page.push({ changed });
  assert.equal(heard, 300, "it still hears of each");
  assert.deepEqual(errors(), ["Broken"]);
  page.push({ changed: { "light.kitchen": light("on", 1) } });
  assert.deepEqual(errors(), ["Broken", "Broken"]);
});
