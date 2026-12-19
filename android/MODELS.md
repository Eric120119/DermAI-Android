# 离线模型与构建准备

在手机上使用时，只需安装完整 APK。五个权重随应用一起安装，首次运行在手机本地解包。本文适用于从 GitHub 源码自行构建的开发者。

## 从源码构建前

Git 中保留了词表、提示向量和许可。五个大权重合计 942,805,643 字节，由 [v2.0.1 的完整 APK](https://github.com/Eric120119/DermAI-Android/releases/tag/v2.0.1) 提供。脚本只读取 APK 内的固定条目，不会安装或执行 APK。

在项目根目录打开 PowerShell 7。若已有安装包，可离线运行下列命令，将路径换成本地 APK 的实际位置。

```powershell
./android/prepare-models.ps1 -Apk './DermAI-2.0.1-Standalone.apk'
./android/prepare-models.ps1 -CheckOnly
```

没有安装包时，先安装 [GitHub CLI](https://cli.github.com/)，并用有权访问该仓库的账号运行 `gh auth login`。再执行以下命令。

```powershell
./android/prepare-models.ps1
```

无参数时先核对本地文件。若全部有效，脚本立即退出，无需联网或安装 GitHub CLI。否则，脚本会从 `Eric120119/DermAI-Android` 的 `v2.0.1` 下载一次 `DermAI-2.0.1-Standalone.apk`。请为下载和暂存预留约 2 GB，后续编译还需额外空间。也可用浏览器下载同一个文件，再通过 `-Apk` 导入。

脚本按下表要求检查五项的路径、唯一性、长度和 SHA-256。全部通过后，只替换缺失或校验失败的权重，随后清理本次暂存文件。指定 `-Apk` 时，即使本地权重已齐全也会校验包内五项。指定 `-CheckOnly` 时只检查本地权重，任何一项缺失或不匹配都会报错，不会联网、修改文件或下载模型。

这项校验只覆盖五个模型文件。若要安装 APK，请另行核对发布页提供的整包校验值。构建步骤见 [TOOLS.md](TOOLS.md)。

## 文件清单

以下路径相对于 `android/app/src/main/assets/`。五个文件均保留对应上游版本的原始字节，只调整了文件名或目录。

| 目标路径 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `qwen35.gguf` | 532517120 | `bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517` |
| `eye.gguf` | 204987232 | `56e4c6cfe73b0c82e3e82bc518d7591997e61d81f723fc41a586f4fa69ea2453` |
| `vision.onnx` | 89117001 | `583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299` |
| `speech/zipformer.onnx` | 62666860 | `32e5f17cc9a77d480f8d94bda97b7cc7a40965b6651b35385813f561a74129c8` |
| `speech/melo.onnx` | 53517430 | `f085f5079e05f039b800aeb542f5253c26a303211b0c6465d0d9387977855a63` |

## 模型来源和许可

若无法获取 APK，也可以从下列固定版本逐个下载对应文件，按上表改名并放入指定目录，然后运行 `./android/prepare-models.ps1 -CheckOnly`。

| 用途 | 上游版本与文件 | 随包许可 |
| --- | --- | --- |
| 中文主诉整理与照片复核 | [Qwen3.5-0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) 的 [Unsloth GGUF 版本](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/tree/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0)。`Qwen3.5-0.8B-Q4_K_M.gguf` 对应 `qwen35.gguf`，视觉投影器 `mmproj-F16.gguf` 对应 `eye.gguf` | [Apache-2.0](app/src/main/assets/LICENSE-Qwen.txt) |
| 照片比对与视频抽帧 | [OpenAI CLIP](https://github.com/openai/CLIP) ViT-B/32 的 [Xenova ONNX 转换版](https://huggingface.co/Xenova/clip-vit-base-patch32/tree/6b7c523703ae26e39be4b03774966f8571c7f523/onnx)，取 `onnx/vision_model_quantized.onnx` | [MIT](app/src/main/assets/LICENSE-CLIP.txt) |
| 普通话识别 | [Zipformer CTC small zh INT8](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16/tree/220fccc064f49a904d0db9500e4d7e50a9da2490)，取 `model.int8.onnx` | [Apache-2.0](app/src/main/assets/speech/ASR-LICENSE.txt) |
| 中文播报 | [MyShell MeloTTS](https://huggingface.co/myshell-ai/MeloTTS-Chinese) 的 [ONNX 转换版](https://huggingface.co/csukuangfj/vits-melo-tts-zh_en/tree/a0d5c6a264c0ef92d70d8661d8cc502d79627cd6)，取 `model.int8.onnx` | [MIT](app/src/main/assets/speech/TTS-LICENSE.txt) |

`prompts.bin` 是预先生成的九组 CLIP 文本提示向量，应用运行时只需视觉编码器。文件 `speech/tokens.bin` 和 `speech/zh.bin` 是预先转换的识别词表和中文发音词典。转换方式与注意事项见 [VOICE.md](VOICE.md) 和 [语音资源声明](app/src/main/assets/speech/NOTICE.txt)。

更换模型时，请同步更新脚本、清单、对应的应用端校验值和运行时输入处理，并在断网环境重做图像、文字和语音自检。若改变了 CLIP 模型或类别顺序，还需重新生成相匹配的提示向量。
