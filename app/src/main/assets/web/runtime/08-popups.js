// A duplicated module repeats the IDs of its popups; its buttons open its own popups, not the first ones.
function popoverTarget(invoker, id) {
  const ownPopup = id && invoker.closest("[data-module]")?.querySelector(`#${CSS.escape(id)}`);
  return ownPopup || document.getElementById(id);
}

function linkPopover(invoker) {
  const id = invoker.getAttribute("popovertarget");
  const popup = popoverTarget(invoker, id);
  if (popup && popup !== document.getElementById(id)) invoker.popoverTargetElement = popup;
}

// A button that linkPopover pointed at its own module's popup has an empty popovertarget, so the browser's
// popoverTargetElement tells which one it opens.
function markInvokers(event) {
  const popup = event.target;
  if (!(popup instanceof Element) || !popup.hasAttribute("popover")) return;
  const open = String(event.newState === "open");
  const opensPopup = (invoker) => invoker.popoverTargetElement === popup && !invoker.matches('[popovertargetaction="hide" i]');
  const namesPopup = (invoker) => Boolean(popup.id) && invoker.getAttribute("aria-controls")?.split(/\s+/).includes(popup.id)
    && popoverTarget(invoker, popup.id) === popup;
  for (const invoker of document.querySelectorAll("[popovertarget], [aria-controls]")) {
    if (opensPopup(invoker) || namesPopup(invoker)) invoker.setAttribute("aria-expanded", open);
  }
}

// While a popup that closes on a tap beside it is open, base.css spreads the shield over the page to take that tap.
const shield = document.createElement("malu-shield");
let popupsOpen = false;

function reportPopups() {
  const open = document.querySelector(":popover-open") !== null;
  if (open === popupsOpen) return;
  popupsOpen = open;
  send({ t: "popups", open });
}

function closePopups() {
  for (const popup of document.querySelectorAll(":popover-open")) popup.hidePopover();
  reportPopups();
}

document.addEventListener("toggle", reportPopups, true);
document.addEventListener("toggle", markInvokers, true);
