# 架构说明

准备改代码时从上往下读完这篇就够了。UI 常量、筛选阈值和具体字段列表直接看对应源码，这里只写整体结构、为什么这么做，以及容易踩的坑。

## 四个包怎么分工

整个工程只有一个 `:app` 模块，源码都在 `app/src/main/java/app/n0ull140/localbiliplayer/` 下，依赖单向往下走：

```
ui (Compose 页面与状态)
  ├──► cache  (SAF 扫描、解析、预检、快照)  ──► model
  └──► player (Media3 封装、设置、进度、样式) ──► model
```

- `model`：放纯数据结构和少量值校验（如 `VideoItem`、`VideoCollection`、`VideoChapter`、`SubtitleTrack`、`SubtitleStyleProfile`）。除了 `VideoItem` 用了 `android.net.Uri`，其余都是纯 Kotlin，不碰 IO 和 UI。
- `cache`：以 `CacheRepository` 为唯一对外入口，收拢 SAF 授权状态、目录扫描（`SafCacheSource`）、JSON 解析（`EntryJsonParser`、`BiliSubtitleParser`）、播放前检查、扫描快照（`ScanResultStore`），以及按需查询 B 站合集（`BiliCollectionClient`）与独立合集清单持久化（`CollectionStore`）、按需查询官方时间线章节（`BiliChapterClient`）与独立章节缓存（`ChapterStore`）。
- `player`：用 `PlaybackService`（`MediaSessionService` 前台媒体服务）托管 `ExoPlayer` 与 `MediaSession`，配合 `HeadsetButtonHandler` 处理有线单键耳机连击与蓝牙媒体键分发；由 `PlayerController` 在会话内复用 `MediaController` 连接，统一管住播放队列、播放模式（`PlaybackMode`）、倍速、音轨状态与平台会话 Token，配合 `PlayerSettings`、`PlaybackProgressStore`、`SubtitleStyleStore` 管本地持久化。
- `ui`：五个 Compose 页面（列表、播放、设置、字幕样式、验证），路由与系统栏外观写在 `MainActivity`，主题与外观偏好持久化由 `AppTheme` / `ThemeStore` 负责；首页由 `ListState` 承载列表与缓存交互，播放页由 `PlayerSession`（内持纯 UI 状态机 `PlayerState` 与 `PlayerController`）统一承载会话编排、控制栏自动隐藏与设置双向同步，`PlayerBottomBar` 承载纯 Compose 底部控制栏与章节分段进度条，`PlayerPanels` 承载播放页各弹窗面板，`PlayerScreen` 按「纯视频 `PlayerView`（禁用内置控制器）→ 媒体内容叠加层（`SubtitleOverlay`）→ 控件与交互层」三层组织界面并传递底栏实测避让高度。

## 视频是怎么播出来的

