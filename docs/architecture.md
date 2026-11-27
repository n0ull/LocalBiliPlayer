# LocalBiliPlayer 架构设计

> 状态：v1 架构已锁定（2026-11-23）。两个真机原型验证均已通过（播放内核、缓存访问）。
> 决策详情见 `.scratch/local-bili-player/issues/`，本文是汇总。

## 1. 目标与非目标

**目标**：一个 Android 本地「兜底播放器」——在 B站 大会员过期或缓存失效后，绕开 B站 App 的会员/有效期校验，**直接播放手机里已缓存的 B站 DASH 音视频流**。只读，不修改、不搬运任何缓存文件。

**非目标（v1 / 当前）**：

- 文件管理（浏览/复制/移动/删除缓存）——由 B站客户端负责。
- 通用视频文件导入。
- 弹幕、播放列表与自动连播、单视频时间轴章节、合集——**v2**。
- 加密（DRM）内容解密——遇到只标记「不可播」。

## 2. 已核实的关键事实

| 项 | 结论 |
|---|---|
| 缓存结构 | `download/<aid>/c_<cid>/<qn>/{video.m4s, audio.m4s, index.json}`；`c_<cid>/` 下有 `entry.json`、`cover.jpg`、`danmaku.xml/pb`、`subtitles/*.subtitle` |
| 字幕格式 | 共 252 个 `.subtitle` 均位于 `subtitles/`，为 B 站 BCC JSON（`body: [{from, to, content, ...}]`，秒级浮点）；含带 `lang`/`"type": "AIsubtitle"` 的多语言 AI 字幕与无 `lang`/`type` 字段的人工字幕（存在时间重叠条目） |
| 容器 | `.m4s` 是标准 fragmented MP4（`ftyp`→`moov`(含 `mvex`)→`sidx`→`moof`+`mdat`），**无** PC 版 9 字节前缀；普通播放器不认是容器形态 + 扩展名问题 |
| 编码 | HEVC(`codecid 12`) / AVC(`7`) / AV1(`13`)；音频 AAC(`codecid 0`) |
| 编码识别 | `index.json` 的 `codecid` + fMP4 `stsd`（`hev1`/`avc1`/`av01`）交叉验证 |
| DRM | 实测 527 条流 `widevinePssh` / `bilidrmUri` 全空；`no_rexcode` 全 `false` |
| 规模 | 518 个 aid、527 条流、约 97.3 GB；约 75 个竖屏视频 |

## 3. 决策记录（摘要）

| 决策 | 结论 | 详情 |
|---|---|---|
| 播放内核 | Media3 直接播 fMP4 + `MergingMediaSource`，**不集成 ffmpeg** | [03](.scratch/local-bili-player/issues/03-playback-core.md)、[05](.scratch/local-bili-player/issues/05-verify-playback.md) |
| 缓存访问 | **SAF 子目录授权优先，Shizuku 兜底** | [02](.scratch/local-bili-player/issues/02-cache-access.md)、[06](.scratch/local-bili-player/issues/06-verify-access.md) |
| 范围 | v1 只做：扫描 → 列表 → 播放 → 画质切换 | [01](.scratch/local-bili-player/issues/01-product-scope.md) |
| UI | Jetpack Compose；列表默认按下载时间倒序；自动方向 + 手动旋转（不记忆） | [04](.scratch/local-bili-player/issues/04-ui-interaction.md) |

## 4. 模块划分

依赖方向单一，从 UI 往下：

```
ui (Compose)  ──►  player (Media3 封装)  ──►  model
      │
      └────────►  cache (扫描 + 访问)     ──►  model
```

| 模块 | 职责 | 不负责 |
|---|---|---|
| `model` | 纯数据：`VideoItem`、`StreamInfo`、`SubtitleCue`/`SubtitleTrack`、`SubtitleStyleProfile` | 任何 IO、Android 依赖 |
| `cache` | 遍历缓存目录、解析 `entry.json`/`index.json`、产出 `VideoItem` 与播放前 DRM/可读性预检；封装 SAF / Shizuku 两种访问 | 播放、UI |
| `player` | 封装 ExoPlayer：把 `video.m4s` + `audio.m4s` 合并成一个源，暴露播放、倍速与单集循环控制，及本地续播进度与字幕样式配置存储（`PlaybackProgressStore`、`SubtitleStyleStore`） | 扫描、UI |
| `ui` | Compose 列表页 + 播放页；通过 ViewModel 使用 cache / player | 直接碰文件系统 |

> 说明：模块边界即包边界（`localbiliplayer.model` / `.cache` / `.player` / `.ui`）。别为 4 个模块建 4 个 Gradle module——一个 `:app` 就够。

## 5. 缓存访问

**主路径：SAF 子目录授权**（已真机验证，Android 12 MIUI）

