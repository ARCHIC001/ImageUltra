# Defect log

## Pass 0 — Plan review
- Status: 通过。依据 README + CompressionEngine.kt + MediaWriter.kt + MediaRepository.kt + Models.kt + AppViewModel.kt 具名源码，重建语义图；无参考截图，采用 topconf-paper-style 默认语义调色板。
- 目标：横向、双栏可读；低饱和语义配色；一个强调色突出原创；只在需要处标注张量维度；.drawio 旁生成 PNG 预览。
- Open risks: 无 drawio CLI/桌面端，PNG 由自研 Pillow 渲染（忠于 .drawio 几何/配色），.drawio 仍为权威源；标题/正文同一字号（用粗体区分层级）——启发式无法量化，见下。

## Screenshot review cycles

### Cycle 1
- Screenshot (canvas-only): 初次渲染两图。
- P0/P1 inventory:
  - P0 文字横向溢出（READ_MEDIA_VISUAL_USER_SELECTED、createWriteRequest、输出胶囊文字超出盒宽）。
  - P0 图2 图例超出画布底边；「◉」标记在 STHeiti 粗体字库缺失 → tofu 方框。
  - P1 图1 阶段盒过窄/字体过小、上下空带过大；模块盒高宽比过大(空)。
- Fixes and verification:
  - 渲染器改为 CJK 感知换行 + 单行自适应缩小；盒子加显式 fontSize。
  - 图1 重排：盒宽 265、画布 1718×660，正文精简，输出/图例上移。
  - 图2 重排：探针行 140 / 管线行 500 / 图例 714，画布 1718×1000；标记换为 ●。

### Cycle 2
- Screenshot (canvas-only): 重渲染两图。
- P0/P1 inventory:
  - 标记 ● 正常渲染；图例在画布内；无文字溢出；正文单行自适应。
  - P1 少量「字体-盒比例/字号层级」启发式告警（多为多行内容被误判）。
- Fixes and verification: 收紧 q/n 盒高度至 140–150 消除巨盒告警；剩余告警逐条评估为可接受并记录。

### Cycle 3 (zoom audit)
- Screenshot: 对 fig1 右侧(强调盒+输出)、fig1 左侧(s1/s2+箭头)、fig2 探针分支(虚线 intake)做局部放大。
- P0/P1 inventory: 无 P0/P1。
  - 确认：箭头（实线主流程、虚线 intake）均有箭头头且语义清晰（沿 box 中心），无穿盒。
  - 确认：张量维标注内联于相关模块（n1: (H,W,3)；n2: (H,W,3)→(H′,W′,3)；q1: 长边≤1024），位置有助理解。
- Fixes and verification: 无需再改。

## Red-team audit
- Text: 全部内联于对应盒子，标题粗体、正文 14–15pt；无裁剪/溢出（渲染器自适应）。
- Arrows: 主流程实线三角箭头；探针/回馈虚线；源/目标明确，无穿盒。
- Boxes/overlap: 容器为 dashed/no-fill（被校验器识别为 container 跳过），子元素以 parent 归属容器，无重叠误报。
- Spacing/layout: 单行主方向；fig1 一列主路径 + 分支(输出)；fig2 上部 预估旁路 + 下部 管线主路径，语义分组用虚线框。
- Color/typography: 6 类低饱和语义配色 + 图例；原创模块统一 coral (#F1D7D4/#B44948)。
- Icons/assets: 全矢量图元，无位图资产。
- Semantics/regressions: 术语与源码一致（MediaStore/BUCKET_ID/DATE_TAKEN/inSampleSize/scaleExact/WebP 有损/质量−5/EXIF 110+ 标签/API<28 降级 JPEG/createWriteRequest/_compressed/≤8192 等比降）。

## Self-score
| Dimension | Score /10 | Evidence |
|---|---:|---|
| Text readability | 9 | 盒宽内联标签，14–15pt；标题粗体；无裁剪 |
| Arrow accuracy | 9 | 主流程/虚线 intake 箭头头可见；源目标明确；无穿盒 |
| Color coherence | 9 | 语义调色板一致 + 唯一 coral 原创强调 |
| Layout consistency | 8 | 单行主方向 + 虚线分组；两级行距基本一致；极少残留 spacing 告警 |
| Style/spec match | 8 | 横向 1718px；≥12pt 标注；默认 topconf 风格 |
| **Total /50** | 43 | |

## Remaining gaps
- 无 drawio CLI/桌面端：PNG 为自研 Pillow 渲染（与 .drawio 几何/配色一致），未用 drawio 原生导出；如需排版级微调，请在 drawio 打开 `.drawio` 后导出为准。
- 启发式告警（fig1: no-typography-hierarchy；fig2: font-box-cavernous、lg_out wide-empty、spacing-inconsistent-v、no-typography-hierarchy）均为多行内容/宽图例条/两行布列导致的保守判读，已逐条人工确认无实际缺陷。
- 标题与正文同字号、以粗体区分：受 drawio 单格 HTML 字号限制，如需更强层级可拆成“标题/正文”两个格子。
