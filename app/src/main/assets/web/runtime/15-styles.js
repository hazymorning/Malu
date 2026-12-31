// Someone who writes a style cannot know what else the page and Malu's parts are made of. Here each gets to where it is meant
// to go, and no further.
const SELECTORS = /[^{};]+(?=\{)/g;
const RULE = /([^{};]+)\{([^{}]*)\}/g;
const KEYFRAMES = /@(?:-webkit-)?keyframes[^{]*\{(?:[^{}]*\{[^{}]*\})*[^{}]*\}/g;

// The rules are read without the comments, and without what stands in quotes, in an address or for a value.
const QUOTED = /\/\*[\s\S]*?\*\/|"(?:[^"\\]|\\[\s\S])*"|'(?:[^'\\]|\\[\s\S])*'|\burl\([^"')]*\)|\{\{[^{}]*\}\}/g;
const uncommented = (css) => css.replace(QUOTED, (found) => (found.startsWith("/*") ? "" : found));
function rewritten(css, rewrite) {
  const quoted = [];
  const plain = css.replace(QUOTED, (found) => (found.startsWith("/*") ? "" : `\0${quoted.push(found) - 1}\0`));
  return ofWindow(rewrite(plain).filter(Boolean).join("\n")).replace(/\0(\d+)\0/g, (_, index) => quoted[index]);
}

// A copy of a style with what pick makes of its rules, each for what it was for or for another one, under the conditions that it
// stands in, or nothing.
function only(css, pick, selector) {
  let some = false;
  const copy = css.replace(KEYFRAMES, "").replace(RULE, (rule, selectors, declarations) => {
    const picked = pick(selectors, declarations);
    some ||= Boolean(picked);
    return picked ? `${selector ?? selectors}{${picked}}` : "";
  });
  return some ? copy : "";
}

// The window is what the bars of the phone leave of it. That is its height, and what someone has stick to its upper or lower
// edge sticks there, above Malu's own bar as well, with its ground going on below those of the phone. What sticks within
// something that scrolls by itself stays as it is, as does what only decorates the page.
const ofScreen = (css) => css.replace(/(?<!--malu-screen, )\b100[dsl]?vh\b/g, "var(--malu-screen, 100dvh)").replace(/\benv\(\s*safe-area-inset-[^()]*\)/g, "0px");
const STICKS = /(?<=^|;)\s*position\s*:\s*(?:-webkit-)?(sticky|fixed)\b/;
const SCROLLS = /(?<=^|;)\s*overflow[\w-]*\s*:[^;]*\b(?:auto|hidden|scroll)\b/;
const DECORATES = /(?<=^|;)\s*(?:pointer-events\s*:\s*none|z-index\s*:\s*-|height\s*:\s*100%)/;
const INSET = /(?<=^|;)(\s*)inset\s*:\s*([^;!]+)/g;
const VALUE = /(?:[^\s()]|\((?:[^()]|\((?:[^()]|\([^()]*\))*\))*\))+/g;
const EDGE = /(?<=^|;)(\s*)(top|bottom)\s*:(?!\s*auto\b)([^;!%]+)(?=[;!]|$)/g;
const GROUND = 'content: ""; position: absolute; right: 0; left: 0; background: inherit';
const BARS = {
  top: { name: "--malu-over", room: "var(--malu-inset-top, 0px)", ground: `&::before { ${GROUND}; bottom: 100%; height: var(--malu-inset-top, 0px); }` },
  bottom: {
    name: "--malu-under", room: "calc(var(--malu-inset-bottom, 0px) + var(--menu-height, 0px) + var(--mini, 0px))",
    ground: `&::after { ${GROUND}; top: 100%; height: min(var(--malu-under, 999px), max(0px, var(--malu-inset-bottom, 0px) - 99 * var(--menu-height, 0px))); }`,
  },
};
const IN_WINDOW = /--malu-(?:inset|over|under)\b/;
function inWindow(declarations, grounded = false) {
  if (IN_WINDOW.test(declarations)) return declarations;
  const [, way] = DECORATES.test(declarations) ? [] : STICKS.exec(declarations) ?? [];
  const scrolls = SCROLLS.test(declarations);
  const placed = scrolls && way !== "sticky" ? `--malu-over: 0px; --malu-under: 0px; ${declarations}` : declarations;
  if (!way) return placed;
  const sides = placed.replace(INSET, (_, space, value) => {
    const [top, right = top, bottom = top, left = right] = value.match(VALUE);
    return `${space}top: ${top}; right: ${right}; bottom: ${bottom}; left: ${left}`;
  });
  const edges = [...sides.matchAll(EDGE)];
  const [, , edge, distance] = edges.at(-1) ?? [];
  if (!edges.length || edges.some(([, , other]) => other !== edge)) return placed;
  const { name, room, ground } = BARS[edge];
  const touches = /^\s*0(?![.\d])/.test(distance);
  // Where a header that sticks begins is no edge yet: what stands above it there stays in sight.
  const goesOn = grounded && touches && !scrolls && !(way === "sticky" && edge === "top");
  return (goesOn ? ground : "") + sides.replace(EDGE, `$1${edge}: calc(${touches ? "0px" : distance.trim()} + ${way === "sticky" ? `var(${name}, ${room})` : room})`);
}
const BLOCK = /([^{};]*)\{((?:[^{};]*;)*(?:[^{};]*(?=\}))?)/g;
const ofWindow = (css) => ofScreen(css).replace(BLOCK, (block, selectors, declarations) =>
  (/:(?:before|after)\b/.test(selectors) ? block : `${selectors}{${inWindow(fromTop(ofRow(declarations)), true)}`));

