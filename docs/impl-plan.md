# LocalBiliPlayer v1 实现计划

> 依据：`docs/architecture.md`（架构已锁定）。
> 原则：每阶段都可真机验证；不过度设计；不为 4 个模块建 4 个 Gradle module。

## 1. 目标

实现 v1 闭环：**扫描缓存 → 列表 → 播放 → 画质切换**。
配套一个**专门的验证/自测页**，用于端到端核对（不是临时 Activity）。

## 2. 非目标

文件管理 / 通用导入；弹幕、字幕、分 P、合集、筛选（v2）；DRM 解密；续播历史（v1 不做）。

## 3. 技术栈与依赖

| 用途 | 选型 |
|---|---|
| 语言 | Kotlin（AGP 9 内置，无需 KGP 插件） |
| UI | Jetpack Compose（BOM）+ Material3 + `Activity-Compose` |
| 播放 | Media3 `1.11.1`（已引入） |
| 存储访问 | SAF + `androidx.documentfile`（已引入）；Shizuku 兜底（阶段 4） |
| 图片 | Coil |
| 并发 | kotlinx-coroutines |

不引入：Hilt、Room、Retrofit、导航框架（页面就两个，用普通路由）。

## 4. 包结构

```
com.n0ull140.localbiliplayer
├── model/    VideoItem, OrientationMode
├── cache/    CacheRepository, CacheSource, SafCacheSource, EntryJsonParser
├── player/   PlayerController
└── ui/       MainActivity, ListScreen, PlayerScreen, VerifyScreen
```

## 5. 阶段与验证

### 阶段 -1 — 工程检查配置（先于写代码）✅ 已完成
- 接入 **ktlint-gradle 14.2.0**（挂 `check`）、**Android Lint**（`checkReleaseBuilds` + `abortOnError`）。
- **detekt 暂缓**：稳定版 1.23.8 不支持 Gradle 9，只有 `2.0.0-alpha.6`（有未修的 type-resolution bug）——等 2.0 稳定再接入。
- 决策（已定）：三者全要 → 修正为 ktlint + Lint 先行；挂 `check`；**不建 git/CI**。
- **验证**：`./gradlew check` 通过（EXIT=0）；ktlint 实测能抓到违规并修复。

### 阶段 0 — 工程就位
- 加依赖（Compose BOM、activity-compose、material3、coil、coroutines、lifecycle-viewmodel-compose）；建包结构；确认 Kotlin/Compose 编译通过。
- **验证**：装到真机，启动显示空白 Compose 页。

### 阶段 1 — 扫描（cache，最高风险）
- `SafCacheSource`：用已持久化的 SAF tree URI 遍历 `aid → c_`，解析 `entry.json` 产出 `VideoItem`；读 `index.json` 取编码/DRM 标记 `playable`。
- `CacheRepository.scan()` 放后台（coroutine），只遍历两层（不深入 `qn`）。
- `VerifyScreen`：显示扫描耗时、条目数、前若干条标题。
- **验证**：真机看到约 518 条、标题正确、耗时可接受（预期几秒）。

### 阶段 2 — 列表 UI
- `ListScreen`：RecyclerView 等价物（LazyColumn）；条目 = 封面（Coil）+ 标题 + UP + 时长 + 画质角标；按下载时间倒序。
- 打开首页时读取上次的结果，扫描由首页的刷新操作或首次扫描按钮触发。加载、空目录和错误有对应提示。
- **验证**：列表滚动流畅、封面显示、下拉刷新可用。

### 阶段 3 — 播放（player + 播放页）
- `PlayerController`：`ProgressiveMediaSource` × 2 + `MergingMediaSource`；暴露 `play/seek/release`。
- `PlayerScreen`：`PlayerView` 经 `AndroidView`；播放/暂停、进度条；旋转按钮（跟随→强制横→强制竖，不记忆）。
- 方向：扫描得到的 `width/height` 判断，播放时用实际尺寸兜底。
- **验证**：点条目 → 出声出画；seek；切方向；返回列表。

