# 离线语译

离线语译是一款 Android 短句翻译应用。可以听外语、看原文和中文译文，也可以输入中文，让手机读出外语译文。两个方向都支持离线翻译。

## 安装和使用

当前源码版本为 v0.5.0，支持 Android 6.0 及以上的 arm64-v8a、armeabi-v7a 和 x86_64 设备。64 位 ARM 手机可选较小的 arm64-v8a 包，不确定设备架构时选通用包。安装包可按下方的[构建说明](#从源码构建)生成。

首次使用时联网打开「离线模型」→「选择语言」，选好外语后点「下载翻译模型」，等待「双向翻译 · 已就绪」。每个模型约 30 MB，建议使用 Wi-Fi。两个方向共用已下载的语言模型，准备好所需语言后即可开启飞行模式。

支持英语、日语、韩语、西班牙语、法语、德语、俄语、意大利语、巴西葡语、印尼语、泰语和越南语。

使用 Chromium 93 及以上的 Android WebView 时，应用从安装包加载本地玻璃风格界面，支持跟随系统、浅色和深色主题。点右上角「⋯」→「使用帮助」可以离线查阅操作说明和常见问题。语言面板支持按中文或外文名称搜索。按返回键、点关闭按钮或下拉面板标题均可关闭。旧版 WebView 或界面加载失败时，应用回退到原生界面，入口和布局有所不同。

### 外语语音译中文

1. 选择要说的外语，点击「开始说话」并允许麦克风权限。使用内置识别时，说完点「结束并识别」。每段最多 25 秒，到时会自动开始识别。
2. 应用先显示识别原文，再自动显示中文译文。缺少翻译模型时仍可转写、复制原文，下载后可补译。

### 中文文本译外语

1. 点击原文框和译文框之间的「切换为中译外语」。录音或识别期间，先结束或取消识别。
2. 在顶部选择目标语言，在「中文原文」框输入或粘贴中文，点「翻译」。下方会显示可复制的外语译文。此模式无需麦克风权限。
3. 点外语译文旁的扬声器或「朗读译文」开始播放，再点一次停止。编辑或清空原文、重新翻译、切换语言或方向、离开翻译页或退到后台都会停止朗读。
4. 点击同一位置的「切换为外语译中」回到听写。两种模式共用外语选择，各自保留本次页面中的内容。「清空」只清除当前方向的内容。编辑中文或更换目标语言后，重新点「翻译」即可。

朗读和翻译使用不同的语言包。出发前在手机系统设置中搜索「文字转语音」，启用语音服务并安装所需语言的离线语音包，建议在飞行模式下试听。不同手机可用的语言和口音有所不同。缺少语音时仍可查看和复制译文。

## 端侧处理和隐私

- Android 6–11 使用内置语音识别。Android 12 及以上优先使用 Android 的 [端侧 SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)。系统端侧服务缺失或报告模型未就绪时，会切换到内置识别。
- 「设置」中的「保留本次原声」开启时，内置识别成功转写后可在底部播放最近一段录音。展开「原声回放」可暂停、重播或拖动进度。清空语音内容、关闭开关或退到后台都会释放录音。系统识别不提供原声回放。
- 内置识别用 Android AudioRecord 录音，通过 whisper.cpp 在 CPU 上转写。发布的 APK 已包含语音模型，手机无需联网下载语音包。录音只在内存中处理，应用不会保存音频文件，也没有云端识别回退。
- 双向翻译由 [Google ML Kit 设备端翻译](https://developers.google.com/ml-kit/language/translation/android) 完成。需预先联网下载模型。ML Kit 的诊断与用量指标见 [Google 数据披露](https://developers.google.com/ml-kit/android-data-disclosure)。
- 点朗读时，应用将当前外语译文交给系统默认的文字转语音服务。只选择服务标记为已安装且无需联网的目标语言语音，优先匹配所选地区。应用不内置朗读语音包。
- 当前支持前台短句听写。取消或退到后台会中止当次录音或识别。应用没有听写历史、连续字幕或自动语言切换。

## 工程目录

| 路径 | 用途 |
| --- | --- |
| `app/src/main/java/` | Android 界面、录音、语音引擎切换和端侧翻译 |
| `app/src/main/cpp/` | JNI、whisper.cpp 转写入口和 CMake 构建配置 |
| `app/src/main/res/` | 界面文案、图标和 Android 资源 |
| `app/src/main/assets/` | 模型许可证、本地语音模型和打包后的界面 |
| `ui/` | React 界面源码、构建脚本和浏览器交互测试 |
| `scripts/prepare-model.ps1` | 下载并校验构建所需的语音模型 |
| `app/src/test/` | JVM 与 Robolectric 测试 |
| `gradle/wrapper/` | 随源码提交的 Gradle Wrapper |
| `third_party/` | 固定版本的 whisper.cpp 源码归档，随源码提交 |
| `dist/` | 本地 APK 交付目录，已从 Git 排除 |

## 从源码构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.0、NDK 27.2.12479018 和 CMake 3.22.1。可用 Android Studio 打开工程并安装所需的 SDK 组件。命令行构建时，请配置 `JAVA_HOME` 和 `ANDROID_HOME`。也可通过本地 `local.properties` 设置 `sdk.dir`。

### 准备语音模型并构建 APK

Git 不包含语音模型。首次构建前在工程根目录用 Windows PowerShell 运行以下命令，脚本调用 `curl.exe` 从 Hugging Face 的 ggerganov/whisper.cpp 下载固定版本，检查大小和 SHA-256 后放入 assets。已存在的文件只校验，不覆盖。此步骤使没有系统端侧语音服务的手机也能使用内置识别。

```powershell
.\scripts\prepare-model.ps1
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

在 macOS 或 Linux 上可从同一版本下载，再用 `shasum` 校验。请确认校验通过后再构建。

```sh
model=app/src/main/assets/ggml-base-q5_1.bin
curl -fL --retry 2 -o "$model.part" https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin &&
  echo "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898  $model.part" | shasum -a 256 -c - &&
  mv "$model.part" "$model" &&
  ./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

默认生成的通用包位于 `app/build/outputs/apk/debug/app-debug.apk`。运行以下命令可在同一目录生成三个分架构包和一个通用包，每个 APK 均可独立安装。

```powershell
.\gradlew.bat :app:assembleDebug -PsplitApks
```

| 安装包 | 适用设备 |
| --- | --- |
| `app-arm64-v8a-debug.apk` | 64 位 ARM 手机 |
| `app-armeabi-v7a-debug.apk` | 32 位 ARM 设备 |
| `app-x86_64-debug.apk` | 64 位 x86 设备或模拟器 |
| `app-universal-debug.apk` | 以上三种架构 |

所有版本均保留内置识别模型，并压缩打包原生运行库。Android 安装时会解压对应架构的运行库，实际占用空间还包括另行下载的翻译模型。

### 修改前端界面

仓库提供已打包的 `voice-ui.js`。修改 `ui/` 后先用 Node.js 重新生成该文件。React、glisse、图标、样式和字体一起打包，无需在手机上启动服务。浏览器测试使用本机 Chrome 和模拟的原生消息通道，截图写入 `build/ui-tests/`。Windows PowerShell 下可运行以下命令。

```powershell
Set-Location ui
npm.cmd ci
npm.cmd run build
npm.cmd test
Set-Location ..
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

在 `ui/` 运行 `npm.cmd test -- --profile` 可额外测试弹层响应。Chrome 模拟触屏并将 CPU 降速 4 倍，分别记录五次从点击到菜单第二项或语言首项可见且可点的耗时，并输出中位数。该指标用于在同一台电脑上做版本对比，真机体验取决于设备和 WebView 版本。

## 提交和分发

源码、资源、测试、Gradle Wrapper 和上游源码归档可以随 Git 提交。APK、语音模型、构建缓存和本地签名材料由 [.gitignore](.gitignore) 排除。分享 APK 时可以用 Release 附件。发布前不要在 Gradle 文件、环境模板或文档里写入真实凭据。

详细的敏感信息检查和大文件明细见[工程文件审查清单](PROJECT_AUDIT.md)。
