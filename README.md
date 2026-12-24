# GuitarTar

Android 吉他独奏音频 → 指弹六线谱（TAB），纯端侧离线运行，唱谱 = 播放 + 高亮跟随。

项目构建与 APK 产出全部通过 **GitHub Actions** 完成（不在本地编译）。

## 技术栈

- Kotlin + Jetpack Compose + Material 3（单 Activity，MVVM + StateFlow）
- Gradle Kotlin DSL + Version Catalog（AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 / JDK 17）
- 推理：ONNX Runtime Android + Spotify Basic Pitch（`nmp.onnx`，Apache-2.0）
- 音频：MediaExtractor + MediaCodec 解码，重采样到 22.05kHz 单声道
- 六线谱：Compose Canvas 自绘；播放：AudioTrack 流式播放 + Karplus-Strong 吉他合成
- 权限：通过 SAF 选择本地音频或 `RECORD_AUDIO` 麦克风录音，不申请网络权限

## 流水线

```
选择本地音频
→ 解码为 22.05kHz 单声道 PCM
→ Basic Pitch 分窗推理（2s 窗，30 帧重叠）→ note/onset 后验图
→ Kotlin 移植的音符解码（解码 + 推断 onset + melodia 补漏）
→ BPM/拍点相位估计（onset 包络自相关）
→ 可关闭的 16 分音符量化
→ 弦/品分配：起音分组 + 可演奏性 DP（把位移动/跨度约束）
→ 六线谱渲染 → 播放/高亮（唱谱）
```

## 目录

```
app/src/main/java/com/guitartar/app/
  audio/PcmDecoder.kt          # 音频文件解码与重采样
  audio/AudioRecorder.kt       # 麦克风 22.05kHz PCM 录音
  transcription/               # Basic Pitch ONNX 推理与音符解码
  tab/                         # 节拍估计、弦品分配、量化
  playback/                    # 吉他合成与 AudioTrack 播放
  model/                       # NoteEvent / TabNote / TabDocument
  ui/                          # Compose 界面与六线谱 Canvas
app/src/main/assets/nmp.onnx   # Basic Pitch 模型（226KB）
.github/workflows/android.yml  # GitHub Actions：构建 debug APK 并上传 artifact
```

## 当前状态（v0.1 骨架）

- [x] 项目骨架、GitHub Actions 构建
- [x] 音频导入（文件 + 麦克风录制）、解码/重采样
- [x] Basic Pitch 推理 + 音符解码
- [x] 节拍估计 + 量化 + 弦品 DP
- [x] 六线谱渲染、播放与高亮
- [ ] 音符编辑（改弦/品/删除）
- [ ] TabCNN 弦位辅助、Beat This! 节拍
- [ ] 真机准确率/性能验证与参数调优

## 已知限制

- 指弹复音（分解和弦、击勾弦、泛音、打板）会漏音/错音，v0.1 输出的是“初稿”，尚无编辑器。
- 节拍估计为轻量自相关实现，自由速度/复杂节奏下可能不准；可关闭节奏量化。
- 仅支持标准调弦（EADGBE），品位上限 20。

## 许可

- Basic Pitch：Apache-2.0（见 `app/src/main/assets/licenses/`）
- ONNX Runtime：MIT
- 其他依赖许可见各自仓库