### 阶段 4 — Shizuku 兜底（**暂缓**，改为文档记录）
- **决策（2026-11-24）**：暂不集成。核实结论：`MANAGE_EXTERNAL_STORAGE` 也**不能**读其他 App 的 `Android/data`；Shizuku 无文件系统 API，完整兜底需 `UserService`（shell 进程遍历）+ `ParcelFileDescriptor` 传 fd 给 Media3，成本远高于 SAF，且只在 **Android 13+**（SAF 失效后）才用得到。
- **已知限制（写入文档）**：Android 13 起 SAF 子目录授权失效时，本版不支持读取 B站缓存；用户可手动把缓存复制到公共目录再播。
- **状态**：代码不实现；如未来需要，按 Shizuku 官方 UserService 方案再做。

### 阶段 5 — 收尾 ✅ 已完成：`ScanResultStore` 把扫描结果存 App 私有 JSON（带来源 URI 校验），供首页启动时读取。
- **验证**：首次扫描写入缓存后 `force-stop` 重启，列表**秒开**（不再等待 17.8s）。
- **清理**：XML 主题改走 appcompat（`Theme.AppCompat.DayNight.NoActionBar`），移除 `material` 依赖。
- DRM：播放时检查（阶段 3 已实现）；列表不预标记。

### 阶段 6（v1.x）— 播放页 UX

- `PlayerView` 提供播放、暂停、快进、快退、时间轴和倍速。播放时控件在 3.5 秒无操作后收起，暂停和播完时保持显示，点按画面切换显隐。
- `PlayerScreen` 的顶部显示返回、标题、切换横竖屏和画面比例。比例菜单标出当前模式，打开期间保留控件。方向和比例以设置默认值开始，调整仅对本次播放有效。
- 控件避让系统栏和刘海，视频画面尺寸独立于控件显隐。离开播放页时恢复进入前的方向和系统栏外观，并显示系统栏。准备播放时有加载反馈，读取失败、DRM 和播放器错误有相应提示。
- 列表滚动位置随 `ListState` 保留，返回时可以接着浏览。
- **验证**：运行 `./gradlew check`。用横屏和竖屏缓存检查点按显隐、暂停、拖动进度、倍速、播完重播、画面比例、切换方向和返回后的列表位置。用 DRM 标记及损坏缓存检查错误提示。
- **待决**：跨次续播、双击和亮度／音量手势。

## 6. 关键契约（草案）

```kotlin
// model
data class VideoItem(
    val aid: String, val cid: String,
    val title: String, val ownerName: String,
    val durationMs: Long, val qualityLabel: String,
    val width: Int, val height: Int, val page: Int,
    val playable: Boolean,
    val videoUri: Uri, val audioUri: Uri, val coverUri: Uri?,
)

interface CacheSource {
    suspend fun listVideos(): List<VideoItem>
    fun coverUri(item: VideoItem): Uri?
}

class CacheRepository(private val sources: List<CacheSource>) { ... } // 按可用性择一

class PlayerController {
    fun play(item: VideoItem)
    fun seekTo(ms: Long)
    fun setOrientationMode(mode: OrientationMode)
    fun release()
}
```

> 接口以「能跑通端到端」为准，实现过程中如发现坏接口，先提结构调整再改。

## 7. 决策记录

| # | 问题 | 结论 |
|---|---|---|
| 1 | Compose BOM 版本 | 最新稳定（构建时解析） |
| 2 | Shizuku 时机 | 阶段 4 集成 |
| 3 | 验证页入口 | **设置里的入口**（非独立 Activity） |
| 4 | 列表排序 | 按下载时间倒序；v1 不做「按 UP 主筛选」 |
| 5 | 检查工具 | ktlint + detekt + Android Lint，挂 `check` |
| 6 | git / CI | v1 不建，代码成形后再议 |
