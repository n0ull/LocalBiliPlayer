Status: resolved
Type: grilling

## Question

Android 12 MIUI 上，第三方播放器如何只读访问 `/storage/emulated/0/Android/data/tv.danmaku.bili/download/`？MT 管理器等文件管理器是怎么做到的？

## Answer

**决策**：**SAF 子目录授权优先，Shizuku 备选**，两者都提供给用户选择；手动拷贝目录 v1 不做。

- 主路径：`ACTION_OPEN_DOCUMENT_TREE` + `EXTRA_INITIAL_URI` 指向 `download/` 子树，取持久授权后用 `DocumentFile` 读取（不用装额外 App，授权重启后仍有效）。
- 备选：SAF 不可用时引导 Shizuku（shell 权限读取；需装 App、配对激活，重启后需重新激活；有 root 可用 Sui）。
- 降级策略：检测不到可用途径时明确提示用户，**不提供**文件管理替代。

**事实依据**（子代理调查 + 官方文档，Android 11+ 一致）：
- `File` API / `READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE` / `MediaStore` 均**无法**访问其他 App 的 `Android/data`（`File` 静默失败；`MANAGE_EXTERNAL_STORAGE` 官方明确排除）。
- SAF 官方禁止授权 `Android/data`；Android 11/12 存在 `EXTRA_INITIAL_URI` 子目录漏洞，Android 13 起封堵；MIUI 的 DocumentsUI 行为不保证。
- MT 管理器靠**漏洞利用 + Shizuku + root + 注入 DocumentsProvider** 四者叠加，不是单靠某个权限；Android 根本没有「文件管理器」角色。
- **未决**：SAF 子目录授权在 Android 12 MIUI 上是否可行 → 工单 06 真机验证。
