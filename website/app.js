// The page is complete without this file. It adds the settings search, the scenes on the phone and the scroll effects.
const groups = document.getElementById("groups");
const more = document.querySelector(".more");
const input = document.getElementById("q");
const found = document.getElementById("found");
const rows = [...groups.querySelectorAll("li")].map((row) => ({
  row,
  text: `${row.closest(".group").querySelector("h3").textContent} ${row.textContent}`.toLowerCase(),
}));
let expanded = false;

function update() {
  const words = input.value.toLowerCase().split(/\s+/).filter(Boolean);
  let count = 0;
  for (const { row, text } of rows) {
    const match = words.every((word) => text.includes(word));
    row.hidden = !match;
    if (match) count++;
  }
  for (const group of groups.children) group.hidden = !group.querySelector("li:not([hidden])");
  found.textContent = !words.length
    ? ""
    : count === 0
      ? "No setting matches. Try fewer words."
      : `${count} ${count === 1 ? "setting" : "settings"}`;
  const short = !expanded && !words.length;
  groups.classList.toggle("short", short);
  more.hidden = !short;
}

document.querySelector(".search").hidden = false;
input.addEventListener("input", update);
more.addEventListener("click", () => {
  expanded = true;
  update();
});
update();

const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
const byId = (id) => document.getElementById(id);
const clamp = (value) => Math.min(1, Math.max(0, value));

// The phone: a scene opens with its switch off. The switch turns on when it passes the middle of the screen.
const studio = byId("studio");
const hold = studio.querySelector(".hold");
const tilt = studio.querySelector(".tilt");
const steps = [...studio.querySelectorAll(".step")];
let current = null;
let leaving;
let touched = false; // the visitor used the switch of this scene

function turn(step, on) {
  step.querySelector(".sw").checked = on;
  step.classList.toggle("on", on);
  studio.classList.toggle("on", on);
}

function openScene(step) {
  current = step;
  touched = false;
  studio.classList.remove("on");
  const name = step ? step.dataset.scene : "intro";
  studio.dataset.scene = name;
  tilt.style.setProperty("--dir", !step ? 0 : step.classList.contains("r") ? 1 : -1);
  // The old scene still moves while it leaves.
  const next = [...hold.querySelectorAll(`.s-${step ? name : "ticks"}, .p-${name}`)];
  for (const part of next) part.classList.add("live");
  clearTimeout(leaving);
  leaving = setTimeout(() => {
    for (const part of hold.querySelectorAll(".live")) if (!next.includes(part)) part.classList.remove("live");
  }, 700);
  if (step) turn(step, false);
}

/** True when the switch has passed the middle of the free space. On small screens the phone covers the top. */
function isHalfway(step, wide) {
  const top = wide ? 0 : hold.getBoundingClientRect().bottom;
  const box = step.querySelector(".sw").getBoundingClientRect();
  return box.top + box.height / 2 < top + (innerHeight - top) * 0.56;
}

for (const step of steps) {
  step.querySelector(".sw").addEventListener("change", ({ target }) => {
    const on = target.checked;
    if (step !== current) openScene(step);
    touched = true;
    turn(step, on);
  });
}

// Tear the deleted message into strips. CSS puts them back together.
const torn = byId("torn");
const whole = torn.firstElementChild;
const falls = [2.6, 1.1, 3.4, 0.6, 2.9, 1.5, 3.1];
torn.replaceChildren(
  ...falls.map((fall, n) => {
    const strip = whole.cloneNode(true);
    strip.classList.add("bit-of");
    strip.style.cssText = `--n:${n};--fall:${n % 2 ? -fall : fall};--a:${(n * 100) / 7}%;--b:${((n + 1) * 100) / 7 + 0.3}%`;
    return strip;
  }),
);

// The color themes
function inkOn(color) {
  const [r, g, b] = [1, 3, 5].map((i) => (parseInt(color.slice(i, i + 2), 16) / 255) ** 2.2);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.18 ? "#15191a" : "#ffffff";
}
const presets = byId("presets");
presets.hidden = false;
presets.addEventListener("click", ({ target }) => {
  const button = target.closest("button");
  if (!button) return;
  const [bg, left, right] = button.dataset.colors.split(" ");
  const colors = { "--c-bg": bg, "--c-fg": inkOn(bg), "--c-l": left, "--c-l-ink": inkOn(left), "--c-r": right, "--c-r-ink": inkOn(right) };
  for (const [name, value] of Object.entries(colors)) studio.style.setProperty(name, value);
  for (const other of presets.children) other.setAttribute("aria-pressed", other === button);
  const step = button.closest(".step");
  if (step !== current) openScene(step);
  touched = true;
  turn(step, true);
});

// The clock shows the time of the visitor.
const two = (number) => String(number).padStart(2, "0");
function tick() {
  const now = new Date();
  byId("hm").textContent = `${two(now.getHours())}:${two(now.getMinutes())}`;
  byId("ss").textContent = `:${two(now.getSeconds())}`;
}
tick();
setInterval(tick, 1000);

