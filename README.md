<p align="center">
  <img src="docs/imgs/icon.png" width="96" alt="LocalBiliPlayer 应用图标" />
</p>

<h1 align="center">LocalBiliPlayer</h1>

<p align="center">
  Android 12+（<code>minSdk 31</code>）本地 B 站缓存播放器，支持按照up主\画质\横竖屏\时长进行筛选、支持字幕\倍速。
</p>

## 为什么有这个

大会员过期了但是缓存的大会员专属视频如1080P高码率和4k太多了没法放，ffmpeg合并视频会占据双份存储空间。这个应用是直接读b站的下载缓存，不会生成第二份视频，节省空间。  
安卓版本的需求可以更低但是我自己的设备是安卓12就没改了，更高版本安卓可能没办法授权。可以把视频挪出来，到一个目录里面让应用读。当然最简单的方法是开个大会员。

## 能做什么

- 通过系统目录授权扫描 B 站缓存，支持首页多 P 合并展开、搜索、筛选与排序。
- 用 Media3 直接合并播放分离的 `video.m4s` 和 `audio.m4s`，支持横竖屏切换、画面比例、倍速、精确时间跳转、单集循环、播放时屏幕常亮和横屏锁屏防误触（解锁按钮自动隐藏）。
- 播放时点右侧的相机图标，可将当前视频帧按源分辨率保存为 sRGB PNG。截图位于系统相册的 `Pictures/LocalBiliPlayer`，锁定播放画面时隐藏入口。
- 支持跨次自动续播，以及本地 B 站字幕加载与自定义样式方案。

## 界面预览

| 首页 | 筛选 | 排序 |
| :---: | :---: | :---: |
| <img src="docs/imgs/首页.png" width="230" alt="首页" /> | <img src="docs/imgs/筛选.png" width="230" alt="筛选" /> | <img src="docs/imgs/排序.png" width="230" alt="排序" /> |

| 设置 | 字幕设置 | 竖屏播放 |
| :---: | :---: | :---: |
| <img src="docs/imgs/设置.png" width="230" alt="设置" /> | <img src="docs/imgs/字幕设置.png" width="230" alt="字幕设置" /> | <img src="docs/imgs/竖屏播放.png" width="230" alt="" /> |

**横屏播放**

<img src="docs/imgs/横屏播放.png" width="720" alt="横屏播放" />

## 不做什么

- 不做文件管理（B 站客户端管理）。
- 不做通用视频导入。
- 不做 DRM 解密（遇到只拦截并提示不可播）。

## 构建与检查

```sh
./gradlew check                       # 全量检查：JVM 单元测试 + Android Lint + ktlint
./gradlew testDebugUnitTest           # 仅跑纯 JVM 单元测试
./gradlew connectedDebugAndroidTest   # 在真机或模拟器上跑 Android 框架测试
```

Release 签名配置见 [keystore.properties.example](keystore.properties.example)；手动发布流程见 [.github/workflows/release.yml](.github/workflows/release.yml)（需在仓库配置 `release` Environment Secrets，仅从 `main` 手动触发，生成含签名 APK 与 `SHA256SUMS.txt` 的 Draft Release）。

仓库本地已启用 `.githooks`（新克隆可执行 `git config core.hookspath .githooks`）：提交 `.kt`/`.kts` 文件前自动运行 `ktlintFormat` 并校验 `ktlintCheck`，推送前执行 `./gradlew check`。

## 延伸阅读

准备读代码或动手修改，请看 [docs/architecture.md](docs/architecture.md)，里面按顺序讲清了四个包的分工、视频是怎么播出来的、技术取舍、容易踩的坑，以及当前已知问题。