// What is made as high as the window without a word on how it lays things out has them at its top, none higher than elsewhere.
const FILLS = /(?<=^|;)\s*(?:min-)?height\s*:[^;]*\b100[dsl]?vh/;
const LAYS_OUT = /(?<=^|;)\s*(?:display|align-content|place-content)\s*:/;
const fromTop = (declarations) => (FILLS.test(declarations) && !LAYS_OUT.test(declarations) ? `align-content: start; ${declarations}` : declarations);

// The row of a list or a table has no line of Malu's right above its words or beside one of its own, and what it stacks begins
// at its side.
const SETS_APART = /(?<=^|;)\s*(?:background|border|padding(?:-top|-block(?:-start)?)?\s*:\s*0(?![.\d]))/;
const STACKS = /(?<=^|;)\s*flex-(?:direction|flow)\s*:\s*column\b/;
const ofRow = (declarations) =>
  (SETS_APART.test(declarations) ? "--malu-line: 0px; " : "") + (STACKS.test(declarations) ? "--malu-across: normal; " : "") + declarations;

// What is said of the whole page elsewhere is said of a page within the window here. What that hides or lets scroll at its
// edges makes no window of its own, which other things would stick to.
const ofPage = (declarations) => declarations.replace(/\boverflow[\w-]*\s*:[^;]*/g, (each) =>
  each.replace(/\bhidden\b/g, "clip").replace(/\b(?:auto|scroll)\b/g, "visible"));

// Someone who clears all distances with "*" means the browser's. In the lowest layer that leaves Malu's parts theirs.
const EVERYTHING = /^(?:.*[^\s>+~]\s+)?\*(?:::?[\w-]+)?$/s;
const NO_DISTANCE = /(?<=^|;)\s*(?:margin|padding)[\w-]*\s*:\s*0\w*(?:\s+0\w*)*\s*(?:;|$)/g;
const clears = (selectors) => selectors.split(",").some((each) => EVERYTHING.test(each.trim()));
const cleared = (selectors, declarations) => clears(selectors) && declarations.match(NO_DISTANCE)?.join("");
const withDistances = (css) => css.replace(RULE, (rule, selectors, declarations) =>
  (clears(selectors) ? `${selectors}{${declarations.replace(NO_DISTANCE, "")}}` : rule));

