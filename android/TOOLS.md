# 知爪 DermAI 2.0.1 安卓独立版构建说明

在手机上使用时只需安装 `DermAI-2.0.1-Standalone.apk`。模型、离线语音引擎、原生推理库与许可都已打包。以下步骤面向需要重新编译软件的开发者。

## 重新构建 APK

使用 Windows 和 PowerShell 7。在新克隆的仓库根目录，先按 [模型准备](MODELS.md) 恢复五个权重。构建脚本会在编译之前检查文件和 SHA-256，缺少文件时终止。若 JDK 与 SDK 使用下表默认路径，可直接执行 `./android/build.ps1`。其他路径用下列参数指定。

```powershell
./android/build.ps1 -Jdk 'D:\tools\jdk-17' -Sdk 'D:\tools\android-sdk'
```

JDK 目录下应有 `bin/java.exe`、`bin/javac.exe` 和 `bin/keytool.exe`。SDK 目录下应有 `platforms/android-35/android.jar` 与 `build-tools/35.0.0`。可通过 [Android SDK 管理器](https://developer.android.com/tools/sdkmanager) 安装这两个组件。请同时保留源码中的 `android/libs`、`android/app/src/main/assets` 与 `android/app/src/main/jniLibs`。

本机使用以下工具，表中 SHA-256 为本次安装时对完整下载包计算的值。JDK 已与厂商 SHA-256 核对，Android 工具已与 [Google 官方仓库索引](https://dl.google.com/android/repository/repository2-3.xml) 的包校验值核对。

| 下载包 | 默认解压目录，去掉压缩包最外层目录 | SHA-256 |
| --- | --- | --- |
| [Amazon Corretto 17.0.21.1.2](https://corretto.aws/downloads/resources/17.0.21.1.2/amazon-corretto-17.0.21.1.2-windows-x64-jdk.zip) | `runtime/android-jdk` | `2c8f079d861a42574718085186dccd0a15376dd6922f6abd395b4be436d780c2` |
| [Android SDK Platform 35 r02](https://dl.google.com/android/repository/platform-35_r02.zip) | `runtime/android-sdk/platforms/android-35` | `0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0` |
| [Android SDK Build Tools 35.0.0](https://dl.google.com/android/repository/build-tools_r35_windows.zip) | `runtime/android-sdk/build-tools/35.0.0` | `5753c679a1b90bcf6fbc9945a2ce39dfb9e74f1df0831a1e1866ae5b594326f0` |

构建采用 AAPT2、javac、D8、[zipalign](https://developer.android.com/tools/zipalign) 与 [apksigner](https://developer.android.com/tools/apksigner)。最低 API 26，目标 API 35。只有对齐和签名检查通过后才输出 `DermAI-2.0.1-Standalone.apk` 及其 `.sha256` 校验文件。

如果已备份了原来的 `dermai.p12` 和 `password.dpapi`，可以用 `-SigningDirectory` 指向原签名所在的独立目录，仅在可信源代码上使用。

**请保留原签名密钥。** 首次构建在 `runtime/android-signing` 中创建本机签名，私钥口令使用 Windows 当前用户的 DPAPI 保护。覆盖安装需要原签名。换机或重装 Windows 前请在原用户环境下妥善备份和迁移签名，单独复制加密口令文件无法保证在新环境中解密。切勿发布 `runtime`、访问凭据或密钥。

## 运行与测试

- 应用只支持 64 位 ARM 和 x86_64。CPU 推理使用 llama.cpp 与 ONNX Runtime，无需设备支持 Vulkan。已编译库可直接打包，重编译方式见 [原生构建](native/README.md)。
- [Qwen3.5-0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) 使用 [Unsloth GGUF 固定版本](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/tree/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0) 的 Q4_K_M 权重与 F16 视觉投影器。包内改名为 `qwen35.gguf`、`eye.gguf`。首次释放时检查文件长度与 Engine.java 中的 SHA-256。模型更换时需同步更新这两个值和提示模板。
- 语音数据和许可见 [VOICE.md](VOICE.md)。分级与检索见 [CARE.md](CARE.md)，地图见 [HOSPITALS.md](HOSPITALS.md)。
- 使用 `./android/tests/run.ps1 -Jdk $jdk -Sdk $sdk` 执行分级与图像缓存单元测试，参数含义与构建相同。测试不运行完整神经网络。
- 安装后可从设置运行离线自检。Android 15 简体中文模拟器的 UI 脚本为 `python -X utf8 android/tests/emulator.py emulator-5578`，需要空白的专用测试实例，分辨率 720 × 1560，密度 280 dpi。脚本默认读取 `runtime/android-sdk/platform-tools/adb.exe`。可将环境变量 `DERMAI_ADB` 指向 adb.exe 的绝对路径。请避免在含有个人档案的设备上执行。
- [视频与语音联调](tests/voiceprobe/README.md) 使用独立测试 APK，正式安装包不含该测试。结果与截图保存在 [verified](verified) 下。
