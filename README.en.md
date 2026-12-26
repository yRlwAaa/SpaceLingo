# SpaceLingo

[中文](README.md) | **English**

**Author / Maintainer: yRlwAaa**

SpaceLingo is an Android app for X Spaces that captures the phone's internal audio,
transcribes and translates it locally, and shows the live subtitles in a floating
overlay above X. It does not modify X, record the screen, save audio, or require
an API key.

Current source version: `1.5.0-local` (Android 10+, arm64-v8a).

**Download APK**: [v1.5.0-local Release](https://github.com/yRlwAaa/SpaceLingo/releases/tag/v1.5.0-local) (debug-signed build)

## Screenshot

<p align="center">
  <img src="docs/screenshots/home.png" width="320" alt="SpaceLingo home screen with status, language selector, start button and subtitle history">
</p>

## Features

- **Local speech recognition**: Qwen3-ASR-0.6B (30 languages and 22 Chinese dialects).
- **Local translation**: HY-MT1.5-1.8B (33 languages, streaming output).
- **Internal audio only**: `MediaProjection` + `AudioPlaybackCapture` at 16kHz mono; there is no microphone fallback.
- **Floating subtitles**: a dark translucent card over X that can be dragged, collapsed, and stopped.
- **Local history**: text is stored on the device and can be exported.
- **Fonts**: System, Serif, Monospace, and the bundled Loli Second Edition font; the choice applies to both the app UI and the floating subtitles.
- **Theme color**: changes the app's **page background** (Mist, Sand, Sky, Mint, Lilac, Sakura). The accent color stays system blue, text stays black, and subtitles stay dark.
- **Author credit**: Settings → About shows `Author: yRlwAaa`; the footer shows `Designed & developed by yRlwAaa` and `© 2026 yRlwAaa`.

## How it works

```text
X Spaces internal audio
  → MediaProjection + AudioPlaybackCapture (16kHz mono)
  → VAD segmentation
  → Qwen3-ASR-0.6B (local recognition)
  → HY-MT1.5-1.8B (local translation)
  → floating subtitles above X
  → local text history
```

The app launches two `llama-server` child processes and uses the
`llama.cpp b12470` Android ARM64 CPU runtime.

## Project layout

```text
app/
  src/main/java/com/yrlwa/spacelingo/
    audio/      # internal audio capture
    data/       # settings and history
    local/      # model management and local llama.cpp processes
    model/      # settings and subtitle models
    service/    # foreground service and floating captions
    state/      # realtime UI state
    ui/         # Compose UI
  src/main/jniLibs/arm64-v8a/   # prebuilt llama.cpp runtime
  src/main/res/                 # icons, fonts, resources
  src/main/assets/licenses/     # bundled third-party licenses
  src/test/                     # JVM unit tests
LICENSES/                       # top-level copies of third-party licenses
```

## Build

Requirements:

- JDK 17
- Android SDK Platform 36 and Build-Tools 36.0.0
- No NDK is required; the prebuilt `llama.cpp` ARM64 runtime is included in the repository.

```powershell
# Windows
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# macOS / Linux
chmod +x gradlew
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Point `ANDROID_HOME` or a local `local.properties` at your Android SDK.
`local.properties` is not committed.

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

> The repository contains about 258MB of prebuilt `llama.cpp` runtime
> (14 files), so the source tree is about 269MB. The APK is about 112MB, which
> exceeds GitHub's 100MB per-file limit for regular Git repositories; distribute
> it through **GitHub Releases** instead of committing it.
>
> Because of the large `.so` files, use `git` or GitHub Desktop to push. The
> GitHub web uploader may reject files over its 25MB limit.

## Models

Model files are not included in this repository. The app downloads them on
first use (about 2.2GB total):

| Model | Size | Purpose |
|---|---:|---|
| Qwen3-ASR-0.6B Q8_0 | 804,749,248 B | speech recognition |
| Qwen3-ASR mmproj | 214,392,480 B | audio encoder |
| HY-MT1.5-1.8B Q4_K_M | 1,133,080,512 B | translation |

Models are stored in the app's private directory and are removed when the app
is uninstalled.

**Compatibility note**: Qwen3-ASR is pinned to the 2026-04-13 ModelScope
revision `86222636…`, which is compatible with the bundled `llama.cpp b12470`.
Newer revisions require newer runtimes that include llama.cpp PR #32571; do not
switch back to `master` without upgrading the runtime.

## Device and permissions

- Target device: iQOO Neo 10, 16GB RAM, Snapdragon 8 Gen 3, arm64-v8a.
- Required permissions: overlay, `RECORD_AUDIO` (required by Android's internal
  audio capture API), and optionally notifications.
- Network is needed only to download models; recognition and translation then run
  offline.
- Internal audio capture shares Android's screen-capture authorization flow. The
  app does not save screen content.

## Fonts and third-party licenses

- `llama.cpp`: MIT. The runtime comes from the official `b12470` Android arm64 release.
- Qwen3-ASR: Apache-2.0.
- HY-MT1.5: Tencent Hunyuan License. Both model licenses are also bundled under `app/src/main/assets/licenses/`.
- **Loli Second Edition (萝莉体 第二版)**: bundled at `app/src/main/res/font/loli.ttf`. It was obtained from the free download page at zitijia.com; its original notice describes personal study and exchange use. Confirm permission from the original author or vendor before commercial use or app embedding. The original notice is at `LICENSES/LoliFont-license.txt`.
- See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for details.

## License

The SpaceLingo app source code and UI are licensed under the **MIT License**;
see [`LICENSE`](LICENSE).

The third-party runtime, models, and font remain under their own licenses.
Copies are in [`LICENSES/`](LICENSES), and the originals are also bundled under
`app/src/main/assets/licenses/`. The MIT license does not override those terms
or replace the licensing requirement for the Loli font.

## Known limitations

- Small local models are sensitive to accents, overlapping speakers, noise, and fast speech.
- Inference runs on the CPU only and can heat the phone or drain the battery.
- X Spaces internal audio capture relies on Android's audio capture API. If an
  X version starts blocking capture, a non-root app cannot bypass it.
- Runtime startup, internal audio capture, and end-to-end latency still need to
  be verified on a physical device.

## Author

**yRlwAaa** · Designed & developed by yRlwAaa

Independent third-party tool; not affiliated with X Corp. or xAI.
