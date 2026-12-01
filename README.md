# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android field companion from Unplugged AI. We’re building it for hikers and campers who want to carry guidance, maps, checklists, and field notes into places where cell coverage drops.

## Why we’re building POSA

- **Why offline?** A guide you downloaded before a trip should still open when the trail loses coverage. That includes the passage behind an answer.
- **Why Android first?** We have a Pixel 7 we can take offline. Starting with one phone lets us document exactly what we installed, which connections we turned off, and what appeared on screen.
- **Why start with one sourced answer?** If POSA suggests what to pack, you should be able to read where that guidance came from and judge it for yourself. One question with a known source gives everyone the same first test.
- **Why build in public?** We want anyone to be able to build the same app, repeat the check on their phone, and point us to a passage that needs correcting.

## Build and install

Use JDK 17 or 21, Python 3.9 or later, and the Android SDK with platform 36, Build Tools 35.0.0 and Platform Tools. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK. The Gradle wrapper downloads Gradle 8.14.3 and the build plugins on the first build.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/platform-tools/adb" -d install app/build/outputs/apk/debug/app-debug.apk
```

Use an Android 12 (API 31) or newer phone with USB debugging enabled and a fresh installation for the walkthrough. The debug app is `ai.unplugged.posa.debug`, version `0.1.0-preview.1-debug` (7), targeting API 36. The emergency-kit card and its cited passage ship inside the APK. The app requests no network permission. The [sample manifest](release/public-sample.json) gives the version, size, attribution and SHA-256 of each bundled asset.

## Try Ask offline

1. Launch POSA, tap **Open Ask**, and turn on airplane mode. Check that Wi-Fi and mobile data are both off.
2. Enter “What basic items belong in an emergency supply kit?” or tap **Use emergency kit question**. Tap **Answer**. Look for **Reviewed**.
3. Tap **Show sources (1)**. Read **Build A Kit** and the passage beginning “To assemble your kit store items in airtight plastic bags”.
4. Replace the question with “Where can I refill my water bottle on this trail?” and tap **Answer**. POSA should say there is no matching reviewed answer and no additional source corpus on this installation.

## Verification

On December 1, 2026, the staged build **passed on a Pixel 7 running Android 17**. With airplane mode on, Wi-Fi and mobile data off, and no active network, the phone showed **Reviewed** and opened **Build A Kit**. The passage was visible 4.62 seconds after tapping **Answer**, including the source tap and USB automation overhead. The water-refill question produced the expected fallback. The APK installed on the phone matched the build checksum.

The tested APK was built from a clean export of the staged source. A public source commit, an installable download and a repeat run from that commit are pending. The [benchmark record](benchmark/offline-source.json) contains the exact source tree, APK checksum, test results and timing method.

Release signing is pending. The release bundle uses `ai.unplugged.posa`, version `0.1.0-preview.1` (7). In the release environment, set `POSA_RELEASE_STORE_FILE`, `POSA_RELEASE_STORE_PASSWORD`, `POSA_RELEASE_KEY_ALIAS` and `POSA_RELEASE_KEY_PASSWORD` for the designated upload key.

```sh
./gradlew :app:bundleRelease
bundle=app/build/outputs/bundle/release/app-release.aab
python3 scripts/verify_sample.py "$bundle"
jarsigner -verify "$bundle"
keytool -printcert -jarfile "$bundle"
```

Confirm that `jarsigner` reports a verified JAR and that the certificate SHA-256 matches the designated upload certificate. Record the bundle checksum separately from the APK checksum.

Licensed under Apache 2.0. See `LICENSE` and `NOTICE`.
