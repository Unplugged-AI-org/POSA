# POSA

Portable Offline Survival Assistant (POSA) is a free, open-source Android app from Unplugged AI for hikers and campers. Save a trip checklist in Field Kit, find your location, mark waypoints and search 808 field-guide cards offline. Pennsylvania comes with the app.

**[Join the Android closed test](#join-the-closed-test).** We’re looking for at least 12 U.S. testers aged 18 or older who can stay opted in on Google Play for 14 consecutive days. Android 11 support starts with Build 28.

**Contribute from source.** [Run five search tests](CONTRIBUTING.md#run-the-focused-test) without downloading the map or model. [Try two offline questions](CONTRIBUTING.md#try-the-two-questions-offline) or [report a search problem](CONTRIBUTING.md#report-a-problem).

## Join the closed test

We submitted **Build 28** (`0.1.0-preview.20`) to Google Play for closed testing on December 20, 2026. It adds [Android 11 support](benchmark/compatibility/android-11/README.md) and lets [TalkBack read the source title](benchmark/accessibility/day-19/README.md) as a separate step in Ask.

**Using Android 11?** You’ll need Build 28 or later. If Google Play still offers Build 27 (`0.1.0-preview.18`), it requires Android 12 or newer. Check your installed version in Android’s **App info** for POSA.

**Build 26 and later keep Stop tracking on the map** throughout an active session, even if you dismiss the notification or start with notifications turned off. If you're still on Build 25 and the stop control is missing, open Android’s **App info → POSA → Force stop** to end the session, then update POSA.

On your Android phone, use the **same Google account** in your browser and the Play Store. Already a group member? Start at step 2.

1. **[Join POSA Android Testers](https://groups.google.com/g/posa-android-testers/about)** to get access. Sign in, tap **Join group** and confirm. If you see **Joined on** or **Leave group**, you’re already in.
2. **[Continue to Google Play](https://play.google.com/apps/testing/ai.unplugged.posa)** and tap **Become a tester**. When Play shows **You are a tester**, tap **download it on Google Play** and install **POSA (Early Access)** by Unplugged AI.

**Already opted in? [Install or update POSA directly in the Play Store](https://play.google.com/store/apps/details?id=ai.unplugged.posa).**

**Still on the group page after joining?** Open **☰ → Conversations** and tap **Continue to Google Play** in the welcome message. If signing in took you to the Google Groups home page, reopen step 1.

**“App not available” on Play?** Check that you joined the group with the same account selected in the Play Store, then reopen the invitation in step 2.

**Already installed POSA outside Play?** Uninstalling erases that copy’s saved data. If you need to keep it, use another device or [contact us](mailto:Software@unpluggedai.io) before removing it.

## Try Ask offline

The emergency kit example comes with the app. You can skip map downloads and location access.

1. Open POSA and tap **Open Ask** if the welcome screen appears. Turn on airplane mode and switch off Wi-Fi.
2. Tap **Use emergency kit question**. The full question should wrap onto multiple lines if needed. Tap **Answer** and look for **Reviewed**.
3. Tap **Show sources (1)** below the answer. Can you read **Build A Kit**? Scroll down if needed.
4. Reconnect and [email the team](mailto:Software@unpluggedai.io) with your phone model, Android version, POSA version from App info, how you installed it and the first step that made you pause. If everything worked, tell us what you saw and whether you knew what to download before going offline.

**Using TalkBack on Build 28?** Swipe right once from **Hide sources**. You should hear “Build A Kit” before the passage. [See the Pixel 7 walkthrough](benchmark/accessibility/day-19/README.md#repeat-with-talkback).

Our Pixel 7 updated from Build 26 to [Build 27 through Play](benchmark/accessibility/day-18/README.md). The source opened offline and we returned to the question at default and maximum text sizes. [Earlier tracking checks on Build 26](benchmark/compatibility/day-17/README.md) all passed. Our account already belonged to the group. We’d like to hear how signup goes for new members. [Build from source](#build-and-install)

**Day 14 · Offline Maps.** Download any combination of the 50 U.S. states and D.C. Browse them together and search all downloads by name or distance. [Pixel 7 walkthrough](benchmark/offline-map-pixel-7/day-14/layout/README.md)

The [Day 13 signed candidate](release/day-13.md) and [Day 10 public APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.10/posa-0.1.0-preview.10-debug.apk) predate state downloads. [Day 10 notes and checksum](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10). Use Google Play for the closed test.

## Download a state map

1. While connected, tap **Open Map → Offline Maps** or **Find on map** in Ask.
2. Tap **Download your first map** or **Download another map**. Search by state name or two-letter code. Select an area, check its size and tap **Download map**. Allow about twice the listed size during installation. You can pause and use **Retry download** to continue.
3. Once the area appears under **Downloaded maps**, tap **Open Map** to see all downloads together. To center on one area, tap its name and choose **View map**. Pan across borders without switching maps.

**Find a place.** Type into the search bar. Results replace the download list as you type and include every ready area, even during another download. Tap a result for its marker and coordinates. Tap **×** to restore your downloads. The bundled Pennsylvania map needs the Pennsylvania download for statewide place search.

**Search nearby.** Keep **All distances** or choose **5, 20, 50, 100 or 500 miles**. Distances are straight-line miles from a recent location fix or the map center. To pick a center, use the menu beside the pin, choose **Set center on map**, pan and tap **Offline Maps**. You can also open a result and tap **Offline Maps** to search around it. With a center, the list shows up to 30 nearest matches. Without one, **All distances** puts exact names first.

**Manage storage.** The download list shows the total space used by installed maps and place indexes. Tap an area to see its size and version or choose **Remove download**. Removal asks for confirmation and keeps saved waypoints and other downloads.

The app includes a [versioned catalog](app/src/main/assets/maps/states.json). It fetches only the areas you select from the [POSA map library](https://unpluggedai.io/posa/data). Each state ZIP and its map files and place index are checked against SHA-256 digests. The map and place data can come from different dates.

## Try Day 12 on Android

These steps use the Day 12 features included in the signed candidate. [Build from source](#build-and-install) · [Day 12 walkthrough and screenshots](benchmark/navigation/day-12/README.md)

- **Ask about a place.** While connected, open **Map → Map areas → Download area** for **Downtown Pittsburgh** and wait for **Ready offline**. Switch to airplane mode and turn off Wi-Fi. In **Ask**, type a question and leave it unsent. Tap **Find on map**, search for **Fort Pitt Museum**, select it, then tap **Ask about this place**. Your draft now shows the museum’s name and coordinates. Tap **Return to place** to reopen its marker.
- **Return to a checklist.** From your draft, tap **Open Field Kit**, select a saved trip and tap **Attach checklist to Ask**. Open Field Kit again, visit a different trip, then press Back. **Return to checklist** opens the attached trip with its own tasks. **Remove attachment** keeps your draft. Tap **Search** or **Answer** when you are ready to submit it.

## Live location

When Map asks about location, choose **Start tracking** or **Continue without location**. You can still browse, download maps and search around the map center without tracking. To change your mind later, tap **My location**. Read the **Privacy policy** offline from the welcome screen or Ask.

After choosing **Start tracking**, allow Android location access if prompted. The blue marker follows your position. Swipe to explore, then tap **Recenter** to move the camera back to the current fix and resume following. With the phone flat, the compass arrow points along the top of the screen. With it upright, the arrow points where the rear camera faces. [Phone orientation checks](benchmark/offline-map-pixel-7/day-10/README.md) · [Day 12 compass check](benchmark/offline-map-pixel-7/day-12/README.md)

Tracking continues when you leave Map, switch apps or turn off the screen. Tap **Stop tracking** on the map or in the Android notification to end the session. Dismissing the notification leaves tracking on. On Build 26 or later, return to Map at any time to stop it. Turning off Android Location also ends tracking. Opening Map again or restoring location access leaves tracking off until you tap **My location**. POSA keeps the latest position and heading in memory during a session. [Tracking and stop controls](benchmark/offline-map-pixel-7/day-9/README.md) · [Day 17 Pixel 7 checks](benchmark/compatibility/day-17/README.md)

## Field Kit

Tap **Open Field Kit** from the welcome screen or Ask. Create a trip, add gear, and choose which tasks use it. The checklist, gear links, and field note are saved on the phone. Each missing item counts once across unfinished tasks, even when two tasks use the same headlamp.

On an offline Pixel 7, we installed Day 8 over Day 7. The edited task, both headlamp links, field note, and saved waypoint survived. The checklist still showed **2 unfinished tasks · 1 missing item**. We marked the headlamp **Available**, force-stopped POSA, and reopened it. The checklist then showed **2 unfinished tasks · 0 missing items**. [Day 7 sample trip](benchmark/field-kit-pixel-7/README.md) · [Repeat the Day 8 upgrade](benchmark/field-kit-pixel-7/day-8/README.md)

## Offline map and field guide

- **Find your location.** Turn on Android Location, tap **Open Map**, choose **Start tracking** and allow location while using the app. If you dismissed the prompt, tap **My location** to try again. If Android blocks the request, **Location help** explains how to grant access. Tap **My location** after returning from settings. A fresh position inside coverage appears as a blue marker. Outside coverage, Map shows the coordinates and keeps your current view. For offline GPS, allow precise access and try outdoors with a clear view of the sky.
- **Find a place offline.** With Wi-Fi on, [download](#download-a-state-map) **Downtown Pittsburgh**. Turn on airplane mode, switch off Wi-Fi and search for `Fort Pitt Museum`. Tap the result to see its marker. The map and place index total 538 kB.
- **Save a waypoint.** On the bundled Pennsylvania map, tap **Add waypoint**. Tap a spot, or pan and choose **Use map center**. Name it and tap **Save**. Reopen Map to see the marker and its entry under **Saved waypoints**. If you saved it on the downloaded map, reopen the statewide map to refresh that list. The statewide map works on first launch without a download or location permission. Opening it uses about 271 MB of additional storage for a local copy.
- **Search the field guide.** From the welcome screen, tap **Open Ask** and search for `Where should I pitch camp tonight?`. Open **Choose and use a low-impact campsite** to read the card. To inspect a reviewed answer and its source passage, return to Ask and tap **Use emergency kit question → Answer → Show sources (1)**.

On a Pixel 7, we switched off Wi-Fi after the Pittsburgh map arrived and before the place index did. After a restart, **Retry download** kept the map and fetched the index. With connectivity and location off, the app found Fort Pitt Museum at **40.44068, −80.00966**. [Walkthrough and screenshots](benchmark/offline-map-pixel-7/day-6/README.md) · [Pittsburgh map pack and source](https://github.com/Unplugged-AI-org/POSA/releases/tag/map-pittsburgh-2026-12-06.1)

## Build and install

Use JDK 17 or 21, Python 3.9+, and the Android SDK with platform 36, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`.

The [current source](app/build.gradle.kts) is **Build 28** (`0.1.0-preview.20`) for Android 11 or newer. Stay on `main` to [run the five focused tests](CONTRIBUTING.md#run-the-focused-test) or contribute a change.

```sh
git clone https://github.com/Unplugged-AI-org/POSA.git
cd POSA
```

To reproduce a specific build, select its revision after cloning. [Commit `1493956`](https://github.com/Unplugged-AI-org/POSA/commit/14939564f2747e12b78a50462ea1ef087feed063) is the source used for the Build 28 bundle submitted to Google Play.

| Build | Checkout command |
| --- | --- |
| Build 28 · `0.1.0-preview.20` · Android 11 support | `git switch --detach 1493956` |
| Build 27 · `0.1.0-preview.18` | `git switch --detach cc88753` |
| Build 26 · `0.1.0-preview.17` | `git switch --detach 25b17b7` |
| Build 25 · `0.1.0-preview.15` | `git switch --detach aa00d35` |
| Build 24 · `0.1.0-preview.14.3` | `git switch --detach 7800df5` |
| Day 13 signed candidate source | `git switch --detach 4b92d9c` |
| Day 12 debug walkthrough | `git switch --detach 8a0b751` |
| Day 10 preview with Ask evidence notices and Map recentering | `git switch --detach v0.1.0-preview.10` |
| Published Day 8 preview with one-tap location | `git switch --detach v0.1.0-preview.8.1` |

For the current source, start with [one focused Gradle command](CONTRIBUTING.md#run-the-focused-test). To try Ask on a phone or emulator, build and check a debug APK from your chosen revision. For a signed bundle, see [Release signing](#release-signing).

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s scripts
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
```

The first APK build or lint run prepares the 271 MB Pennsylvania map and about 119 MB of Snowflake search assets. Gradle verifies their checksums before packaging them. Debug builds use the application ID `ai.unplugged.posa.debug`. [Bundled asset versions, sizes, and checksums](release/public-sample.json)

Install your build on a test device or emulator. If you use the published Day 10 APK directly on your phone, Android may ask you to allow installation from the browser or file manager that opened it. You can turn that permission off afterward. Android allows an in-place update when the installed APK and the replacement share a signing certificate. A local debug key normally differs from the one used for the published APK.

```sh
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

## Retrieval benchmark

On the offline Pixel 7, the Day 12 build ranked an accepted card first for **97 of 100** answerable questions and in the top three for **all 100**. The insufficient-evidence notice appeared on **all five** unsupported questions and on none of the 100 answerable ones. Across 104 warm searches, the first result appeared in **124 ms** at the median and **139 ms** at the 95th percentile. These are results on the questions used to tune and check this build. [Day 12 Ask results](benchmark/ask/day-12/README.md) · [Pixel 7 timings](benchmark/ask/day-12/pixel-7-full-suite.json)

For the sleeping-bag storage question, **Store a sleeping bag** ranked third and opened the expected passage. For the tent-zipper replacement question, Ask showed the evidence notice above three related cards. [Exact questions and on-screen results](benchmark/ask/day-12/pixel-7-follow-ups.json)

The benchmark compares five embedding models and keyword search across the same 808 cards. [Compare models](benchmark/retrieval/device-results/README.md#physical-google-pixel-7) · [Run the benchmark](benchmark/README.md) · [Contribute a model or benchmark result](benchmark/CONTRIBUTING.md) · [Public dataset](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench)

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

POSA code is licensed under Apache 2.0. The bundled map, downloadable maps and place indexes use data © OpenStreetMap contributors under ODbL 1.0. The Mapsforge renderer uses LGPL v3 with upstream linking exceptions. [License](LICENSE) · [Project notice](NOTICE) · [Third-party notices](app/src/main/assets/notices) · [State map release](https://github.com/Unplugged-AI/posa-data/releases/tag/v2026.08.07.1) · [Pittsburgh data and redistribution terms](tools/map-packs/pittsburgh/README.md#source-and-redistribution)
