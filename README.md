<p align="center">
  <img src="android/app/src/main/res/drawable-nodpi/ic_app.png" width="84" alt="知爪蓝色爪印图标">
</p>

<h1 align="center">知爪 DermAI</h1>

<p align="center"><strong>把犬猫皮肤问题拍下来、说清楚，整理成一份能带去就诊的小结。</strong></p>
<p align="center">Android 8.0+　·　简体中文　·　64 位　·　离线图文与语音</p>
<p align="center">
  <a href="https://github.com/Eric120119/DermAI-Android/releases/download/v2.0.1/DermAI-2.0.1-Standalone.apk"><strong>下载安卓版 v2.0.1（964 MB）</strong></a>　·　
  <a href="https://github.com/Eric120119/DermAI-Android/releases/tag/v2.0.1">发布说明</a>　·　
  <a href="android/TOOLS.md">开发者指南</a>　·　
  <a href="LICENSE">Apache-2.0 许可证</a>
</p>

知爪是一款原生 Android 应用。狗狗反复抓耳、猫咪突然掉毛时，可以直接描述症状，或拍一张患处照片。应用会提示值得核对的外观，追问病程和精神食欲，并整理下一步建议。模型随 APK 安装，核心功能无需电脑、账号、API 密钥或网络。

<p align="center">
  <img src="android/verified/phone-home.png" width="31%" alt="问诊首页，含四种常见症状与拍照、语音、视频入口">
  <img src="android/verified/phone-photo.png" width="31%" alt="真实犬皮肤样图的双模型外观比对，等待主人确认局部发红">
  <img src="android/verified/offline.png" width="31%" alt="飞行模式下完成语音、文字和图像自检">
</p>

