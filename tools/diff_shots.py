# -*- coding: utf-8 -*-
"""逐页比对两个截图 run 目录，算出变化像素占比，挑出真正改过的页面。"""
import sys
import os
import glob

from PIL import Image, ImageChops


def main():
    before_dir, after_dir = sys.argv[1], sys.argv[2]
    rows = []
    for bpath in sorted(glob.glob(os.path.join(before_dir, "*.png"))):
        name = os.path.basename(bpath)
        apath = os.path.join(after_dir, name)
        if not os.path.exists(apath):
            continue
        bi = Image.open(bpath).convert("RGB")
        ai = Image.open(apath).convert("RGB")
        if bi.size != ai.size:
            rows.append((name, -1.0, f"尺寸不同 {bi.size} vs {ai.size}", None))
            continue
        diff = ImageChops.difference(bi, ai)
        bbox = diff.getbbox()
        total = bi.width * bi.height
        changed = 0
        if bbox:
            gray = diff.convert("L").point(lambda v: 255 if v > 8 else 0)
            hist = gray.histogram()
            changed = hist[255] if len(hist) > 255 else 0
        pct = changed * 100.0 / total if total else 0.0
        rows.append((name, pct, bbox, (bi.width, bi.height)))

    rows.sort(key=lambda r: (-(r[1] if r[1] > 0 else 0)))
    print(f"{'页面':42s} {'变化%':>7s}  bbox")
    for name, pct, bbox, size in rows:
        print(f"{name:42s} {pct:7.2f}  {bbox}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
