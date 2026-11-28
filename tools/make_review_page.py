# -*- coding: utf-8 -*-
"""生成一个可直接打开的 HTML 验收页：改造前 / 改造后 并排 + 切换对比。

用法:
    python make_review_page.py <before_dir> <after_dir> <out_html> <out_img_dir> [--title T]

会先把每对图并排渲染成 PNG（复用 make_compare 的逻辑），再写一个 HTML，
里面按「改动最大 → 未改动」排序，未改动的默认折叠。
"""
import sys
import os
import glob
import html
from datetime import datetime

from PIL import Image, ImageDraw, ImageChops, ImageFont

HEADER_H = 46
GAP = 24
BG = (24, 24, 27)
INK = (245, 245, 247)
ACCENT_OLD = (255, 138, 128)
ACCENT_NEW = (110, 231, 183)
SCALE = 0.62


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
    stem = os.path.splitext(name)[0]
    parts = stem.split("-")
    if len(parts) >= 3 and "x" in parts[-2]:
        return "-".join(parts[:-2])
    return stem


def changed_pct(bi, ai):
    if bi.size != ai.size:
        return 100.0
    diff = ImageChops.difference(bi, ai).convert("L").point(lambda v: 255 if v > 8 else 0)
    hist = diff.histogram()
    changed = hist[255] if len(hist) > 255 else 0
    return changed * 100.0 / (bi.width * bi.height)


def main():
    before_dir, after_dir, out_html, out_img = sys.argv[1:5]
    title = "改造前后对比"
    if "--title" in sys.argv:
        title = sys.argv[sys.argv.index("--title") + 1]

    os.makedirs(out_img, exist_ok=True)
    font = load_font(20)
    font_small = load_font(15)

    b_time = datetime.fromtimestamp(os.path.getmtime(before_dir)).strftime("%m-%d %H:%M")
    a_time = datetime.fromtimestamp(os.path.getmtime(after_dir)).strftime("%m-%d %H:%M")

    items = []
    for bpath in sorted(glob.glob(os.path.join(before_dir, "*.png"))):
        name = os.path.basename(bpath)
        apath = os.path.join(after_dir, name)
        if not os.path.exists(apath):
            continue
        bi = Image.open(bpath).convert("RGB")
        ai = Image.open(apath).convert("RGB")
        pct = changed_pct(bi, ai)

        label = page_label(name)
        bs = bi.resize((max(1, int(bi.width * SCALE)), max(1, int(bi.height * SCALE))), Image.LANCZOS)
        as_ = ai.resize((max(1, int(ai.width * SCALE)), max(1, int(ai.height * SCALE))), Image.LANCZOS)
        W = bs.width + GAP + as_.width
        H = HEADER_H + max(bs.height, as_.height)
        canvas = Image.new("RGB", (W, H), BG)
        canvas.paste(bs, (0, HEADER_H))
        canvas.paste(as_, (bs.width + GAP, HEADER_H))
        d = ImageDraw.Draw(canvas)
        d.text((6, 6), f"{label}   {bs.width}x{bs.height}   变化 {pct:.2f}%", font=font, fill=INK)
        d.text((6, 28), f"改造前 {b_time}", font=font_small, fill=ACCENT_OLD)
        d.text((bs.width + GAP + 6, 28), f"改造后 {a_time}", font=font_small, fill=ACCENT_NEW)
        d.rectangle([bs.width + GAP // 2 - 1, 0, bs.width + GAP // 2, H], fill=(60, 60, 66))

        img_name = f"cmp-{label}.png"
        canvas.save(os.path.join(out_img, img_name), optimize=True)
        # HTML 与图片同目录的上一级：src 要带上 img 子目录名
        img_rel = f"{os.path.basename(os.path.normpath(out_img))}/{img_name}"
        items.append({"label": label, "pct": pct, "img": img_rel,
                      "b": bpath.replace("\\", "/"), "a": apath.replace("\\", "/")})

    items.sort(key=lambda i: -i["pct"])
    changed = [i for i in items if i["pct"] > 0.5]
    same = [i for i in items if i["pct"] <= 0.5]

    def card(it):
        return f"""<figure class="card">
  <figcaption><b>{html.escape(it['label'])}</b>
    <span class="pct {'hot' if it['pct'] > 1 else 'cold'}">变化 {it['pct']:.2f}%</span></figcaption>
  <a href="{html.escape(it['img'])}" target="_blank"><img src="{html.escape(it['img'])}" loading="lazy"></a>
  <div class="paths"><span>前 {html.escape(it['b'])}</span><span>后 {html.escape(it['a'])}</span></div>
</figure>"""

    doc = f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<title>{html.escape(title)}</title>
<style>
:root {{ color-scheme: dark; }}
body {{ margin:0; padding:28px; background:#131316; color:#e8e8ec;
  font:15px/1.6 "Microsoft YaHei",system-ui,sans-serif; }}
h1 {{ font-size:22px; margin:0 0 6px; }}
.meta {{ color:#9a9aa4; font-size:13px; margin-bottom:22px; }}
h2 {{ font-size:17px; margin:30px 0 12px; padding-bottom:6px; border-bottom:1px solid #2c2c33; }}
.grid {{ display:grid; grid-template-columns:repeat(auto-fill,minmax(460px,1fr)); gap:20px; }}
.card {{ margin:0; background:#1b1b20; border:1px solid #2c2c33; border-radius:12px;
  padding:12px; overflow:hidden; }}
.card figcaption {{ display:flex; justify-content:space-between; align-items:baseline;
  margin-bottom:8px; font-size:14px; }}
.pct {{ font-size:12px; padding:1px 8px; border-radius:99px; }}
.pct.hot {{ background:#3a1f1f; color:#ffb4a9; }}
.pct.cold {{ background:#1f2a24; color:#8fe0bd; }}
.card img {{ width:100%; height:auto; display:block; border-radius:8px; background:#000; }}
.paths {{ display:flex; flex-direction:column; gap:2px; margin-top:8px;
  font-size:11px; color:#77777f; word-break:break-all; }}
details {{ margin-top:14px; }}
summary {{ cursor:pointer; color:#9a9aa4; font-size:14px; }}
</style></head><body>
<h1>{html.escape(title)}</h1>
<div class="meta">左＝改造前（{html.escape(before_dir)}，{b_time}）　右＝改造后（{html.escape(after_dir)}，{a_time}）<br>
共 {len(items)} 页，其中 <b>{len(changed)}</b> 页有可见变化。点图片看原图。</div>

<h2>有变化的页面（按变化幅度排序）</h2>
<div class="grid">
{''.join(card(i) for i in changed)}
</div>

<details><summary>未变化的页面（{len(same)} 页）</summary>
<div class="grid">
{''.join(card(i) for i in same)}
</div></details>
</body></html>"""

    with open(out_html, "w", encoding="utf-8") as f:
        f.write(doc)
    print(f"OK items={len(items)} changed={len(changed)} html={out_html}")
    for i in changed:
        print(f"  {i['label']}\t{i['pct']:.2f}%")
    return 0


if __name__ == "__main__":
    sys.exit(main())