- 首次运行用 `ACTION_OPEN_DOCUMENT_TREE` + `EXTRA_INITIAL_URI` 指向 `Android/data/tv.danmaku.bili/download`，用户授权后 `takePersistableUriPermission` 拿持久授权（**重启仍有效**，已实测）。
- 读取用 `DocumentFile`。

**兜底：Shizuku**（shell 权限 + `File` API）

- 当 SAF 不可用时引导用户（系统升级到 Android 13+ 后 SAF 漏洞封堵，届时必须走这条）。
- Shizuku 需装 App + 配对激活，**重启后需重新激活**；有 root 可用 Sui。

**扫描策略**（性能约束来自真机数据）

- `DocumentFile.listFiles()` 每次是 Binder 调用：全量三层遍历 15–19s。
- 因此：**后台线程**执行；**只遍历 `aid` → `c_` 两层**，读该层的 `entry.json` / `cover.jpg`；`qn` 层等播放时再列。
- 启动读取上次的扫描结果。首页通过下拉、刷新按钮或首次扫描按钮手动扫描，结果存为 App 私有 JSON。

## 6. 播放内核

**方案**：Media3 `ProgressiveMediaSource` 分别包装两个文件 URI，交给 `MergingMediaSource` 合并为一个时间线。

```
video.m4s ─► ProgressiveMediaSource ─┐
                                      ├─► MergingMediaSource ─► ExoPlayer
audio.m4s ─► ProgressiveMediaSource ─┘
```

**为什么不用 ffmpeg**：缓存已是标准 fMP4，`FragmentedMp4Extractor` 原生支持；ffmpeg 只会增重 APK、产生中间文件、违背「轻量」。真机验证：HEVC/AVC 均 `STATE_READY`，seek 生效，音频轨道活跃，无错误。

**其他**
- DRM（`widevinePssh`/`bilidrmUri` 非空）→ `playable=false`，列表标记。
- AV1 → 交系统解码器（可能软解），文档记录，不做特殊处理。
- 画质切换：同一 `c_<cid>` 多个 `qn` 时可选（现缓存基本一视频一画质，属预留）。

## 7. UI 与交互

- **列表页**（固定竖屏）：默认按缓存下载时间倒序。条目 = 封面 + 标题 + UP + 时长 + 画质角标。
- **播放页**：`PlayerView`（经 `AndroidView` 嵌入 Compose）+ 基础控制。
- **横竖屏**：自动按视频方向（`entry.json` 的 `width/height`，播放时用实际尺寸兜底）；播放页提供旋转按钮循环「跟随 → 强制横 → 强制竖」，**不记忆**。

### 播放续播

- `PlaybackProgressStore` 按 `${aid}_${cid}` 将播放进度保存到 App 私有 `SharedPreferences`，不修改缓存目录。
- 开头不足 5 秒不记录（若原有进度拖回开头则清除）；播完（`STATE_ENDED`）或距结尾不足 5 秒自动清零，下次从头播放。
- 在暂停、播完、播放中定期、切到后台（`ON_STOP`，不暂停后台播放）和退出播放页时保存。
- 开启「自动续播」（默认开启）时自动从历史位置起播，并在左下角短暂提示「已续播至 mm:ss · 从头播放」；可在设置页关闭「自动续播」或清除全部续播记录。

### 字幕

- 扫描阶段复用 `c_<cid>/` 列目录结果顺带记录 `subtitlesDirUri`（零额外 Binder 耗时）；`ScanResultStore` 快照升至 v2（旧快照自动失效并引导重新扫描一次）。
- 进播放页后在后台按需读取 `subtitles/*.subtitle` 并解析（`BiliSubtitleParser`），不阻塞起播。
- 默认开启并持久化记住是否开启字幕（可在设置页「默认开启字幕」或播放页「媒体设置 → 字幕」开关与切换）；开启时优先选人工字幕（中文优先），其次中文 AI、英语 AI、其他轨道；支持重叠时间轴多行同时显示。
- 字幕样式支持多套 Profile（内置「默认」「默认大字号」「大字号无底」+ 用户自定义命名方案），通过 `SubtitleStyleStore` 持久化并全局记住当前选用方案；每套方案包含字号（`14~32`，独立于系统 `fontScale`）、外观（半透明黑底 / 深黑底 / 无底黑边 / 黄字黑边）与底部位置（偏低 / 标准 / 偏高）。
- 设置页「字幕样式」提供顶部 16:9 实时预览与新建/编辑/重命名/删除管理；播放页「媒体设置 → 字幕样式」支持边看画面边一键切换方案（切换后不自动关闭面板）。

### 首页筛选（v2）

