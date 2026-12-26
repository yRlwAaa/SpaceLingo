# Third-Party Notices

SpaceLingo app source and UI are by **yRlwAaa** and are licensed under the MIT
License; see `LICENSE`.

## llama.cpp

- License: MIT
- Runtime: official `llama.cpp b12470` Android arm64 prebuilt binaries, included under `app/src/main/jniLibs/arm64-v8a/`.
- License text: `LICENSES/llama.cpp-LICENSE.txt` and `app/src/main/assets/licenses/llama.cpp-LICENSE.txt`.

## Qwen3-ASR

- License: Apache-2.0
- Models are not included in this repository; they are downloaded by the app.
- License text: `LICENSES/Qwen3-ASR-Apache-2.0.txt` and `app/src/main/assets/licenses/Qwen3-ASR-Apache-2.0.txt`.

## HY-MT1.5

- License: Tencent Hunyuan License
- Model files are not included in this repository; they are downloaded by the app.
- License text: `LICENSES/HY-MT-LICENSE.txt` and `app/src/main/assets/licenses/HY-MT-LICENSE.txt`.

## Loli font (萝莉体 第二版)

- Included at `app/src/main/res/font/loli.ttf`.
- Obtained from the free download page of zitijia.com; its original notice says it is for personal study/exchange use.
- Commercial use or embedding in a published app may require permission from the original author/vendor.
- Original notice: `LICENSES/LoliFont-license.txt` and `app/src/main/assets/licenses/LoliFont-license.txt`.

## Android / Jetpack / Kotlin / OkHttp

These libraries are resolved from Maven at build time and retain their respective
licenses (Apache-2.0 / MIT / etc.). They are not vendored in this repository.

## Models

Qwen3-ASR and HY-MT1.5 model weights are not part of this repository. Qwen3-ASR
is pinned to the 2026-04-13 ModelScope revision `86222636…` for compatibility
with the bundled llama.cpp runtime.
