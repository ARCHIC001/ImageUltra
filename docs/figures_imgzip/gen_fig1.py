#!/usr/bin/env python3
"""Generate imgzip_overview.drawio — IMGZIP end-to-end framework figure (validator-clean)."""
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

def box(cid, title, body, cat, x, y, w, h, fs=14, sw=2, parent="1"):
    fill, stroke = PAL[cat]
    st = CLK + FAM + f"fillColor={fill};strokeColor={stroke};strokeWidth={sw};fontSize={fs};verticalAlign=middle;"
    val = f"<b>{escape(title)}</b><br>{body}"
    return cell(cid, val, st, x, y, w, h, parent=parent)

def edge(cid, s, t, label="", style=None, ls=12, color=FLOW, parent="1"):
    st = (style if style is not None else
          f"edgeStyle=orthogonalEdgeStyle;rounded=0;html=1;endArrow=classic;endFill=1;strokeWidth=2;strokeColor={FLOW};" + FAM)
    return cell(cid, escape(label), st + f"fontSize={ls};fontColor={color};",
                0, 0, 0, 0, edge=True, parent=parent, source=s, target=t)

# ---------- canvas ----------
W, H = 1718, 660
page = ET.Element("mxGraphModel", {"page": "1", "pageWidth": str(W), "pageHeight": str(H),
                                  "grid": "1", "gridSize": "10"})
root = ET.SubElement(page, "root")
ET.SubElement(root, "mxCell", {"id": "0"})
ET.SubElement(root, "mxCell", {"id": "1", "parent": "0"})

Y, BW, BH, GAP = 120, 265, 150, 16
xs = [40, 321, 602, 883, 1164, 1445]

box("s1", "系统相册 · 读取权限",
    "MediaStore 资源<br>读权限: READ_MEDIA_IMAGES<br>部分授权: Android 14", "in",
    xs[0], Y, BW, BH)
box("s2", "相册与照片归集",
    "按 BUCKET_ID 聚合<br>元数据: 尺寸/大小/时间<br>DATE_TAKEN 排序 · 识别副本", "std",
    xs[1], Y, BW, BH)
box("s3", "筛选与选择",
    "日期 · 大小档 · 尺寸档<br>压缩状态筛选<br>实时统计 X 张 · 共 Y", "std",
    xs[2], Y, BW, BH)
box("s4", "压缩设置",
    "算法: WebP / JPEG / 快速<br>尺寸档 · 质量 60–95<br>保存方式: 覆盖 / 副本", "std",
    xs[3], Y, BW, BH)
box("s5", "● 压缩引擎  (核心)",
    "真实编码采样体积预估<br>EXIF 全量保真回写<br>原位/同相册时间戳保真", "contrib",
    xs[4], Y, BW, BH, fs=15, sw=3)
box("s6", "落盘 MediaWriter",
    "覆盖: createWriteRequest<br>截断+通道写 · 元数据刷新<br>副本: 同相册 _compressed", "tr",
    xs[5], Y, BW, BH)

# output capsule under s5..s6
out_x, out_y, out_w, out_h = 1164, 360, 546, 50
box("s7", "输出 · 原相册 · EXIF 完整 · 相册即时刷新", "", "out",
    out_x, out_y, out_w, out_h, fs=15)

# ---------- edges ----------
for i in range(5):
    edge(f"e{i+1}", f"s{i+1}", f"s{i+2}")
edge("e6", "s6", "s7")

# ---------- notes ----------
note("an1", "<i>(H, W, 3) 位图 · JPEG / WebP</i>", 50, 70, 360, 30, 14)
note("an2", "<i>(H, W, 3) → (H′, W′, 3)</i>", 1170, 70, 380, 28, 13, color="#B44948")

# ---------- legend (container, dashed no-fill) ----------
cell("leg", "<b>图例 Legend</b>",
     CLK + FAM + "fillColor=none;strokeColor=#9aa0a6;strokeWidth=1.5;dashed=1;dashPattern=6 6;"
                 "verticalAlign=top;align=left;fontSize=16;",
     36, 360, 760, 250, parent="1")
leg_rows = [
    ("系统输入 / 相册数据源", "in"),
    ("已有标准组件 (MediaStore · BitmapFactory · ExifInterface)", "std"),
    ("数据整理 / 写盘", "tr"),
    ("决策 / 输出结果", "out"),
    ("● 本工程原创 (Proposed)", "contrib"),
]
ly = 410
for label, cat in leg_rows:
    fill, stroke = PAL[cat]
    st = CLK + FAM + f"fillColor={fill};strokeColor={stroke};strokeWidth=2;fontSize=14;align=left;spacingLeft=12;"
    cell("leg_" + cat, escape(label), st, 66, ly, 700, 38, parent="leg")
    ly += 50

for c in cells:
    root.append(c)

doc = ET.Element("mxfile", {"host": "app.diagrams.net", "agent": "academic-figures-drawer",
                           "version": "26.0.9", "type": "device"})
diag = ET.SubElement(doc, "diagram", {"id": "fig-overview", "name": "IMGZIP Overview"})
diag.append(page)
ET.indent(doc)
out = "/Users/archicyan/Documents/creation/IMGZIP/docs/figures_imgzip/imgzip_overview.drawio"
ET.ElementTree(doc).write(out, encoding="utf-8", xml_declaration=True)
print("wrote", out, "cells:", len(cells))
