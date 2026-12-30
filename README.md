# 离线语译

离线语译是一款 Android 短句听写应用。应用使用安装包自带的多语言语音模型。

## 安装和使用

1. 在 Android 12 或更新的设备上安装 v0.2.0 包。
2. 选择一种外语。首次使用中文翻译时保持联网，点击「下载翻译模型」，等状态变成「已就绪」。需要哪些语言，就逐一准备。每个模型约 30 MB，建议使用 Wi-Fi。
3. 点击「开始说话」并允许麦克风权限。使用内置识别时，说完点「结束并识别」。每段最多 25 秒，到时会自动开始识别。
4. 应用先显示原文。对应的翻译模型已就绪时，会自动显示中文。没有翻译模型时仍可转写，可复制原文，也可下载模型后补译当前结果。

支持英语、日语、韩语、西班牙语、法语、德语、俄语、意大利语、巴西葡语、印尼语、泰语和越南语。

## 端侧处理和隐私

- 优先使用 Android 的 [端侧 SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)。系统端侧服务缺失或报告模型未就绪时，会切换到内置识别。
- 内置识别用 Android AudioRecord 录音，通过 whisper.cpp 在 CPU 上转写。发布的 APK 已包含语音模型，手机无需联网下载语音包。录音只在内存中处理，应用不会保存音频文件，也没有云端识别回退。
- 中文翻译由 [Google ML Kit 设备端翻译](https://developers.google.com/ml-kit/language/translation/android) 完成。需预先联网下载模型。ML Kit 的诊断与用量指标见 [Google 数据披露](https://developers.google.com/ml-kit/android-data-disclosure)。
- 当前支持前台短句听写。取消或退到后台会中止当次录音或识别。应用没有听写历史、连续字幕或自动语言切换。

## 工程目录

| 路径 | 用途 |
| --- | --- |
| `app/src/main/java/` | Android 界面、录音、语音引擎切换和端侧翻译 |
| `app/src/main/cpp/` | JNI、whisper.cpp 转写入口和 CMake 构建配置 |
| `app/src/main/res/` | 界面文案、图标和 Android 资源 |
| `app/src/main/assets/` | 模型许可证和本地准备的语音模型 |
| `app/src/test/` | JVM 与 Robolectric 测试 |
| `gradle/wrapper/` | 随源码提交的 Gradle Wrapper |
| `third_party/` | 固定版本的 whisper.cpp 源码归档，随源码提交 |
| `dist/` | 本地 APK 交付目录，已从 Git 排除 |

## 从源码构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.0、NDK 27.2.12479018 和 CMake 3.22.1。可用 Android Studio 打开工程并安装所需的 SDK 组件。命令行构建时，请配置 `JAVA_HOME` 和 `ANDROID_HOME`。也可通过本地 `local.properties` 设置 `sdk.dir`。

## 提交和分发

源码、资源、测试、Gradle Wrapper 和上游源码归档可以随 Git 提交。APK、语音模型、构建缓存和本地签名材料由 [.gitignore](.gitignore) 排除。分享 APK 时可以用 Release 附件。发布前不要在 Gradle 文件、环境模板或文档里写入真实凭据。

若要公开分享 v0.2.0，请使用当前源码构建出的 `app/build/outputs/apk/debug/app-debug.apk`。此前保存在 `dist/` 的 v0.2.0 调试包仍含编译机路径，保留供本地使用。当前构建配置会将语音引擎里的这些绝对路径改为相对路径。

详细的敏感信息检查和大文件明细见[工程文件审查清单](PROJECT_AUDIT.md)。
