Status: resolved
Type: grilling

## Question

两个分离的 fMP4（`video.m4s` / `audio.m4s`）如何播放？怎么识别编码？DRM 怎么办？

## Answer

**决策**：**Media3/ExoPlayer 直接播 fMP4**，用 `MergingMediaSource` 把两个单轨 fMP4 按时间线合并；**不集成 ffmpeg**（零转码、零中间文件、不占额外空间，最复用系统能力）。

- 技术依据：两个 `.m4s` 都是标准 fragmented MP4（`ftyp`→`moov`(含 `mvex`)→`sidx`→`moof`+`mdat`），`FragmentedMp4Extractor` 原生支持；普通播放器不认是容器形态 + 扩展名问题，ffmpeg 合并只是把它重封装成渐进式 MP4。
- **编码识别**：`index.json` 的 `video[].codecid`（`13`=AV1、`12`=HEVC、`7`=AVC）与 `audio_id`；与 fMP4 `stsd` 的 sample entry（`hev1`/`avc1`/`av01`、`mp4a`）交叉验证。
- **AV1**：不做特殊处理，交系统解码器（可能软解），风险记入文档。
- **DRM**：`widevinePssh` / `bilidrmUri` 非空的条目标记「不可播」，不尝试解密。
- **未决**：Media3 真机播放 B站 fMP4 的流畅度（HEVC、`sidx`、无 `mfra`）→ 工单 05 验证。
