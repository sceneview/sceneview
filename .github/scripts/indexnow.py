#!/usr/bin/env python3
"""Tell Bing and the other IndexNow engines (Yandex, Naver, Seznam) that the site changed. ChatGPT search and Copilot
read Bing; Google does not take part. No account: the key is public by design, and proven by the file of that name at
the root of the site (website-static/<key>.txt).

Usage: indexnow.py [--dry]    after the site is live; reads the two sitemaps of robots.txt
"""
import json
import pathlib
import re
import sys
import urllib.request

HOST = "sceneview.dev"
ROOT = pathlib.Path(__file__).resolve().parents[2] / "website-static"


def get(url):
    request = urllib.request.Request(url, headers={"User-Agent": "sceneview-site"})
    with urllib.request.urlopen(request, timeout=30) as answer:
        return answer.read().decode()


def main():
    keys = [f.stem for f in ROOT.glob("*.txt") if re.fullmatch(r"[0-9a-f]{32}", f.stem)]
    if len(keys) != 1:
        sys.exit(f"expected one IndexNow key file in website-static/, found {len(keys)}")
    key = keys[0]
    location = f"https://{HOST}/{key}.txt"
    urls = []
    for sitemap in re.findall(r"(?mi)^sitemap:\s*(\S+)", get(f"https://{HOST}/robots.txt")):
        urls += re.findall(r"<loc>\s*([^<\s]+)\s*</loc>", get(sitemap))
    urls = [u for u in dict.fromkeys(urls) if u.startswith(f"https://{HOST}/")]
    if not urls:
        sys.exit("no address in the sitemaps")
    print(f"{len(urls)} addresses")
    if "--dry" in sys.argv:
        return
    if get(location).strip() != key:
        sys.exit(f"{location} does not hold the key")
    body = json.dumps({"host": HOST, "key": key, "keyLocation": location, "urlList": urls}).encode()
    request = urllib.request.Request("https://api.indexnow.org/indexnow", data=body,
                                     headers={"Content-Type": "application/json; charset=utf-8"})
    with urllib.request.urlopen(request, timeout=30) as answer:
        print(f"IndexNow: HTTP {answer.status}")


if __name__ == "__main__":
    main()
