# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android field companion from Unplugged AI. We’re building it for hikers and campers who want to carry guidance, maps, checklists, and field notes into places where cell coverage drops.

## Day 5 · Offline Pennsylvania map

The Pennsylvania map now opens in downtown Pittsburgh. On a fresh Pixel 7 install with Wi-Fi, mobile data, and location services off, we could see Point State Park between the Allegheny and Monongahela rivers. After a pan and a zoom, Station Square Trail was readable. [Pixel 7 walkthrough and screenshots](https://github.com/Unplugged-AI-org/POSA/blob/67a33cb5e25e13ec373685c6a8f504a9098a9fbc/benchmark/offline-map-pixel-7/pittsburgh/README.md)

[Download the Android preview and SHA-256 checksum](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.5) · [Browse the tested source](https://github.com/Unplugged-AI-org/POSA/tree/v0.1.0-preview.5)

### Try it on Android

Alongside the statewide map, Ask searches 808 General Survival Skills cards by meaning in airplane mode. Snowflake Arctic Embed M v1.5 ranks the three most closely related cards for each question. Even a question outside the guide’s coverage can return cards. The emergency-kit example includes a reviewed answer and its source passage.

1. Open the [Day 5 preview APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.5/posa-0.1.0-preview.5-debug.apk) on a phone running Android 12 or later and tap **Install**. If Android asks, allow the app you opened the file with to install it. You can turn this permission off afterward.
2. Enable airplane mode and switch off Wi-Fi. Launch POSA and tap **Open Map**. The map opens in downtown Pittsburgh, near Point State Park. Drag to pan and zoom in to read street and river names. Map works with location permission denied.
3. Go back, tap **Open Ask**, enter `Where should I pitch camp tonight?`, and tap **Search**. Under **Top 3 related cards**, open **Choose and use a low-impact campsite**. **Back to results** returns to the list.
4. For the reviewed example, tap **Use emergency kit question**, **Answer**, and **Show sources (1)** to read **Build A Kit**.

The APK includes the map and search data. On first opening Map, POSA makes a 271 MB copy in its private cache so Mapsforge can read tiles from disk. POSA requests neither internet nor location permission. Map data © OpenStreetMap contributors, licensed under the Open Database License. [Map attribution](https://www.openstreetmap.org/copyright)

## Why we’re building POSA

- **Why offline?** A guide you downloaded before a trip should still open when the trail loses coverage. That includes the passage behind an answer.
- **Why Android first?** We have a Pixel 7 we can take offline. Starting with one phone lets us document exactly what we installed, which connections we turned off, and what appeared on screen.
- **Why start with one sourced answer?** If POSA suggests what to pack, you should be able to read where that guidance came from and judge it for yourself. One question with a known source gives everyone the same first test.
- **Why build in public?** We want anyone to be able to build the same app, repeat the check on their phone, and point us to a passage that needs correcting.

## Compare card retrieval models

POSA’s public retrieval benchmark pairs the 808 preview cards with 100 labeled questions and five additional queries that the collection cannot answer. On a physical Pixel 7, Snowflake placed an accepted card in the first three results on all 100 answerable questions. Granite had the fastest warm median at 9.38 ms. Reproduce a baseline, try a different model, or post a run from your device. [Hugging Face dataset](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench) · [Pixel 7 results](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/retrieval/device-results/README.md#physical-google-pixel-7) · [Contributor guide](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/CONTRIBUTING.md) · [Device testing](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/DEVICE_TESTING.md)

## Build and install

For the same Pittsburgh preview tested on the Pixel 7, start from the release tag in a fresh directory.

```sh
git clone --branch v0.1.0-preview.5 --depth 1 https://github.com/Unplugged-AI-org/POSA.git POSA-preview.5
cd POSA-preview.5
```

Use JDK 17 or 21, Python 3.9 or later, and the Android SDK with platform 36, Build Tools 35.0.0 and Platform Tools. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK. On the first build, Gradle downloads its build dependencies and prepares Snowflake’s pinned INT8 ONNX model, tokenizer, and the published POSA card index. These search assets total about 119 MB. Gradle also fetches the pinned Pennsylvania map (270,846,851 bytes, September 25, 2026). The build verifies the SHA-256 checksums and packages the map, the Mapsforge renderer, the search assets, and ONNX Runtime in the APK. Both features work offline on first launch.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/platform-tools/adb" -d install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is `ai.unplugged.posa.debug`, version `0.1.0-preview.5-debug` (11), targeting Android API 36. The [asset manifest](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/release/public-sample.json) identifies the collection, card count, attribution, sizes, and SHA-256 checksums. The `PennsylvaniaMapTest` unit test reads named features around Ohiopyle, Pittsburgh, Harrisburg, Erie, and Philadelphia from the bundled map. For the focused search test, run `./gradlew :app:testDebugUnitTest --tests '*FieldGuideTest'`.

## Verification

Map opened from both the welcome screen and Ask on the Pixel 7. The test record includes the installed APK checksum, the map version, and the observed network and location settings. [Pittsburgh device record](https://github.com/Unplugged-AI-org/POSA/blob/67a33cb5e25e13ec373685c6a8f504a9098a9fbc/benchmark/offline-map-pixel-7/pittsburgh/result.json) · [Earlier Ohiopyle walkthrough](https://github.com/Unplugged-AI-org/POSA/blob/67a33cb5e25e13ec373685c6a8f504a9098a9fbc/benchmark/offline-map-pixel-7/README.md)

Ask reproduced all 105 of Snowflake’s ordered result lists in airplane mode on a physical Pixel 7 and an Android emulator. An accepted card ranked first on 97/100 answerable questions and in the top three on 100/100. The five unsupported questions also returned three related cards.

| Device | First search, including model setup | Warm median | Warm p95 |
| --- | ---: | ---: | ---: |
| [Pixel 7, Android 17](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/offline-semantic-pixel-7.json) | 679 ms | 126 ms | 140 ms |
| [ARM64 emulator, Android 12](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/offline-semantic.json) | 891 ms | 160 ms | 229 ms |

Each timing runs from tapping Search to the first accessibility-visible result title. Warm figures cover the 104 searches after the first. In a separate Pixel walkthrough, “Where should I pitch camp tonight?” ranked **Choose and use a low-impact campsite** first, and the full card opened offline. [Repeat the semantic UI check](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/android/UI.md#verify-semantic-top-three-search-in-the-installed-app)

The [Day 2 walkthrough](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/offline-keyword.json) covers shelter search, opening a result, a query with no match, and the reviewed emergency-kit passage. The [Day 1 record](https://github.com/Unplugged-AI-org/POSA/blob/v0.1.0-preview.5/benchmark/offline-source.json) documents the earlier staged build on a physical Pixel 7 running Android 17. Its emergency-kit passage opened in 4.62 seconds.

Release signing is pending. The release bundle uses `ai.unplugged.posa`, version `0.1.0-preview.5` (11). In the release environment, set `POSA_RELEASE_STORE_FILE`, `POSA_RELEASE_STORE_PASSWORD`, `POSA_RELEASE_KEY_ALIAS` and `POSA_RELEASE_KEY_PASSWORD` for the designated upload key.

```sh
./gradlew :app:bundleRelease
bundle=app/build/outputs/bundle/release/app-release.aab
python3 scripts/verify_sample.py "$bundle"
jarsigner -verify "$bundle"
keytool -printcert -jarfile "$bundle"
```

Confirm that `jarsigner` reports a verified JAR and that the certificate SHA-256 matches the designated upload certificate. Record the bundle checksum separately from the APK checksum.

POSA code is licensed under Apache 2.0. The Pennsylvania map uses ODbL 1.0, and the Mapsforge renderer uses LGPL v3 with the upstream linking exceptions. [POSA license](LICENSE) · [Project notice](NOTICE) · [Map and renderer notices](https://github.com/Unplugged-AI-org/POSA/tree/v0.1.0-preview.5/app/src/main/assets/notices)
