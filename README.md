<p align="center">
  <img src="docs/imgs/icon.png" width="96" alt="LocalBiliPlayer 应用图标" />
</p>

<h1 align="center">LocalBiliPlayer</h1>

<p align="center">
  Android 12+（<code>minSdk 31</code>）本地 B 站缓存播放器；支持按 UP 主、画质、横竖屏、时长筛选，支持手势、字幕与倍速。
</p>

## 为什么有这个

大会员过期了，但缓存的大会员专属视频（如 1080P 高码率和 4K）太多没法放；用 ffmpeg 合并视频会占据双份存储空间。这个应用直接读 B 站的下载缓存，不会生成第二份视频，节省空间。

安卓版本的需求本可以更低，我自己的设备是安卓 12，就没改。Android 13+ 受系统限制，SAF 不能直接授权 `Android/data`；需要把缓存复制到公共目录后再授权。当然最简单的方法是开个大会员。

## 能做什么

- 通过系统目录授权扫描 B 站缓存，支持首页多 P 展开、搜索、筛选与排序；长按卡片可整合所属合集或按该 UP 主筛选，合集按原顺序展平。
- 用 Media3 直接合并播放分离的 `video.m4s` 和 `audio.m4s`，支持横竖屏切换、画面比例、倍速和拖动进度条精确跳转。
- 支持单集、分 P/合集、列表连播/循环，以及后台播放和耳机线控；播放时屏幕常亮，横屏锁屏防误触（解锁按钮自动隐藏）。
- 播放页可拉取 B 站官方章节，在进度条上显示分段并一键跳转。
- 播放时点右侧相机图标，可将当前视频帧按源分辨率保存为 PNG；截图位于系统相册的 `Pictures/LocalBiliPlayer`，锁定画面时入口隐藏。
- 支持跨次自动续播、本地 B 站字幕加载与自定义样式。

## 界面预览

| 首页 | 筛选 | 排序 |
| :---: | :---: | :---: |
| <img src="docs/imgs/首页.png" width="230" alt="首页" /> | <img src="docs/imgs/筛选.png" width="230" alt="筛选" /> | <img src="docs/imgs/排序.png" width="230" alt="排序" /> |

| 设置 | 字幕设置 | 竖屏播放 |
| :---: | :---: | :---: |
| <img src="docs/imgs/设置.png" width="230" alt="设置" /> | <img src="docs/imgs/字幕设置.png" width="230" alt="字幕设置" /> | <img src="docs/imgs/竖屏播放.png" width="230" alt="竖屏播放" /> |

**横屏播放**

<img src="docs/imgs/横屏播放.png" width="720" alt="横屏播放" />

## 不做什么

- 不做文件管理（B 站客户端管理）。
- 不做通用视频导入。
- 不做 DRM 解密（遇到只拦截并提示不可播）。

## 构建与检查

```sh
./gradlew installDebug                # 构建并安装 debug 包到已连接设备
./gradlew assembleDebug               # 只构建 debug APK
./gradlew :app:assembleRelease        # 本机构建 Release（需 keystore.properties 或环境变量）
./gradlew check                       # 全量检查：JVM 单元测试 + Android Lint + ktlint
./gradlew testDebugUnitTest           # 仅跑纯 JVM 单元测试
./gradlew connectedDebugAndroidTest   # 在真机或模拟器上跑 Android 框架测试
```

Release 签名配置见 [keystore.properties.example](keystore.properties.example)；手动发布流程见 [.github/workflows/release.yml](.github/workflows/release.yml)（需在仓库配置 `release` Environment Secrets，仅从 `main` 手动触发，生成含签名 APK 与 `SHA256SUMS.txt` 的 Draft Release）。

仓库提供 `.githooks`，启用方式：`git config core.hooksPath .githooks`。启用后，提交 `.kt`/`.kts` 文件前会自动运行 `ktlintFormat` 并校验 `ktlintCheck`；推送前执行 `./gradlew check`。

## 延伸阅读

- [架构说明](docs/architecture.md)：先看「你要改」表，再读四个包的分工、播放链路和技术取舍。
- [测试与验证](docs/testing.md)：按改动选测试类，以及手势真机手测清单。
- [已知问题、限制与架构债](docs/known-issues.md)：平台限制、已知问题、架构债和以后再做。

## 许可证

MIT，详见 [LICENSE](LICENSE)。
