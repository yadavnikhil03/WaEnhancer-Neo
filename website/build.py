"""Builds the website into website/dist. Needs only the Python standard library.

The settings list comes from the app's own preference XML, so it always matches the code.
"""
import datetime
import html
import json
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
GUIDES = [
    "install",
    "not-working",
    "hide-blue-ticks",
    "deleted-messages",
    "transcribe-voice-messages",
    "themes",
    "waenhancer-vs-neo",
]
# Not a secret: the website publishes it to prove that it sent the IndexNow request.
INDEXNOW_KEY = "6cf655124e785858dd6b82244c9446b2"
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


def expand_names(page, groups):
    """Replaces [[name:Title]] with that title and counts them. An unknown name fails the build."""
    titles = {title for _, items in groups for title, _ in items}
    seen = set()

    def name(match):
        if match[1] not in titles:
            raise SystemExit(f"template.html names a setting that does not exist: {match[1]}")
        seen.add(match[1])
        return html.escape(match[1])

    page = re.sub(r"\[\[name:([^\]]+)\]\]", name, page)
    return page.replace("{{SEEN}}", str(len(seen)))


def render_wall(groups, rows=6):
    """The moving rows of setting names. Neighbours come from different screens."""
    titles = [title for _, items in groups for title, _ in items]
    return "\n".join(
        '<div class="line">'
        + "".join(f"<span>{html.escape(title)}</span>" for title in titles[row::rows])
        + "</div>"
        for row in range(rows)
    )


def plain(fragment):
    """Turns the small set of HTML tags used on the website into Markdown."""
    text = re.sub(r"<pre[^>]*><code>(.*?)</code></pre>", r"\n```css\n\1\n```\n", fragment, flags=re.S)
    text = re.sub(r"<h2>(.*?)</h2>", r"\n### \1\n", text)
    text = re.sub(r"</b><span>", ": ", text)
    text = re.sub(r'<a href="(https?://[^"]+)">(.*?)</a>', r"[\2](\1)", text)
    text = re.sub(r'<a href="(?:\.\./)?([^"]*)">(.*?)</a>', rf"[\2]({URL}\1)", text)
    text = re.sub(r"<li>", "- ", text)
    text = re.sub(r"</li>(?=<li>|- )", "\n", text)
    text = re.sub(r"</?p>", "\n", text)
    text = html.unescape(re.sub(r"<[^>]+>", "", text))
    return re.sub(r"\n{3,}", "\n\n", text).strip()


def load_faq(page):
    pairs = re.findall(r"<summary>(.*?)</summary><p>(.*?)</p>", page)
    return [(plain(question), plain(answer)) for question, answer in pairs]


def faq_schema(faq):
    entries = []
    for question, answer in faq:
        text = re.sub(r"\[(.*?)\]\(.*?\)", r"\1", answer)
        entry = {"@type": "Answer", "text": text}
        entries.append({"@type": "Question", "name": question, "acceptedAnswer": entry})
    data = {"@context": "https://schema.org", "@type": "FAQPage", "mainEntity": entries}
    return json.dumps(data, ensure_ascii=False).replace("</", "<\\/")


def write_llms(values, groups, guides, faq):
    """Plain text versions of the website for AI assistants. See llmstxt.org."""
    summary = fill((HERE / "llms.txt").read_text(encoding="utf8"), values)
    guide_links = "\n".join(
        f"- [{g['HEADING']}]({URL}{g['SLUG']}/): {g['DESCRIPTION']}" for g in guides
    )
    index = summary.replace("[[GUIDES]]", guide_links)
    (DIST / "llms.txt").write_text(index, encoding="utf8")

    parts = [index, "## Questions"]
    parts += [f"### {question}\n\n{answer}" for question, answer in faq]
    parts.append(f"## All {values['COUNT']} settings")
    for label, items in groups:
        rows = "\n".join(f"- {t}: {s}" if s else f"- {t}" for t, s in items)
        parts.append(f"### {label}\n\n{rows}")
    for guide in guides:
        body = plain(fill(expand_settings(guide["BODY"], groups), values))
        parts.append(f"## {guide['HEADING']}\n\n{body}")
    (DIST / "llms-full.txt").write_text("\n\n".join(parts) + "\n", encoding="utf8")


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

    page = expand_names(page, groups)
    page = fill(page, values | {"GUIDES": links(""), "WALL": render_wall(groups)})
    faq = load_faq(page)
    page = page.replace("[[FAQ]]", faq_schema(faq))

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
    for name in ("style.css", "app.js", "header.js", "font.woff2", "OFL.txt"):
        shutil.copy(HERE / name, DIST)
    shutil.copytree(HERE / "img", DIST / "img")
    write_llms(values, groups, guides, faq)
    (DIST / f"{INDEXNOW_KEY}.txt").write_text(INDEXNOW_KEY)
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