> [!IMPORTANT]
> 知爪只提供犬猫健康初筛，没有真人兽医在线。相似的外观可能有不同病因，确诊通常需要病史、体格检查和相应检测。请勿按照片自行用药或调整剂量。若出现呼吸困难、突然虚脱或出血不止，请直接联系宠物急诊，无需等待模型分析。参考 [MSD 兽医手册](https://www.msdvetmanual.com/integumentary-system/integumentary-system-introduction/diagnosis-of-skin-diseases-in-small-animals) 与 [康奈尔大学动物急诊指南](https://www.vet.cornell.edu/hospitals/services/emergency-and-critical-care-0)。

## 第一次使用

1. 在手机上下载上方 **APK**，直接安装。支持 `arm64-v8a` 和 `x86_64`，建议运行内存 6 GB 以上，安装前预留约 3 GB 存储空间。安装过程中只给可信来源临时授权。
2. 可先开飞行模式，关闭 Wi-Fi，再点 **设置 → 运行离线自检**。首次使用会在本机解包模型，安装后建议至少保留 1.2 GB 空间。自检使用合成样本，不会启动摄像头和麦克风。
3. 返回 **问诊**，可直接点症状、打字或拍照。试着说“我家狗狗从昨天开始一直挠左耳，吃饭正常”。核对语音转写里的时间、部位和否定词，再发送。
4. 补充追问后，打开 **问诊小结** 查看主人描述和初筛建议。后续可以在 **档案** 回看记录，也可以添加多只宠物并分别记录。

<details>
<summary>如何核对下载文件和升级旧版</summary>

- 包名为 `cn.dermai.app`，版本号为 `201`。同签名的 2.0.0 用户可以直接覆盖升级，卸载会清除本机档案。
- 本包采用开发者签名，未通过应用商店审核。请从本仓库的 [Releases](https://github.com/Eric120119/DermAI-Android/releases) 下载，勿使用来历不明的重打包文件。
- [SHA-256 校验文件](https://github.com/Eric120119/DermAI-Android/releases/download/v2.0.1/DermAI-2.0.1-Standalone.apk.sha256) 对应 964,185,380 字节的安装包。在 PowerShell 中可运行下方命令，摘要应为 `e33a998cdacfc4f6d9e07a7e549a30cc2054e923ba5edf0e9030ebaf12c13b60`。

```powershell
Get-FileHash ./DermAI-2.0.1-Standalone.apk -Algorithm SHA256
```

</details>

## 选哪种方式问诊

| 场景 | 怎么操作 | 你会看到什么 |
| --- | --- | --- |
| 拍不清或暂时没有照片 | 直接描述，或点“频繁抓挠”等快捷症状 | 本机整理主诉，按已提供的信息追问。出现危险信号时，先显示就医提示。 |
| 想检查一处皮肤 | 拨开毛发，将患处放在画面中央，拍照或从相册选择 | 先检查光线与清晰度，再比对局部发红、毛发稀疏、皮屑或结痂、皮肤破损。模型意见不同时会提示补拍。 |
| 双手忙着安抚宠物 | 点 **视频问诊 → 开始取景 → 开启语音** | 约每 5 秒在本机检查一帧。每次说话最长 12 秒，回答播完后继续听。点“拍照带回”可将当前画面送回问诊。 |
| 需要看资料或找医院 | 主动点“查阅资料”或“附近医院”，可手动输入地区 | 联网查阅来源、按地点搜索或打开地图。机构信息可能缺漏，请电话核实营业和接诊情况。 |

视频模式采用定时抽帧和轮流说话，设备繁忙时可能延迟。转写内容在普通通话结束后进入草稿，由你核对后发送。命中急症规则时会立即中止取景并进入分级提示。[查看横屏界面](android/verified/ld-home.png) · [视频取景示例](android/verified/video-landscape.png)（模拟相机画面）

## 设备上运行了哪些模型

| 模块 | 组件 | 作用 |
| --- | --- | --- |
| 图文理解 | [Qwen3.5-0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) · Q4_K_M + F16 视觉投影 | 通过 llama.cpp 在 CPU 上整理中文描述，复核符合画质要求的照片 |
| 外观比对 | [CLIP ViT-B/32](https://github.com/openai/CLIP) · ONNX | 比对预设外观，检查视频抽帧 |
| 普通话识别与播报 | [Zipformer CTC](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16) + [MeloTTS](https://huggingface.co/myshell-ai/MeloTTS-Chinese) | 在设备上将声音转成文字，朗读追问和初筛建议 |
| 风险分级 | [Triage.java](android/app/src/main/java/cn/dermai/app/Triage.java) | 根据主人描述及确认的信息生成分级和追问。模型摘要、未确认的照片提示和联网资料不会自行改变分级。 |

选择小型量化模型以控制手机内存和下载体积。模型可能误认毛色、光影或同音字，规则也可能漏掉不常见的表达。详见[模型文件、版本及许可](android/MODELS.md)与[初筛规则和资料来源](android/CARE.md)。

## 权限和隐私

- **相机和麦克风** 按使用场景请求。视频默认静音。应用不录制整段视频，原始音频在内存中处理，档案不保存原图。照片提示、发送的文字和初筛信息可能写入本机档案。
- **本机档案** 通过 Android Keystore 和 AES-GCM 加密，系统自动备份已关闭。可以在“档案”单独删除记录，或在“设置”清除全部档案。草稿只在内存中，退出进程后可能丢失。
- **网络与定位** 核心推理离线运行。查阅资料会向康奈尔大学兽医学院或 PubMed 发送物种、标准症状相关查询。医院查询使用地区关键词或取整坐标，地图跳转会将检索信息交给外部地图应用。服务商能看到来源 IP。无需提供精确定位也可以手动选地区。详见[附近医院与地图服务](android/HOSPITALS.md)。

## 从源码构建

开发环境为 Windows、PowerShell 7、JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。仓库内已有两种架构的原生库。五个大权重放在 Release 的完整 APK 中，Git 仓库保留代码、词典、许可与校验值。

```powershell
git clone https://github.com/Eric120119/DermAI-Android.git
Set-Location DermAI-Android

# 将下载的 APK 放在项目根目录，或把路径改为实际位置
./android/prepare-models.ps1 -Apk ./DermAI-2.0.1-Standalone.apk
./android/prepare-models.ps1 -CheckOnly

# 根据本机安装位置替换两个路径
$jdk = 'D:\tools\jdk-17'
$sdk = 'D:\tools\android-sdk'
./android/tests/run.ps1 -Jdk $jdk -Sdk $sdk
./android/build.ps1 -Jdk $jdk -Sdk $sdk
```

也可以使用已登录的 GitHub CLI，直接执行 `./android/prepare-models.ps1` 获取模型。脚本不会执行 APK。首次构建会为本地开发创建独立签名，请勿把签名密钥或 `runtime/` 加入 Git。自行签名的包无法覆盖安装发布版，建议用单独的测试设备。[详细构建步骤](android/TOOLS.md) · [重新编译原生库](android/native/README.md) · [语音模块](android/VOICE.md)

## 2.0.1 变更与验证

- 旋转屏幕后可继续取景。结束普通视频对话时，保留原有文字和待发照片。已有 800 字草稿时，追加的语音转写仍能完整显示。
- 限制照片排队数量，复用图像处理内存，检查 CLIP 缓存完整性并尝试恢复损坏的本地副本。
- 清除档案后核实主文件和备份的删除结果。离线自检显示当前进度。

| 验证环境 | 通过的检查 |
| --- | --- |
| Android 14 雷电模拟器，x86_64 | 从 2.0.0 覆盖升级，[自检](android/verified/ld-check.png) 用时 26 秒。[犬皮肤样图](android/verified/ld-photo.png) 被两个模型提示为局部发红。 |
| Android 15 测试模拟器，x86_64 | 无默认网络时完成[离线自检](android/verified/offline.png)，耗时 15 秒。验证了横竖屏切换、清除档案后重启和 [50 项界面断言](android/verified/ui-tests.txt)。 |
| 模拟摄像头与合成语音 | [联调记录](android/verified/voice-video-test.txt) 覆盖持续预览、识别、追问、播放器完成回调和草稿保留。[测试方法](android/tests/voiceprobe/README.md) |
| 本地 JVM | [384 项分级断言](android/tests/TriageTest.java) 和 [19 项图像处理断言](android/tests/VisionTest.java) 通过。 |

以上为工程测试，未验证临床准确率。ARM64 已编译打包，尚未完成实体手机兼容性、真实收音与回声、持续发热耗电测试。模拟器用时不能预测手机性能。

## 问题反馈

遇到问题可在 [Issues](https://github.com/Eric120119/DermAI-Android/issues) 提供应用版本、设备型号、Android 版本、复现步骤和期望结果。请隐去姓名、定位、照片元数据、真实病历、密钥与其他私人信息。

## 开源许可证

Copyright 2026 DermAI-Android contributors

知爪 DermAI 的原创代码采用 [Apache License 2.0](LICENSE)（`Apache-2.0`）。你可以使用、修改和再分发代码，也可以用于商业项目。许可证第 3 条明确了贡献者授予的专利许可范围。

再分发时，请随附许可证副本，在修改过的文件中显著标明变更，并按第 4 条保留适用的版权、署名和其他声明。具体条款以[许可证全文](LICENSE)为准。

第三方模型权重、词表、词典、依赖库、图标和外部数据各自遵循原许可，详见[第三方来源与说明](THIRD_PARTY.md)及[模型清单](android/MODELS.md)。

[竖屏照片截图](android/verified/phone-photo.png)和[横屏照片截图](android/verified/ld-photo.png)使用了 Kalumet 拍摄的 [Allergische Dermatitis Hund](https://commons.wikimedia.org/wiki/File:Allergische_Dermatitis_Hund.jpg)。照片经缩放和裁切，这两张截图按 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) 提供。
