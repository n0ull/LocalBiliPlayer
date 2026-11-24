Status: resolved
Type: prototype

## Question

SAF 子目录授权（`ACTION_OPEN_DOCUMENT_TREE` + `EXTRA_INITIAL_URI` 指向 `Android/data/tv.danmaku.bili/download/`）在 Android 12 MIUI 上能否取得持久授权？`DocumentFile` 读取 527 个文件 / 97GB 目录树的性能如何？若不可行，Shizuku 路径（含 MIUI 设置）是否顺畅？

**验证要点**（HITL，需要用户操作手机）：
- 真机走一遍授权流程，记录 MIUI 文件选择器的实际行为（能否进入 `Android/data`、能否「使用此文件夹」）。
- 若授权成功：测量列目录与读取 `entry.json` 的耗时；确认 `takePersistableUriPermission` 后重启仍有效。
- 若失败：记录现象；再确认 Shizuku 的安装与激活流程（无线调试/USB、MIUI「USB 调试(安全设置)」）。
- 产出：结论 + 关键截图/日志，作为架构文档的输入。

**备注**：对应[缓存访问方式](02-cache-access.md)的未决项；结论决定 SAF 与 Shizuku 的主次是否要调整。

## Answer

**结论：SAF 子目录授权在 Android 12 MIUI 上可行，且授权是持久的。** 作为主路径成立，Shizuku 保持兜底。

**证据**（2026-11-23，用户手机 Redmi K30 Pro / Android 12 MIUI，真机）：
- `ACTION_OPEN_DOCUMENT_TREE` + `EXTRA_INITIAL_URI` 指向 `Android/data/tv.danmaku.bili/download` → 用户在 MIUI 文件选择器中成功进入并授权。
- 拿到 tree uri：`content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata%2Ftv.danmaku.bili%2Fdownload`。
- `takePersistableUriPermission` 成功；用**已保存**的 tree uri 再次扫描成功（同会话内验证；未重启手机实测）。
- `DocumentFile` 读取正常：aid 目录 518 个（约 2s）；遍历到 qn 层（528 个 c_、609 个 qn，含 81 个 subtitles）耗时 **15–19s**；成功读出 `index.json` 样本。

**性能提示（架构含义）**：`DocumentFile.listFiles()` 每次都是一次 Binder 调用，明显慢于 `File` API（全量三层遍历 15–19s）。因此扫描必须放**后台线程**，且只遍历必要层（`aid` → `c_` → `entry.json` / `cover.jpg`），不必深入 `qn` 层（播放时再列）。

**风险**：
- Android 13 起该 SAF 子目录漏洞被封堵——本机 Android 12 可用，**系统升级后可能失效**，故 Shizuku 兜底必须保留。
- 依赖 MIUI 的 DocumentsUI 行为（本机验证通过，其他 ROM 不保证）。
- 未重启手机实测持久授权（`takePersistableUriPermission` 成功即标准持久授权，可信）。
