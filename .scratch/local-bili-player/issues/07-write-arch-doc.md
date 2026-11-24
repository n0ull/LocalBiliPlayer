Status: resolved
Type: task
Blocked by: 05, 06

## Question

编写并锁定 LocalBiliPlayer 架构设计文档（决策与理由、模块划分、关键接口、数据模型、风险与验证计划）。

**前置**：工单 05（播放内核）、06（缓存访问）的真机验证结论——文档中的技术方案以此为准，不以猜测为准。

**建议内容**：目标/非目标、模块划分与职责、关键接口（扫描 / 数据源 / 播放源 / UI）、数据模型（`entry.json` / `index.json` 的解析结构）、缓存访问（SAF 优先 + Shizuku 备选）、播放内核（Media3 + `MergingMediaSource`）、风险与验证计划。控制篇幅，以决策和模块为主，不写实现代码。

## Answer

已产出 **`docs/architecture.md`**（架构设计文档）。

**内容**：目标/非目标、已核实关键事实、决策记录（链接各工单）、模块划分（`model` / `cache` / `player` / `ui` 四个包，仍在**一个 `:app` 模块**内）、缓存访问（SAF 主 + Shizuku 兜底 + 扫描策略）、播放内核（Media3 + `MergingMediaSource`，含为什么不用 ffmpeg）、UI 与交互、数据模型 `VideoItem`、风险与验证计划、未决问题。

**两个前置验证的结论已纳入**：
- 工单 05 → Media3 可播（HEVC/AVC、seek、音频）。
- 工单 06 → SAF 授权可行且持久；`DocumentFile` 全量遍历 15–19s → 扫描**限两层 + 后台线程**。

**剩余未决**：Shizuku 降级引导的具体流程；v2 功能形态。
