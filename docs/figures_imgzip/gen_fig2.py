#!/usr/bin/env python3
"""Generate imgzip_core_module.drawio — CompressionEngine core module detail (validator-clean)."""
from html import escape
import xml.etree.ElementTree as ET

FONT = "Helvetica"
FAM = f"fontFamily={FONT};"
PAL = {
    "in":  ("#E8F2F5", "#58727D"),
    "std": ("#EAF0F6", "#63758A"),
    "tr":  ("#EDE9F4", "#7B6A9A"),
    "head":("#F4EEDC", "#9A7B3F"),
    "contrib": ("#F1D7D4", "#B44948"),
    "out": ("#E5F1E3", "#5A8A55"),
}
FLOW = "#263238"
AUX  = "#6B7280"
CLK = 'rounded=1;whiteSpace=wrap;html=1;arcSize=10;'

cells = []
def cell(cid, value, style, x, y, w, h, edge=False, parent="1", source=None, target=None):
    c = ET.Element("mxCell", {"id": cid, "value": value, "style": style,
                              "parent": parent, "vertex": "0" if edge else "1"})
    if edge:
        c.set("edge", "1")
        if source: c.set("source", source)
        if target: c.set("target", target)
        ET.SubElement(c, "mxGeometry", {"relative": "1", "as": "geometry"})
    else:
        ET.SubElement(c, "mxGeometry",
                      {"x": str(x), "y": str(y), "width": str(w), "height": str(h),
                       "as": "geometry"})
    cells.append(c); return c

def note(cid, text2, x, y, w, h, size, color="#3a3a3a", align="left"):
    st = (f"text;html=1;strokeColor=none;fillColor=none;whiteSpace=wrap;overflow=visible;"
          f"align={align};verticalAlign=middle;" + FAM + f"fontSize={size};fontColor={color};")
    cell(cid, text2, st, x, y, w, h)

def box(cid, title, body, cat, x, y, w, h, fs=14, sw=2, parent="eng"):
    fill, stroke = PAL[cat]
    st = CLK + FAM + f"fillColor={fill};strokeColor={stroke};strokeWidth={sw};fontSize={fs};verticalAlign=middle;"
    val = f"<b>{escape(title)}</b><br>{body}"
    return cell(cid, val, st, x, y, w, h, parent=parent)

def edge(cid, s, t, label="", style=None, ls=12, color=FLOW, parent="1"):
    st = (style if style is not None else
          f"edgeStyle=orthogonalEdgeStyle;rounded=0;html=1;endArrow=classic;endFill=1;strokeWidth=2;strokeColor={FLOW};" + FAM)
    return cell(cid, escape(label), st + f"fontSize={ls};fontColor={color};",
                0, 0, 0, 0, edge=True, parent=parent, source=s, target=t)

W, H = 1718, 1000
page = ET.Element("mxGraphModel", {"page": "1", "pageWidth": str(W), "pageHeight": str(H),
                                  "grid": "1", "gridSize": "10"})
root = ET.SubElement(page, "root")
ET.SubElement(root, "mxCell", {"id": "0"})
ET.SubElement(root, "mxCell", {"id": "1", "parent": "0"})

# ---------- engine container (dashed no-fill) ----------
cell("eng", "<b>核心模块 · 压缩与写盘  CompressionEngine · MediaWriter</b>",
     CLK + FAM + "fillColor=none;strokeColor=#9aa0a6;strokeWidth=2;dashed=1;dashPattern=10 8;"
                 "verticalAlign=top;align=left;fontSize=17;",
     24, 66, 1670, 920, parent="1")

# ---------- top row: probe estimation (accent) ----------
PY, PH = 140, 150
fill, stroke = PAL["contrib"]
def probebox(cid, title, body, x, w):
    st = CLK + FAM + f"fillColor={fill};strokeColor={stroke};strokeWidth=2;fontSize=15;align=left;spacingLeft=10;"
    val = f"<b>{escape(title)}  ● 原创</b><br>{body}"
    cell(cid, val, st, x, PY, w, PH, parent="eng")

probebox("q1", "真实编码采样",
         "取第一张选中图<br>解码到长边 ≤ 1024<br>按目标参数完整编码<br>得每像素比特基线", 60, 480)
probebox("q2", "bits/px 标定",
         "<i>bpp = bytes·8 / (pw·ph)</i><br>每像素比特数<br>(真实编码采样<br>非经验公式)", 600, 480)
probebox("q3", "体积外推",
         "<i>est = bpp·(W′·H′)/8 · 1.08</i><br>×1.08 计 EXIF/容器开销<br>→ 单张预估体积", 1140, 480)

