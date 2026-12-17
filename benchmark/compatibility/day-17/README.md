# Day 17 · Stop tracking from Map

On December 17, 2026, we swiped away the POSA notification on a Pixel 7 running Android 17. Google Play **Build 25** kept tracking, but Map still pointed to the missing notification. We used Android’s **Stop app** action to end the session. If you are using Build 25 and have lost the notification, you can also close POSA through **App info → Force stop**.

**Google Play released Build 26 (`0.1.0-preview.17`) to closed Alpha testers on December 17.** We updated the same Pixel 7 in place from Build 25 through Play. The base and arm64 APKs matched the previous Play signing certificate. The original installation time, app data directory, location and notification permissions stayed the same.

[Map](../../../app/src/main/posa/MapLocation.kt) now shows **Stop tracking** whenever the session is active. The previous check looked at whether Android allowed notifications. That permission stays enabled after a swipe. The notification still has its own stop action.

## Pixel 7 results

[Play 26 results](play-26.json) · [Play 25 and local tests](pixel-7.json) · [Day 16 walkthrough](../day-16/README.md#repeat-the-walkthrough) · [Public sample 2026-12-14.1](../../../release/public-sample.json)

| Action on Android 17, API 37 | Result |
| --- | --- |
| On Play 25, allow notifications, start tracking and swipe the notification away | **Failed.** Service active, notification 921 absent, Map stop button absent. |
| On Play and local 26, repeat that swipe, go back to Ask and reopen Map | **Passed.** The stop button stayed available throughout and stopped the session. |
| On Play and local 26, leave the notification visible and stop from Map | **Passed.** The service ended and the notification disappeared. |
| On Play and local 26, tap the notification’s **Stop tracking** action | **Passed.** Map returned to the stopped state. |
| On Play and local 26, block notifications before starting and stop from Map | **Passed.** The button worked without a notification. |

All four Build 26 checks ended with no active tracking service, notification or location requests for the test app. Each time we closed and reopened Map, tracking stayed off. The button measured 280 × 126 pixels at 420 dpi, about 107 × 48 dp at the default font size. The tracking checks used precise location permission. The report excludes live locations and notification contents.

### Offline checks on the same phone

With airplane mode on, Wi-Fi off and no default network, we opened the [emergency kit question](../../offline-source.json), tapped **Answer → Show sources (1)** and compared the passage with the [bundled text](../../../app/src/main/assets/cards/basic-supplies.xml). Where the table says “twice,” we repeated the check after a cold restart. Tracking stayed off.

| Installation and maps | Reviewed source | Map after one zoom | Field Kit and waypoint |
| --- | --- | --- | --- |
| Play 25 · existing installation with downloads | 879/879 characters twice | Combined map, 100 km → 50 km | Opened Field Kit. No sample records added. |
| Play 26 · in-place Play update with downloads | 879/879 twice | Combined map, 100 km → 50 km | Kept sample records in a separate profile. |
| Play 26 · fresh data in the review profile | 879/879 on first use | Bundled Pittsburgh streets, 200 m → 100 m | Both task links, the missing headlamp and the waypoint survived a cold restart. |
| Local 25 · fresh debug installation, bundled Pennsylvania | 879/879 twice | Pittsburgh, 200 m → 100 m | Both survived a cold restart. |
| Local 26 · in-place update of local 25, bundled Pennsylvania | [879/879 twice](source.png) | [Pittsburgh, 200 m](waypoint.png) → 100 m | [Both links and the missing headlamp](field-kit.png) survived. The waypoint name and map center matched. |

For the Play 26 saved-data check, we used the same Play-signed APKs in a separate Android profile with empty app storage. With location permission off, we saved **Pittsburgh sample** at the default map center. In **Pittsburgh overnight** we linked one missing headlamp to **Read trail signs at dusk** and **Set up camp**. After force-stopping and reopening POSA, we checked both links, both unfinished tasks, the missing item, the waypoint name and its position.

The local copies used a [separate application ID](isolated.gradle) and the same debug signing key. We verified the original installation time and data directory through the local update. Only this isolated installation had sample records before the 25 → 26 upgrade.

## Build 26 emulator checks

We repeated the [Day 16 offline walkthrough](../day-16/README.md#run-on-a-disposable-emulator) with `--build 26` on three disposable Android emulators. Each ran the same sideloaded debug APK at the default text size with location access denied. Android reported airplane mode on, Wi-Fi off and no default network. [Run details and APK hashes](emulator-26.json)

We used four virtual cores and Google APIs arm64 images. The Android 12 phone used 2 GiB RAM at 320 dpi. The Android 15 tablet used 2,560 MiB at 160 dpi after the emulator raised the requested memory. The Android 16 phone used 3 GiB at 420 dpi.

| Emulator | First launch to Welcome | Reviewed source before and after restart | Map zoom | Field Kit after restart |
| --- | ---: | --- | --- | --- |
| Android 12 · 720 × 1280 phone | 1,207 ms | 879/879 twice | 200 m → 100 m | 2 links, 1 missing item |
| Android 15 · 1280 × 800 tablet | 8,493 ms | 879/879 twice | 200 m → 100 m | 2 links, 1 missing item |
| Android 16 · 1080 × 2400 phone | 2,867 ms | 879/879 twice | 200 m → 100 m | 2 links, 1 missing item |

All three passed the question layout check. We inspected the map captures for Pittsburgh streets at both scales and confirmed that each reopened checklist still showed two unfinished tasks using the same missing headlamp. Each of the 24 recorded taps per profile targeted a control at least 48 dp wide and tall.

**Accessibility follow-up.** On Android 16, the full title, passage and credit were visible after expanding the source. The [top of the Hide sources label](android-16-source.png) was partly above the viewport. Check the control’s visibility and focus at larger text sizes and with TalkBack.

## Tablet startup

The earlier 19.7-second delay did not recur in the [Android 15 tablet investigation](tablet-startup.md). On fresh emulators, Build 26 took 3.81 seconds in the startup trial and 8.49 seconds in the walkthrough above. After waiting for lower CPU use on another fresh tablet, it took 1.10 seconds. The cause remains open.

## Repeat the tracking check

To install a separate copy of Build 26, run these commands from the repository root with one test device connected. Use the same application ID and signing key as the sample Build 25 installation for an upgrade. Leave your Google Play installation in place.

```sh
./gradlew -I benchmark/compatibility/day-17/isolated.gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

1. On a test device with Android Location turned on, open Map. Tap **My location** if needed, choose **Start tracking** and allow location and notifications.
2. Check that Map shows **Stop tracking**. On a phone that permits dismissal, swipe away just the POSA notification. Confirm the session remains active. Leave Map and return.
3. Tap **Stop tracking** in Map. Check for **Tracking is off**. Reopen Map and verify that tracking stays off until you tap **My location**.
4. Repeat with the notification left visible. Stop once from Map and once from the notification. Finally block notifications for the test app and repeat the Map stop.
5. Check the service with `adb shell dumpsys activity service ai.unplugged.posa.day17.debug/ai.unplugged.posa.MapTrackingService` for the isolated build. The service should report active during tracking and disappear after stopping.

### Automated tracking regression

[MapTrackingTest](../../../app/src/androidTest/java/ai/unplugged/posa/MapTrackingTest.kt) starts a session through Map, checks that the stop button is on screen, presses it and reopens Map. The test opts in explicitly on an emulator. The Pixel walkthrough above covers the actual swipe and notification action.

| Disposable emulator | Build 25 | Build 26 |
| --- | --- | --- |
| Android 15 tablet, notifications allowed | Failed at missing Map button | Passed |
| Android 15 tablet, notifications blocked | Passed | Passed |
| Android 12 small phone, notifications allowed | Unrun | Passed |
| Android 12 small phone, notifications blocked | Unrun | Passed |
| Android 16 phone, notifications allowed | Unrun | Passed |
| Android 16 phone, notifications blocked | Unrun | Passed |

Use a disposable Android 15 or 16 emulator with Android Location enabled. Substitute its serial below. If you just finished the offline walkthrough, keep the installed APKs and start with the location grants. For Android 12, see the notification setting below.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
serial=emulator-5554
pkg=ai.unplugged.posa.debug
adb -s "$serial" install app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$serial" shell pm grant "$pkg" android.permission.ACCESS_COARSE_LOCATION
adb -s "$serial" shell pm grant "$pkg" android.permission.ACCESS_FINE_LOCATION
adb -s "$serial" shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb -s "$serial" shell am instrument -w -e class ai.unplugged.posa.MapTrackingTest \
  -e trackingNotifications allowed "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
adb -s "$serial" shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS
adb -s "$serial" shell am instrument -w -e class ai.unplugged.posa.MapTrackingTest \
  -e trackingNotifications blocked "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
```

**Android 12.** Skip both `POST_NOTIFICATIONS` commands. Run the allowed test first, open POSA’s **App info → Notifications** and switch off **All POSA notifications** before the blocked test. Our first attempt to block notifications with an app-op left them enabled. The test caught that setup error before tracking began. We repeated both cases on a fresh Android 12 emulator with matching APK hashes and verified the switch in Settings.

**More hardware needed.** On a physical Android 12 phone or another brand, try the [offline source walkthrough](../../../README.md#try-ask-offline). Report the model, Android version, POSA version, installation channel and first failed step or successful completion. Omit location, trip and account details.
