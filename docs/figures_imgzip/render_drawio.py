#!/usr/bin/env python3
"""Render a .drawio figure to a PNG preview (2x scale) using Pillow.

Faithfully reproduces the geometry/styles authored by the generators:
rounded boxes with fill/stroke, dashed no-fill containers, orthogonal
edges with classic arrowheads, and inline HTML-ish labels (<b>/<i>/<br>).
The .drawio remains the authoritative editable source; PNG is a preview.
"""
import math, re, sys
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont

SCALE = 2
BG = "#ffffff"
BOX_TEXT = "#263238"
FONT = "/System/Library/Fonts/Hiragino Sans GB.ttc"
FONT_BOLD = "/System/Library/Fonts/STHeiti Medium.ttc"

def parse_style(s):
    d = {}
    for tok in (s or "").split(";"):
        if "=" in tok:
            k, _, v = tok.partition("=")
            d[k.strip()] = v.strip()
    return d

def truthy(v):
    return v is not None and v not in ("", "0", "false", "none")

class Shape:
    def __init__(self, cid, style, x, y, w, h, value, parent, dashed):
        self.id = cid; self.style = parse_style(style)
        self.x = x; self.y = y; self.w = w; self.h = h
        self.value = value; self.parent = parent; self.dashed = dashed
        self.is_text = ("shape=text" in style) or (
            (self.style.get("fillColor") == "none" or self.style.get("fillColor") == "#00000000")
            and self.style.get("strokeColor") == "none")
        self.fill = self.style.get("fillColor")
        self.stroke = self.style.get("strokeColor")
        self.sw = float(self.style.get("strokeWidth", 2) or 2)
        self.fs = float(self.style.get("fontSize", 12) or 12)
        self.align = self.style.get("align", "center")
        self.valign = self.style.get("verticalAlign", "middle")

class Edge:
    def __init__(self, cid, src, tgt, style, sp, tp, wp):
        self.id = cid; self.src = src; self.tgt = tgt
        self.style = parse_style(style); self.sp = sp; self.tp = tp; self.wp = wp or []
        self.stroke = self.style.get("strokeColor", "#263238")
        self.sw = float(self.style.get("strokeWidth", 2) or 2)
        self.dashed = truthy(self.style.get("dashed"))

def load(path):
    tree = ET.parse(path); root = tree.getroot()
    verts, edges, pw, ph = [], [], 1600, 1200
    for diagram in root.iter("diagram"):
        for model in diagram.iter("mxGraphModel"):
            pw = float(model.get("pageWidth", pw)); ph = float(model.get("pageHeight", ph))
            for cell in model.findall(".//mxCell"):
                cid = cell.get("id")
                if cid in ("0", "1"): continue
                style = cell.get("style", ""); value = cell.get("value", "") or ""
                if cell.get("edge") == "1":
                    sp = tp = None; wp = []
                    g = cell.find("mxGeometry")
                    if g is not None:
                        e = g.find("mxPoint[@as='sourcePoint']")
                        if e is not None: sp = (float(e.get("x")), float(e.get("y")))
                        e = g.find("mxPoint[@as='targetPoint']")
                        if e is not None: tp = (float(e.get("x")), float(e.get("y")))
                        arr = g.find("Array[@as='points']")
                        if arr is not None:
                            wp = [(float(p.get("x")), float(p.get("y"))) for p in arr.findall("mxPoint")]
                    edges.append(Edge(cid, cell.get("source", ""), cell.get("target", ""),
                                      style, sp, tp, wp))
                elif cell.get("vertex") == "1":
                    g = cell.find("mxGeometry")
                    if g is None: continue
                    verts.append(Shape(cid, style, float(g.get("x", 0)), float(g.get("y", 0)),
                                       float(g.get("width", 0)), float(g.get("height", 0)),
                                       value, cell.get("parent", "1"),
                                       truthy(parse_style(style).get("dashed"))))
    return verts, edges, pw, ph

