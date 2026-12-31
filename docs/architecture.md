# 架构说明

准备改代码时，先按下面的入口跳到相关章节；只想了解全貌再从头读。UI 常量、筛选阈值、具体字段列表和测试入口直接看对应源码与测试，这里只写整体结构、为什么这么做，以及容易踩的坑。构建、测试和发布命令见 [README](../README.md)。

> 术语：「多 P」指一个视频包含多个分 P；「分 P」指其中一个 `cid` 条目；「合集」是 B 站的 UGC 季，与分 P 是两种分组来源。

| 你要改 | 先读 |
|---|---|
| 扫描、缓存、快照 | 「四个包怎么分工」→「视频是怎么播出来的」第 1–2 步 →「改代码容易踩的坑」第 1 条 |
| 播放、队列、耳机、前后台 | 「视频是怎么播出来的」第 3 步 →「为什么这样选」→「已知问题与以后再做」 |
| 播放页手势、单击显隐控制栏、双击播放/暂停、横拖、亮度/音量 | 「视频是怎么播出来的」第 5 步 →「为什么这样选」的手势条目 →「改完怎么验证」的手势真机手测清单 |
| 字幕、章节 | 「视频是怎么播出来的」第 4 步 |
| 设置、UI、主题 | 「四个包怎么分工」的 `ui` |
| 构建、测试、发布 | [README](../README.md) 的「构建与检查」 |

## 四个包怎么分工

整个工程只有一个 `:app` 模块，源码都在 `app/src/main/java/app/n0ull140/localbiliplayer/` 下，依赖单向往下走：

```
ui (Compose 页面与状态)
  ├──► cache  (SAF 扫描、解析、预检、快照)  ──► model
  └──► player (Media3 封装、设置、进度、样式) ──► model
```

- `model`：放纯数据结构和少量值校验（如 `VideoItem`、`VideoCollection`、`VideoChapter`、`SubtitleTrack`、`SubtitleStyleProfile`）。除了 `VideoItem` 用了 `android.net.Uri`，其余都是纯 Kotlin，不碰 IO 和 UI。
- `cache`：对 `ui` 的唯一入口是 `CacheRepository`，它收拢 SAF 授权状态、目录扫描（`SafCacheSource`）、JSON 解析（`EntryJsonParser`、`BiliSubtitleParser`）、播放前检查、扫描快照（`ScanResultStore`），以及按需查询 B 站合集（`BiliCollectionClient`）与独立合集清单持久化（`CollectionStore`）、按需查询官方时间线章节（`BiliChapterClient`）与独立章节缓存（`ChapterStore`）。
- `player`：用 `PlaybackService`（`MediaSessionService` 前台媒体服务）托管 `ExoPlayer` 与 `MediaSession`，配合 `HeadsetButtonHandler` 处理有线单键耳机连击与蓝牙媒体键分发；由 `PlayerController` 在会话内复用 `MediaController` 连接，统一管住播放队列、播放模式（`PlaybackMode`）、倍速、音轨状态与平台会话 Token，配合 `PlayerSettings`、`PlaybackProgressStore`、`SubtitleStyleStore` 管本地持久化。
- `ui`：
  - **页面、路由与外观**：五个 Compose 页面（列表、播放、设置、字幕样式、验证）；路由和系统栏外观写在 `MainActivity`。由 `AppearanceSettings` 持久化主题与列表标签偏好，`AppTheme` 负责主题解析与应用。
  - **首页列表展示**：`LibraryLabelMode.forSort` 在按文件大小排序时临时显示大小，其他排序沿用用户偏好（默认画质），不回写设置。画质只在组行展示首个非空值，成员行不重复标注；大小模式下组行显示总大小，成员行在时长下方显示各自大小。标签模式不参与筛选、分组和播放队列构建。
  - **状态与编排**：首页由 `ListState` 承载列表与缓存交互；播放页由 `PlayerSession` 统一承载会话编排、控制栏自动隐藏和设置双向同步，内部持有 `PlayerState` 与 `PlayerController`。拖动预览 `scrubPreviewMs` 由 `PlayerState` 保存，`PlayerSession` 用 owner token 决定谁有权结束拖动，底栏和全屏手势共用同一份预览。
  - **播放页组件**：`PlayerScreen` 按「纯视频 `PlayerView`（禁用内置控制器）→ 叠加层 `SubtitleOverlay` → 控件与交互层」三层组织，并传递底栏实测避让高度；`PlayerGestureLayer` 属于第三层（控件与交互层），原位替换旧的全屏 tap catcher，不是新增的第四视觉层；`PlayerGesture.kt` 是纯 Kotlin 手势仲裁器，`PlayerDeviceControls` 收口窗口亮度与媒体音量；`PlayerBottomBar` 是纯 Compose 底部控制栏与章节分段进度条；`PlayerPanels` 承载各弹窗面板。

