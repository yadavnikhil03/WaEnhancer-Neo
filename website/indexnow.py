"""Tells search engines that support IndexNow (such as Bing) that the pages changed.

Run after the website is deployed, because they check the key file on the live site.
"""
import json
import urllib.request

from build import GUIDES, INDEXNOW_KEY, URL

payload = {
    "host": URL.split("/")[2],
    "key": INDEXNOW_KEY,
    "keyLocation": f"{URL}{INDEXNOW_KEY}.txt",
    "urlList": [URL, *(f"{URL}{slug}/" for slug in GUIDES)],
}
request = urllib.request.Request(
    "https://api.indexnow.org/indexnow",
    json.dumps(payload).encode(),
    {"Content-Type": "application/json; charset=utf-8"},
)
with urllib.request.urlopen(request, timeout=30) as response:
    print("IndexNow answered", response.status)