def htmllines(value):
    """Split value into lines; each line is (text, bold, italic)."""
    value = (value or "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", '"')
    out = []
    for line in value.split("<br>"):
        line = line.strip()
        bold = "<b>" in line; italic = "<i>" in line
        text = re.sub(r"</?b>|</?i>|<br/?>", "", line)
        out.append((text, bold, italic))
    return out

def wrap_seg(text, font, width):
    """Break a single unbroken token/CJK run to fit width."""
    if font.getlength(text) <= width:
        return [text]
    out, cur = [], ""
    for ch in text:
        if font.getlength(cur + ch) <= width or not cur:
            cur += ch
        else:
            out.append(cur); cur = ch
    if cur: out.append(cur)
    return out

def wrap(text, font, width):
    if not text: return []
    lines, cur = [], ""
    for word in text.split(" "):
        trial = word if not cur else cur + " " + word
        if font.getlength(trial) <= width or not cur:
            cur = trial
        else:
            lines.append(cur); cur = word
    if cur: lines.append(cur)
    # break any unbroken over-wide word in each line
    out = []
    for ln in lines:
        if font.getlength(ln) > width:
            out.extend(wrap_seg(ln, font, width))
        else:
            out.append(ln)
    return out

def fit_font(text, width, size, min_size=9):
    """Shrink font until text fits width (or reach min_size)."""
    fs = size
    while fs > min_size:
        f = ImageFont.truetype(FONT, int(fs))
        if f.getlength(text) <= width:
            return f, fs
        fs -= 0.5
    return ImageFont.truetype(FONT, int(min_size)), min_size

def draw_label(dr, shape, s):
    if not shape.value.strip():
        return
    lines = htmllines(shape.value)
    rendered = []
    nlines = 0
    inner = max(10, shape.w * s - 16)
    for text, bold, italic in lines:
        sz = int(shape.fs * s)
        freg, sz = fit_font(text, inner, sz)
        if bold:
            fbold = ImageFont.truetype(FONT_BOLD, int(sz)) if sz > 3 else freg
            # keep same-size bold for consistency; STHeiti is heavier
            for ln in wrap(text, fbold, inner):
                rendered.append((ln, True, italic, fbold)); nlines += 1
        else:
            for ln in wrap(text, freg, inner):
                rendered.append((ln, False, italic, freg)); nlines += 1
    if nlines == 0:
        return
    lh = min(shape.h * s, max((
            freg.getbbox("Ag")[3] - freg.getbbox("Ag")[1] + 4 for _, _, _, freg in rendered)) if rendered else shape.fs * s)
    total_h = lh * nlines
    if shape.valign == "top":
        y0 = shape.y * s + 6
    else:
        y0 = shape.y * s + max(0, (shape.h * s - total_h) / 2)
    cy = y0
    for text, bold, italic, freg in rendered:
        wpx = freg.getlength(text)
        ax = shape.x * s + 8
        if shape.align == "center":
            ax = shape.x * s + (shape.w * s - wpx) / 2
        elif shape.align == "right":
            ax = shape.x * s + shape.w * s - wpx - 8
        dr.text((ax, cy), text, font=freg, fill=BOX_TEXT)
        cy += lh

def draw_box(dr, shp, s):
    x0, y0 = shp.x * s, shp.y * s
    x1, y1 = (shp.x + shp.w) * s, (shp.y + shp.h) * s
    fill = None
    if shp.fill and shp.fill not in ("none", "#00000000", "#ffffff"):
        pass
    if shp.is_text:
        draw_label(dr, shp, s); return
    fill = None if (not shp.fill or shp.fill == "none") else shp.fill
    stroke = shp.stroke if shp.stroke and shp.stroke != "none" else None
    radius = 10 * s
    if shp.dashed and fill is None:
        draw_dashed_rect(dr, x0, y0, x1, y1, stroke, max(1, int(shp.sw * s)), 8 * s)
    else:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=radius, fill=fill,
                             outline=stroke, width=max(1, int(shp.sw * s)))
    draw_label(dr, shp, s)

