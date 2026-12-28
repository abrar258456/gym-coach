"""Check every videoId in an exercise library JSON against YouTube oEmbed.

Usage: python -I library/tools/check_videos.py library/exercises.json [--only <id>]
Exit 1 if any entry is not HTTP 200 or any exercise lacks videoIds.en.
"""
import json
import sys
import urllib.error
import urllib.parse
import urllib.request

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36"


def check(video_id):
    watch = "https://www.youtube.com/watch?v=" + video_id
    url = "https://www.youtube.com/oembed?format=json&url=" + urllib.parse.quote(watch, safe="")
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            data = json.load(resp)
            return resp.status, data.get("title", ""), data.get("author_name", "")
    except urllib.error.HTTPError as e:
        return e.code, "", ""
    except Exception as e:  # network errors, timeouts
        return 0, type(e).__name__, ""


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8")
    args = argv[1:]
    only = None
    if "--only" in args:
        i = args.index("--only")
        only = args[i + 1]
        del args[i:i + 2]
    if len(args) != 1:
        print(__doc__)
        return 2
    with open(args[0], encoding="utf-8") as f:
        library = json.load(f)
    failed = False
    for ex in library["exercises"]:
        if only and ex["id"] != only:
            continue
        videos = ex.get("videoIds") or {}
        if not videos.get("en"):
            print(f"{ex['id']} en - MISSING English video")
            failed = True
        for lang, vid in videos.items():
            status, title, author = check(vid)
            print(f"{ex['id']} {lang} {vid} {status} {title} | {author}")
            if status != 200:
                failed = True
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
