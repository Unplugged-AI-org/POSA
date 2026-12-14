# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android app from Unplugged AI for hikers and campers. Save a trip checklist in Field Kit, find your location on a statewide Pennsylvania map, mark waypoints, and search 808 field-guide cards offline. An optional download adds place search in downtown Pittsburgh.

**Day 13 · Signed Android release candidate.** We installed `0.1.0-preview.12` (20) locally on a Pixel 7. In airplane mode with Wi-Fi off, we opened the full **Build A Kit** source and returned from Ask to the selected place and checklist. Google Play closed testing is on hold while we complete developer registration. [Release record](release/day-13.md) · [Review the tester instructions](release/day-13.md#closed-test-instructions)

For a ready-to-install APK, the latest GitHub release is Day 10. [Download the Day 10 APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.10/posa-0.1.0-preview.10-debug.apk) · [Day 10 release notes and checksum](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10)

## Try Day 12 on Android

These steps use the Day 12 features included in the signed candidate. [Build from source](#build-and-install) · [Day 12 walkthrough and screenshots](benchmark/navigation/day-12/README.md)

- **Ask about a place.** While connected, open **Map → Map areas → Download area** for **Downtown Pittsburgh** and wait for **Ready offline**. Switch to airplane mode and turn off Wi-Fi. In **Ask**, type a question and leave it unsent. Tap **Find on map**, search for **Fort Pitt Museum**, select it, then tap **Ask about this place**. Your draft now shows the museum’s name and coordinates. Tap **Return to place** to reopen its marker.
- **Return to a checklist.** From your draft, tap **Open Field Kit**, select a saved trip and tap **Attach checklist to Ask**. Open Field Kit again, visit a different trip, then press Back. **Return to checklist** opens the attached trip with its own tasks. **Remove attachment** keeps your draft. Tap **Search** or **Answer** when you are ready to submit it.

## Live location

Open Map and allow location access. The blue marker follows your position. Swipe to explore, then tap **Recenter** to move the camera back to the current fix and resume following. With the phone flat, the compass arrow points along the top of the screen. With it upright, the arrow points where the rear camera faces. On the Day 12 Pixel test, the arrow disappeared when the heading expired and the blue marker stayed visible as GPS updates continued. [Phone orientation checks](benchmark/offline-map-pixel-7/day-10/README.md) · [Day 12 compass check](benchmark/offline-map-pixel-7/day-12/README.md)

Tracking continues when you leave Map, switch apps or turn off the screen. Tap **Stop tracking** in the Android notification to end the session. If notifications are blocked, **Stop tracking** appears in Map. POSA keeps the latest position and heading in memory. [Tracking and stop controls](benchmark/offline-map-pixel-7/day-9/README.md)

## Field Kit

Tap **Open Field Kit** from the welcome screen or Ask. Create a trip, add gear, and choose which tasks use it. The checklist, gear links, and field note are saved on the phone. Each missing item counts once across unfinished tasks, even when two tasks use the same headlamp.

On an offline Pixel 7, we installed Day 8 over Day 7. The edited task, both headlamp links, field note, and saved waypoint survived. The checklist still showed **2 unfinished tasks · 1 missing item**. We marked the headlamp **Available**, force-stopped POSA, and reopened it. The checklist then showed **2 unfinished tasks · 0 missing items**. [Day 7 sample trip](benchmark/field-kit-pixel-7/README.md) · [Repeat the Day 8 upgrade](benchmark/field-kit-pixel-7/day-8/README.md)

## Offline map and field guide

- **Find your location.** Turn on Android Location, tap **Open Map**, and allow location while using the app. A fresh position inside the open map appears as a blue marker. Outside coverage, Map shows the coordinates and keeps your current view. After stopping tracking, tap **My location** to start a new session. For offline GPS, allow precise access and try outdoors with a clear view of the sky.
- **Find a place offline.** With Wi-Fi on, tap **Open Map → Map areas → Download area** for **Downtown Pittsburgh**. Wait for **Ready offline**. Turn on airplane mode, switch off Wi-Fi, and search for `Fort Pitt Museum`. Tap the result to see its marker. Broader searches display up to 30 places. The map and place index total 538 kB. If the transfer stops, reconnect and tap **Retry download**.
- **Save a waypoint.** On the bundled Pennsylvania map, tap **Add waypoint**. Tap a spot, or pan and choose **Use map center**. Name it and tap **Save**. Reopen Map to see the marker and its entry under **Saved waypoints**. If you saved it on the downloaded map, reopen the statewide map to refresh that list. The statewide map works on first launch without a download or location permission. Opening it uses about 271 MB of additional storage for a local copy.
- **Search the field guide.** From the welcome screen, tap **Open Ask** and search for `Where should I pitch camp tonight?`. Open **Choose and use a low-impact campsite** to read the card. To inspect a reviewed answer and its source passage, return to Ask and tap **Use emergency kit question → Answer → Show sources (1)**.

On a Pixel 7, we switched off Wi-Fi after the Pittsburgh map arrived and before the place index did. After a restart, **Retry download** kept the map and fetched the index. With connectivity and location off, the app found Fort Pitt Museum at **40.44068, −80.00966**. [Walkthrough and screenshots](benchmark/offline-map-pixel-7/day-6/README.md) · [Pittsburgh map pack and source](https://github.com/Unplugged-AI-org/POSA/releases/tag/map-pittsburgh-2026-12-06.1)

## Build and install

Use JDK 17 or 21, Python 3.9+, and the Android SDK with platform 36, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`.

Clone the repository and select the source revision you want to build.

```sh
git clone https://github.com/Unplugged-AI-org/POSA.git
cd POSA
```

| Build | Checkout command |
| --- | --- |
| Day 13 signed candidate source | `git switch --detach 4b92d9c` |
| Day 12 debug walkthrough | `git switch --detach 8a0b751` |
| Day 10 preview with Ask evidence notices and Map recentering | `git switch --detach v0.1.0-preview.10` |
| Published Day 8 preview with one-tap location | `git switch --detach v0.1.0-preview.8.1` |

Build and check a debug APK from that source. For a signed bundle, see [Release signing](#release-signing).

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
```

The first build fetches the Pennsylvania map and about 119 MB of Snowflake search assets. Gradle verifies their checksums before packaging them. Debug builds use the application ID `ai.unplugged.posa.debug`. [Bundled asset versions, sizes, and checksums](release/public-sample.json)

Install your build on a test device or emulator. If you use the published Day 10 APK directly on your phone, Android may ask you to allow installation from the browser or file manager that opened it. You can turn that permission off afterward. Android allows an in-place update when the installed APK and the replacement share a signing certificate. A local debug key normally differs from the one used for the published APK.

```sh
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

## Retrieval benchmark

On the offline Pixel 7, the Day 12 build ranked an accepted card first for **97 of 100** answerable questions and in the top three for **all 100**. The insufficient-evidence notice appeared on **all five** unsupported questions and on none of the 100 answerable ones. Across 104 warm searches, the first result appeared in **124 ms** at the median and **139 ms** at the 95th percentile. These are results on the questions used to tune and check this build. [Day 12 Ask results](benchmark/ask/day-12/README.md) · [Pixel 7 timings](benchmark/ask/day-12/pixel-7-full-suite.json)

For the sleeping-bag storage question, **Store a sleeping bag** ranked third and opened the expected passage. For the tent-zipper replacement question, Ask showed the evidence notice above three related cards. [Exact questions and on-screen results](benchmark/ask/day-12/pixel-7-follow-ups.json)

The benchmark compares five embedding models and keyword search across the same 808 cards. [Compare models](benchmark/retrieval/device-results/README.md#physical-google-pixel-7) · [Run the benchmark](benchmark/README.md) · [Contribute a result](benchmark/CONTRIBUTING.md) · [Public dataset](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench)

## Release signing

For a release bundle, set `POSA_RELEASE_STORE_FILE`, `POSA_RELEASE_STORE_PASSWORD`, `POSA_RELEASE_KEY_ALIAS`, and `POSA_RELEASE_KEY_PASSWORD` for the designated upload key. The release application ID is `ai.unplugged.posa`.

```sh
./gradlew :app:bundleRelease
bundle=app/build/outputs/bundle/release/app-release.aab
python3 scripts/verify_sample.py "$bundle"
jarsigner -verify "$bundle"
keytool -printcert -jarfile "$bundle"
```

Check the reported SHA-256 certificate fingerprint against the upload certificate and record the bundle checksum separately.

## Licenses

POSA code is licensed under Apache 2.0. The Pennsylvania map, Pittsburgh map, and place index use data © OpenStreetMap contributors under ODbL 1.0. The Mapsforge renderer uses LGPL v3 with upstream linking exceptions. [License](LICENSE) · [Project notice](NOTICE) · [Third-party notices](app/src/main/assets/notices) · [Pittsburgh data and redistribution terms](tools/map-packs/pittsburgh/README.md#source-and-redistribution)
