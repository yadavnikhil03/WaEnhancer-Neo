"""Counts release downloads and draws them as a card for the README.

GitHub only reports current totals, so every run adds to the history in
downloads.json. Usage: python scripts/downloads.py <folder>
"""

import json
import os
import sys
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

SOURCES = {
    "GitHub": "yadavnikhil03/WaEnhancer-Neo",
    "LSPosed": "Xposed-Modules-Repo/io.github.yadavnikhil03.neo",
}
WIDTH, HEIGHT = 840, 280
LEFT, RIGHT, TOP, BOTTOM = 400, 796, 56, 212


def releases(repo):
    page = 1
    while True:
        request = urllib.request.Request(
            f"https://api.github.com/repos/{repo}/releases?per_page=100&page={page}",
            headers={"Accept": "application/vnd.github+json", "User-Agent": "downloads-card"},
        )
        if token := os.environ.get("GH_TOKEN"):
            request.add_header("Authorization", f"Bearer {token}")
        with urllib.request.urlopen(request, timeout=30) as response:
            batch = json.load(response)
        yield from batch
        if len(batch) < 100:
            return
        page += 1


def update(data):
    """Adds the current counts. Returns False if there is nothing new to save."""
    now = datetime.now(timezone.utc).replace(microsecond=0)
    for source, repo in SOURCES.items():
        assets = data["assets"].setdefault(source, {})
        for release in releases(repo):
            if release["draft"]:
                continue
            data["start"] = min(data["start"] or release["published_at"], release["published_at"])
            for asset in release["assets"]:
                if asset["name"].endswith(".apk"):
                    # Kept after a release is deleted, so the total never drops.
                    key = str(asset["id"])
                    assets[key] = max(assets.get(key, 0), asset["download_count"])

    total = sum(sum(assets.values()) for assets in data["assets"].values())
    history = data["history"]
    today = bool(history) and history[-1][0][:10] == now.date().isoformat()
    if today and history[-1][1] == total:
        return False
    if today:
        history.pop()
    history.append([now.strftime("%Y-%m-%dT%H:%M:%SZ"), total])
    return True


def draw(data):
    points = [
        (datetime.fromisoformat(time.replace("Z", "+00:00")), count)
        for time, count in [[data["start"], 0], *data["history"]]
    ]
    start, (end, total) = points[0][0], points[-1]
    span = max((end - start).total_seconds(), 1)
    xy = [
        (
            LEFT + (RIGHT - LEFT) * (time - start).total_seconds() / span,
            BOTTOM - (BOTTOM - TOP) * count / max(total, 1),
        )
        for time, count in points
    ]
    line = "M" + "L".join(f"{x:.1f} {y:.1f}" for x, y in xy)
    x, y = xy[-1]

    counts = {source: sum(assets.values()) for source, assets in data["assets"].items()}
    note = " · ".join(f"{count:,} {source}" for source, count in counts.items())
    week = end - timedelta(days=7)
    recent = ""
    if start < week:
        before = [count for time, count in points if time <= week][-1]
        recent = f'<text x="44" y="236" class="note">+{total - before:,} in the last 7 days</text>'
    size = 104 if total < 10_000 else 84 if total < 1_000_000 else 68

    def day(time):
        return f"{time.day} {time:%b %Y}"

    first = ""
    if start.date() != end.date():
        first = f'<text x="{LEFT}" y="242" class="note">{day(start)}</text>'

    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {WIDTH} {HEIGHT}" width="{WIDTH}" height="{HEIGHT}" role="img" aria-labelledby="t">
<title id="t">{total:,} downloads since {day(start)}: {note}</title>
<style>
text{{font-family:system-ui,-apple-system,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;fill:#0c1f0e}}
.total{{font-weight:800;font-size:{size}px;letter-spacing:-.04em}}
.name{{font-weight:700;font-size:24px}}
.note{{font-size:19px;fill:#2b4a2d}}
.line{{fill:none;stroke:#0f3d15;stroke-width:4;stroke-linecap:round;stroke-linejoin:round;stroke-dasharray:1 1;animation:draw 1.6s ease-out both}}
.area{{fill:url(#a);animation:show 1s 1s both}}
.dot{{fill:#0f3d15;stroke:#b8f5b4;stroke-width:3;animation:show .3s 1.4s both}}
.ring{{fill:none;stroke:#0f3d15;stroke-width:2;opacity:0;transform-origin:{x:.1f}px {y:.1f}px;animation:pulse 2.6s 1.7s ease-out infinite}}
@keyframes draw{{from{{stroke-dashoffset:1}}}}
@keyframes show{{from{{opacity:0}}}}
@keyframes pulse{{from{{opacity:.7;transform:scale(1)}}70%,to{{opacity:0;transform:scale(3.2)}}}}
@media (prefers-reduced-motion:reduce){{.line,.area,.dot,.ring{{animation:none}}}}
</style>
<defs><linearGradient id="a" x1="0" y1="0" x2="0" y2="1"><stop stop-color="#2e6c31" stop-opacity=".42"/><stop offset="1" stop-color="#2e6c31" stop-opacity=".04"/></linearGradient></defs>
<rect width="{WIDTH}" height="{HEIGHT}" rx="28" fill="#b8f5b4"/>
<text x="38" y="130" class="total">{total:,}</text>
<text x="44" y="172" class="name">downloads</text>
<text x="44" y="206" class="note">{note}</text>
{recent}
<path d="M{LEFT} {BOTTOM}H{RIGHT}" stroke="#0c1f0e" stroke-opacity=".25"/>
<path class="area" d="{line}V{BOTTOM}H{LEFT}Z"/>
<path class="line" pathLength="1" d="{line}"/>
<circle class="ring" cx="{x:.1f}" cy="{y:.1f}" r="7"/>
<circle class="dot" cx="{x:.1f}" cy="{y:.1f}" r="7"/>
{first}
<text x="{RIGHT}" y="242" class="note" text-anchor="end">{day(end)}</text>
</svg>
"""


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    file = folder / "downloads.json"
    data = json.loads(file.read_text("utf-8")) if file.exists() else {"start": None, "assets": {}, "history": []}
    if update(data):
        file.write_text(json.dumps(data, indent=1) + "\n", "utf-8")
    (folder / "downloads.svg").write_text(draw(data), "utf-8")
    print(f"{data['history'][-1][1]} downloads")


if __name__ == "__main__":
    main()
