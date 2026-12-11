# ImageUltra (IMGZIP)

按相册进行高质量图片压缩重组与端侧 **AI Ultra HDR** 导出的 Android 应用。基于 **Kotlin + Jetpack Compose** 构建，采用 **Iris Keepsake** 视觉体系（源自 [`DESIGN.md`](DESIGN.md) / [komako-workshop/stringers](https://github.com/komako-workshop/stringers)）与 60fps 物理动效，全离线运行、完整保留 EXIF。

> **直接下载安装包（APK）**：前往 [GitHub Releases (`v1.3.2`)](https://github.com/ARCHIC001/ImageUltra/releases/latest) 下载 `ImageUltra.apk`（支持 Android 8.0+ `arm64-v8a`，Ultra HDR 增强需 Android 14+）。

---

## 核心特性

- **现代视觉与 60fps 动效（Iris Keepsake）**
  - 珍珠灰柔粉底（`#F8F3F4 → #F2F0F5`）与派生暗色模式（`#0E0D12`）一键切换，纯白 `20dp` 无边框卡片配合宽幅柔紫微影、长春花紫→柔藕粉摘要渐变卡（`#8683BE → #A183B4`）、悬浮白色胶囊 + 唯一饱和鸢尾紫动作圆钮（`#5E55D6`）。
  - 集成 60fps 弹簧触感组件：逐位滚动等宽数字（`RollingNumberText`）、高斯波峰微刻度胶囊滑轨（`KeepsakeTickSlider`）、弹性缩放弹窗（`KeepsakeBlurScaleDialog`）、长按蓄力防误触删除按钮（`KeepsakeHoldDeleteButton`）与同心波纹完成动效（`KeepsakeProgressOrb`）。
- **端侧本地 AI Ultra HDR 增强（Android 14+ / API 34+）**
  - **本地 AI 模型（GMNet, ICLR 2025, MIT License）**：内置 `gmnet_realworld_fp16.onnx`（`3.73 MiB`）+ ONNX Runtime Android `1.22.0`，长边 `448px` + `256×256` 双分支端侧推理，经 `1/4` 分辨率导向滤波（Guided Filter）贴边上采样消除高光光晕（Halo），异常自动兜底降级至摄影算法，保证批处理零失败。
  - **摄影算法（极速通道）**：纯 Kotlin 高光感知曲线 + 区域显著性抑制 + YCbCr 肤色保护 + 导向滤波 + `P99` 动态峰值自适应，暗部零泛灰。
  - **ISO 21496-1 MPF 容器 + 无损 EXIF 拼回**：通过 `JpegMpfPatcher` 沿 `APP2 "MPF\0"`（`0xB002`）拆分主图与单通道 `ALPHA_8` Gainmap 副图，对主图单独写回 110+ EXIF 标签后重算 `Entry-1 DataOffset` 拼回，防止 `ExifInterface.saveAttributes()` 破坏尾部 Gainmap。
  - **全链路 HDR 激发**：`AndroidManifest.xml` 与 `MainActivity` 启用 `COLOR_MODE_HDR`，系统相册与 App 均可正确激发高光。
- **批量时间还原 + 后台保活**：独立页检测已处理图片（或全库）EXIF / 物理 mtime / MediaStore 三层时间偏差，一键还原至 EXIF 最原始时间并消除 ModifyDate 偏差；压缩与还原通过前台服务 + WakeLock 在切桌面/息屏时持续运行。
- **精细相册筛选与时间全无痕落盘**
  - 筛选器支持日期区间、文件体积（不大于 / 不小于 / 双端区间）、图片尺寸（长边 / 短边，覆盖 `1440` ～ `5300` / `6000` / `7680` 等精细档位）与压缩状态（全部 / 已压缩 / 未压缩），并在“已压缩”视图提供长按蓄力一键删除原图去重。
  - 三种压缩算法：极致质量（WebP）/ 均衡（JPEG）/ 高效快速（JPEG 快编码）；长边/短边目标尺寸新增 `5300`、`6000`、`7680` 档位；开启 Ultra HDR 时自动封装为 ISO 21496-1 JPEG MPF 容器。
  - 实时选中统计 + 基于首张照片真实编码采样的体积预估（误差 ±20%）。
  - **三层时间同步机制**：导出完整继承原图 EXIF（含 `DateTimeOriginal`、`DateTimeDigitized`、`OffsetTime*`，绝不覆写 `ModifyDate` 为当前系统时间）、闭流后强制对齐物理文件系统 `mtime`/`atime`、同步 MediaStore `DATE_TAKEN`/`DATE_MODIFIED`/`DATE_ADDED` 并触发 `MediaScannerConnection.scanFile` 刷新索引；无 EXIF 截图/下载图自动以物理 `mtime` 兜底回填，确保系统相册及第三方应用排序完全不变。

---

## 工程结构

```text
app/src/main/
├── assets/models/
│   └── gmnet_realworld_fp16.onnx       # GMNet Real-World FP16 ONNX 权重（3.73 MiB, MIT）
└── java/com/imgzip/compressor/
    ├── MainActivity.kt                 # 入口 + COLOR_MODE_HDR + 系统写授权桥
    ├── AppViewModel.kt                 # 全局状态与批量压缩/去重流程编排
    ├── data/
    │   ├── Models.kt                   # 相册/照片/筛选器/压缩与 HdrMode 模型
    │   ├── TimePreserve.kt             # 三层时间无痕同步 + 时间异常体检（EXIF + mtime/atime + MediaScanner）
    │   ├── BatchWorkRunner.kt          # 进程级批量压缩/时间还原调度器（后台保活）
    │   ├── MediaRepository.kt          # MediaStore 相册聚合、照片查询与副本识别
    │   ├── CompressionEngine.kt        # 解码/缩放/WebP·JPEG·UltraHDR 编码 + 预估采样
    │   ├── MediaWriter.kt              # 覆盖原图 / 同相册 _compressed(_hdr) 副本写入
    │   └── hdr/
    │       ├── GainmapMath.kt          # Box/Guided Filter、摄影算法 Gainmap、GMNet 上采样、HLG 数学核
    │       ├── GmnetGainmapEngine.kt   # ONNX Runtime 单例会话与 448px+256px 双分支推理
    │       ├── JpegMpfPatcher.kt       # MPF APP2 拆分与 EXIF 修改后 Entry-1 Offset 修正
    │       └── UltraHdrWriter.kt       # Android 14 ALPHA_8 Gainmap 封装与无损 EXIF 桥
    ├── ui/
    │   ├── AppRoot.kt                  # 根路由与方向性物理转场
    │   ├── theme/Theme.kt              # Iris Keepsake 集中式设计令牌（亮/暗）
    │   ├── components/
    │   │   └── KeepsakePrimitives.kt   # 柔紫微影卡片、摘要渐变卡、柔感刻度滑轨、蓄力按钮与光晕弹窗
    │   └── screens/
    │       ├── AlbumListScreen.kt      # 相册总览与摘要渐变卡
    │       ├── AlbumScreen.kt          # 3 列照片网格 + 时间轴滑块 + 白色胶囊与鸢尾紫悬浮圆钮
    │       ├── FilterSheet.kt          # 34dp 纯白筛选抽屉
    │       ├── CompressScreen.kt       # 压缩与 Ultra HDR 参数设置页
    │       ├── TimeRestoreScreen.kt    # 独立批量时间检测与还原页
    │       └── ProgressUi.kt           # 确认弹窗 + 同心波纹进度完成弹窗
    ├── service/BatchKeepAliveService.kt # 前台服务 + WakeLock 后台保活
    └── util/Formats.kt                 # 字节与本地自然日格式化工具
```

---

## 构建与测试

环境要求：JDK 17+（推荐 Android Studio 内置 JBR 21）、Android SDK Platform 35、`minSdk = 26 / targetSdk = 35`（Ultra HDR 需 Android 14 / API 34+ 设备，低版本自动隐藏并降级为 SDR）。

```bash
# 1. 运行 JVM 纯数学与 MPF 容器单元测试（GainmapMathTest）
./gradlew testDebugUnitTest

# 2. 编译 Debug APK（仅打包 arm64-v8a）
./gradlew assembleDebug

# 3. 在 Android 14+ 真机或模拟器上运行 GMNet AI + 算法 Ultra HDR 端到端测试
./gradlew connectedDebugAndroidTest
```

### 实测结果（Pixel 9 AVD · Android 15 · arm64-v8a）
- `GainmapMathTest`（JVM 单测）：全部通过（HLG 锚点、暗部零抬升 + 肤色保护、导向滤波贴边上采样、`JpegMpfPatcher` 改写 EXIF 后 Offset 修正）。
- `UltraHdrInstrumentedTest`（Android 15 实机测试）：
  - GMNet 本地 AI 推理冷启动 `586 ms`、热启动 `380 ms`（CPU 4 线程），`hasGainmap() == true`，峰值 `ratioMax = 5.00x`；
  - 摄影算法 Ultra HDR `hasGainmap() == true`，峰值 `ratioMax = 4.38x`；
  - 经 `JpegMpfPatcher` 拼接后原始 EXIF `Make` / `Model` / `DateTimeOriginal` 100% 完整保留。
