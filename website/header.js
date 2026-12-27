// The header stays at the top. It gets small after a short scroll and marks the current part of the page.
const header = document.querySelector("header");
const nav = header.querySelector("nav");
const places = [...nav.querySelectorAll('a[href^="#"]')].map((link) => ({ link, target: document.querySelector(link.hash) }));
const mark = document.createElement("span");
mark.className = "mark";
nav.prepend(mark);

function place() {
  header.classList.toggle("small", scrollY > 40);
  let here = null;
  for (const { link, target } of places) {
    if (target.getBoundingClientRect().top < innerHeight * 0.5) here = link;
  }
  for (const { link } of places) {
    if (link === here) link.setAttribute("aria-current", "true");
    else link.removeAttribute("aria-current");
  }
  // On small screens some links are hidden.
  const shown = here !== null && here.offsetWidth > 0;
  mark.classList.toggle("shown", shown);
  if (!shown) return;
  mark.style.left = `${here.offsetLeft}px`;
  mark.style.width = `${here.offsetWidth}px`;
}

let asked = false;
function ask() {
  if (asked) return;
  asked = true;
  requestAnimationFrame(() => {
    asked = false;
    place();
  });
}
addEventListener("scroll", ask, { passive: true });
addEventListener("resize", ask);
// The links get smaller during the animation, so the mark is placed again after it.
nav.addEventListener("transitionend", ({ propertyName }) => propertyName === "padding-left" && ask());
document.fonts.ready.then(place);
place();
