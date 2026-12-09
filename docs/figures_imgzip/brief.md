# Diagram brief

## User goal
- Audience: 论文/技术评审读者（ML/AI 场景读者，也覆盖移动端图像压缩工程）
- Output: 可编辑 `.drawio` 源文件 + `.drawio.png` PNG 预览（两个图：框架总览 + 核心模块细节）
- Must communicate:
  1. 端到端流水线：系统相册(MediaStore) → 相册/照片归集 → 筛选选择 → 压缩设置 → 压缩引擎 → 落盘(覆盖/副本) → 相册即时刷新。
  2. 明确区分「系统标准能力」与「本工程原创模块」：真实编码采样体积预估、EXIF 全量保真回写、原位/同相册写入的时间戳保真。
  3. 核心模块内部：目标尺寸计算、内存安全解码、编码、EXIF 回写、写盘策略，以及预估旁路。
- Must not do:
  - 不展开无关的 UI/路由细节（AppRoot/主题/动画）。
  - 不捏造算法结论、张量维度或模块名称。
  - 不把真实照片位图嵌入模型流水线（模型计算全部用矢量图元）。

## Source inventory
| Source | Role (content/structure/style/layout/asset) | Notes |
|---|---|---|
| README.md | content | 算法选型结论、EXIF 策略、目录结构 |
| data/CompressionEngine.kt | content | 目标尺寸/解码/编码/EXIF 回写/探针预估 |
| data/MediaWriter.kt | content | 覆盖原图 / 同相册副本写入 |
| data/MediaRepository.kt | content | MediaStore 权限、相册聚合、照片查询 |
| data/Models.kt | content | 筛选器/压缩设置/UI 状态数据模型 |
| AppViewModel.kt | content | 全局状态编排、压缩流程、系统写授权桥 |
| util/Formats.kt | content | 字节/日期格式化、尺寸档位解析 |
| 无参考图 | style | 采用 topconf-paper-style 默认语义配色 |

## Requirement traceability
| Requirement | Diagram evidence (panel/cell/edge) | Status |
|---|---|---|
| 整体框架图（5-8 主阶段） | Figure 1: 输入→归集→筛选→设置→引擎→落盘→刷新 | planned |
| 核心模块细节图 | Figure 2: computeTarget/decode/encode/EXIF/probe/writer | planned |
| 横向布局、双栏可读 | 声明 1718px 画布、≥12pt 标注、标题≥20pt | planned |
| 低饱和语义配色 | 默认语义调色板 + 图例 | planned |
| 一个克制强调色突出原创 | coral #F1D7D4/#B44948 用于引擎/预估/EXIF 原创块 | planned |
| 仅在有助于理解处标注张量维度 | (H,W,3)→(H',W',3)；probe 长边≤1024；bpp bit/px | planned |
| .drawio 旁生成 PNG 预览 | 双扩展名 *.drawio.png + repair_png | planned |

## Semantic model
- Input: 系统相册 MediaStore；单张图片 URI + 原始像素 (H, W, 3)；权限(READ_MEDIA_IMAGES / READ_MEDIA_VISUAL_USER_SELECTED)
- Stages: 权限与相册归集 → 照片查询(DATE_TAKEN 排序、_compressed 识别) → 筛选(日期/大小/尺寸/压缩状态) + 实时选择统计 → 压缩设置(算法/尺寸档位/质量/保存方式) → 【核心】CompressionEngine(目标尺寸→内存安全解码→编码→EXIF 回写) + 探针预估(真实编码采样→bpp→外推) → MediaWriter(覆盖:createWriteRequest 原位写 / 副本:同 RELATIVE_PATH _compressed) → 相册刷新
- Proposed contribution: (1)探针式真实编码体积预估(精度 ±20%)；(2)EXIF 全量保真回写(110+ 标签，排除 JPEG 结构类，WebP API<28 降级 JPEG)；(3)原位/同相册时间戳保真写入。这三者统一用 coral 强调色。
- Output: 压缩后图片落在原相册，EXIF/拍摄时间完整保留，系统相册即时刷新（覆盖或 _compressed 副本）。
- Training-only path: 无；本项目为纯推理/工程流水线，无训练分支（图例中不设训练色）。

## Open assumptions
- 无参考截图，采用默认语义调色板与 topconf 风格契约。
- 无 drawio CLI/桌面端；PNG 用浏览器渲染 viewer URL 或 Pillow 兜底，`.drawio` 仍为权威源。
- 两种保存方式(覆盖/副本)在图 1 用一条主路径 + 分支表达，避免破坏单一阅读方向。
