# 工程文件审查清单

本次检查针对 v0.4.1 源码发布，日期为 2026-12-31。检查范围包括本地工作目录、拟提交文件，以及上传前 main 分支和 v0.2.0 标签可达的两个历史提交。未检查其他仓库、GitHub Release 附件或其他人的本地副本。

## 敏感信息

未发现需要撤销的真实密钥、访问令牌、密码、签名私钥或用户录音。扫描结合文件名、可识别内容、归档条目和人工复核，不能保证识别任意二进制文件、加密内容或未覆盖的凭据格式。

| 项目 | 发现与处理 |
| --- | --- |
| 凭据扫描 | 使用 Gitleaks 8.30.1，启用脱敏和最多三层归档检查。工作目录的 14 条告警来自同一份上游工作流的两处缓存标识，在源码归档及六份构建副本中重复出现。历史记录和待提交目录各命中这两处。 |
| 告警复核 | whisper.cpp 归档内 `.github/workflows/build.yml` 的第 1386、1411 行是 ccache 构建缓存名。上游归档保持原样，不在本仓库执行该工作流。 |
| 签名与配置 | 未发现本地密钥库、服务账号文件或私钥。Gradle 生成的签名配置版本文件只有各签名方案的布尔开关。APK、构建输出和本机凭据目录均已忽略。 |
| 路径信息 | 构建缓存及报告包含本机路径。旧版 v0.2.0 调试包的三个语音库也含编译机路径，请勿公开分发该旧包。v0.4.1 使用相对路径映射，本次检查未在其语音库中发现本机用户路径。 |
| 录音与测试资源 | 找到的音频是 whisper.cpp 附带的公开 jfk 示例及构建副本。已忽略常见本地录音格式、转写目录和设备数据库。 |

## 大文件

盘点时工作目录约 1.50 GiB，不计 Git 元数据。按单文件至少 10 MiB 统计，27 个文件共约 985.44 MiB，均未纳入本次提交。下表按来源合并，大小为单个文件的近似值。

| 文件或位置 | 数量 | 大小（MiB） |
| --- | ---: | ---: |
| `dist/` 的四个版本 APK | 4 | 68.71–115.06 |
| `app/build/outputs/apk/debug/app-debug.apk` | 1 | 110.28 |
| `app/build/intermediates/apk_for_local_test/` 测试包 | 1 | 57.78 |
| `app/src/main/assets/ggml-base-q5_1.bin` 及构建产生的两份副本 | 3 | 56.94 |
| `app/build/intermediates/` 的 libtranslate_jni.so | 8 | 11.07–16.57 |
| `app/build/intermediates/` 的 liboffline_whisper.so | 9 | 10.02–12.34 |
| `ui/node_modules/` 的 esbuild.exe | 1 | 10.85 |

## 仓库与复现

- 保留 Android、JNI 和前端源码、离线页面、测试、依赖锁文件、Gradle Wrapper、许可证和构建所需的第三方源码。最大文件为已有的 `third_party/whisper.cpp-2eeeba56.zip`，约 8.30 MiB，CMake 校验其 SHA-256。
- [.gitignore](.gitignore) 排除构建缓存、安装包、依赖目录、模型权重和常见凭据。模型通过 [准备脚本](scripts/prepare-model.ps1) 按固定版本下载，构建方法见 [README](README.md)。
- 从暂存区导出的干净目录重新下载了语音模型，校验通过。按锁文件安装前端依赖后重新打包，脚本与仓库版本的 SHA-256 一致。Chrome 触屏交互测试通过。
- 在 Windows 使用已安装的 SDK、JDK 和 Gradle 依赖缓存成功生成调试 APK。41 项 Android 单元及 Robolectric 测试通过。Lint 为 0 错误、2 条原生控件兼容性建议。