## 视频是怎么播出来的

1. **授权、扫描与合集归组**
   - **授权与扫描**：在设置的验证页通过 SAF 拿到 `Android/data/tv.danmaku.bili/download` 的持久读权限。`SafCacheSource` 用 `DocumentsContract` 游标、以有界并发扫描目录，避免打满 Binder 线程池；扫描只解析 `entry.json`，故意不读 `index.json`，省掉几百次额外文件读取；文件大小取自同一次游标查询的 `_size` 列（`video.m4s + audio.m4s`），零额外 IO。
   - **快照**：扫描结果由 `CacheRepository` 交给私有 `scan_result.json`（`ScanResultStore`）持久化。SAF 遍历几百个目录要十多秒，所以首页启动直接读快照，重新扫描交给用户手动触发；完成后在首页用 Snackbar 提示更新结果。
   - **合集归组**：不自动批量联网。用户长按首页卡片，或在播放页更多菜单点「整合所属合集」，`CacheRepository.integrateCollectionFor` 才单次请求 B 站公开详情接口（`/x/web-interface/view?aid=<aid>`）解析 `ugc_season` 有序列表；`CollectionStore` 写入独立的 `collections.json`，与 `scan_result.json` 分离，刷新缓存时按合集离线归组且不丢记录。
   - **长按快捷筛选**：长按首页卡片的弹窗同时提供「按该 UP 主筛选」，`ListState.filterByOwner` 只保留该 UP 主条件并清空画质、时长、横竖屏；之后仍可在筛选弹窗里继续叠加其他条件。
   - **合集展示**：本地命中不少于 2 条不同 `aid`（阈值在 `ui/LibraryGroup.kt`，即 `MIN_COLLECTION_LOCAL_HITS`）时，首页和播放页按合集顺序单层展平，嵌套的多 P 标 `E·P`；不足时退回普通卡片，但保留合集记录，等之后下载更多同合集视频再自动归组。设置页「合集记录」可查看、逐个解散或全部清除。
2. **播放前再查可用性与 DRM**
   - **扫描阶段**：故意不读 `index.json`，列表条目先默认视作可播，省掉几百次文件读取。
   - **播放前预检**：真正点开视频前，`CacheRepository.checkPlayability` 检查 `video.m4s`、`audio.m4s` 和 `index.json`，确认文件仍在且没有 DRM；若原视频已被外部删除，留在列表页提示，并按 `PlayerSettings.missingVideoAction` 处理（默认从列表与 `scan_result.json` 移除，也可改为保留）。播放页内切换分 P/合集条目时也按此设置兜底。