edge("eq1", "q1", "q2")
edge("eq2", "q2", "q3")

# estimate capsule
fill, stroke = PAL["contrib"]
cell("qout", "<b>单张预估体积 → 压缩设置页 · ×N 张 (±20%)</b>",
     CLK + FAM + f"fillColor={fill};strokeColor={stroke};strokeWidth=2;fontSize=14;vertAlign=middle;",
     1140, 372, 480, 52, parent="eng")
edge("eq3", "q3", "qout")
edge("eq0", "n1", "q1", label="", style=
     f"edgeStyle=orthogonalEdgeStyle;rounded=0;html=1;endArrow=classic;endFill=1;strokeWidth=1.5;strokeColor={AUX};dashed=1;dashPattern=8 8;" + FAM)

# ---------- bottom row: compress pipeline ----------
NY, NH = 500, 140
nxs = [60, 290, 520, 750, 980, 1210, 1440]
box("n1", "输入图片", "原图 URI + 元数据<br>(H, W, 3) 位图<br>JPEG / WebP", "in", nxs[0], NY, 210, NH, fs=14)
box("n2", "目标尺寸 computeTarget", "长/短边档位 · 不放大(仅缩)<br>自动取偶 · 长边 &gt;8192 等比降", "tr", nxs[1], NY, 210, NH, fs=14)
box("n3", "内存解码 inSampleSize", "decodeFileDescriptor<br>inSampleSize 1/2^k<br>ARGB_8888 · 防 OOM", "std", nxs[2], NY, 210, NH, fs=14)
box("n4", "精确缩放 scaleExact", "createScaledBitmap<br>双线性过滤<br><i>(H,W,3)→(H′,W′,3)</i>", "std", nxs[3], NY, 210, NH, fs=14)
box("n5", "编码 encode", "WebP 有损(极致质量)<br>JPEG 均衡/快速(质量−5)<br>输出 .webp / .jpg 缓存", "std", nxs[4], NY, 210, NH, fs=14)
box("n6", "EXIF 全量保真 ●", "ExifInterface 回写 110+ 标签<br>排除 JPEG 结构类避免损坏<br>WebP API&lt;28 降级 JPEG", "contrib", nxs[5], NY, 210, NH, fs=14, sw=3)
box("n7", "落盘 MediaWriter ●", "覆盖: createWriteRequest + 截断<br>通道写 + 元数据刷新<br>副本: 同相册 _compressed 时间戳保真", "tr", nxs[6], NY, 210, NH, fs=14)

for i in range(6):
    edge(f"en{i+1}", f"n{i+1}", f"n{i+2}")

# ---------- notes ----------
# Tensor/dimension annotations are inline in the relevant box bodies
# (n1: (H,W,3); n2: (H,W,3)→(H′,W′,3); q1: 解码到长边 ≤ 1024), so no standalone
# annotation cells are needed — keeps the probe-branch arrow collision-free.

# ---------- legend ----------
cell("leg2", "<b>图例 Legend</b>",
     CLK + FAM + "fillColor=none;strokeColor=#9aa0a6;strokeWidth=1.5;dashed=1;dashPattern=6 6;"
                 "verticalAlign=top;align=left;fontSize=16;",
     24, 714, 660, 250, parent="eng")
blocks = [("系统输入 / 相册数据源", "in"), ("已有标准组件", "std"),
          ("数据整理 / 写盘", "tr"), ("输出决策", "out"),
          ("● 本工程原创 (Proposed)", "contrib")]
ly = 758
for label, cat in blocks:
    f2, s2 = PAL[cat]
    st = CLK + FAM + f"fillColor={f2};strokeColor={s2};strokeWidth=2;fontSize=13;align=left;spacingLeft=12;"
    cell("lg_" + cat, escape(label), st, 60, ly, 580, 34, parent="leg2")
    ly += 42

for c in cells:
    root.append(c)

doc = ET.Element("mxfile", {"host": "app.diagrams.net", "agent": "academic-figures-drawer",
                           "version": "26.0.9", "type": "device"})
diag = ET.SubElement(doc, "diagram", {"id": "fig-core", "name": "IMGZIP Core Module"})
diag.append(page)
ET.indent(doc)
out = "/Users/archicyan/Documents/creation/IMGZIP/docs/figures_imgzip/imgzip_core_module.drawio"
ET.ElementTree(doc).write(out, encoding="utf-8", xml_declaration=True)
print("wrote", out, "cells:", len(cells))
