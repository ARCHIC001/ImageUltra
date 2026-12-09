# Visual specification

## Global style
- Canvas/aspect: 图1 横向 1718×660；图2 横向 1718×1000（landscape）
- Font: Helvetica / Hiragino Sans GB（中文）；标题粗体(●标记原创)
- Grid/margins: 盒间距 ~16-30px；外边缘 30-40px；无背景格
- Corner radius / stroke: 10px / 模块 2px、原创强调 3px；容器虚线 1.5-2px
- Arrow grammar: 主流程实线三角箭头(#263238)；探针/回馈虚线(#6B7280)

## Semantic palette (used)
| Meaning | Fill | Stroke | Used in |
|---|---|---|---|
| 系统输入 / 相册数据源 | #E8F2F5 | #58727D | fig1 s1, s2(部分)/fig2 n1 |
| 已有标准组件 | #EAF0F6 | #63758A | fig1 s2 s3 s4 / fig2 n3 n4 n5 |
| 数据整理 / 写盘 | #EDE9F4 | #7B6A9A | fig1 s6 / fig2 n2 n7 |
| 决策 / 输出结果 | #E5F1E3 | #5A8A55 | fig1 s7 |
| 原创模块 (Proposed) | #F1D7D4 | #B44948 | fig1 s5 / fig2 q1-q3,qout,n6 |
| 主数据流 | none | #263238 | 全部主流程箭头 |
| 回馈/预估旁路 | none | #6B7280 (dashed) | fig2 eq0 |

## Typography
- 面板/容器标题: 16-17pt（容器 eng/leg/fig1 leg）
- 模块标题: 14-15pt 粗体（含 ● 原创标记）
- 正文/张量注解: 13-15pt；公式 <i> 斜体 (bpp, est, (H,W,3)→…)

## Composition
- 图1: 单行 6 阶段（输入→归集→筛选→设置→引擎→落盘）→ 输出胶囊；左下 图例；上方 2 条张量注解。
- 图2: 虚线容器「压缩与写盘」内，上部为 预估旁路(真实编码采样→bpp→外推→×N 张)，下部为主管线(输入→目标尺寸→内存解码→缩放→编码→EXIF 回写→落盘)；左下 图例。
- Legend: 映射全部 6 类语义色 + ● 原创。