3. **合并音视频流、队列、耳机与前后台**
   - **合并流与前台服务**：`PlaybackService` 通过 `BiliMediaSourceFactory` 用两个 `ProgressiveMediaSource` 分别包住 `video.m4s` 和 `audio.m4s`，交给 `MergingMediaSource` 合成一条时间线在 `ExoPlayer` 中播放；外层 `StopAtEndAwarePlayer` 支持「播完暂停」停在片尾后按播放键重播本集、忽略快进防越界、按下一集直接切集。服务启用 `mediaPlayback` 前台服务、音频焦点、拔耳机自动暂停（`setHandleAudioBecomingNoisy`）和本地唤醒锁（`WAKE_MODE_LOCAL`）。
   - **队列快照**：进入播放页时，`ListState.buildPlaybackQueueSnapshot` 把首页当前筛选、排序和搜索结果展平成本次会话队列，交给 `PlayerController` 复用同一条 `MediaController` 连接管理。
   - **播放模式**：六种 `PlaybackMode`（播完暂停、单集循环、分 P/合集连播、分 P/合集循环、列表连播、列表循环）由 `PlayerSettings.playbackMode` 持久化，并与播放页同步。普通单 P 视频不展示分 P 选项，并默认保留完整列表快照，使「播完暂停」和「单集循环」下控制栏、通知栏和耳机仍能切下一集；播放页内整合合集后调用 `PlayerController.refreshGroupQueue` 无缝同步当前组队列。
   - **耳机线控**：统一在 `PlaybackService` 的 `onMediaButtonEvent` 入口处理。`HeadsetButtonHandler` 解析有线单键（`KEYCODE_HEADSETHOOK`）的单击播放/暂停、双击下一曲/快进、三击上一曲/快退；上下曲动作按全局设置 `PlayerSettings.headsetButtonAction` 映射为「切换上/下一集」或「快进 / 快退」，其余专用媒体键交给 Media3 零延迟分发。`PlayerScreen` 把平台会话 Token 绑定到 `Activity.mediaController`，`MainActivity.dispatchKeyEvent` 把前台硬件媒体键转发到同一入口，保证锁屏、前台、后台行为一致。
   - **前后台与屏幕常亮**：默认切到后台自动暂停、切回前台恢复；开启「后台播放」（`PlayerSettings.backgroundPlayback`，设置页与播放页更多菜单同步）后，切后台或锁屏继续播放音频并保留媒体通知栏，避免被系统（如 MIUI）强杀。播放页在 `PlayerController.isPlaying` 为真时用 `PlayerView.keepScreenOn` 保持屏幕常亮，暂停后交还系统息屏策略。
   - **锁屏防误触**：横屏锁定后，解锁按钮先显示一个控制栏超时（`CONTROLS_TIMEOUT_MS`，3.5s）再自动隐藏；点击画面重新唤出并重置计时，避免长时间观看时按钮分散注意力。
4. **按需读字幕与官方章节**
   - **字幕**：进入播放页后，`CacheRepository.loadSubtitles` 读取并解析本地 `subtitles/*.subtitle`；不自动联网，不拖慢起播。
   - **章节**：`CacheRepository.loadChapters` 读取本地独立缓存 `chapters.json`。用户可在播放页更多菜单手动「拉取章节 / 重新拉取章节 / 清除章节」；`BiliChapterClient` 单次请求 `/x/player/v2`，只保留 `view_points` 中 `type == 2` 的官方章节，落盘到 `ChapterStore` 后离线复用。
   - **章节 UI**：`PlayerBottomBar` 在进度条上画章节分段刻度，拖动时实时预览章节标题；横屏把当前章节入口放在底栏按钮行中间空位，竖屏放在进度条正上方，点击打开章节面板一键跳转。
