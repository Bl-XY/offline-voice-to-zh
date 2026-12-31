# 离线语译

一款适合面对面短句交流的 Android 翻译应用。对方说外语时，你可以对照原文看中文翻译。轮到你回答时，输入中文，点一下扬声器，手机就能用对方的语言读出译文。

**[下载 v0.5.0 通用安装包（87.8 MB）](https://github.com/Bl-XY/offline-voice-to-zh/releases/download/v0.5.0/OfflineVoice-0.5.0.apk)** · [查看版本发布页](https://github.com/Bl-XY/offline-voice-to-zh/releases/tag/v0.5.0) · [从源码构建](#从源码构建)

> **AI 工具使用声明**
>
> 本项目使用了 AI 编程工具 **OpenAI Codex**，用于编写和修改部分代码、调整界面、编写自动化测试、检查代码及撰写本 README。应用运行时不调用 OpenAI API，也不会将录音或译文发送给 Codex。

## 第一次使用

安装包 `OfflineVoice-0.5.0.apk` 为调试签名的通用包，支持 Android 6.0 及以上的 `arm64-v8a`、`armeabi-v7a` 和 `x86_64` 设备。只有听写外语时需要麦克风权限。

**首次翻译前需要联网下载模型。** 想让手机读出译文，还需在系统设置中准备离线语音。

| 想用的功能 | 需要准备什么 |
| --- | --- |
| 听外语，显示原文 | 安装包已包含离线识别模型。第一次点「开始说话」时允许使用麦克风。 |
| 中文和外语互译 | 打开「离线模型」→「选择语言」，选好外语后点「下载翻译模型」，等到显示「双向翻译 · 已就绪」。每个模型约 30 MB，两个方向共用。 |
| 朗读外语译文 | 在手机系统设置中搜索「文字转语音」，启用语音服务，安装目标语言的离线语音包。可用语言和口音取决于手机上的语音服务。 |

中文可与英语、日语、韩语、西班牙语、法语、德语、俄语、意大利语、葡萄牙语（巴西）、印尼语、泰语和越南语共 **12 种外语** 互译。如果要用到多种外语，请逐一选择并检查模型状态。

## 试一次离线对话

准备好所需语言后，可以打开飞行模式，试着用手机问一次路。

1. **问路**　从顶部的语言栏选择对方使用的语言，点两个文本框之间的上下箭头，切换到中译外语。输入「请问，最近的地铁站在哪里？」并点「翻译」。把译文给对方看，或点译文旁的扬声器播放，再点一次停止。
2. **听回答**　再点上下箭头，回到外语译中。点「开始说话」，请对方说一句。使用内置识别时，说完点「结束并识别」。每段最多 25 秒，到时自动识别。屏幕会先显示外语原文，再显示中文译文。
3. **追问**　切回中译外语，把刚才的问题改成「走过去需要几分钟？」，再点「翻译」。两个方向各自保留当前页面的内容，点「清空」只会清除当前方向的内容。

修改中文、重新翻译、切换语言或方向、离开翻译页或退到后台，都会停止朗读。应用适合前台短句对话，暂不支持连续字幕、自动切换语言或查询听写历史。

## 常见问题

**有外语原文，为什么没有中文译文？**

识别和翻译使用不同的模型。原文可以先复制。打开「离线模型」，选择原文对应的语言，点「刷新状态」。如果显示待下载，联网下载后返回翻译页，必要时点「重新翻译」或「翻译原文」。

**能翻译，为什么不能朗读？**

「双向翻译 · 已就绪」只表示可以翻译。请检查系统的文字转语音服务是否装有目标语言的离线语音包。应用优先选择与目标地区匹配的口音，也可以使用同一语言的其他离线口音。缺少语音包时仍可查看和复制译文。

**怎样回听刚才那句话？**

在「设置」中开启「保留本次原声」。使用内置识别成功转写后，点底部的「原声回放」即可暂停、重播或拖动进度。系统自带的离线识别不提供原声回放。

**为什么我的界面和说明不一样？**

应用使用手机的 Android WebView 加载安装包内的界面。使用 Chromium 93 及以上版本时，可切换浅色、深色或跟随系统主题，也可以点右上角「⋯」→「使用帮助」。旧版 WebView 或页面加载失败时会改用原生界面，按钮的位置和文字可能不同。

## 数据如何处理

- **语音识别**在手机上完成。Android 6–11 使用内置的 whisper.cpp，Android 12 及以上优先使用系统[端侧语音识别](https://developer.android.com/reference/android/speech/SpeechRecognizer)。系统服务不可用或模型未就绪时可使用内置识别。应用不提供云端识别回退。
- **原声回放**只在内存中保留最近一次由内置识别成功转写的录音，不写入音频文件。清空语音内容、关闭原声开关或退到后台都会释放录音。退到后台也会中止正在进行的录音或识别。
- **文字翻译**由 [Google ML Kit](https://developers.google.com/ml-kit/language/translation/android) 在设备上完成。首次获取模型需要联网。有关诊断信息和用量指标，请参阅 [ML Kit 数据披露](https://developers.google.com/ml-kit/android-data-disclosure)。
- **译文朗读**在点击扬声器后才启动。应用把当前外语译文交给系统默认的文字转语音服务，只选择该服务标记为已安装且无需联网的语音。

## 从源码构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.0、NDK 27.2.12479018 和 CMake 3.22.1。可通过 Android Studio 安装 SDK 组件。命令行构建前设置 `JAVA_HOME` 和 `ANDROID_HOME`，也可以在本机 `local.properties` 中通过 `sdk.dir` 指定 SDK 路径。

仓库包含 Gradle Wrapper、固定版本的 whisper.cpp 源码归档和打包好的前端。**语音识别模型不随 Git 分发**，首次构建前需要下载并校验。以下命令均从项目根目录开始执行。

### Windows PowerShell

[模型准备脚本](scripts/prepare-model.ps1) 会下载指定版本并校验文件大小和 SHA-256。已有模型时只做校验。

```powershell
.\scripts\prepare-model.ps1
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

### macOS 和 Linux

```sh
model=app/src/main/assets/ggml-base-q5_1.bin
curl -fL --retry 2 -o "$model.part" https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin &&
  echo "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898  $model.part" | shasum -a 256 -c - &&
  mv "$model.part" "$model" &&
  ./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

### 生成更小的安装包

默认通用包位于 `app/build/outputs/apk/debug/app-debug.apk`。如果只需要特定处理器架构，可在构建时加上 `-PsplitApks`。

```powershell
.\gradlew.bat :app:assembleDebug -PsplitApks
```

同一输出目录会生成以下四个独立安装包。每个包都保留了内置离线识别模型，选择其中一个安装即可。

| 安装包 | 适用设备 |
| --- | --- |
| `app-arm64-v8a-debug.apk` | 64 位 ARM 手机 |
| `app-armeabi-v7a-debug.apk` | 32 位 ARM 设备 |
| `app-x86_64-debug.apk` | 64 位 x86 设备或模拟器 |
| `app-universal-debug.apk` | 以上三种架构，适合不确定设备架构时使用 |

### 修改界面和运行测试

只构建 Android 应用时可以直接使用仓库中的 `voice-ui.js`。修改 [React 界面](ui/) 后，用 Node.js 重新打包，并用本机 Chrome 运行触屏交互测试。

```powershell
Set-Location ui
npm.cmd ci
npm.cmd run build
npm.cmd test
Set-Location ..
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

浏览器测试通过模拟消息通道与界面交互，截图写入 `build/ui-tests/`。在 `ui/` 下运行 `npm.cmd test -- --profile` 可测量菜单和语言面板的响应时间。实际朗读效果需要在装有对应语音包的手机上确认。

## 源码与许可

- [Android 应用](app/src/main/java/app/t2t/offlinevoice/) · [C++ 语音识别](app/src/main/cpp/) · [Android 测试](app/src/test/) · [工程文件审查清单](PROJECT_AUDIT.md)
- 本项目采用 [MIT 许可证](LICENSE)。第三方组件与模型遵循各自的许可条款，随包附有 [whisper.cpp 许可证](app/src/main/assets/LICENSE-whisper.cpp.txt)。
