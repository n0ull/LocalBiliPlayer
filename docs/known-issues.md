# 已知问题、限制与架构债

这里记录当前版本的平台限制、已知问题、架构债与以后再做。架构结构与设计取舍见 [architecture.md](architecture.md)，测试与验证方式见 [testing.md](testing.md)。

## 已知限制

- **Android 13 起无法授权 `Android/data` 子目录**：系统封堵了 SAF 授权，当前版本没有 Shizuku 兜底，只能把缓存手动复制到公共目录后再授权。
- **Android 13+ 媒体通知可能不显示**：`AndroidManifest.xml` 声明了 `POST_NOTIFICATIONS`，但当前没有运行时请求入口。系统未授权时 `PlaybackService` 的前台服务通知不展示，`PlayerSettings.backgroundPlayback` 仍可后台出声，但无法从通知栏控制；若后续支持 Android 13+，需要在设置或验证页补授权请求。
- **AV1 软解与 DRM 不解密**：AV1 直接交系统解码器，部分设备会走软解；DRM 内容只在播放前拦截提示，不解密。
- **关闭后台播放后通知卡片可能残留**：前台与后台共用单一 `PlaybackService`（换取切换「后台播放」无闪烁、无双引擎分叉），因此关闭「后台播放」时系统通知区仍可能保留媒体卡片，切后台暂停后若在卡片上手动点播放会在后台继续出声；MIUI 省电策略/自启动限制属于系统级约束，极端内存压力下仍可能被系统回收。
- **缓冲超过息屏超时时屏幕可能熄灭**：屏幕常亮绑定 `PlayerController.isPlaying`；Media3 在缓冲期间会短暂报告 `isPlaying == false`，若缓冲时间超过系统息屏超时，屏幕仍可能熄灭。本地播放缓冲罕见，暂不改为 `isPlaying || isBuffering`。
- **自动亮度下第一次亮度拖动可能跳变**：亮度手势参考 B 站客户端移植实现的观察（2026-12 阅读 [bilibili-linux-android](https://github.com/xlzhen-940218/bilibili-linux-android) 的 `PlayerActivity` 手势实现）：自动亮度开启时仍以系统手动亮度值作为起点，第一次拖动可能跳一下；不读取 `SCREEN_BRIGHTNESS_MODE`，也不提供关闭该行为的开关。该结论未在其他 OEM/系统版本复测。
- **系统边缘手势可能抢走全屏手势**：全屏手势没有做系统手势边缘排除；从屏幕左右边缘起手时，系统返回手势可能抢走事件，需要真机验证后再决定是否加 `systemGestureExclusionRects` 或边缘死区。
- **seek 失败没有用户可见通道**：`seekTo`、`seekBack`、`seekForward` 失败时都是静默返回，横拖提交与底栏快进/快退无法区分成功与失败；目前保持静默。
- **手势边界细节**：未建模 `doubleTapMinTime`（40ms）、未给反馈加 live region、旋转时靠 `pointerInput` 的 size key 重启来取消旧手势；这些见 [testing.md](testing.md) 的「手势真机手测」清单，暂不提前加复杂度。

## 架构债与观察项

按需随新功能演进，不提前重构；`#9` 是两处模块接缝的总追踪，`#21`/`#22`/`#24` 是拆出的专项，其余为下面的内联观察。

> **2026-12-31 对账**：`#9` 提出的两处接缝已基本落地——快照读写与 `IOException` 容错已收进 `CacheRepository`（`ScanResultStore` 仅在其内部构造，UI 只经 `loadSavedVideos`/`saveVideos`/`scan` 等入口访问），播放会话的控制器↔状态协调已收进约 932 行的 `PlayerSession`，`PlayerScreen` 从约 1260 行降到约 645 行、剩余主要是平台接线与展示组件。因此不再按 `#9` 原文做大重构；未完成的具体项由 `#21`/`#22`/`#24` 与下面的内联条目承接。

- **`CacheRepository` 职责观察（`#21`）**：已收拢本地扫描/预检/字幕、合集（`BiliCollectionClient` / `CollectionStore`）与章节（`BiliChapterClient` / `ChapterStore`）三类职责；当前体量仍克制，保持单一入口不提前拆分，后续再叠加弹幕或评论等远端能力前需评估拆分。
- **`PlayerController` 接口宽度观察（`#22`）**：对外暴露的状态流与时序契约（如 `checkpointProgress`、`onEnterBackground`、`refreshGroupQueue`、`removeFromQueue`、`release`）偏宽；外层已由 `PlayerSession` 收口，内部暂无需重写。
- **`ScanResultStore` 的 JSON 边界（原 `#24`）**：`ScanResultStore` 依赖 `android.net.Uri` 和 `Context`，测试因此留在 `androidTest`；`SimpleJsonReader` 只服务不依赖 Android 的解析层。继续使用 `org.json` 是边界选择，不是待迁移的债。
- **JSON 写侧重复与 `SimpleJsonReader` 直接测试缺口**：`CollectionStore`、`ChapterStore`、`SubtitleStyleStore` 各复制了一份 `appendJsonString`；三处转义都有 round-trip 测试，当前语义一致。`SimpleJsonReader` 只有间接测试。是否把「单一 JSON 实现」定为契约仍是待决问题：若是，先抽共享 writer、补 reader 边界测试，再谈 `ScanResultStore`；若否，保持现状。
- 播放页内各开关按各自权威来源存放（`PlayerState`、`PlayerController`、`PlayerSession`），无共享可变状态时不强行合并为大一统配置容器，写回 `PlayerSettings` 的四项双向设置（`subtitlesEnabled`、`playbackMode`、`backgroundPlayback`、`landscapeSide`）统一由 `PlayerSession` 负责。
- **`ListState.resolveVideoOpen` 批量预检无界并发**：点击已被外部删除的多 P / 合集主卡片（且设为自动移除）时，会并发对整组所有条目无上限扇出 `checkPlayability`。该路径低频触发，暂不提前改；后续若遇到大合集整组失效卡顿，应由 `CacheRepository` 在 `cache` 内部提供有界并发的批量预检能力，而非让 `ui` 层跨包复用 `SafCacheSource` 调度器。
- **`Player` 测试伪实现重复**：`PlayerControllerTest.FakePlayer`、`PlayerControllerPlayTest.StubPlayer`、`PlayerSessionTest.FakeSessionPlayer` 三份伪实现各自维护 `Player` 回调语义（`updatePlayWhenReady`、`seekTo` 的 `onPositionDiscontinuity` 等）；当前已对齐，但仍是三份，后续新增回调需改三处。若要做深模块化，应抽共享测试夹具（B 级改造，涉及 `test` / `androidTest` source set）。
- **计时测试依赖真实 `delay`**：`PlayerSessionTest` 的续播提示、控制栏、解锁按钮超时测试使用真实 `delay` + 固定超时，慢速 CI/真机可能抖动；后续可引入 `TestDispatcher` / 虚拟时钟（B 级改造）。
- **`ListStateRefreshTest` 直接操作 `titleSearch`**：测试直接使用与 UI 相同的公开 Compose `TextFieldState`，未走 `ListState` 的搜索入口；当前可接受，后续若要解耦可加程序化搜索接缝。
- **`Player.Commands` 在纯 JVM 单测不可用**：`PlayerControllerTest` 的伪实现用 `Set<Int>` 表示命令集合，因为 `Player.Commands` 静态初始化在纯 JVM 单测会抛 `ExceptionInInitializerError`；androidTest 仍可用 `Player.Commands`。
- **手势桥接层没有可运行检查**：`PlayerGestureMachine` 的规则有 JVM 单测覆盖，双击后“播放/暂停 + 唤出控制栏”的 Session 契约也有 `PlayerSessionTest`（androidTest）覆盖；但 `PlayerGestureLayer` 的 `awaitEachGesture` 消费、第二指排水、越界 clamp、dispose 释放，以及“意图 → Session 调用”的桥接映射本身仍只能真机手测；项目没有引入 `ui-test-junit4`，暂不新增依赖。
- **`scrubPreviewMs` 与 `scrubOwner` 的清理耦合**：两者必须一起清，否则 `isScrubbing` 会永久为真、时间线轮询停摆。当前由 `PlayerSession.clearScrub()` 在切集、错误、退出、锁定、打开面板时统一处理，`PlayerState` 不单独清预览；后续新增拖动来源时要沿用 owner token。
- **`PlayerScreen` 体量**：已从 `#9` 记录时的约 1260 行降到约 645 行，控制器↔状态的时序协调已移入 `PlayerSession`，本文件主要聚合视频层、字幕层、手势层、顶栏、底栏、侧按钮、面板、锁屏与平台/生命周期接线；后续继续加展示交互前，可再把顶栏/续播提示/侧按钮/锁屏抽成独立 composable（纯 UI 拆分，不再是 `#9` 所说的协调层重构）。
- **`ScrubPreviewChip` 跨文件复用**：从 `PlayerBottomBar` 的 private 放宽为 internal，底栏与手势层共享同一个视觉组件；后续若出现更多预览入口，可考虑抽到独立的播放预览文件。

## 以后再做

- 多画质（多 `qn`）切换（目前 `SafCacheSource` 只取首个非 `subtitles` 目录，也没有多流模型和切换界面）。
- 弹幕。