1. **授权、扫描与按需合集归组**：在设置的验证页里通过 SAF 拿到 `Android/data/tv.danmaku.bili/download` 的持久读权限。`SafCacheSource` 用 `DocumentsContract` 游标以有界并发扫完目录（避免打满 Binder 线程池）、解析 `entry.json`，结果由 `CacheRepository` 交给 `ScanResultStore`（私有 `scan_result.json`）持久化。因为 SAF 遍历几百个目录要十多秒，所以首页启动直接读快照秒开，重新扫描交给用户手动触发，扫描完成后在首页以 Snackbar 提示更新结果。合集归组不自动批量联网：用户长按首页卡片或在播放页更多菜单触发「整合所属合集」时，`CacheRepository.integrateCollectionFor` 通过 `BiliCollectionClient` 单次请求 B 站公开视频详情接口解析 `ugc_season` 有序列表，由 `CollectionStore` 写入独立文件 `collections.json`（与 `scan_result.json` 分离，刷新缓存时自动按合集离线归组且不丢记录）；本地命中不少于 `MIN_COLLECTION_LOCAL_HITS`（2 条不同 `aid`）时在首页与播放页按合集顺序单层展平展示（嵌套多 P 标注 `E·P` 徽标），不足 2 条时退回普通卡片并保留合集记录，待后续下载更多同合集视频后自动归组。设置页「合集记录」支持查看、逐个解散或全部清除。
2. **播放前再查可用性与 DRM**：扫描阶段故意不读 `index.json`，列表条目默认先视作可播，省掉几百次额外文件读取。真正点开视频前，先由 `CacheRepository.checkPlayability` 检查 `video.m4s`、`audio.m4s` 与 `index.json`，确认文件仍在且没有 DRM 保护；若原视频已被外部删除，留在列表页提示用户，并按设置项 `PlayerSettings.missingVideoAction`（默认从列表与 `scan_result.json` 移除，也可改为保留）处理，播放页内切换分 P / 合集条目时同样按该设置兜底。
3. **合并音视频流、播放队列、后台播放与耳机线控**：`PlaybackService` 通过 `BiliMediaSourceFactory` 用两个 `ProgressiveMediaSource` 分别包住 `video.m4s` 和 `audio.m4s`，交给 `MergingMediaSource` 合成一条时间线在 `ExoPlayer` 中播放，外层由 `StopAtEndAwarePlayer` 包装以支持「播完暂停」模式停在片尾后按播放键重播本集、忽略快进防越界、按下一集直接切集播放，并启用 `mediaPlayback` 前台服务、音频焦点、拔耳机自动暂停（`setHandleAudioBecomingNoisy`）与本地唤醒锁（`WAKE_MODE_LOCAL`）。进入播放页时，`ListState.buildPlaybackQueueSnapshot` 将首页当前筛选、排序、搜索结果展平为本次会话队列快照，交给 `PlayerController` 复用同一条 `MediaController` 连接管理；`PlaybackMode`（播完暂停 / 单集循环 / 分 P 或合集连播 / 分 P 或合集循环 / 列表连播 / 列表循环，由 `PlayerSettings.playbackMode` 持久化并与播放页同步）管播完后的自动行为与队列范围——普通单 P 视频不在播放模式中展示分 P 选项且默认保留完整列表快照，使「播完暂停」与「单集循环」下控制栏下一集、通知栏与耳机仍可随时切集；播放页内触发合集整合后会调用 `PlayerController.refreshGroupQueue` 无缝同步当前组队列。耳机线控统一在 `PlaybackService` 的 `onMediaButtonEvent` 入口处理：`HeadsetButtonHandler` 解析有线单键（`KEYCODE_HEADSETHOOK`）的单击播放/暂停、双击下一曲/快进、三击上一曲/快退，上下曲动作按全局设置 `PlayerSettings.headsetButtonAction` 统一映射为「切换上/下一集」或「快进 / 快退」，其余专用媒体键交由 Media3 零延迟分发；`PlayerScreen` 将 `PlaybackService` 发布的平台会话 Token 绑定到 `Activity.mediaController`，由 `MainActivity.dispatchKeyEvent` 把前台硬件媒体键转发到同一入口，保证锁屏、前台与后台行为一致。默认切到后台自动暂停并在切回前台时恢复；开启「后台播放」（`PlayerSettings.backgroundPlayback`，设置页与播放页更多菜单同步）后，切到后台或锁屏继续播放音频并保留媒体通知栏，避免被系统（如 MIUI）强杀。播放页在 `PlayerController.isPlaying` 为真时通过 `PlayerView.keepScreenOn` 保持屏幕常亮，暂停后交还系统息屏策略；横屏锁定（防误触）后解锁按钮先显示一个控制栏超时（`CONTROLS_TIMEOUT_MS`，3.5s）再自动隐藏，点击画面重新唤出并重置计时，避免长时间观看时按钮分散注意力。
4. **后台按需读字幕与官方章节**：进入播放页后，由 `CacheRepository.loadSubtitles` 读取并解析本地 `subtitles/*.subtitle`，同时由 `CacheRepository.loadChapters` 读取本地独立缓存 `chapters.json`（不自动联网、不拖慢起播）。用户可在播放页更多菜单手动触发「拉取章节 / 重新拉取章节 / 清除章节」，通过 `BiliChapterClient` 单次请求 `/x/player/v2` 解析 `view_points`（仅保留 `type == 2` 官方章节并忽略无关字段），落盘至 `ChapterStore` 后离线复用；`PlayerBottomBar` 在进度条上绘制章节分段刻度并支持拖动实时预览章节标题，同时在横屏底栏按钮行中间空位（竖屏置于进度条正上方）展示当前章节入口，点击可打开章节面板一键跳转。

