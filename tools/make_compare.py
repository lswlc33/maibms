# -*- coding: utf-8 -*-
"""生成「改造前 / 改造后」并排对比图。

用法:
    python make_compare.py <before_dir> <after_dir> <out_dir> [--scale 0.62]

按文件名配对（文件名里带尺寸和缩放后缀，两个 run 目录命名一致），
每对输出一张左右并排图，左=改造前，右=改造后，顶部标注页面名与时间。
"""
import sys
import os
import glob
from datetime import datetime

from PIL import Image, ImageDraw, ImageFont

HEADER_H = 46
GAP = 24
BG = (24, 24, 27)
INK = (245, 245, 247)
INK_DIM = (150, 150, 158)
ACCENT_OLD = (255, 138, 128)
ACCENT_NEW = (110, 231, 183)


def load_font(size):
    for path in (
        r"C:\Windows\Fonts\msyh.ttc",
        r"C:\Windows\Fonts\msyhbd.ttc",
        r"C:\Windows\Fonts\simhei.ttf",
    ):
        if os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                pass
    return ImageFont.load_default()


def page_label(name):
    # 01-dash-light-411x914-s130.png -> 01-dash-light
    stem = os.path.splitext(name)[0]
    parts = stem.split("-")
    if len(parts) >= 3 and "x" in parts[-2]:
        return "-".join(parts[:-2])
    return stem


def main():
    if len(sys.argv) < 4:
        print(__doc__)
        return 2
    before_dir, after_dir, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
    scale = 0.62
    if "--scale" in sys.argv:
        scale = float(sys.argv[sys.argv.index("--scale") + 1])

    os.makedirs(out_dir, exist_ok=True)
    font = load_font(20)
    font_small = load_font(15)

    b_time = datetime.fromtimestamp(os.path.getmtime(before_dir)).strftime("%m-%d %H:%M")
    a_time = datetime.fromtimestamp(os.path.getmtime(after_dir)).strftime("%m-%d %H:%M")

    pairs = []
    for bpath in sorted(glob.glob(os.path.join(before_dir, "*.png"))):
        name = os.path.basename(bpath)
        apath = os.path.join(after_dir, name)
        if os.path.exists(apath):
            pairs.append((name, bpath, apath))

    if not pairs:
        print("NO PAIRS: 两个目录没有同名文件")
        return 1

    made = []
    for name, bpath, apath in pairs:
        bi = Image.open(bpath).convert("RGB")
        ai = Image.open(apath).convert("RGB")
        bw = max(1, int(bi.width * scale))
        bh = max(1, int(bi.height * scale))
        aw = max(1, int(ai.width * scale))
        ah = max(1, int(ai.height * scale))
        bi = bi.resize((bw, bh), Image.LANCZOS)
        ai = ai.resize((aw, ah), Image.LANCZOS)

        W = bw + GAP + aw
        H = HEADER_H + max(bh, ah)
        canvas = Image.new("RGB", (W, H), BG)
        canvas.paste(bi, (0, HEADER_H))
        canvas.paste(ai, (bw + GAP, HEADER_H))

        d = ImageDraw.Draw(canvas)
        label = page_label(name)
        d.text((6, 6), f"{label}   {bi.width}x{bi.height}", font=font, fill=INK)
        d.text((6, 28), f"改造前  {b_time}", font=font_small, fill=ACCENT_OLD)
        d.text((bw + GAP + 6, 28), f"改造后  {a_time}", font=font_small, fill=ACCENT_NEW)
        # 中缝分隔线
        d.rectangle([bw + GAP // 2 - 1, 0, bw + GAP // 2, H], fill=(60, 60, 66))

        out = os.path.join(out_dir, f"cmp-{label}.png")
        canvas.save(out, optimize=True)
        made.append((label, out, W, H))

    print(f"PAIRS={len(pairs)} OUT={out_dir}")
    for label, out, w, h in made:
        print(f"  {label}\t{w}x{h}\t{out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
