# LocalBiliPlayer 架构地图

## Destination

一份**锁定的架构设计文档**：Android 12+ 手机上的「兜底播放器」——直接播放 B站 已缓存的 DASH 音视频流（会员过期/缓存失效后，绕开 B站 App 的校验），只读、不做文件管理。文档锁定后进入实现，第一个里程碑是两个真机原型验证（播放内核、缓存访问）。

## Notes

- 领域：Android 本地媒体、B站缓存格式、Android 存储访问（SAF / Shizuku）。
- 每个会话应查阅：`android-cli`（真机与构建）、`prototype`（原型验证）、`research`（外部事实）。
- 用户要求：轻量、小巧、复用系统能力；别过度设计。
- 工作方式（用户明示）：未决问题必须请用户决策，不用假设填充；沉默/暂时接受 ≠ 确认；发现偏离目的要暂停指出；破坏性变更要显式说明范围、契约影响与迁移方式。
- 已核实的关键事实（只读探测用户手机，未改动任何文件）：
  - 缓存结构 `download/<aid>/c_<cid>/<qn>/{video.m4s, audio.m4s, index.json}`，同级有 `entry.json` / `cover.jpg` / `danmaku.xml` / `danmaku.pb` / `subtitles/`。
  - 527 条流，**全部**是 DASH 分离 fMP4（`ftyp`→`moov`(含 `mvex`)→`sidx`→`moof`+`mdat`），无 PC 版 9 字节前缀。
  - 编码：HEVC(`codecid 12`) 458、AVC(`7`) 69、AV1 0；音频全 AAC(`codecid 0`)，音质档 `30232` 434 / `30280` 92 / `30216` 1。
  - DRM：`widevinePssh` 与 `bilidrmUri` 全为空，`no_rexcode` 全 `false`；合计约 97.3 GB。
  - 画质目录 447 个（1080P 414、1080P60 80、720P 20、4K 10、1080P+ 2、480P 1），基本是一视频一画质。
  - 约 75 个竖屏视频（如 2160×3840、1080×1920），其余横屏。

## Decisions so far

- [产品目的与范围边界](issues/01-product-scope.md)：兜底播放器；v1 只做扫描→列表→播放→画质切换；弹幕/字幕/分P/合集/筛选留 v2；不做文件管理、通用导入、DRM。
- [缓存访问方式](issues/02-cache-access.md)：SAF 子目录授权优先，Shizuku 备选，手动拷贝 v1 不做；官方 API 均不可行（已调查）。
- [播放内核与媒体格式](issues/03-playback-core.md)：Media3 直接播 fMP4 + `MergingMediaSource`，不集成 ffmpeg；编码识别用 `index.json` 的 `codecid` + `stsd` 交叉验证；AV1 交系统解码器；DRM 标记不可播。
- [UI 与交互](issues/04-ui-interaction.md)：Jetpack Compose；列表按下载时间倒序；自动方向 + 手动旋转（不记忆）；启动扫描 + 下拉刷新；Coil 图片加载。
- [播放内核真机验证](issues/05-verify-playback.md)：Media3 + `MergingMediaSource` 实测可行——HEVC/AVC 均 `READY`，seek 生效，音频轨道活跃。
- [缓存访问真机验证](issues/06-verify-access.md)：SAF 子目录授权在 Android 12 MIUI 上可行且持久；DocumentFile 全量遍历 15–19s，扫描需后台 + 只遍历必要层。
- [架构设计文档](../../docs/architecture.md)：v1 架构锁定——模块 `model`/`cache`/`player`/`ui`（一个 `:app`）；SAF 主 + Shizuku 兜底；Media3 + `MergingMediaSource`；数据模型 `VideoItem`。

## Not yet specified

- **专门的验证/自测页面**：临时的 `VerifyActivity` / `SafActivity` 已删除；v1 实现时需要一个新的验证页，用于端到端核对「扫描 → 列表 → 播放」（用户明确要求，别用一次性临时代码）。
- Shizuku 降级路径的引导流程细节（首次运行如何提示与配对），在架构文档中细化。
- Shizuku 降级路径的引导流程细节（首次运行如何提示与配对），在架构文档中细化。

## Out of scope

- 文件管理 / 文件搬运 / 通用视频导入：用户明确由 B站客户端负责（见[范围边界](issues/01-product-scope.md)）。
- 加密（DRM）内容播放：v1 只标记不可播（见[播放内核](issues/03-playback-core.md)）。
- 弹幕、字幕、分 P、合集、筛选：用户明确为下个版本的事，不在本次架构设计范围内。
