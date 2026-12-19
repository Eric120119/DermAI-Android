# 知爪 DermAI 2.0.1

**安卓独立版** · Android 8.0 及以上 · arm64-v8a / x86_64

下载安装包 **[DermAI-2.0.1-Standalone.apk](https://github.com/Eric120119/DermAI-Android/releases/download/v2.0.1/DermAI-2.0.1-Standalone.apk)**（约 964 MB）。模型已包含在安装包中，使用手机即可完成图文、语音和视频问诊。同签名的 2.0.0 可直接覆盖升级。初次使用建议在「设置」运行离线自检。

## 本次改进

- 视频问诊横竖屏切换时继续取景。普通对话结束后，转写会追加到原有草稿，原来的照片仍在。可核对后再发送。
- 限制同时等待处理的照片数量，复用图像处理内存。发现 CLIP 模型缓存损坏时尝试从安装包恢复。
- 自检显示三步进度。清除档案后核实本机文件状态，再反馈操作结果。

## 验证与限制

雷电 Android 14 已覆盖升级并通过双模型照片测试。Android 15 模拟器已在断网环境跑通图文、合成语音和视频抽帧问答。通过 384 项分级、19 项图像和 50 项界面断言。尚未验证实体 ARM 手机的相机、麦克风、扬声器回声和长时间性能。

仅用于犬猫健康初筛，无真人兽医在线，无临床准确率保证。视频约每 5 秒处理一帧，语音轮流对话。医院查询和资料检索需要联网。

[使用指南与实测截图](https://github.com/Eric120119/DermAI-Android/blob/v2.0.1/README.md) · [模型来源](https://github.com/Eric120119/DermAI-Android/blob/v2.0.1/android/MODELS.md) · [APK 校验文件](https://github.com/Eric120119/DermAI-Android/releases/download/v2.0.1/DermAI-2.0.1-Standalone.apk.sha256)

SHA-256 为 `e33a998cdacfc4f6d9e07a7e549a30cc2054e923ba5edf0e9030ebaf12c13b60`。