// The style of a card reaches no further than the card, and what a tile is made of only by naming the tile, too. What stands
// for the whole page elsewhere is the card here.
const WHOLE_PAGE = /(?<![\w.#=-])(?::root|html|body)(?:\s*>?\s*(?::root|html|body))*(?![\w-])/g;
const IN_TILE = /(?:^|[\s,>+~])\.?tile(?![\w-])[^,]*[\s>][^,]*\S/;
const CARD = ":where(.own:not(.own *))";
const ofCard = (css, id) => rewritten(css, (plain) => {
  const rules = plain.replace(SELECTORS, (each) => each.replace(WHOLE_PAGE, (name) => (name === ":root" ? ":scope" : CARD)))
    .replace(RULE, (rule, selectors, declarations) => (selectors.includes(CARD) ? `${selectors}{${ofPage(declarations)}}` : rule));
  const card = `@scope (#${CSS.escape(id)})`;
  const [lowest, inTiles] = [only(rules, cleared), only(rules, (selectors, declarations) => IN_TILE.test(selectors) && declarations)];
  return [
    `${card} to (.tile > *) {\n${withDistances(rules)}\n}`,
    lowest && `@layer reset {\n${card} {\n${lowest}\n}\n}`,
    inTiles && `${card} {\n${inTiles}\n}`,
  ];
});

// What is said of :root, or of whatever fills the window, is said of the page. What opens over it is something else.
const VARIABLE = /(?<=^|;)\s*--[\w-]+\s*:[^;]*/g;
const FILLS_PART = /(?<=^|;)\s*(?:position\s*:\s*(?:fixed|absolute)|width\s*:(?!\s*100))/;
const OPENS = /(?<![\w.#=-])dialog(?![\w-])|\[popover/;
const ofLess = (selectors) => selectors.split(",").filter((each) => each.replace(WHOLE_PAGE, "").trim());
function ofWhole(css, page = "page") {
  const filling = new Set([page]);
  for (const [, selectors, declarations] of css.matchAll(RULE)) {
    if (FILLS.test(declarations) && !FILLS_PART.test(declarations) && !OPENS.test(selectors)) selectors.split(",").forEach((each) => filling.add(each.trim()));
  }
  return (selectors) => ofLess(selectors).length < selectors.split(",").length || selectors.split(",").some((each) => filling.has(each.trim()));
}

// Someone may paint the page without Malu's names for its ground and for its words. These have them all the same, so that what
// Malu draws there, such as a tile, goes with it. Of a ground that runs from one color to another the first one counts.
const PAINTS = [["--page", /(?<=^|;)\s*background(?:-color)?\s*:([^;]+)/], ["--ink", /(?<=^|;)\s*color\s*:([^;]+)/]];
const ANY_COLOR = /#[\da-f]{3,8}\b|\b(?:(?:rgb|hsl|hwb|lab|lch|oklab|oklch|color|color-mix|var)a?\((?:[^()]|\([^()]*\))*\)|(?:black|white)\b)/gi;
function paintOf(css, isWhole, root) {
  const paints = PAINTS.filter(([name]) => !new RegExp(`${name}(?![\\w-])`).test(css));
  if (!paints.length) return "";
  const given = only(css, (selectors, declarations) => isWhole(selectors) && declarations.match(VARIABLE)?.join(";"));
  const isKnown = (color) => {
    const [name] = color.match(/--[\w-]+/) ?? [];
    return name ? /^var/i.test(color) && new RegExp(`${name}\\s*:`).test(given) : colorChannels(color)[0] >= OPAQUE;
  };
  return only(css, (selectors, declarations) => isWhole(selectors) && paints.map(([name, paint]) => {
    const color = paint.exec(declarations)?.[1].match(ANY_COLOR)?.find(isKnown);
    return color ? `${name}: ${color};` : "";
  }).join(""), root);
}

// The look of a page of its own is that of the window while the page is in sight, as it is with any other page: of Malu's bar, of
// the mini player and of a card that joined the page. Its distances have other names there, as they stay its own.
const DISTANCES = /--(?=(?:gap|edge|rail|mini)(?![\w-])|(?:menu|space|type)-)/g;
const lookOf = (page, css) => rewritten(css, (plain) => {
  const inSight = page.closest("[data-view]")?.dataset.view.trim().split(/\s+/).map((view) => `:root[data-view="${CSS.escape(view)}"]`).join() ?? ":root";
  const isWhole = ofWhole(plain, page.localName);
  const variables = only(plain, (selectors, declarations) => isWhole(selectors) && declarations.match(VARIABLE)?.join(";").replace(DISTANCES, "--own-"), ":scope");
  const look = [variables, paintOf(plain, isWhole, ":scope")].filter(Boolean).join("\n");
  return [look && `@scope (${inSight}) {\n${look}\n}`];
});

// The style of a dashboard gives the page its look, and a tile, a symbol or a chart by the name that these have in the short
// form, whichever form they are written in. What it says of the page's layout, such as an edge of its own, is for the bare
// pages: around the cards of any other Malu keeps the distances, and on each those to the bars of the phone.
const OWN_LAYER = "@layer own ";
const FRAME = /(?<![\w.#=-])(?:main|section)(?![\w-])|\.(?:board|module)(?![\w-])/g;
const PARTS = /(?<![\w.#=:-])(tile|icon|chart)(?![\w-])/g;
const ROOT = /(?<![\w.#=-])(?::root|html)(?![\w-])/g;
const LAYOUT = /(?<=^|;)\s*(?:margin|padding|display|position|inset|top|right|bottom|left|overflow|flex|grid|align|justify|place|(?:(?:row|column)-)?gap|(?:m(?:in|ax)-)?(?:width|height|(?:inline|block)-size))[\w-]*\s*:[^;]*/g;
const ofDashboard = (css) => rewritten(css, (plain) => {
  const rules = plain.replace(SELECTORS, (each) =>
    each.replace(FRAME, "$&:where(:not([data-malu-root], [data-module]))").replace(PARTS, ":is($1, :where(.$1))"));
  const placed = withDistances(rules).replace(RULE, (rule, selectors, declarations) => {
    const others = ofLess(selectors);
    const look = declarations.replace(VARIABLE, "");
    if (others.length === selectors.split(",").length || !/\w/.test(look)) return rule;
    return `${selectors}{${declarations.replace(LAYOUT, "")}}\n${[...others, ":where(.own.bare)"].join()}{${ofPage(look)}}`;
  });
  return [placed, paintOf(plain, ofWhole(plain), ":root"), only(rules, cleared).replaceAll(OWN_LAYER, "@layer reset ")].map(inScope);
});
// In the style for a page alone, which is a scope, the root goes by no other name than :scope.
const inScope = (css) => (css.includes("@scope (:root") ? css.replace(SELECTORS, (each) => (/^\s*@/.test(each) ? each : each.replace(ROOT, ":scope"))) : css);

// One in a card of the long form lies where the dashboard's stylesheets do, after what has to stand first.
const FIRST = /^(?:\s+|\/\*[\s\S]*?\*\/|@(?:charset|import|namespace)\b(?:[^;"']|"[^"]*"|'[^']*')*;)*/i;
const layered = (css) => `${css.replace(FIRST, "$&@layer malu {\n")}\n}`;

// What a style draws it names: elements, classes and IDs.
const namesIn = (css) => uncommented(css).replace(/\{[^{}]*\}/g, "{}").match(/[.#]?(?<![\w-])[a-z][\w-]*/gi) ?? [];
const drawnIn = new Map();
const namesOfCards = new Set();
const givenStyles = () => Array.from(document.querySelectorAll("style[data-stylesheet]:not([data-malu])"));
let ofGiven = null;
const namesOfDashboard = () => (ofGiven ??= new Set(givenStyles().flatMap((style) => namesIn(style.textContent))));

// A card may call a thing "day" or "value" although Malu does so too: Malu's look for that word then keeps away from what the
// card holds, except for what a tile or a chart is made of. The style of a whole dashboard counts as well once that has a page
// of its own.
let hasOwnPage = false;
const SHARED = new Set([".on", ".alert", ".own", ".bare", ".grid", ".wide", ".tile", ".icon", ".chart", ".section-head", ".menu-bar"]);
function placeStyles() {
  const own = [...new Set([...(hasOwnPage ? namesOfDashboard() : []), ...namesOfCards])].filter((name) => name.startsWith(".") && !SHARED.has(name));
  for (const style of givenStyles()) {
    if (style.textContent.includes(OWN_LAYER)) style.textContent = ofDashboard(style.textContent);
    noted(style.textContent);
  }
  if (!own.length) return;
  const named = new RegExp(`(?:\\${own.join("|\\")})(?![\\w-])`, "g");
  const keep = (rules) => {
    for (const rule of rules) {
      if (rule.selectorText?.match(named)) rule.selectorText = rule.selectorText.replace(named, "$&:where(:not(.own *:not(.tile *, .chart *)))");
      if (rule.cssRules?.length) keep(rule.cssRules);
    }
  };
  for (const { sheet } of document.querySelectorAll("style[data-malu]")) keep(sheet.cssRules);
}

// A look of one's own may be dark, or light, on every phone. What it leaves to Malu, such as the mini player, then has the colors
// of that side as well: of the one that the phone does not show, if words stand out from the page better there.
const SIDE = "(prefers-color-scheme: ";
const READABLE = 100;
let namesColors = false;
let side = null;
const sides = new Map();
const conditions = new WeakMap();
function noted(css) {
  namesColors ||= /--(?:page|ink)\s*:/.test(css);
  return css;
}

function followLook() {
  if (!namesColors) return;
  const other = darkScheme.matches ? "light" : "dark";
  const view = `${other} ${currentView}`;
  if (!sides.has(view)) {
    if (side) takeSide(null);
    const contrast = contrastOn(other === "light");
    if (contrast < READABLE) takeSide(other);
    sides.set(view, contrast < READABLE && contrastOn(other === "dark") > contrast ? other : null);
  }
  if (side !== sides.get(view)) takeSide(sides.get(view));
}
darkScheme.addEventListener("change", followLook);

function contrastOn(dark) {
  const { page, ink } = readLook() ?? {};
  if (!page || !ink) return Infinity;
  const [ground, words] = [page, ink].map(colorChannels).map(([, r, g, b]) => 0.3 * r + 0.59 * g + 0.11 * b);
  return dark ? words - ground : ground - words;
}

// A style asks for the phone's side in its conditions, which from here on answer with this one, until next is null.
function takeSide(next, within = document) {
  side = next;
  html.style.colorScheme = side ?? "";
  const turn = (rules) => {
    for (const rule of rules) {
      const written = conditions.get(rule) ?? rule.media?.mediaText;
      if (written?.includes(SIDE)) {
        conditions.set(rule, written);
        rule.media.mediaText = !side ? written
          : written.replaceAll(`${SIDE}${side})`, "(min-width: 0px)").replace(/\(prefers-color-scheme: \w+\)/g, "(max-width: 0px)");
      }
      if (rule.cssRules?.length) turn(rule.cssRules);
    }
  };
  for (const { sheet } of within.querySelectorAll("style")) if (sheet) turn(sheet.cssRules);
}
