Status: open
Type: bug

## [TODO] Release 版在启动时崩溃

运行 `:app:assembleRelease`，给产物加测试签名后安装到 Android 37.2 模拟器。启动 `MainActivity`，应用在初始化协程主调度器时退出。

异常为 `IllegalAccessError`。R8 映射显示 `SequencesKt___SequencesJvmKt` 被移到无名包，父类 `SequencesKt__SequenceBuilderKt` 仍在 `kotlin.sequences`，子类无法访问父类。

滚动性能测试的临时构建加入 `-dontrepackage` 后，已在同一模拟器验证可以启动。

复查 `release.optimization.packageScope` 和 R8 的重新分包配置。修复后用常规 Release 构建验证冷启动、扫描、滚动和播放。[Android R8 全局选项](https://developer.android.com/topic/performance/app-optimization/global-options)