// Everything below moves with the scroll position.
const lines = [...byId("wall").children].map((line) => ({ line, names: [...line.children] }));
const words = [...document.querySelectorAll(".gone-words li")];
const fan = byId("fan");
const list = document.querySelector(".install ol");
const items = [...list.children];
const things = [...document.querySelectorAll(".things li")];
const fillText = byId("fill");
const filled = fillText.textContent.split(" ").map((word) => {
  const span = document.createElement("span");
  span.textContent = `${word} `;
  return span;
});
if (!calm) fillText.replaceChildren(...filled);

let spots = [];
function measure() {
  spots = lines.map(({ names }) => names.map((name) => name.offsetLeft + name.offsetWidth / 2));
}

/** 0 when the top of the box is at `from` of the screen height, 1 when it reaches `to`. */
const progress = (box, from, to) => clamp((from - box.top / innerHeight) / (from - to));

function moveWall() {
  const box = byId("wall").getBoundingClientRect();
  if (box.bottom < 0 || box.top > innerHeight) return;
  const part = calm ? 0.5 : 1 - (box.top + box.height) / (innerHeight + box.height);
  lines.forEach(({ line, names }, row) => {
    const room = line.scrollWidth - innerWidth;
    const along = row % 2 ? 1 - part : part;
    const x = -room * (0.25 + along * 0.4);
    line.style.setProperty("--shift", `${x}px`);
    const middle = innerWidth * (0.3 + 0.08 * row);
    names.forEach((name, i) => name.classList.toggle("lit", Math.abs(spots[row][i] + x - middle) < innerWidth * 0.14));
  });
}

function draw() {
  const wide = innerWidth > 1079;
  const line = innerHeight * (wide ? 0.55 : 0.88);
  const step = steps.findLast((one) => one.getBoundingClientRect().top < line) ?? null;
  if (step !== current) openScene(step);
  if (step && !touched) {
    const on = isHalfway(step, wide);
    if (on !== step.classList.contains("on")) turn(step, on);
  }
  studio.classList.toggle("awake", scrollY > innerHeight * 0.12);
  for (const thing of things) {
    if (thing.dataset.touched) continue;
    const box = thing.getBoundingClientRect();
    thing.querySelector(".sw").checked = box.top + box.height / 2 < innerHeight * 0.55;
  }
  moveWall();
  if (calm) return;

  // The phone and the piece next to it move with the scroll.
  if (step) {
    const box = step.getBoundingClientRect();
    const go = clamp((line - box.top) / box.height).toFixed(3);
    tilt.style.setProperty("--go", go);
    hold.querySelector(`.p-${step.dataset.scene}`).style.setProperty("--go", go);
  } else {
    tilt.style.setProperty("--go", 0.5);
    hold.style.setProperty("--drift", (scrollY / 60).toFixed(2));
  }

  // The phone stands up while it comes into view.
  const rise = clamp(1 - (hold.getBoundingClientRect().top - 40) / (innerHeight * 0.5));
  tilt.style.setProperty("--rise", rise.toFixed(3));
  tilt.classList.toggle("free", !step && rise < 1);

  for (const word of words) word.style.setProperty("--cut", progress(word.getBoundingClientRect(), 0.8, 0.42).toFixed(3));
  fan.style.setProperty("--open", progress(fan.getBoundingClientRect(), 0.95, 0.35).toFixed(3));
  const lit = progress(fillText.getBoundingClientRect(), 0.8, 0.2) * filled.length;
  filled.forEach((word, i) => word.classList.toggle("dim", i >= lit));
  const box = list.getBoundingClientRect();
  const done = clamp((innerHeight * 0.62 - box.top) / (box.height - 90));
  list.style.setProperty("--done", done.toFixed(3));
  for (const item of items) item.classList.toggle("next", item.getBoundingClientRect().top > innerHeight * 0.62 + 8);
}

let queued = false;
function queue() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    draw();
  });
}
addEventListener("scroll", queue, { passive: true });
addEventListener("resize", () => {
  measure();
  queue();
});
document.fonts.ready.then(() => {
  measure();
  draw();
});
openScene(null);
measure();
draw();

for (const thing of things) thing.addEventListener("change", () => (thing.dataset.touched = "yes"));

// The phone follows the mouse a little.
if (!calm && matchMedia("(hover: hover)").matches) {
  studio.addEventListener("pointermove", ({ clientX, clientY }) => {
    tilt.style.setProperty("--mx", (clientX / innerWidth - 0.5).toFixed(3));
    tilt.style.setProperty("--my", (clientY / innerHeight - 0.5).toFixed(3));
  });
}

// Loops only run while the phone is on the screen.
new IntersectionObserver(([{ isIntersecting }]) => studio.classList.toggle("moving", isIntersecting)).observe(studio);
