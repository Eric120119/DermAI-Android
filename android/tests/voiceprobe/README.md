# 视频问诊与合成语音联调

本目录只生成单独的测试 APK。正式应用不包含测试代码。测试限定 Android 15 的 ranchu 模拟器，执行前还需按设备号核对虚拟设备名称。测试会启动正式应用，在模拟器内打开相机，等待至少一次取景分析完成，合成普通话、重采样、转写，再把真实转写交给应用的 Talk.result 回调。测试断言咨询文本、分级回复、预览帧递增和 MediaPlayer 播放完成，之后在自动聆听启动前同步停止 Talk。最后在已有 800 字草稿和待发照片的情况下退出取景，断言转写完整、附件保留、问诊未自动提交。合成输入不会保存成病历。

系统录音权限无需授予。本测试没有覆盖实际收音、外放音质、环境噪声或扬声器回声。仅在专用虚拟设备中执行。测试要求模拟摄像头和本地正式签名已准备好。

在项目根目录的 PowerShell 7 中执行以下命令。若构建工具和开发签名放在外部 runtime 目录，可为脚本指定 `-RuntimeDirectory`，同时调整 adb 和测试 APK 的路径。

```powershell
.\android\tests\voiceprobe\build.ps1
$adb = '.\runtime\android-sdk\platform-tools\adb.exe'
$serial = 'emulator-5578'
$avd = (& $adb -s $serial emu avd name | Select-Object -First 1)
if ($null -eq $avd -or $avd.Trim() -ne 'DermAITest') { throw 'Wrong emulator' }
& $adb -s $serial install -r '.\runtime\speech\VoiceProbe.apk'
& $adb -s $serial shell pm grant cn.dermai.app android.permission.CAMERA
& $adb -s $serial shell am instrument -w cn.dermai.voiceprobe/cn.dermai.voiceprobe.VoiceProbe
& $adb -s $serial uninstall cn.dermai.voiceprobe
```

以输出中的 `PASS VoiceProbe`、`MediaPlayer completed`、帧计数、实际转写和回复为通过证据。单独的 APK 安装成功或命令退出状态不能证明语音闭环完成。测试只通过反射访问同一签名应用的自有类和字段，重命名这些字段后需要调整测试。
