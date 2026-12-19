# 知爪 Android 离线语音

在聊天输入区点麦克风，允许录音后用普通话说一句。每段最长 12 秒，停顿约 1 秒后开始转写。文字先回到输入框，建议核对否定词、症状和时间后再发送。

在视频问诊中主动打开麦克风，会按“聆听 → 转写 → 分级 → 播报”逐轮交谈。屏幕显示识别文字。播报结束后等待约半秒再开启下一轮，避免把扬声器的声音当作下一句。再次点击麦克风、退出取景或切到后台会停止本轮。遇到识别错误可关闭语音，改用文字补充。普通对话在退出取景时追加到草稿，待核对后发送。命中急症信号会直接进入分级提示。分级不能替代兽医，出现急症应直接就医。

## 端侧实现

- `Talk.java` 负责授权、16 kHz 单声道录音、静音检测、分段合成和内存播放。语音由应用随包模型处理，不依赖电脑、系统语音服务、外部 API 或首次下载。原始录音不写入应用文件。发送或进入咨询的文字仍遵循应用的病历保存规则。
- `Speech.java` 与图像模型共用 ONNX Runtime Java 1.22.0 CPU。两个语音模型分别在首次使用时解包到应用私有、无备份目录并校验 SHA-256。需约 116 MB 额外可用空间。首次模型加载有等待，工作线程处理计算，录音时并行准备识别模型。
- `Speech.hear(context, pcm)` 接受 0.2 至 12 秒的小端 PCM16。前后各补 180 毫秒静音，提取 80 维对数 Mel 特征，再做 Zipformer CTC 贪心解码。模型侧重普通话，可能漏词、混淆同音字或把环境声音转成文字。
- `Speech.speak(context, text)` 读取中文发音词典，按短句生成 44.1 kHz 单声道 PCM16 WAV。支持常见简体汉字、阿拉伯数字逐位读法和基础标点。遇到词表外字符或英文缩写会提示查看文字。该入口限 200 个 UTF-16 单元及 45 秒输出。
- `Speech.resample(wav)` 把应用生成的标准 WAV 转成 16 kHz PCM，供设置内的合成回听测试使用。测试不会打开麦克风。若调用 `Speech.release()` 回收模型，应放到后台线程。

## 资源与许可

`app/src/main/assets/speech/` 共 117,298,400 字节，含模型、词表、许可证及变更说明。APK 构建直接读取这些已备好的资源。

| 资源 | 来源与变更 | SHA-256 |
| --- | --- | --- |
| zipformer.onnx | [Zipformer CTC Small zh INT8 2025-07-16](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16)，Apache-2.0，原始模型 | `32e5f17cc9a77d480f8d94bda97b7cc7a40965b6651b35385813f561a74129c8` |
| tokens.bin | 同一模型包的 tokens.txt。按编号保存每项长度及 BBPE 解码后的字节，去除分词标记 | `afc790767c59c39e712ce00cbbc7e4d616780221ebb75386f67e86b923527286` |
| melo.onnx | [MyShell MeloTTS 中文](https://huggingface.co/myshell-ai/MeloTTS-Chinese) 的 [INT8 ONNX 转换包](https://huggingface.co/csukuangfj/vits-melo-tts-zh_en)，MIT，原始模型 | `f085f5079e05f039b800aeb542f5253c26a303211b0c6465d0d9387977855a63` |
| zh.bin | 同一转换包的 lexicon.txt 和 tokens.txt。保留 66,362 个汉字与词组，打包音素编号和声调 | `f0d6a498f11e2b0ad5ec05aad9ba9cceaced6ab3c722163ee1412c9010b85fb2` |

词表转换保留原模型的索引次序。识别词表原始 SHA-256 为 `6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd`。合成词典原始 SHA-256 为 `7236884b02435ac5d10cf69b4be40a61b45aa676b5300f0e412f185748fee528`，合成音素表为 `d18664a7e12bd7ea1022ddaf951e534e136815016c5a809d6b64156bffb4369d`。随包的 ASR-LICENSE.txt、TTS-LICENSE.txt 和 NOTICE.txt 应一并保留。

## 模块验证

Android API 35 与 Java 8 编译通过。桌面 Java 17、ONNX Runtime 1.22.0 直接运行相同的 Speech.java，测试时只替代了 Android 资源读取接口。识别模型附带的两段 16 kHz 普通话样例都返回通顺中文。合成并回听“我的小狗皮肤发红，一直在抓。”多次得到“我的小狗皮肤发红一直在抓”。另有“呼吸困难”转写为“呼习困难”等错误。合成音色存在随机性，单句通过不能证明其他语句或真实环境下的识别质量。

用模拟录音输入检查了静音结束、12 秒上限、无声、短噪声、录音中取消、识别中取消和读取错误七项。上述检查未使用真实麦克风，对实机扬声器回声、方言、背景噪声及临床可靠性不作结论。
