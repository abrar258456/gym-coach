"""Draws still frames of exercise animations to a PNG, one row per exercise.

python library/tools/animate_preview.py out.png id [id...]        4 frames from start to effort
python library/tools/animate_preview.py --big out.png id [id...]  start and effort only, larger
Needs Pillow and node. Problems found by animate.js are printed and written on the row.
"""
import json
import pathlib
import subprocess
import sys

from PIL import Image, ImageDraw

BG = (31, 35, 42)
TONES = {0: (107, 116, 130), 1: (237, 239, 242), 2: (200, 245, 60), 3: (108, 196, 255), 4: (84, 94, 111), 5: (54, 61, 73), 6: BG}
SCALE = 2  # drawn larger, then reduced, for smooth edges


def stroke(draw, points, width, colour):
    radius = width / 2
    for a, b in zip(points, points[1:]):
        draw.line([a, b], fill=colour, width=max(1, round(width)))
    for x, y in points:
        draw.ellipse([x - radius, y - radius, x + radius, y + radius], fill=colour)


def smooth(points):
    """A closed curve through the points."""
    out = []
    n = len(points)
    for i in range(n):
        a, b, c, d = (points[(i + j) % n] for j in (-1, 0, 1, 2))
        for s in range(6):
            t = s / 6
            out.append(tuple(0.5 * (2 * b[k] + (c[k] - a[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t * t
                                    + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * t ** 3) for k in (0, 1)))
    return out


def frame(data, index, width):
    box_w, box_h = data["box"]
    k = width * SCALE / box_w
    image = Image.new("RGB", (width * SCALE, round(box_h * k)), BG)
    draw = ImageDraw.Draw(image)
    values = data["frames"][index]
    at = 0
    for item in data["draw"]:
        points = [(values[at + 2 * i] * k, values[at + 2 * i + 1] * k) for i in range(item["n"])]
        at += 2 * item["n"]
        if item["s"] == 2:
            curve = smooth(points)
            stroke(draw, curve + curve[:1], item["w"] * k, BG)
            draw.polygon(curve, fill=TONES[item["c"]])
        elif item["s"] == 1:
            stroke(draw, points, (item["w"] + 15) * k, TONES[item["c"]])
            stroke(draw, points, (item["w"] - 15) * k, BG)
        else:
            stroke(draw, points, item["w"] * k, TONES[item["c"]])
    return image.resize((width, image.height // SCALE), Image.LANCZOS)


def main():
    args = sys.argv[1:]
    big = args[0] == "--big"
    if big:
        args = args[1:]
    out, ids = args[0], args[1:]
    tool = pathlib.Path(__file__).with_name("animate.js")
    run = subprocess.run(["node", str(tool), "print", *ids], capture_output=True, text=True, encoding="utf-8")
    for line in run.stderr.splitlines():
        if any(line.startswith(i + ":") for i in ids) or ".json" in line:
            print(line)
    found = json.loads(run.stdout)
    rows = []
    for name in ids:
        if name not in found:
            continue
        data = found[name]["data"]
        last = len(data["frames"]) - 1
        picks = [0, last // 4, last // 2, 3 * last // 4] if data["mode"] == "loop" else [0, last // 3, 2 * last // 3, last]
        if big:
            picks = [0, last // 2] if data["mode"] == "loop" else [0, last]
        rows.append((name, found[name], [frame(data, i, 600 if big else 300) for i in picks]))
    if not rows:
        sys.exit("nothing to draw")
    height = sum(max(i.height for i in r[2]) + 26 for r in rows)
    sheet = Image.new("RGB", (max(sum(i.width + 6 for i in r[2]) for r in rows) + 6, height), (13, 15, 18))
    draw = ImageDraw.Draw(sheet)
    y = 0
    for name, entry, images in rows:
        label = f"{name}  {entry['data']['mode']}  {'/'.join(map(str, entry['data']['tempoMs']))}  {'; '.join(entry['problems'][:2])}"
        draw.text((8, y + 6), label, fill=(242, 244, 247))
        x = 6
        for image in images:
            sheet.paste(image, (x, y + 22))
            x += image.width + 6
        y += max(i.height for i in images) + 26
    sheet.save(out)


main()
