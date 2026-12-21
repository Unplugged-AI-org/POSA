# Build 28 on Android 11

The [tested Build 28 revision](https://github.com/Unplugged-AI-org/POSA/commit/f140a3abaa2a0ab23af2e33b2cc9c7ece302ca41) supports Android 11 (API 30) and keeps target SDK 36. The [Google Play submission](https://github.com/Unplugged-AI-org/POSA/commit/14939564f2747e12b78a50462ea1ef087feed063) uses the same app code. These results cover local debug APKs on arm64 emulators. We haven’t verified installation through Play or GPS reception on a physical Android 11 phone.

## Offline checks on December 20, 2026

Airplane mode was on, Wi-Fi was off and Android reported no default network. [Recorded results and SHA-256 hashes](results.json)

| Device and build | What passed |
| --- | --- |
| Android 11, 720 × 1560, regular debug | With location denied, the emergency kit question opened the same 879-character source passage twice. The Pennsylvania map rendered at two zoom levels. Field Kit kept the trip, missing headlamp and both links after restart. |
| Android 11, regular debug | Both [Ask examples](../../../CONTRIBUTING.md#try-the-two-questions-offline) matched the expected titles, notice state and full opened card. The app passed the source, first-use, Field Kit input and tracking tests. |
| Android 12, 720 × 1280, regular debug | The same four instrumented tests passed with the Android 12 location request and notification APIs. |

With location allowed, Map received a fresh simulated fix and displayed **Recenter**. **Stop tracking** cleared the fix and stayed off after reopening Map. Android reported no remaining service or location requests for the app. These checks cover how the app handles a fix. Real GPS reception and battery use depend on hardware and conditions.

## Repeat the Android 11 tracking check

Use a fresh disposable API 30 emulator with notifications enabled. Replace the example serial with that emulator’s serial. This test grants location access and temporarily replaces the GPS provider on the emulator. The API 30 image we tested gave console fixes a timestamp far ahead of device uptime. The test provider uses elapsed time since boot and the test checks that exact fix. The app still rejects future and stale timestamps.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
(
  set -eu
  serial=emulator-5554
  device() { "$ANDROID_HOME/platform-tools/adb" -s "$serial" "$@"; }
  test "$(device shell getprop ro.build.version.sdk)" = 30
  test "$(device shell getprop ro.kernel.qemu)" = 1
  pkg=ai.unplugged.posa.debug
  device install -r app/build/outputs/apk/debug/app-debug.apk
  device install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  device shell cmd location set-location-enabled true
  device shell pm grant "$pkg" android.permission.ACCESS_COARSE_LOCATION
  device shell pm grant "$pkg" android.permission.ACCESS_FINE_LOCATION
  trap 'device shell appops set "$pkg" android:mock_location default' EXIT
  device shell appops set "$pkg" android:mock_location allow
  device shell am instrument -w -e class ai.unplugged.posa.MapTrackingTest \
    -e trackingNotifications allowed -e expectLocationFix true \
    "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
)
```

Look for `OK (1 test)`. On API 31 and later, the test expects the emulator host to send fixes during the run.