## 为什么这样选

- **直接用 Media3 播 fMP4，不集成 ffmpeg**：真机实测过，B 站手机端缓存的 `.m4s` 本身就是标准单轨 fragmented MP4（没有 PC 版开头的 9 字节前缀），`FragmentedMp4Extractor` 原生就能播、能拖动进度。引入 ffmpeg 只会增大 APK 体积并多出中间文件。
- **SAF 优先，暂缓 Shizuku（2026-11-24 决策）**：Android 12 MIUI 下 `ACTION_OPEN_DOCUMENT_TREE` 配合 `EXTRA_INITIAL_URI` 能拿到重启仍有效的持久授权。`MANAGE_EXTERNAL_STORAGE` 也读不了其他应用的 `Android/data`；而 Shizuku 没有文件系统 API，兜底得自建 `UserService` 再经 `ParcelFileDescriptor` 转发给 Media3，复杂度远超当前收益，因此暂不集成。以后真要支持 Android 13+ 时再补。
- **保持依赖极简**：App 只有五个页面，不引入 Hilt、Room、Retrofit、Navigation，代码里也不使用 `ViewModel`（靠 `remember` 传参即可）；XML 主题只用 AppCompat。
- **封面内存缓存封顶 16 MiB**：根包 `LocalBiliPlayerApp`（`Application` + Coil `ImageLoaderFactory`）将 Coil 全局单例 `ImageLoader` 的强引用内存缓存上限设为 16 MiB，避免本地缓存数百条视频时按默认 20% 堆上限常驻几十 MB 封面图。
- **Release 使用全量 R8 优化。** 启用 `packageScope` 的对照包把 Kotlin 序列子类移出了父类所在的包，导致协程主调度器初始化时抛出 `IllegalAccessError`。
- **部分核心逻辑避开 `org.json`**：`EntryJsonParser`、`BiliSubtitleParser`、`BiliCollectionClient`、`CollectionStore`、`BiliChapterClient`、`ChapterStore` 与 `SubtitleStyleStore` 共用 `model/SimpleJsonReader` 做纯 Kotlin JSON 解析，使目录条目与 DRM 判定、合集与章节解析及持久化、字幕解析和样式存储能直接跑纯 JVM 单测；真正依赖 Android 框架的部分（如 `ScanResultStore`、文件持久化集成与中文拼音排序）则放进 `androidTest`。
- **静态检查暂缓 detekt**：目前 `./gradlew check` 已挂 ktlint 和 Android Lint；detekt 1.23.8 不兼容 Gradle 9，`2.0.0-alpha.6` 存在类型解析 bug，等稳定后再接入。

## 改代码容易踩的坑

- **改 `VideoItem` 字段别忘升快照版本**：`ScanResultStore` 目前是 `SCHEMA_VERSION = 3`。增改扫描落盘字段时，同步改 `EntryJsonParser`、`SafCacheSource`、`ScanResultStore` 并递增版本号，让老快照自动失效触发重扫，同时更新 `EntryJsonAndScanStoreTest`。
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
- AV1 直接交系统解码器，部分设备会走软解；DRM 内容只在播放前拦截提示，不解密。
- 前台与后台共用单一 `PlaybackService`（换取切换「后台播放」无闪烁、无双引擎分叉），因此关闭「后台播放」时系统通知区仍可能保留媒体卡片，切后台暂停后若在卡片上手动点播放会在后台继续出声；MIUI 省电策略/自启动限制属于系统级约束，极端内存压力下仍可能被系统回收。
- 屏幕常亮绑定 `PlayerController.isPlaying`：Media3 在缓冲期间会短暂报告 `isPlaying == false`，若缓冲时间超过系统息屏超时，屏幕仍可能熄灭。本地播放缓冲罕见，暂不改为 `isPlaying || isBuffering`。