- `LibraryFilter` 使用已有缓存的尺寸、画质、时长和 UP 主显示名。每项单选，组合条件须同时满足。时长三档为不足 5 分钟、5 分钟至不足 20 分钟、20 分钟及以上。
- 横竖屏沿用 `VideoItem.isPortrait`，尺寸缺失的条目仅在方向选为「全部」时参与匹配。未知时长同理，画质与 UP 主选项取自已有值，同名 UP 主归为一项。
- UP 主选择页可以按显示名搜索候选，忽略大小写和首尾空白。选择之前只缩小候选范围，「全部」始终可选。
- `ListState` 从完整列表派生显示结果。播放返回和手动刷新保留条件，冷启动和切换目录回到「全部」。

### 首页搜索

- 点首页的搜索图标展开标题搜索。`ListState` 按标题做不区分大小写的子串匹配，忽略搜索词首尾空白。搜索和筛选须同时匹配。
- 播放返回和手动刷新保留搜索词，冷启动、切换目录和关闭搜索清空搜索词。清空搜索词时保留筛选。

### 首页排序

- 点击列表右上角显示的当前顺序，打开单选对话框。下载时间、时长、标题和 UP 主名称均支持正反序，默认最近下载优先。标题和 UP 主名称按中文拼音排序，英文字母忽略大小写。
- `ListState` 与 `LibraryGroup` 从完整列表派生按 `aid` 合并的分组并执行排序与筛选：组内分 P 固定按 `pageIndex` 升序；最近/最早下载分别取组内最大/最小 `timeCreateStamp`；时长取组内总时长；缺值排在末尾，同值沿用快照顺序。
- 切换排序会回到列表顶部。播放返回和手动刷新保留选择，冷启动和切换目录恢复默认。

### 多 P 分集

- `EntryJsonParser` 补充读取 `page_data.part` 到 `VideoItem.partTitle`；`ScanResultStore` 快照升至 v3（旧快照自动失效并引导重新扫描一次）。
- 首页采用「同 `aid` 合并 + 就地展开」：同一 `aid` 下有多个 `c_<cid>` 时合并为 1 张卡片（封面左上显示 `NP`，总时长）；点卡片主体直接播放上次有续播记录的分 P（无记录则播 `pageIndex` 最小的首 P）；点右侧 `NP ▾` 按钮就地展开各分 P 子行直接选集。单缓存且 `pageIndex > 1` 的条目在标题下方显示 `P 序号 · 分 P 名`。
- 搜索匹配主标题或任一分 P 名；筛选满足组内任一分 P 即保留该组。
- 播放页针对多 P 视频在顶栏展示当前分 P 副标题及「选集」按钮（亦可在「更多选项 → 选集」打开面板），支持手动切 P 并通过外提 `PlaybackWindow` 避免切 P 触发竖屏闪屏。当前不做播完自动连播下一 P（待后续播放列表体系确立后再接）。

## 8. 数据模型

```kotlin
data class VideoItem(
    val aid: String,
    val cid: String,
    val title: String,
    val ownerName: String,
    val durationMs: Long,
    val qualityLabel: String,      // "1080P" / "1080P60" / "4K" ...
    val width: Int,
    val height: Int,
    val pageIndex: Int,            // 分 P 序号
    val timeCreateStamp: Long,
    val playable: Boolean,
    val videoUri: Uri,             // video.m4s
    val audioUri: Uri,             // audio.m4s
    val indexUri: Uri?,            // index.json
    val coverUri: Uri?,            // cover.jpg（可能缺失）
    val subtitlesDirUri: Uri?,     // subtitles/（可能缺失）
    val partTitle: String,         // page_data.part（可能为空）
)
```

- 来源：`entry.json`（标题 / UP / 时长 / 画质 / 宽高 / 分 P）+ `index.json`（编码 / DRM / 流 URI）。
- 全部字段在扫描阶段一次读齐；`coverUri` 由图片库（Coil）懒加载。

## 9. 风险与验证计划

| 风险 | 影响 | 应对 |
|---|---|---|
| SAF 子目录漏洞在 Android 13+ 被封堵 | 系统升级后无法读取缓存 | 保留 Shizuku 兜底；文档记录 |
| SAF 遍历大量缓存 | 扫描期间可能影响滚动 | 用户手动触发，在后台批量查询目录元数据 |
| AV1 无硬解（部分设备） | 软解耗电/掉帧 | 交系统解码器，记录风险 |
| DRM 内容 | 无法播放 | 标记不可播，不解密 |
| B站缓存格式随版本变化 | 解析失败 | 解析层集中，字段缺失有兜底 |

**验证状态**：
- ✅ Media3 播放 B站 fMP4（HEVC/AVC，seek，音频）——工单 05。
- ✅ SAF 授权 + 持久性 + 读取性能——工单 06。
- ⬜ 端到端（扫描 → 列表 → 播放）——实现阶段进行。

## 10. 未决问题

- **Shizuku 降级引导的具体流程**（首次运行如何提示、如何配对）——实现时细化。
- 其余 v2 功能（弹幕/播放列表与自动连播/单视频时间轴章节/合集）的具体形态——后续再议。
