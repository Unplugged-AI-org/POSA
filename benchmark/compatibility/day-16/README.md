# Day 16 · Which Android devices can use POSA offline?

**December 16, 2026 · Build 25** · [Repeat the walkthrough](#repeat-the-walkthrough) · [Run the benchmark](#run-on-a-disposable-emulator)

Both emulators opened all 879 characters of **Build A Kit** offline, rendered downtown Pittsburgh and kept a shared headlamp linked to two tasks after a restart. The physical phone checks below remain separate.

**December 17 follow-up.** See the [Pixel 7 results and Build 26 tracking fix](../day-17/README.md) for the physical walkthrough and update checks. This page preserves the December 16 baseline.

## Compatibility matrix

| Device and Android version | Delivery | Open the source | Render and zoom the map | Reopen the saved checklist |
| --- | --- | --- | --- | --- |
| [Small phone · Android 12, API 31](android-12/run.json) · emulator | Fresh debug APK | [Pass](android-12/first-source.png) | [Pass](android-12/map-zoom.png) | [Pass](android-12/fieldkit-reopened.png) |
| [Tablet · Android 15, API 35](tablet-15/run.json) · emulator | Fresh debug APK | [Pass](tablet-15/first-source.png) | [Pass](tablet-15/map-zoom.png) | [Pass](tablet-15/fieldkit-reopened.png) |
| [Pixel 7 · Android 17, API 37](../../first-use/day-15/README.md#google-play-and-independent-first-use) · physical, Dec 15 | Play update from 24 | Passed twice | Unrun on 25 | Unrun on 25 |
| Physical arm64 phone near Android 12 | Awaiting device | Unrun | Unrun | Unrun |
| Another physical Android brand | Awaiting device | Unrun | Unrun | Unrun |

**Help fill a gap.** Follow the [offline Ask walkthrough](../../../README.md#try-ask-offline) on your phone. Report the model, Android version, POSA version, installation channel and whether **Build A Kit** opened. If it did not, include the first step that failed. Leave out account, trip and location details.

## Emulator evidence

Both profiles used `ai.unplugged.posa.debug` version `0.1.0-preview.15-debug` (25) installed with ADB, Android Emulator 36.6.11 and the bundled [public sample](../../../release/public-sample.json) version `2026-12-14.1`. Both reported the generic model `sdk_gphone64_arm64`. The devices had no downloaded areas, no location access and a font scale of 1.0. At each network check Android reported airplane mode on, Wi-Fi off and no default network.

| Observation | Small phone | Tablet |
| --- | --- | --- |
| Display | 720 × 1280 portrait, 320 dpi | 1280 × 800 landscape, 160 dpi |
| System image | API 31 revision 11 | API 35 revision 9 |
| Free storage before first launch | 5,014 MiB | 4,707 MiB |
| Cold launch to Welcome | 1,128 ms | 19,666 ms |
| Two cold launches to Ask | 1,625 ms, 738 ms | 3,950 ms, 2,809 ms |
| [Emergency kit question](../../offline-source.json) | [Two lines](android-12/first-example.png) | [One line](tablet-15/first-example.png) |
| [Ready.gov excerpt](../../../app/src/main/assets/cards/basic-supplies.xml) | [879/879 twice](android-12/first-source.png) · [Last item](android-12/first-end.png) | [879/879 twice, including the last item](tablet-15/first-source.png) |
| Map scale after one zoom | [200 m](android-12/map-open.png) → [100 m](android-12/map-zoom.png) | [200 m](tablet-15/map-open.png) → [100 m](tablet-15/map-zoom.png) |
| Reopened trip | [Two tasks, one missing item](android-12/fieldkit-reopened.png) | [Two tasks, one missing item](tablet-15/fieldkit-reopened.png) |

The question and source screenshots matched pixel for pixel on both launches within each profile. The checklist likewise matched before and after restarting. Each profile recorded 24 button and checkbox taps. All recorded bounds measured at least 48 dp on each side at the tested font size.

Launch times are Android's `am start -W` TotalTime values. The initial activity shows Welcome. The next two launches follow a force-stop and show Ask. These are host-dependent startup observations. Measure user-facing response time on a physical phone.

**Tablet startup needs a second device.** Android logged slow process starts around the 19,666 ms first launch. After the full walkthrough we reinstalled the identical verified APK on the same running tablet emulator. [Welcome appeared in 901 ms](tablet-15/launch-replay.json). The delay did not recur in this launch-only check. The cause is unresolved. Recheck on a physical tablet before drawing a performance conclusion.

On December 17 the [tablet startup investigation](../day-17/tablet-startup.md) compared ten more launches across Builds 25 and 26. We also repeated the [offline walkthrough on Build 26](../day-17/README.md#build-26-emulator-checks).

## Repeat the walkthrough

1. Install the app on a fresh test profile. Before the first launch turn on airplane mode, switch off Wi-Fi and mobile data, and check that Android has no default network. Leave location permissions off throughout. Open **Ask** from the welcome screen.
2. Tap **Use emergency kit question**. Check that the entire question fits. Tap **Answer → Show sources (1)** and look for **Reviewed** and **Build A Kit**. Scroll to the last item about a cell phone and backup battery and the Ready.gov credit. Force-stop POSA, reopen offline and repeat from Ask.
3. Cold-start into Ask again. Tap **Open Map → Continue without location**. Verify streets and the scale on the bundled Pennsylvania map, then zoom in once. Look for finer street detail and a smaller distance on the scale. Return to Ask.
4. In **Open Field Kit → New trip**, save **Pittsburgh overnight**. Add a **Headlamp** and mark it missing. Add **Read trail signs at dusk** and **Set up camp**, linking the same headlamp to each. Leave both unfinished. Check for two **Uses Headlamp** labels and **2 unfinished tasks · 1 missing item**. Force-stop, reopen Field Kit and confirm the same trip, counts and links.

## Run on a disposable emulator

Use the [Android build environment](../../../README.md#build-and-install) with Python 3.9+ and `adb` on PATH. The runner checks for Build 25 by default. Run the build commands below in a separate checkout of [`b4b59c7`](https://github.com/Unplugged-AI-org/POSA/commit/b4b59c72159ea6a622db3537ad731ae7813bcec3), then run the benchmark from this checkout with `--build-root` pointing at the Build 25 checkout. The original build used JDK 21 and the verified local asset cache. All 57 JVM tests passed. The [packaging check](../../../scripts/verify_sample.py) verified 20 app assets and 155 theme files.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
python3 scripts/verify_sample.py app/build/outputs/apk/debug/app-debug.apk
build25="$PWD"
```

Create an empty, English-language Android Virtual Device for each row using the Google APIs arm64-v8a image, 2 GiB RAM, four cores and the default font size. Use an AVD name beginning with `POSA_Day16_`. Start one profile at a time. Wait for the launcher and use its serial from `adb devices`. The following example uses a disposable emulator on port 5554.

```sh
serial=emulator-5554
adb -s "$serial" emu avd name
adb -s "$serial" install "$build25/app/build/outputs/apk/debug/app-debug.apk"
adb -s "$serial" install "$build25/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
adb -s "$serial" shell 'cmd connectivity airplane-mode enable; svc wifi disable; svc data disable'
adb -s "$serial" shell 'dumpsys connectivity | grep "Active default network:"'
```

Once the default network reads `none`, leave POSA unopened. In the same shell, return to the checkout containing this runner and run the check from the repository root. Use a new output directory for each attempt.

```sh
python3 benchmark/compatibility/day-16/benchmark.py "$serial" /tmp/posa-day16-phone --build-root "$build25"
```

For Build 26, use the same steps with [`25b17b7`](https://github.com/Unplugged-AI-org/POSA/commit/25b17b7380bd8abe96b1a2125a4b99c5d99013f9) as your build checkout and `build26` as the variable in the build and install commands. Install both APKs on a new emulator. Return to the checkout containing this updated runner, since the older revision only accepts Build 25. The runner checks both the version and the installed APK hashes.

```sh
python3 benchmark/compatibility/day-16/benchmark.py "$serial" /tmp/posa-build26-phone --build 26 --build-root "$build26"
```

The [runner](benchmark.py) verifies both installed APK hashes against the local build, compares the source text with the [bundled excerpt](../../../app/src/main/assets/cards/basic-supplies.xml), checks both gear links after restart and runs [FirstUseTest](../../../app/src/androidTest/java/ai/unplugged/posa/FirstUseTest.kt) for clipping and horizontal scrolling. It writes `run.json` and screenshots. Inspect `map-open.png` and `map-zoom.png` for actual tile rendering and scale change. Review the question, final passage lines, checklist and tapped controls at the recorded font scale. Close the disposable emulator afterward.
