# 指弹谱 Android App 可行性调研（v3：仅指弹 + 纯端侧）

日期：2026-12-24 · 状态：范围已确认，未进入实现

## 0. 已确认的范围

1. 功能：读取吉他独奏/指弹录音 → 扒出指弹六线谱（TAB）
2. 唱谱 = 播放 + 高亮跟随（不做跟唱打分）
3. 不依赖云端：分析、模型、播放全部在手机端离线完成
4. **弹唱谱已移出范围**：不做和弦识别、不做歌词/ASR、不做扫弦节奏型

## 1. 端侧技术选型（全部离线、许可可商用）

| 环节 | 方案 | 体积/性能 | 许可 |
|---|---|---|---|
| 多音高/起音识别 | **Basic Pitch** LiteRT `basicpitch.tflite`（GPU CompiledModel，失败回退 CPU XNNPACK） | 0.84 MB fp32；Pixel 8a GPU ~4.4 ms/2s 窗口；树莓派5 CPU 4 线程 24 ms/窗口，峰值内存 182 MB | Apache-2.0 |
| 弦/品分配 | 可演奏性 DP（Kotlin 实现），可选 **TabCNN** ONNX 辅助弦位判断 | TabCNN 3.34 MB，输出 [N,6,21] log-probs（GuitarSet 训练） | TabCNN 权重 CC-BY-4.0（署名） |
| 节拍/BPM/downbeat | 可先做轻量自相关 BPM + onset 网格；效果不够再接 **Beat This!** int8 ONNX | Beat This! 21 MB；骁龙7 Gen1 CPU 30s 音频 ~2.3s（13× 实时） | MIT（权重与代码均可商用） |
| 播放/唱谱 | 自研采样/合成吉他音色（Karplus-Strong 或少量采样）+ AudioTrack；或 FluidSynth（LGPL-2.1）+ 裁剪版 Guitar SoundFont | 1–5 MB（FluidR3_GM 原版 148 MB 不能整包内置） | 自研无风险 |
| 明确避开 | madmom 模型（CC BY-NC-SA 非商用）、Demucs（输入无伴奏/人声，不需要分离） | — | — |

模型总计约 25–28 MB（含 Beat This!、TabCNN），APK 预估 50–80 MB（arm64-v8a）。

## 2. 端侧流水线

```
本地音频文件 / 应用内录音
  → MediaExtractor/MediaCodec 解码 PCM，重采样到 22.05 kHz mono
  → Basic Pitch LiteRT 逐 2s 窗口（重叠 7680 样本）→ note [172,88] / onset [172,88]
  → Kotlin 后处理：阈值 0.5 + note/onset 解码 → note 事件（MIDI、起止、力度）
  → 节拍估计（轻量 BPM/onset 网格，或 Beat This!）→ 决定小节/拍/量化网格
  → 量化到 16 分/8 分网格（可关闭量化，保留原始时间）
  → 弦/品分配：可演奏性 DP（把位、移动、跨度、空弦偏好）+ 可选 TabCNN 弦位概率
  → 六线谱渲染/编辑（Compose Canvas）
  → 播放（合成吉他音色）+ 当前音符/小节高亮（唱谱）
```

- 分析任务放 `WorkManager` / 前台 Service + 进度通知；长音频分块流式处理。
- 不需要 INTERNET 权限，模型随 APK 内置。

## 3. 性能与体积预估

- 3 分钟独奏音频：Basic Pitch 90 个窗口；Pixel 8a GPU 约 0.4s，保守 CPU 路径约 2–10s；Beat This! 约 14s（中端机 CPU）。整体 30 秒内出结果，需真机基准。
- 内存：Basic Pitch CPU 峰值 182 MB，分析期总内存约 300–400 MB；8GB 机型无压力，4GB 老机需实测。
- 建议 minSdk 26+，arm64-v8a。

## 4. 风险与不确定点（需桌面原型先验证）

1. **指弹复音准确率（最大风险）**：Basic Pitch + TabCNN/DP 对分解和弦、双音、击勾弦、滑音、泛音、打板只能做到“可用初稿 + 人工修正”；复杂指弹会漏音/错音，必须有音符编辑 UI 与置信度提示。
2. **弦/品歧义**：同一音高可在多根弦/品位演奏，DP 的可演奏性约束（把位移动、跨度、空弦）决定谱子是否“像人弹的”；需用真实录音调参。
3. **节奏量化**：指弹常带 Rubato/自由速度，硬量化会错位；需支持“关闭量化/按拍对齐/手动改拍号”，Beat This! 的拍点/downbeat 对稳态演奏更可靠。
4. **CREMA/和弦、歌词相关已随弹唱功能移除**。
5. 性能/内存需覆盖中低端机与 4GB 机型。

## 5. 复核过的许可清单

| 组件 | 许可 | 商用 |
|---|---|---|
| Basic Pitch (Spotify) | Apache-2.0 | 是 |
| LiteRT / ONNX Runtime | Apache-2.0 / MIT | 是 |
| TabCNN (GuitarSet 衍生权重) | CC-BY-4.0 | 是（署名） |
| Beat This! 代码+权重 | MIT | 是 |
| FluidR3_GM SoundFont | MIT（体积 148MB，需裁剪） | 是 |
| FluidSynth | LGPL-2.1 | 是（动态链接） |
| madmom | 权重 CC BY-NC-SA | 否（不用） |

## 6. 建议开发顺序

1. **桌面验证（1–2 周）**：Python 脚本在 10–20 段真实指弹录音上测 Basic Pitch → DP/TabCNN 的弦品准确率、节奏量化效果；确定 Basic Pitch 后处理参数与 DP 代价权重。
2. **Android 骨架**：Kotlin + Compose；MediaCodec 解码 + 重采样；接入 Basic Pitch LiteRT（GPU/CPU 回退）；输出原始音符列表。
3. **指弹谱 MVP**：节拍/量化 → DP 弦品 → 六线谱渲染 + 编辑 → 播放/高亮（自研吉他音色）。
4. **打磨**：真机性能/内存基准、低端机适配、许可声明页、无网络权限声明。

## 7. 主要来源

- Basic Pitch LiteRT 模型卡与端侧基准：https://huggingface.co/litert-community/Basic-Pitch-LiteRT
- Spotify Basic Pitch（Apache-2.0）：https://github.com/spotify/basic-pitch
- TabCNN ONNX（3.34 MB, CC-BY-4.0）：https://huggingface.co/cstr/tabcnn-onnx
- Beat This! 端侧 ONNX 文档（MIT，21 MB，性能/许可）：https://github.com/SFG5453/Orchard/blob/main/mobile/docs/BEAT_MODEL.md
- FluidR3_GM（MIT, 148 MB）：https://github.com/Jacalz/fluid-soundfont
- Basic Pitch LiteRT Android 示例：https://github.com/google-ai-edge/litert-samples/pull/190
- TabCNN original (Wiggins & Kim, ISMIR 2019) 数据来源 GuitarSet (CC BY 4.0)：https://zenodo.org/records/3371780
