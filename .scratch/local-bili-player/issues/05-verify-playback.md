Status: resolved
Type: prototype

## Question

Media3/ExoPlayer 能否在真机上流畅播放 B站缓存的 fMP4（`video.m4s` + `audio.m4s`，HEVC/AAC，含 `sidx`、无 `mfra`）？`MergingMediaSource` 合并后音画是否同步、能否 seek？

**验证要点**（HITL，需要用户在手机上操作）：
- 在现有骨架上临时加一个 Activity + Media3 依赖，真机播放用户缓存中一个 HEVC 视频（如 1080P）与一个 AVC 视频。
- 检查：起播、声音、画质、拖动进度、音画同步、切后台再回来。
- 产出：结论（可行 / 不可行 + 具体现象），作为架构文档的输入。

**备注**：这是整个方案唯一的技术赌注（见[播放内核](03-playback-core.md)）；结论决定是否需要备选路线（如集成 ffmpeg）。

## Answer

**结论：可行。** Media3 1.11.1 的 ExoPlayer + `MergingMediaSource` 能直接播 B站缓存的 fMP4（`video.m4s` + `audio.m4s`），无需 ffmpeg。

**证据**（2026-11-23，用户手机 Redmi K30 Pro / Android 12 MIUI，真机）：
- **HEVC 1080P**（aid `113997474958876` / cid `28376567117`）：起播进入 `STATE_READY`，画面正常；时长 `2,662,000 ms` 与 `entry.json` 的 `total_time_milli`（2662143）一致；点「跳到 5 分钟」后位置 `300,010 ms`、画面正确跳转；日志 `AudioTrack` 以 48kHz 立体声活跃（`AudioFlinger: create audiotrack`），音量 1.0。
- **AVC**（cid `31598709898`）：同样 `STATE_READY`，画面正常，时长 `8,410,500 ms`。
- 全程无 `onPlayerError`。

**实现要点**（临时 `VerifyActivity`，验证后可删或改造为正式播放页）：
- `ProgressiveMediaSource.Factory(DefaultDataSource.Factory)` 分别包装两个文件 URI，交给 `MergingMediaSource` 合并。
- 两个 `.m4s` 各为单轨 fMP4、init 在文件开头；`sidx` 存在、无 `mfra` 均不影响 ExoPlayer。

**未验证**：
- 声音实际听感（AudioTrack 活跃是间接证据，建议用户确认）。
- 长时间播放 / 切后台 / 锁屏 / 音画同步的主观检查。
- AV1（缓存中不存在；代码路径与 AVC/HEVC 相同）。