5. **全屏手势：单击、双击播放/暂停、横拖进度、亮度与音量**
   - **仲裁规则集中在一处**：`PlayerGesture.kt` 的 `PlayerGestureMachine` 是纯 Kotlin 状态机，只消费按下/移动/抬起/取消和视口尺寸，输出 `Tap`、`DoubleTap`、`DragStarted`、`DragDelta`、`DragEnded`、`DragCancelled` 六种意图。滑过 slop 后一次性锁轴，`|dx| >= |dy|` 为水平；第二根手指会取消当前手势；第二次按下会取消待定的单击，第二指随后过 slop 则转为拖动，避免“既拖动又 toggleControls”的竞态。
   - **单击与双击**：单击在双击窗口（平台默认 300ms）结束后切换控制栏；双击不区分半区，与底栏播放键一样调用 `PlayerSession.togglePlayPause()`，由后者统一走 `PlayerController.togglePlayPause()`（含播完重播）并唤出控制栏，让控制栏隐藏时的暂停/恢复仍有可见反馈。双击不再承担快进/快退：按固定增量快进/快退只保留底栏按钮与耳机映射，连续进度跳转由横拖与进度条负责。
   - **横拖**：整屏宽约等于视频时长的 1/10，限制在 15 秒到 10 分钟；拖动期间只更新 `scrubPreviewMs`，抬手提交一次 `session.seekTo`，不逐帧 seek。
   - **竖拖**：左半屏亮度、右半屏音量；亮度锚点优先窗口覆盖值，否则取系统手动亮度（参考 B 站客户端移植实现的观察，属于设计选择，不判断自动亮度模式），目标 clamp 到 `[0.02, 1]`；音量走 `STREAM_MUSIC`、`flags=0`。退出播放页时把进入时的窗口亮度原值（含 `-1`）写回，避免泄漏到列表/设置页。
   - **共享拖动预览**：底栏和全屏手势都把预览写入 `PlayerState.scrubPreviewMs`；`PlayerSession` 用 owner token 保证只有发起者能结束拖动，底栏销毁时不会清掉全屏手势的 `isScrubbing`。底栏可见时显示底栏预览胶囊，隐藏时显示手势层中央胶囊。

## 为什么这样选

- **手势仲裁用纯状态机，不混用 Compose 内置 detector**：`detectTapGestures` 在等待第二次点击时会被拖拽取消，随后回落到第一次 up 触发 `onTap`；把单击、双击、横拖、竖拖放进一个 JVM 可测的 `PlayerGestureMachine`，既不依赖 Compose 回调时序，也能用单测锁住“第二次按下取消单击、第二指过 slop 转为拖动”这类不变量。
- **手势不内联进 PlayerScreen，也不单独做 Controller**：本轮曾考虑把仲裁写回约 640 行的 `PlayerScreen`，但 Compose 回调里会混入业务判断、无法 JVM 单测；也考虑过专用 `PlayerGestureController` + Actions/Anchors，但那是浅层接口，只会把 `PlayerSession`/`PlayerController` 再暴露一遍。保留纯 Kotlin `PlayerGestureMachine` + 薄桥接。
- **双击只做播放/暂停，不再按半屏快进/快退（2026-12-31 调整）**：旧设计让 `DoubleTap` 携带半区，在桥接层映射到 `seekBack/seekForward` 并维护中央秒数胶囊；但固定增量跳转已有底栏步进按钮（和耳机映射），连续进度跳转已有横拖预览，双击 seek 是第三条重复入口，还迫使意图携带只服务于它的半区参数与瞬时反馈状态。收敛后 `DoubleTap` 无参数，桥接层只调一次 `togglePlayPause()`；“隐藏控制栏时切换播放要唤出控制栏”是播放动作自身的可见性契约，因此放在 `PlayerSession.togglePlayPause()` 内，而不是让手势桥接层再编排一次 `toggleControls()`。
- **直接用 Media3 播 fMP4，不集成 ffmpeg**：真机实测过，B 站手机端缓存的 `.m4s` 本身就是标准单轨 fragmented MP4（没有 PC 版开头的 9 字节前缀），`FragmentedMp4Extractor` 原生就能播、能拖动进度。引入 ffmpeg 只会增大 APK 体积并多出中间文件。
- **SAF 优先，暂缓 Shizuku（2026-11-24 决策）**：Android 12 MIUI 下 `ACTION_OPEN_DOCUMENT_TREE` 配合 `EXTRA_INITIAL_URI` 能拿到重启仍有效的持久授权。`MANAGE_EXTERNAL_STORAGE` 也读不了其他应用的 `Android/data`；而 Shizuku 没有文件系统 API，兜底得自建 `UserService` 再经 `ParcelFileDescriptor` 转发给 Media3，复杂度远超当前收益，因此暂不集成。以后真要支持 Android 13+ 时再补。
- **保持依赖极简**：App 只有五个页面，不引入 Hilt、Room、Retrofit、Navigation，代码里也不使用 `ViewModel`（靠 `remember` 传参即可）；XML 主题只用 AppCompat。
- **封面内存缓存封顶 16 MiB**：根包 `LocalBiliPlayerApp`（`Application` + Coil `ImageLoaderFactory`）将 Coil 全局单例 `ImageLoader` 的强引用内存缓存上限设为 16 MiB，避免本地缓存数百条视频时按默认 20% 堆上限常驻几十 MB 封面图。
- **Release 使用 R8，但不启用 `packageScope`。** 曾启用 `packageScope` 的对照包把 Kotlin 序列子类和包内父类分到不同包，协程主调度器初始化时抛 `IllegalAccessError`；因此现在只保留 `optimization.enable = true`。
- **启动上报用 `ReportDrawnWhen` 而不是首帧**：`reportFullyDrawn` 决定系统的 TTFD。`AppNav` 里等 `LibraryStatus.isContentReady`（列表 / 待扫描 / 待授权 / 扫描失败）再上报，避免把 TTFD 停在首帧转圈；放在 `AppNav` 而非 `ListScreen`，切页不会 dispose 掉 reporter。
- **部分核心逻辑避开 `org.json`**：`EntryJsonParser`、`BiliSubtitleParser`、`BiliCollectionClient`、`CollectionStore`、`BiliChapterClient`、`ChapterStore` 与 `SubtitleStyleStore` 共用 `model/SimpleJsonReader` 做纯 Kotlin JSON 解析，使目录条目与 DRM 判定、合集与章节解析及持久化、字幕解析和样式存储能直接跑纯 JVM 单测；真正依赖 Android 框架的部分（如 `ScanResultStore`、文件持久化集成与中文拼音排序）则放进 `androidTest`。
- **静态检查暂缓 detekt**：目前 `./gradlew check` 已挂 ktlint 和 Android Lint；detekt 1.23.8 不兼容 Gradle 9，`2.0.0-alpha.6` 存在类型解析 bug，等稳定后再接入。

