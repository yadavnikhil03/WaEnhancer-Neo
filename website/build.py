"""Builds the website into website/dist. Needs only the Python standard library.

The settings list comes from the app's own preference XML, so it always matches the code.
"""
import datetime
import html
import re
import shutil
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).parent
RES = HERE.parent / "app/src/main/res"
DIST = HERE / "dist"
URL = "https://yadavnikhil03.github.io/WaEnhancer-Neo/"
APP = "{http://schemas.android.com/apk/res-auto}"
ANDROID = "{http://schemas.android.com/apk/res/android}"
SCREENS = [
    ("Privacy", "fragment_privacy"),
    ("Conversations", "preference_general_conversation"),
    ("Home screen", "preference_general_homescreen"),
    ("Media", "fragment_media"),
    ("Customization", "fragment_customization"),
    ("Status", "fragment_general"),
    ("General", "preference_general_home"),
]
GUIDES = ["install", "hide-blue-ticks", "deleted-messages", "themes"]
HIDDEN = {"video_call_screen_rec"}  # shown in the app as "coming soon"


def load_strings():
    strings = {}
    for name in ("strings", "strings_recordings", "strings_neo"):
        for node in ET.parse(RES / f"values/{name}.xml").getroot().iter("string"):
            text = "".join(node.itertext())
            text = re.sub(r"\\n", " ", text).replace("\\'", "'").replace('\\"', '"')
            strings[node.get("name")] = " ".join(text.split())
    return strings


def load_settings(strings):
    def text(node, attribute):
        value = node.get(APP + attribute) or node.get(ANDROID + attribute) or ""
        return strings[value[8:]] if value.startswith("@string/") else value

    groups = []
    for label, screen in SCREENS:
        items = []
        for node in ET.parse(RES / f"xml/{screen}.xml").getroot().iter():
            key = node.get(APP + "key") or node.get(ANDROID + "key")
            title = text(node, "title")
            if key and title and key not in HIDDEN:
                items.append((title, text(node, "summary")))
        groups.append((label, items))
    return groups


def render_settings(groups):
    out = []
    for label, items in groups:
        rows = "".join(
            f"<li><b>{html.escape(title)}</b>"
            + (f"<span>{html.escape(summary)}</span>" if summary else "")
            + "</li>"
            for title, summary in items
        )
        out.append(f'<section class="group"><h3>{label}</h3><ul>{rows}</ul></section>')
    return "\n".join(out)


def fill(page, values):
    return re.sub(r"\{\{([A-Z]+)\}\}", lambda match: values[match[1]], page)


def load_guides():
    guides = []
    for slug in GUIDES:
        head, body = (HERE / f"guides/{slug}.html").read_text(encoding="utf8").split("\n---\n", 1)
        meta = dict(line.split(": ", 1) for line in head.splitlines())
        guides.append({"SLUG": slug, "BODY": body} | {k.upper(): v for k, v in meta.items()})
    return guides


def expand_settings(body, groups):
    """Replaces {{settings:A|B}} with those settings. An unknown name fails the build."""
    summaries = {title: summary for _, items in groups for title, summary in items}

    def rows(match):
        items = "".join(
            f"<li><b>{html.escape(name)}</b><span>{html.escape(summaries[name])}</span></li>"
            for name in match[1].split("|")
        )
        return f'<ul class="rows">{items}</ul>'

    return re.sub(r"\{\{settings:([^}]+)\}\}", rows, body)


def main():
    gradle = (HERE.parent / "app/build.gradle.kts").read_text(encoding="utf8")
    versions = ET.parse(RES / "values/arrays.xml").getroot()
    supported = [
        item.text.replace(".xx", "")
        for item in versions.find("string-array[@name='supported_versions_wpp']")
    ]
    groups = load_settings(load_strings())
    today = datetime.date.today().isoformat()
    values = {
        "URL": URL,
        "SETTINGS": render_settings(groups),
        "COUNT": str(sum(len(items) for _, items in groups)),
        "VERSION": re.search(r'versionName = "([\d.]+)', gradle)[1],
        "OLDEST": supported[0],
        "NEWEST": supported[-1],
    }

    page = (HERE / "template.html").read_text(encoding="utf8")
    guides = load_guides()

    def links(prefix, skip=None):
        return "".join(
            f'<li><a href="{prefix}{g["SLUG"]}/">{g["HEADING"]}</a></li>'
            for g in guides
            if g["SLUG"] != skip
        )

    page = fill(page, values | {"GUIDES": links("")})

    shutil.rmtree(DIST, ignore_errors=True)
    DIST.mkdir()
    (DIST / "index.html").write_text(page, encoding="utf8")
    layout = (HERE / "guide.html").read_text(encoding="utf8")
    for guide in guides:
        body = fill(expand_settings(guide["BODY"], groups), values)
        more = links("../", guide["SLUG"])
        (DIST / guide["SLUG"]).mkdir()
        (DIST / guide["SLUG"] / "index.html").write_text(
            fill(layout, values | guide | {"BODY": body, "GUIDES": more}), encoding="utf8"
        )
    for name in ("style.css", "app.js", "font.woff2", "OFL.txt"):
        shutil.copy(HERE / name, DIST)
    shutil.copytree(HERE / "img", DIST / "img")
    # Files that prove site ownership, such as googleXXXX.html, go in website/verify.
    if (HERE / "verify").is_dir():
        shutil.copytree(HERE / "verify", DIST, dirs_exist_ok=True)
    (DIST / "robots.txt").write_text(f"User-agent: *\nAllow: /\nSitemap: {URL}sitemap.xml\n")
    entries = "".join(
        f"  <url><loc>{URL}{path}</loc><lastmod>{today}</lastmod></url>\n"
        for path in ["", *(f"{slug}/" for slug in GUIDES)]
    )
    (DIST / "sitemap.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        f"{entries}</urlset>\n"
    )
    print(f"Built {DIST} with {values['COUNT']} settings")


if __name__ == "__main__":
    main()
