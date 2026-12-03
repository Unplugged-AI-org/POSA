# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android field companion from Unplugged AI. We’re building it for hikers and campers who want to carry guidance, maps, checklists, and field notes into places where cell coverage drops.

## Try the Android preview

The preview includes 808 of the 817 General Survival Skills cards. You can search them by keyword in airplane mode. The emergency-kit example includes a reviewed answer and its source passage.

1. Open the preview APK on a phone running Android 12 or later and tap **Install**. If Android asks, allow the app you opened the file with to install it. You can turn this permission off afterward.
2. Launch POSA, tap **Open Ask**, and turn on airplane mode with Wi-Fi off.
3. Type `shelter` and tap **Search**. Scroll through all matches and tap a result to read the full card. **Back to results** returns to your place in the list.
4. For the reviewed example, tap **Use emergency kit question**, **Answer**, and **Show sources (1)** to read **Build A Kit**.

The app requests no network permission. The APK includes everything needed for this walkthrough.

## Why we’re building POSA

- **Why offline?** A guide you downloaded before a trip should still open when the trail loses coverage. That includes the passage behind an answer.
- **Why Android first?** We have a Pixel 7 we can take offline. Starting with one phone lets us document exactly what we installed, which connections we turned off, and what appeared on screen.
- **Why start with one sourced answer?** If POSA suggests what to pack, you should be able to read where that guidance came from and judge it for yourself. One question with a known source gives everyone the same first test.
- **Why build in public?** We want anyone to be able to build the same app, repeat the check on their phone, and point us to a passage that needs correcting.

## Compare card retrieval models

POSA’s public retrieval benchmark pairs the 808 preview cards with 100 labeled questions and five additional queries that the collection cannot answer. On a physical Pixel 7, Snowflake placed an accepted card in the first three results on all 100 answerable questions. Granite had the fastest warm median at 9.38 ms. Reproduce a baseline, try a different model, or post a run from your device. [Hugging Face dataset](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench) · [Pixel 7 results](benchmark/retrieval/device-results/README.md#physical-google-pixel-7) · [Contributor guide](benchmark/CONTRIBUTING.md) · [Device testing](benchmark/DEVICE_TESTING.md)

## Build and install

Use JDK 17 or 21, Python 3.9 or later, and the Android SDK with platform 36, Build Tools 35.0.0 and Platform Tools. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK. The Gradle wrapper downloads Gradle 8.14.3 and the build plugins on the first build.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/platform-tools/adb" -d install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is `ai.unplugged.posa.debug`, version `0.1.0-preview.2-debug` (8), targeting Android API 36. The [asset manifest](release/public-sample.json) identifies the collection, card count, attribution, sizes, and SHA-256 checksums. For the focused search test, run `./gradlew :app:testDebugUnitTest --tests '*FieldGuideTest'`.

## Verification

The [Day 2 walkthrough](benchmark/offline-keyword.json) covers shelter search, opening a result, a query with no match, and the reviewed emergency-kit passage. The [Day 1 record](benchmark/offline-source.json) documents the earlier staged build on a physical Pixel 7 running Android 17. Its emergency-kit passage opened in 4.62 seconds.

Release signing is pending. The release bundle uses `ai.unplugged.posa`, version `0.1.0-preview.2` (8). In the release environment, set `POSA_RELEASE_STORE_FILE`, `POSA_RELEASE_STORE_PASSWORD`, `POSA_RELEASE_KEY_ALIAS` and `POSA_RELEASE_KEY_PASSWORD` for the designated upload key.

```sh
./gradlew :app:bundleRelease
bundle=app/build/outputs/bundle/release/app-release.aab
python3 scripts/verify_sample.py "$bundle"
jarsigner -verify "$bundle"
keytool -printcert -jarfile "$bundle"
```

Confirm that `jarsigner` reports a verified JAR and that the certificate SHA-256 matches the designated upload certificate. Record the bundle checksum separately from the APK checksum.

Licensed under Apache 2.0. See `LICENSE` and `NOTICE`.