def draw_dashed_rect(dr, x0, y0, x1, y1, color, w, dash):
    pts = []
    for (a, b, c, d) in [(x0, y0, x1, y0), (x1, y0, x1, y1), (x1, y1, x0, y1), (x0, y1, x0, y0)]:
        pts.append((a, b, c, d))
    for (a, b, c, d) in pts:
        draw_dashed_line(dr, (a, b), (c, d), color, w, dash)

def draw_dashed_line(dr, p0, p1, color, w, dash):
    x0, y0 = p0; x1, y1 = p1
    length = math.hypot(x1 - x0, y1 - y0)
    if length == 0: return
    n = int(length // dash)
    for i in range(n + 1):
        t0 = i * dash / length; t1 = min((i * dash + dash / 2) / length, 1)
        dr.line([x0 + (x1 - x0) * t0, y0 + (y1 - y0) * t0,
                 x0 + (x1 - x0) * t1, y0 + (y1 - y0) * t1], fill=color, width=w)

def center(s):
    return (s.x + s.w / 2, s.y + s.h / 2)

def route(e, vmap):
    if e.sp: return e.sp, e.tp
    if e.src and e.src in vmap and e.tgt and e.tgt in vmap:
        a, b = vmap[e.src], vmap[e.tgt]
        am, bm = center(a), center(b)
        # same row
        y_overlap = a.y <= b.y + b.h and b.y <= a.y + a.h
        x_overlap = a.x <= b.x + b.w and b.x <= a.x + a.w
        if y_overlap and a.x + a.w <= b.x:
            return (a.x + a.w, (a.y + a.h / 2)), (b.x, (b.y + b.h / 2))
        if y_overlap and b.x + b.w <= a.x:
            return (a.x, (a.y + a.h / 2)), (b.x + b.w, (b.y + b.h / 2))
        if x_overlap and a.y + a.h <= b.y:      # a above b
            return (am[0], a.y + a.h), (am[0], b.y)   # actually target top center handled below
        if x_overlap and b.y + b.h <= a.y:      # b above a
            return (am[0], a.y), (am[0], b.y + b.h)
        # fallback L via midpoint
        midx = (am[0] + bm[0]) / 2
        return (am[0], a.y + a.h / 2), (midx, a.y + a.h / 2), (midx, b.y + b.h / 2), (bm[0], b.y + b.h / 2)
    return None

def arrowhead(dr, p0, p1, color, size, s):
    ang = math.atan2(p1[1] - p0[1], p1[0] - p0[0])
    L = size * s
    for da in (math.pi * 5 / 6, -math.pi * 5 / 6):
        x = p1[0] + L * math.cos(ang + da)
        y = p1[1] + L * math.sin(ang + da)
        dr.polygon([p1, (x, y)], fill=color)

def draw_edge(dr, e, vmap, s):
    r = route(e, vmap)
    if not r: return
    pts = [(p[0] * s, p[1] * s) for p in r]
    color = e.stroke if e.stroke and e.stroke != "none" else "#263238"
    w = max(1, int(e.sw * s))
    if e.dashed:
        for i in range(len(pts) - 1):
            draw_dashed_line(dr, pts[i], pts[i + 1], color, w, 6 * s)
    else:
        dr.line(pts, fill=color, width=w, joint="curve")
    if len(pts) >= 2:
        arrowhead(dr, pts[-2], pts[-1], color, 8, s)

def main(path):
    verts, edges, pw, ph = load(path)
    W, H = int(pw * SCALE), int(ph * SCALE)
    img = Image.new("RGB", (W, H), BG)
    dr = ImageDraw.Draw(img)
    vmap = {v.id: v for v in verts}
    # containers first
    for v in verts:
        if v.dashed and (not v.fill or v.fill == "none") and v.w > 200 and v.h > 100:
            draw_box(dr, v, SCALE)
    for v in verts:
        if not (v.dashed and (not v.fill or v.fill == "none") and v.w > 200 and v.h > 100):
            draw_box(dr, v, SCALE)
    for e in edges:
        draw_edge(dr, e, vmap, SCALE)
    out = path.replace(".drawio", ".drawio.png")
    img.save(out, "PNG")
    print("wrote", out, f"{W}x{H}")

if __name__ == "__main__":
    for p in sys.argv[1:]:
        main(p)