**架构债与顺带发现（按需随新功能演进，不提前重构；当前总追踪 `#9`）**

- **顺带发现与观察项（现状可接受，暂不提前重构）**：
  - **`CacheRepository` 职责观察（`#21`）**：已收拢本地扫描/预检/字幕、合集（`BiliCollectionClient` / `CollectionStore`）与章节（`BiliChapterClient` / `ChapterStore`）三类职责；当前体量仍克制，保持单一入口不提前拆分，后续再叠加弹幕或评论等远端能力前需评估拆分。
  - **`PlayerController` 接口宽度观察（`#22`）**：对外暴露的状态流与时序契约（如 `checkpointProgress`、`onEnterBackground`、`refreshGroupQueue`、`removeFromQueue`、`release`）偏宽；外层已由 `PlayerSession` 收口，内部暂无需重写。
  - **`ScanResultStore` JSON 解析分叉（`#24`）**：仍使用 `org.json`（因而测试留在 `androidTest`），与其余共用 `SimpleJsonReader` 的存储模块略有分叉，暂不单独重写。
  - 播放页内各开关按各自权威来源存放（`PlayerState`、`PlayerController`、`PlayerSession`），无共享可变状态时不强行合并为大一统配置容器，写回 `PlayerSettings` 的四项双向设置统一由 `PlayerSession` 负责。
  - **`ListState.resolveVideoOpen` 批量预检无界并发**：点击已被外部删除的多 P / 合集主卡片（且设为自动移除）时，会并发对整组所有条目无上限扇出 `checkPlayability`。该路径低频触发，暂不提前改；后续若遇到大合集整组失效卡顿，应由 `CacheRepository` 在 `cache` 内部提供有界并发的批量预检能力，而非让 `ui` 层跨包复用 `SafCacheSource` 调度器。
  - **`MediaSession` 通知栏封面未限解码尺寸**：`PlaybackService` 将原始 `coverUri` 交给 `MediaMetadata.artworkUri`，由 Media3 默认 `DataSourceBitmapLoader` 按原图解码；与 Coil 列表封面并列为全仓另一处封面解码入口，后续可按需配置 `maxBitmapSize` 保持封面内存管控一致。
  - **`Player` 测试伪实现重复**：`PlayerControllerTest.FakePlayer`、`PlayerControllerPlayTest.StubPlayer`、`PlayerSessionTest.FakeSessionPlayer` 三份伪实现各自维护 `Player` 回调语义（`updatePlayWhenReady`、`seekTo` 的 `onPositionDiscontinuity` 等）；当前已对齐，但仍是三份，后续新增回调需改三处。若要做深模块化，应抽共享测试夹具（B 级改造，涉及 `test` / `androidTest` source set）。
  - **计时测试依赖真实 `delay`**：`PlayerSessionTest` 的续播提示、控制栏、解锁按钮超时测试使用真实 `delay` + 固定超时，慢速 CI/真机可能抖动；后续可引入 `TestDispatcher` / 虚拟时钟（B 级改造）。
  - **`ListStateRefreshTest` 直接操作 `titleSearch`**：测试直接使用与 UI 相同的公开 Compose `TextFieldState`，未走 `ListState` 的搜索入口；当前可接受，后续若要解耦可加程序化搜索接缝。
  - **`Player.Commands` 在纯 JVM 单测不可用**：`PlayerControllerTest` 的伪实现用 `Set<Int>` 表示命令集合，因为 `Player.Commands` 静态初始化在纯 JVM 单测会抛 `ExceptionInInitializerError`；androidTest 仍可用 `Player.Commands`。

**以后再做（当前未实现）**

- 多画质（多 `qn`）切换（目前 `SafCacheSource` 只取首个非 `subtitles` 目录，也没有多流模型和切换界面）。
- 弹幕，以及双击和亮度/音量手势。
