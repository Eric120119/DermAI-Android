# Android 端侧推理组件

`NativeLlm` 使用原生 JNI 和 CPU 推理。手机直接映射应用私有目录中的 GGUF 文件。生成过程不依赖电脑或网络。当前打包的原生库支持 arm64-v8a 与 x86_64，最低 Android API 26。构建新版本时应同时核验模型和视觉投影器与框架的兼容性。

## 固定依赖

在项目根目录的 `runtime/llm-dev` 中准备以下开发依赖。无需安装到系统目录。构建 APK 时可直接使用已编译的 `jniLibs`，仅在更新原生库时需要执行本节步骤。

| 组件 | 解压位置 | 本次核验 |
| --- | --- | --- |
| [Android NDK r28c Windows](https://dl.google.com/android/repository/android-ndk-r28c-windows.zip) | `android-ndk-r28c/` | Google 仓库索引 SHA-1 为 `086bba43ff2f5eb0e387b15c8278bb4e0d89ba1d` |
| [Android CMake 3.31.6 Windows](https://dl.google.com/android/repository/cmake-3.31.6-windows.zip) | `cmake/bin/cmake.exe` 与 `cmake/bin/ninja.exe` | Google 仓库索引 SHA-1 为 `1efbef168291afc5d6ae449b1a016f8bf034b0fc` |
| [llama.cpp b13171 源码](https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b13171) | `llama.cpp-b13171/` | 下载包 SHA-256 为 `87436fb8d5c089eb4949cb6cc5374108dfb30617b9f57cf4f886295cc4133499` |

上游源码包内 PAX 提交号与 Git 标签均为 [88405c1afe4557e6e90e078650d94d61a3a568aa](https://github.com/ggml-org/llama.cpp/tree/88405c1afe4557e6e90e078650d94d61a3a568aa)。`app/src/main/assets` 下的 `LICENSE-llama.txt`、`NOTICE-llama.txt` 和 `NOTICE-llvm.txt` 包含 MIT 许可、第三方许可与 LLVM 声明。更换依赖时需同步更新随包许可。

## 构建

在项目根目录用 PowerShell 执行下列命令。内存较少时可将并行任务降至 2 或 4。

```powershell
./android/native/build-native.ps1 -Jobs 12
./android/build.ps1
```

原生构建按 ABI 输出单个 `libdermai_llm.so`，静态链接 C++ 运行库、ggml、llama 和 mtmd。x86_64 禁用 AVX、AVX2、FMA、F16C 和 BMI2，arm64 使用 NDK 基线。脚本检查 JNI 导出和 ELF LOAD 段 16 KiB 对齐，再将构建文件写到 `app/src/main/jniLibs`。

本次编译输出的 SHA-256 校验值如下。

| ABI | libdermai_llm.so |
| --- | --- |
| x86_64 | `1da944fbfaa4ea692e68fcb6722dcc7764e44639fdde07f71a06a6117f59c9d4` |
| arm64-v8a | `4c92e4c675813dc6dc88312c89e15507ff9beacfeb409deb5684f7f582a1504e` |

## 推理接口约定

- 在工作线程调用 `generate`、`describe` 和 `unload`。它们串行执行。调用者负责校验 GGUF 文件和准备完整对话模板，避免把未经转义的用户文本当作模板控制符。
- 文本保留特殊标记。图片输入为 RGB888 连续像素，建议 256 × 256，用户段只写一次 `<__media__>`。mtmd 生成图像边界标记。模型和投影器应来自相同模型版本。
- 上下文 1280，单次最多生成 256 个词元。超长输入抛出 `IllegalArgumentException`。调用者应优先缩短历史，保留风险分级信息。执行线程中断会在下一个检查点停止后续计算。原生计算内核可能需要一段时间返回。
- 文本模型权重按需驻留。每次请求单独创建和释放上下文，图片编码后释放视觉投影器。退出问诊或低内存时在工作线程调用 `unload()` 释放权重映射。峰值内存受实际设备和图片影响。
- 编译与对齐验证不能代替设备推理测试。发布前应验证离线文字、图像、重复调用、超长输入、取消操作与模型不可用时的界面反馈。
