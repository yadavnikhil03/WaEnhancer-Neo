// The page is complete without this file. It adds the settings search and the scroll effects.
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

if (!matchMedia("(prefers-reduced-motion: reduce)").matches) {
  // Play the heading and color animations once, when they come into view.
  const seen = new IntersectionObserver(
    (entries) => {
      for (const { isIntersecting, target } of entries) {
        if (!isIntersecting) continue;
        target.closest("section").classList.add("play");
        seen.unobserve(target);
      }
    },
    { threshold: 0.6 },
  );
  for (const target of document.querySelectorAll(".messages h2, .themes pre")) seen.observe(target);

  // Strike the privacy words through as they scroll into view.
  const words = [...document.querySelectorAll(".big li")];
  const draw = () => {
    for (const word of words) {
      const top = word.getBoundingClientRect().top / innerHeight;
      word.style.setProperty("--cut", Math.min(1, Math.max(0, (0.85 - top) / 0.3)));
    }
  };
  addEventListener("scroll", () => requestAnimationFrame(draw), { passive: true });
  draw();
}
