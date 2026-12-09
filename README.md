# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android app from Unplugged AI for hikers and campers. Save a trip checklist in Field Kit, find your location on a statewide Pennsylvania map, mark waypoints, and search 808 field-guide cards offline. An optional download adds place search in downtown Pittsburgh.

**Android 12 or later · Day 8 preview** · [Download the APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.8.1/posa-0.1.0-preview.8.1-debug.apk) · [Release notes and SHA-256 checksum](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.8.1)

## Live location in the Day 9 development build

Open Map in the Day 9 build and allow location access. The blue marker follows your position. When a compass reading is available, an arrow shows which way the phone is facing. Swipe to explore while the marker keeps updating. Tap **My location** to center on your position and follow again. [Build the Day 9 branch](#build-and-install)

Tracking continues when you leave Map, switch apps or turn off the screen. Tap **Stop tracking** in the Android notification to end the session. If notifications are blocked, **Stop tracking** appears in Map. POSA keeps the latest position and heading in memory. [Phone checks and test steps](benchmark/offline-map-pixel-7/day-9/README.md)

## Field Kit

Tap **Open Field Kit** from the welcome screen or Ask. Create a trip, add gear, and choose which tasks use it. The checklist, gear links, and field note are saved on the phone. Each missing item counts once across unfinished tasks, even when two tasks use the same headlamp.

On an offline Pixel 7, we installed Day 8 over Day 7. The edited task, both headlamp links, field note, and saved waypoint survived. The checklist still showed **2 unfinished tasks · 1 missing item**. We marked the headlamp **Available**, force-stopped POSA, and reopened it. The checklist then showed **2 unfinished tasks · 0 missing items**. [Day 7 sample trip](benchmark/field-kit-pixel-7/README.md) · [Repeat the Day 8 upgrade](benchmark/field-kit-pixel-7/day-8/README.md)

## Try the published Day 8 preview on Android

Install the linked preview.8.1 APK. If Android prompts you, allow the browser or file manager you opened it with to install apps. You can turn that permission off afterward.

- **Find your location.** Tap **Open Map → My location**. When Android asks, choose approximate or precise access and allow location while using the app. With precise access, one tap gives GPS up to 90 seconds to find you. The search stops when Map gets a fix or you leave Map. If Android returns no live fix, Map can show a time-stamped **Recent device fix** up to 30 seconds old. The map centers on a blue dot if the fix falls inside the open map. Outside that area, Map shows the coordinates and keeps your current view. For offline GPS, turn on Android Location, allow precise access, and try outdoors with a clear view of the sky. [Pixel 7 one-tap timing with Wi-Fi on and off](benchmark/offline-map-pixel-7/wifi-timing/README.md)
- **Find a place offline.** With Wi-Fi on, tap **Open Map → Map areas → Download area** for **Downtown Pittsburgh**. Wait for **Ready offline**. Turn on airplane mode, switch off Wi-Fi, and search for `Fort Pitt Museum`. Tap the result to see its marker. Broader searches display up to 30 places. The map and place index total 538 kB. If the transfer stops, reconnect and tap **Retry download**.
- **Save a waypoint.** On the bundled Pennsylvania map, tap **Add waypoint**. Tap a spot, or pan and choose **Use map center**. Name it and tap **Save**. Reopen Map to see the marker and its entry under **Saved waypoints**. If you saved it on the downloaded map, reopen the statewide map to refresh that list. The statewide map works on first launch without a download or location permission. Opening it uses about 271 MB of additional storage for a local copy.
- **Search the field guide.** From the welcome screen, tap **Open Ask** and search for `Where should I pitch camp tonight?`. Open **Choose and use a low-impact campsite** to read the card. To inspect a reviewed answer and its source passage, return to Ask and tap **Use emergency kit question → Answer → Show sources (1)**.

On a Pixel 7, we switched off Wi-Fi after the Pittsburgh map arrived and before the place index did. After a restart, **Retry download** kept the map and fetched the index. With connectivity and location off, the app found Fort Pitt Museum at **40.44068, −80.00966**. [Walkthrough and screenshots](benchmark/offline-map-pixel-7/day-6/README.md) · [Pittsburgh map pack and source](https://github.com/Unplugged-AI-org/POSA/releases/tag/map-pittsburgh-2026-12-06.1)

## Build and install

Use JDK 17 or 21, Python 3.9+, and the Android SDK with platform 36, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`, then clone the repository.

```sh
git clone https://github.com/Unplugged-AI-org/POSA.git
cd POSA
```

| Build | Checkout command |
| --- | --- |
| Day 9 development build with live Map tracking | `git switch 05-ask` |
| Published Day 8 preview with one-tap location | `git switch --detach v0.1.0-preview.8.1` |

Build and check the selected version.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
```

The first build fetches the Pennsylvania map and about 119 MB of Snowflake search assets. Gradle verifies their checksums before packaging them. Both debug builds use the application ID `ai.unplugged.posa.debug`. [Bundled asset versions, sizes, and checksums](release/public-sample.json)

Install your build on a test device or emulator. Android allows an in-place update when the installed APK and the replacement share a signing certificate. A local debug key normally differs from the one used for the published APK.

```sh
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

## Retrieval benchmark

The Day 9 Ask check opens the passages behind the results. On the offline Pixel 7 the reviewed emergency-kit source and campsite passage matched the pack. A question about a fictional campground returned three related cards without explaining that the requested information was missing. [Three reproducible cases, results and community task](benchmark/ask/day-09/README.md)

The benchmark compares five embedding models and keyword search on the same 808 cards. On the Pixel 7, Snowflake ranked an accepted card in the top three for **100 of 100 answerable questions**. It also returned three cards for **all five questions the guide could not answer**. The app’s warm median from tapping Search to seeing the first result was 126 ms across 104 searches in the recorded UI test. [Model comparison](benchmark/retrieval/device-results/README.md#physical-google-pixel-7) · [Pixel 7 UI timing](benchmark/offline-semantic-pixel-7.json) · [Run the benchmark](benchmark/README.md) · [Contribute a result](benchmark/CONTRIBUTING.md) · [Public dataset](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench)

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
