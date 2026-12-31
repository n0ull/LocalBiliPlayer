# 测试与验证

`app/src/test` 跑纯 JVM 逻辑：解析、分组、筛选、格式化、状态机与纯文件读写。`app/src/androidTest` 跑依赖 Android 框架或设备行为的部分：`Uri`、持久化、MediaSession、Compose 页面与系统交互。构建与测试命令见 [README](../README.md) 的「构建与检查」。

## 按改动选测试类

先按改动选测试类，命令见 [README](../README.md) 的「构建与检查」。

| 改动 | 测试类 |
|---|---|
| 扫描、快照、DRM 预检 | `EntryJsonAndScanStoreTest`（androidTest） |
| 播放器、队列、耳机 | `PlayerControllerTest`（test）、`PlayerControllerPlayTest`、`PlayerSessionTest`（androidTest） |
| 播放页手势、亮度/音量 | `PlayerGestureTest`、`PlayerDeviceControlsTest`（test）、`PlayerSessionTest`（androidTest） |
| 字幕、章节、合集 | `BiliSubtitleParserTest`、`BiliChapterAndStoreTest`、`BiliCollectionAndStoreTest`（test） |
| 主题、外观偏好与列表标签 | `AppThemeTest`、`AppearanceSettingsTest`（test）、`LibraryLabelModeTest`（androidTest） |
| UI 分组、排序、筛选、大小格式化 | `LibraryGroupTest`、`FileSizeFormatTest`（test）、`LibrarySortTest`、`LibraryFilterTest`、`ListStateFilterTest`（androidTest） |

## 手势真机手测

`PlayerGestureLayer` 的 pointer 事件消费、第二指排水、旋转取消和反馈 UI 没有 Compose UI 测试；项目没有引入 `ui-test-junit4`，改手势或拖动所有权时必须按下面走一遍：

1. 单击视频区：控制栏在约一个双击窗口（平台默认 300ms）后才切换；窗口内第二次点击不提前触发切换。
2. 双击画面任意位置（不区分左右半屏）：切换播放/暂停并唤出控制栏——暂停后底栏常显播放键，再次双击恢复播放后控制栏按约 3.5s 超时自动隐藏；中央不再出现 `−N 秒`/`+N 秒` 或发生跳转；未过 slop 的第二次点击才发双击。
3. 横拖：只出现预览（底栏可见时在进度条上方，隐藏时在中央），抬手提交一次；第二指按下或旋转时取消且不 seek。
4. 左半屏竖拖亮度、右半屏竖拖音量，向上增大；松手后指示器约 600ms 消失。
5. 锁定态：`PlayerGestureLayer` 不组合，所有手势不生效；点画面只唤出解锁按钮。
6. 无障碍 `onClick`：读屏点击直接切换控制栏，不经过 300ms 双击窗口。
7. 退出播放页：窗口亮度恢复进入时的原值（含 `-1`）。
8. 音量固定时显示“不可调”；勿扰拒绝时数值保持不变（静默），不要误报成功。
9. 观察记录：从屏幕左右边缘起手是否被系统返回手势抢走；自动亮度下第一次亮度拖动是否跳变。不同 OEM/系统可能没有确定结论，记录设备和系统版本。
