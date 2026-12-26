# SpaceLingo（空间译）

**中文** | [English](README.en.md)

**作者 / Maintainer：yRlwAaa**

安卓端 X Spaces **全本地离线**实时翻译悬浮字幕 App。抓取手机系统内部播放的声音，在本机完成语音识别与翻译，并在 X 上方显示悬浮字幕。不修改 X、不采集屏幕画面、不保存音频、不需要 API Key。

当前源码版本：`1.5.0-local`（Android 10+，arm64-v8a）。

**下载 APK**：[v1.5.0-local Release](https://github.com/yRlwAaa/SpaceLingo/releases/tag/v1.5.0-local)（debug 签名测试版）

## 界面

<p align="center">
  <img src="docs/screenshots/home.png" width="320" alt="空间译主界面：准备开听、翻译至、开始同传与字幕记录">
</p>

## 功能

- **本地语音识别**：Qwen3-ASR-0.6B（30 种语言 + 22 种中文方言）
- **本地翻译**：HY-MT1.5-1.8B（33 种语言，流式输出）
- **内部音频**：`MediaProjection` + `AudioPlaybackCapture`，16kHz 单声道；不提供麦克风兜底
- **悬浮字幕**：深色半透明卡片，可拖动、折叠、停止
- **本地历史**：只保存文字；支持导出
- **字体设置**：系统 / 衬线 / 等宽 / **萝莉体（第二版）**；同时作用于界面和悬浮字幕
- **主题颜色**：**页面背景色**，可选雾灰 / 暖沙 / 雾蓝 / 薄荷 / 丁香 / 樱花；强调色固定系统蓝，文字保持黑色
- **作者标注**：设置 → 关于显示 `作者：yRlwAaa`；页脚显示 `Designed & developed by yRlwAaa` 与 `© 2026 yRlwAaa`

## 工作方式

```text
X Spaces 内部音频
  → MediaProjection + AudioPlaybackCapture（16kHz 单声道）
  → VAD 断句
  → Qwen3-ASR-0.6B（本地识别）
  → HY-MT1.5-1.8B（本地翻译）
  → 悬浮字幕（X 上方）
  → 本机文字历史
```

App 会起两个 `llama-server` 子进程，使用 `llama.cpp b12470` 的 Android ARM64 CPU 运行时。

## 目录结构

```text
app/
  src/main/java/com/yrlwa/spacelingo/
    audio/      # 内部音频捕获
    data/       # 设置、历史
    local/      # 模型管理与本地 llama.cpp 进程
    model/      # 设置、字幕数据模型
    service/    # 同传前台服务、悬浮字幕
    state/      # 实时 UI 状态
    ui/         # Compose 界面
  src/main/jniLibs/arm64-v8a/   # llama.cpp 预编译运行库
  src/main/res/                 # 图标、字体、资源
  src/main/assets/licenses/     # 第三方许可证
  src/test/                     # JVM 单测
LICENSES/                       # 第三方许可证的顶层副本
```

## 构建

要求：

- JDK 17
- Android SDK Platform 36、Build-Tools 36.0.0
- 不需要 NDK（仓库已包含预编译 `llama.cpp` ARM64 运行库）

```powershell
# Windows
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# macOS / Linux
chmod +x gradlew
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

请通过 `ANDROID_HOME` 或本机 `local.properties` 指定 Android SDK；`local.properties` 不进入仓库。

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

> 仓库包含约 258MB 的预编译 `llama.cpp` 运行库（14 个文件），所以源码目录约 269MB。APK 约 112MB，超过 GitHub 普通 Git 单文件 100MB 限制，建议通过 **GitHub Releases** 分发，不要提交进 Git 仓库。
>
> 因为仓库里包含大体积 `.so`，建议使用 `git` / GitHub Desktop 推送；网页拖拽上传可能受单文件 25MB 限制。

## 模型

模型文件不包含在仓库中，需要在 App 内首次下载（约 2.2GB）：

| 模型 | 文件大小 | 作用 |
|---|---:|---|
| Qwen3-ASR-0.6B Q8_0 | 804,749,248 B | 语音识别 |
| Qwen3-ASR mmproj | 214,392,480 B | 音频编码器 |
| HY-MT1.5-1.8B Q4_K_M | 1,133,080,512 B | 翻译 |

模型下载到 App 私有目录，卸载 App 会一起删除。

**兼容性注意**：Qwen3-ASR 固定使用 ModelScope 的 `86222636…` revision（2026-04-13），与 APK 内的 `llama.cpp b12470` 兼容；更新版本需要包含 llama.cpp PR #32571 的新运行时，不要直接改回 `master`。

## 设备与权限

- 目标设备：iQOO Neo 10 16GB / 骁龙 8 Gen 3 / arm64-v8a
- 需要悬浮窗权限、系统内录要求的 `RECORD_AUDIO`、可选的通知权限
- 首次需要联网下载模型，之后可完全离线使用
- 系统内部音频捕获与录屏授权绑定；App 不保存画面

## 字体与第三方许可

- `llama.cpp`：MIT，运行库来源为官方 `b12470` Android arm64 release
- Qwen3-ASR：Apache-2.0
- HY-MT1.5：Tencent Hunyuan License（随 `app/src/main/assets/licenses/` 附带）
- **萝莉体 第二版**：随包提供 `app/src/main/res/font/loli.ttf`；字体来源为字体家（zitijia.com）免费下载页，其原始说明标注个人学习/交流使用，商业或嵌入使用的授权需自行向原作者/厂商确认。原始说明保存在 `app/src/main/assets/licenses/LoliFont-license.txt`。
- 详细第三方说明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)

## 许可

App 源码与界面采用 **MIT License**，见 [`LICENSE`](LICENSE)。

第三方运行时、模型和字体遵循各自许可，副本在 [`LICENSES/`](LICENSES)，原始文件也随 App 在 `app/src/main/assets/licenses/`。MIT 许可证不覆盖这些第三方组件，也不替代萝莉体的授权要求。

## 已知限制

- 本地小模型质量受口音、多人说话、噪声和语速影响。
- 仅 CPU 推理，持续运行会发热和耗电。
- X Spaces 的内部音频捕获依赖 Android 的系统接口；如果 X 后续禁止捕获，本 App 无法绕过。
- 真机上的本地运行时启动、内录和端到端延迟仍需按设备验证。

## 作者

**yRlwAaa** · Designed & developed by yRlwAaa

独立第三方工具，与 X Corp. / xAI 无隶属关系。
