# 第三方组件、模型和图片

## 应用随附资源

下表链接到仓库中的许可副本。完整的模型清单、下载来源、版本、量化形式和散列值见 [MODELS.md](android/MODELS.md)。

| 组件 | 用途与处理 | 随附许可和声明 |
| --- | --- | --- |
| [Qwen3.5-0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) | Unsloth 的 Q4_K_M 量化模型及 F16 投影器，重命名后打包 | [Apache-2.0](android/app/src/main/assets/LICENSE-Qwen.txt) |
| [llama.cpp](https://github.com/ggml-org/llama.cpp/tree/88405c1afe4557e6e90e078650d94d61a3a568aa) | 图文推理，使用 [JNI 接口与本地构建脚本](android/native/README.md) | [MIT](android/app/src/main/assets/LICENSE-llama.txt)、[第三方声明](android/app/src/main/assets/NOTICE-llama.txt)、[LLVM 声明](android/app/src/main/assets/NOTICE-llvm.txt) |
| [OpenAI CLIP](https://github.com/openai/CLIP) | Xenova 的 ViT-B/32 量化 ONNX 视觉编码器，预先计算分类用文本向量 | [MIT](android/app/src/main/assets/LICENSE-CLIP.txt) |
| [ONNX Runtime Android 1.22.0](https://github.com/microsoft/onnxruntime/tree/v1.22.0) | Java 绑定和两种 64 位平台的原生库 | [MIT](android/app/src/main/assets/LICENSE-onnxruntime.txt)、[第三方声明](android/app/src/main/assets/NOTICE-onnxruntime.txt) |
| [Zipformer CTC Small 中文](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16) | 离线普通话识别，转换了词表格式 | [Apache-2.0](android/app/src/main/assets/speech/ASR-LICENSE.txt)、[转换说明](android/app/src/main/assets/speech/NOTICE.txt) |
| [MeloTTS](https://huggingface.co/myshell-ai/MeloTTS-Chinese) | 中文语音合成，ONNX INT8，转换了词典格式 | [MIT](android/app/src/main/assets/speech/TTS-LICENSE.txt)、[转换说明](android/app/src/main/assets/speech/NOTICE.txt) |
| [Lucide](https://lucide.dev/) | 转为 Android 矢量资源的界面图标 | [ISC 和 MIT](android/app/src/main/assets/LICENSE-lucide.txt) |

## 文档与测试

[竖屏照片界面](android/verified/phone-photo.png)和[横屏照片界面](android/verified/ld-photo.png)中包含 Kalumet 拍摄的 [Allergische Dermatitis Hund](https://commons.wikimedia.org/wiki/File:Allergische_Dermatitis_Hund.jpg)。照片经缩放、裁切后嵌入应用界面，上述两张截图按 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) 提供。作者未为产品背书。原始样图不在 APK 中。

## 联网数据

地图数据来自 [© OpenStreetMap 贡献者](https://www.openstreetmap.org/copyright)，检索使用 Overpass 和 Photon。详情见[医院检索](android/HOSPITALS.md)。兽医资料检索来源、限制和具体引用见[初筛与检索文档](android/CARE.md)。仓库不含完整的第三方医院数据库或文献全文。