> 观察条件：fMP4 格式与 SAF 持久授权结论来自 2026-12 的 Android 12 MIUI 真机样本；Android 13+ 的 SAF 限制是系统行为，AV1 是否软解因设备而异，两者均未在本机复测。

## 改代码容易踩的坑

- **改 `VideoItem` 字段别忘升快照版本**：`ScanResultStore` 目前是 `SCHEMA_VERSION = 4`。增改扫描落盘字段时，同步改 `SafCacheSource`（来自 `entry.json` 的字段还要改 `EntryJsonParser`）、`ScanResultStore` 并递增版本号，让老快照自动失效触发重扫，同时更新 `EntryJsonAndScanStoreTest`。
- **别让 UI 绕开封装层**：读缓存文件统一走 `CacheRepository`，播放实例、播放队列、播放模式和倍速统一留在 `PlayerController`，不要在 UI 里另抄一份状态，也不要在 UI 直接用 `ContentResolver` 读缓存或自己建 `ExoPlayer`。
- **续播记录分了两个 SharedPreferences**：`PlaybackProgressStore` 把播放进度存在 `playback_progress`，把每个 `aid` 最近看的分 P 与每个合集最近看的视频（`col_<collectionId>`）存在 `playback_last_part`。拆分是为了不让多 P / 合集索引污染设置页显示的「已记录 N 个视频」计数；清理单集进度或拖回开头时，两边必须同步清理。
- **B 站本地缓存目录备忘**（Android 12 真机样本：518 个 `aid`、527 条流、约 97.3 GB，约 75 个竖屏视频）：

```
download/<aid>/c_<cid>/
├── entry.json            # 标题、UP 主、时长、画质、宽高、分 P 信息
├── cover.jpg
├── subtitles/*.subtitle  # B 站 BCC JSON（秒级浮点，可能重叠，含人工与 AI 字幕）
└── <qn>/
    ├── video.m4s         # 标准单轨 fMP4（HEVC / AVC / AV1，无 9 字节前缀）
    ├── audio.m4s         # 标准单轨 fMP4（AAC）
    └── index.json        # 含 DRM 字段（widevinePssh / bilidrmUri）
```

## 已知问题与以后再做

**已知限制**

- Android 13 起系统封堵了 `Android/data` 子目录的 SAF 授权，当前版本没有 Shizuku 兜底，只能把缓存手动复制到公共目录后再授权。
- **Android 13+ 媒体通知可能不显示**：`AndroidManifest.xml` 声明了 `POST_NOTIFICATIONS`，但当前没有运行时请求入口。系统未授权时 `PlaybackService` 的前台服务通知不展示，`PlayerSettings.backgroundPlayback` 仍可后台出声，但无法从通知栏控制；若后续支持 Android 13+，需要在设置或验证页补授权请求。
- AV1 直接交系统解码器，部分设备会走软解；DRM 内容只在播放前拦截提示，不解密。
- 前台与后台共用单一 `PlaybackService`（换取切换「后台播放」无闪烁、无双引擎分叉），因此关闭「后台播放」时系统通知区仍可能保留媒体卡片，切后台暂停后若在卡片上手动点播放会在后台继续出声；MIUI 省电策略/自启动限制属于系统级约束，极端内存压力下仍可能被系统回收。
- 屏幕常亮绑定 `PlayerController.isPlaying`：Media3 在缓冲期间会短暂报告 `isPlaying == false`，若缓冲时间超过系统息屏超时，屏幕仍可能熄灭。本地播放缓冲罕见，暂不改为 `isPlaying || isBuffering`。
- 亮度手势参考 B 站客户端移植实现的观察（2026-12 阅读 [bilibili-linux-android](https://github.com/xlzhen-940218/bilibili-linux-android) 的 `PlayerActivity` 手势实现）：自动亮度开启时仍以系统手动亮度值作为起点，第一次拖动可能跳一下；不读取 `SCREEN_BRIGHTNESS_MODE`，也不提供关闭该行为的开关。该结论未在其他 OEM/系统版本复测。
- 全屏手势没有做系统手势边缘排除；从屏幕左右边缘起手时，系统返回手势可能抢走事件，需要真机验证后再决定是否加 `systemGestureExclusionRects` 或边缘死区。

**架构债与顺带发现（按需随新功能演进，不提前重构；`#9` 是两处模块接缝的总追踪，`#21`/`#22`/`#24` 是拆出的专项，其余为下面的内联观察）**

> **2026-12-31 对账**：`#9` 提出的两处接缝已基本落地——快照读写与 `IOException` 容错已收进 `CacheRepository`（`ScanResultStore` 仅在其内部构造，UI 只经 `loadSavedVideos`/`saveVideos`/`scan` 等入口访问），播放会话的控制器↔状态协调已收进约 932 行的 `PlayerSession`，`PlayerScreen` 从约 1260 行降到约 645 行、剩余主要是平台接线与展示组件。因此不再按 `#9` 原文做大重构；未完成的具体项由 `#21`/`#22`/`#24` 与下面的内联条目承接。

- **顺带发现与观察项（现状可接受，暂不提前重构）**：
  - **`CacheRepository` 职责观察（`#21`）**：已收拢本地扫描/预检/字幕、合集（`BiliCollectionClient` / `CollectionStore`）与章节（`BiliChapterClient` / `ChapterStore`）三类职责；当前体量仍克制，保持单一入口不提前拆分，后续再叠加弹幕或评论等远端能力前需评估拆分。
  - **`PlayerController` 接口宽度观察（`#22`）**：对外暴露的状态流与时序契约（如 `checkpointProgress`、`onEnterBackground`、`refreshGroupQueue`、`removeFromQueue`、`release`）偏宽；外层已由 `PlayerSession` 收口，内部暂无需重写。
  - **`ScanResultStore` JSON 解析分叉（`#24`）**：仍使用 `org.json`（因而测试留在 `androidTest`），与其余共用 `SimpleJsonReader` 的存储模块略有分叉，暂不单独重写。
  - 播放页内各开关按各自权威来源存放（`PlayerState`、`PlayerController`、`PlayerSession`），无共享可变状态时不强行合并为大一统配置容器，写回 `PlayerSettings` 的四项双向设置（`subtitlesEnabled`、`playbackMode`、`backgroundPlayback`、`landscapeSide`）统一由 `PlayerSession` 负责。
  - **`ListState.resolveVideoOpen` 批量预检无界并发**：点击已被外部删除的多 P / 合集主卡片（且设为自动移除）时，会并发对整组所有条目无上限扇出 `checkPlayability`。该路径低频触发，暂不提前改；后续若遇到大合集整组失效卡顿，应由 `CacheRepository` 在 `cache` 内部提供有界并发的批量预检能力，而非让 `ui` 层跨包复用 `SafCacheSource` 调度器。
  - **`MediaSession` 通知栏封面未限解码尺寸**：`PlaybackService` 将原始 `coverUri` 交给 `MediaMetadata.artworkUri`，由 Media3 默认 `DataSourceBitmapLoader` 按原图解码；与 Coil 列表封面并列为全仓另一处封面解码入口，后续可按需配置 `maxBitmapSize` 保持封面内存管控一致。
  - **`Player` 测试伪实现重复**：`PlayerControllerTest.FakePlayer`、`PlayerControllerPlayTest.StubPlayer`、`PlayerSessionTest.FakeSessionPlayer` 三份伪实现各自维护 `Player` 回调语义（`updatePlayWhenReady`、`seekTo` 的 `onPositionDiscontinuity` 等）；当前已对齐，但仍是三份，后续新增回调需改三处。若要做深模块化，应抽共享测试夹具（B 级改造，涉及 `test` / `androidTest` source set）。
  - **计时测试依赖真实 `delay`**：`PlayerSessionTest` 的续播提示、控制栏、解锁按钮超时测试使用真实 `delay` + 固定超时，慢速 CI/真机可能抖动；后续可引入 `TestDispatcher` / 虚拟时钟（B 级改造）。
  - **`ListStateRefreshTest` 直接操作 `titleSearch`**：测试直接使用与 UI 相同的公开 Compose `TextFieldState`，未走 `ListState` 的搜索入口；当前可接受，后续若要解耦可加程序化搜索接缝。
  - **`Player.Commands` 在纯 JVM 单测不可用**：`PlayerControllerTest` 的伪实现用 `Set<Int>` 表示命令集合，因为 `Player.Commands` 静态初始化在纯 JVM 单测会抛 `ExceptionInInitializerError`；androidTest 仍可用 `Player.Commands`。
  - **手势桥接层没有可运行检查**：`PlayerGestureMachine` 的规则有 JVM 单测覆盖，双击后“播放/暂停 + 唤出控制栏”的 Session 契约也有 `PlayerSessionTest`（androidTest）覆盖；但 `PlayerGestureLayer` 的 `awaitEachGesture` 消费、第二指排水、越界 clamp、dispose 释放，以及“意图 → Session 调用”的桥接映射本身仍只能真机手测；项目没有引入 `ui-test-junit4`，暂不新增依赖。
  - **`scrubPreviewMs` 与 `scrubOwner` 的清理耦合**：两者必须一起清，否则 `isScrubbing` 会永久为真、时间线轮询停摆。当前由 `PlayerSession.clearScrub()` 在切集、错误、退出、锁定、打开面板时统一处理，`PlayerState` 不单独清预览；后续新增拖动来源时要沿用 owner token。
  - **`PlayerScreen` 体量**：已从 `#9` 记录时的约 1260 行降到约 645 行，控制器↔状态的时序协调已移入 `PlayerSession`，本文件主要聚合视频层、字幕层、手势层、顶栏、底栏、侧按钮、面板、锁屏与平台/生命周期接线；后续继续加展示交互前，可再把顶栏/续播提示/侧按钮/锁屏抽成独立 composable（纯 UI 拆分，不再是 `#9` 所说的协调层重构）。
  - **seek 失败没有用户可见通道**：`seekTo`、`seekBack`、`seekForward` 失败时都是静默返回，横拖提交与底栏快进/快退无法区分成功与失败；目前保持静默，登记为限制。
  - **`ScrubPreviewChip` 跨文件复用**：从 `PlayerBottomBar` 的 private 放宽为 internal，底栏与手势层共享同一个视觉组件；后续若出现更多预览入口，可考虑抽到独立的播放预览文件。
  - **手势边界细节**：未建模 `doubleTapMinTime`（40ms）、未给反馈加 live region、旋转时靠 `pointerInput` 的 size key 重启来取消旧手势；这些见「改完怎么验证」的「手势真机手测」清单，暂不提前加复杂度。
  - **顺带发现（只记录不修）**：`PlayerPanels.kt:429` 直接调用 `session.ui.dismissPanel()`，绕过 `PlayerSession.dismissPanel()` 的 `syncControlsLifecycle()`；与手势无关，后续可统一入口。

**以后再做（当前未实现）**

- 多画质（多 `qn`）切换（目前 `SafCacheSource` 只取首个非 `subtitles` 目录，也没有多流模型和切换界面）。
- 弹幕。

## 改完怎么验证

先按改动选测试类，命令见 [README](../README.md) 的「构建与检查」。

| 改动 | 测试类 |
|---|---|
| 扫描、快照、DRM 预检 | `EntryJsonAndScanStoreTest`（androidTest） |
| 播放器、队列、耳机 | `PlayerControllerTest`（test）、`PlayerControllerPlayTest`、`PlayerSessionTest`（androidTest） |
| 播放页手势、亮度/音量 | `PlayerGestureTest`、`PlayerDeviceControlsTest`（test）、`PlayerSessionTest`（androidTest） |
| 字幕、章节、合集 | `BiliSubtitleParserTest`、`BiliChapterAndStoreTest`、`BiliCollectionAndStoreTest`（test） |
| 主题、外观偏好与列表标签 | `AppThemeTest`、`AppearanceSettingsTest`（test）、`LibraryLabelModeTest`（androidTest） |
| UI 分组、排序、筛选、大小格式化 | `LibraryGroupTest`、`FileSizeFormatTest`（test）、`LibrarySortTest`、`LibraryFilterTest`、`ListStateFilterTest`（androidTest） |

### 手势真机手测（桥接层无 UI 测试）

`PlayerGestureLayer` 的 pointer 事件消费、第二指排水、旋转取消和反馈 UI 没有 Compose UI 测试；改手势或拖动所有权时必须按下面走一遍：

1. 单击视频区：控制栏在约一个双击窗口（平台默认 300ms）后才切换；窗口内第二次点击不提前触发切换。
2. 双击画面任意位置（不区分左右半屏）：切换播放/暂停并唤出控制栏——暂停后底栏常显播放键，再次双击恢复播放后控制栏按约 3.5s 超时自动隐藏；中央不再出现 `−N 秒`/`+N 秒` 或发生跳转；未过 slop 的第二次点击才发双击。
3. 横拖：只出现预览（底栏可见时在进度条上方，隐藏时在中央），抬手提交一次；第二指按下或旋转时取消且不 seek。
4. 左半屏竖拖亮度、右半屏竖拖音量，向上增大；松手后指示器约 600ms 消失。
5. 锁定态：`PlayerGestureLayer` 不组合，所有手势不生效；点画面只唤出解锁按钮。
6. 无障碍 `onClick`：读屏点击直接切换控制栏，不经过 300ms 双击窗口。
7. 退出播放页：窗口亮度恢复进入时的原值（含 `-1`）。
8. 音量固定时显示“不可调”；勿扰拒绝时数值保持不变（静默），不要误报成功。
9. 观察记录：从屏幕左右边缘起手是否被系统返回手势抢走；自动亮度下第一次亮度拖动是否跳变。不同 OEM/系统可能没有确定结论，记录设备和系统版本。
