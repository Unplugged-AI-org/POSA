# Day 8 · Preserve an offline trip through an app update

On December 8, 2026, an in-place update on a physical Pixel 7 preserved the **Pittsburgh overnight** trip and **River overlook** waypoint. After we marked the shared headlamp available and force-stopped POSA, the app reopened with **2 unfinished tasks · 0 missing items**. The phone ran Android 17 (API 37), build `CP3A.261005.002.A1`, with airplane mode on, Wi-Fi off, and no active default network. All trip names, tasks, notes, and coordinates in this walkthrough are test data.

| On the Pixel 7 | What the tester saw |
| --- | --- |
| Day 7, immediately before the update | **2 unfinished tasks · 1 missing item**. Both unfinished tasks used the same missing headlamp. |
| Day 8, before editing | The same counts, edited task, completion states, two gear links, and field note. **Saved waypoints (1)** listed **River overlook** at **40.44170, −80.00510**. [Checklist](03-after-upgrade-trip.png) · [Waypoint](04-after-upgrade-waypoint.png) |
| Day 8, after marking the headlamp available and restarting | **2 unfinished tasks · 0 missing items**. The headlamp was available and still linked to both tasks. The note and task completion states matched the pre-update records. [Reopened checklist](06-after-restart-trip.png) |

## Repeat the upgrade

1. In a test profile, install the Day 7 APK and follow the sample trip walkthrough through the restart. Leave the app, its data, and the waypoint in place. Turn on airplane mode and turn off Wi-Fi. [Day 7 APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.7) · [Sample trip steps](../README.md)
2. On Day 7, open Field Kit. Verify that **Pack first aid kit** is checked, **Read trail signs at dusk** and **Set up camp** are unchecked, and both unfinished tasks show **Uses Headlamp**. Check the field note “Meet at the river overlook before dusk.” In Map, open **Saved waypoints (1)** and confirm the sample name and coordinates above.
3. From a computer with Android Platform Tools and the Day 8 APK, run `adb install -r posa-0.1.0-preview.8-debug.apk`. The Pixel reported `Success`. In the same test profile, open POSA and repeat the checklist and waypoint checks before editing anything. [Day 8 APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.8)
4. Return to **Open Field Kit**. Tap **Headlamp · Missing**, choose **Available**, and check the count. Run `adb shell am force-stop --user current ai.unplugged.posa.debug`, reopen POSA from the launcher, and open Field Kit again. The Pixel recorded a cold launch and showed the final row above.

The final APK was tested after a location-permission change during review. To replay the upgrade, we restored the signed Day 7 APK in place and marked the original headlamp missing through Field Kit. Before installing the final APK, we compared the original trip, tasks, links, gear, note, and waypoint with the first Day 7 capture. Every record matched.

## Tested builds

Both APKs used package `ai.unplugged.posa.debug` and signing certificate SHA-256 `b3ccdb0b07c4acfbc580f2c3d0a01936df09e57a140e1112522c6ed581b6b223`. The hashes below identify the APKs installed on the Pixel.

| Build | Version code | APK SHA-256 | Source |
| --- | ---: | --- | --- |
| `0.1.0-preview.7-debug` | 13 | `4e5203980e03f55211fa138a649ec469bf2d0016969c96807246b0eff4b75423` | [d4ccbab](https://github.com/Unplugged-AI-org/POSA/commit/d4ccbabc57d60a41c7a88fed8bab14c758e2a110) |
| `0.1.0-preview.8-debug` | 14 | `fa34a5acd1c304b274ef54b3aafc3090d4c50aab240a1604df508f189b1ac8c3` | [b0ef207](https://github.com/Unplugged-AI-org/POSA/commit/b0ef207cada7c6ea69932c8a5fd7180a11642007) |

## Storage and build checks

`field-kit.db` stayed at SQLite schema version 1. The Field Kit and waypoint database files each had the same SHA-256 immediately before and after the update. After the headlamp edit and cold launch, the stored gear flag was available, the two task links remained, and the waypoint database still matched its original hash. SQLite integrity checks passed and foreign-key checks found no violations at all three stages. The Field Kit schema file's SHA-256 is `af5889c81afa5fe73057d6c46cd389c409659c7e0af52f7df1334d2d9361c0e6`. [Field Kit schema](../../../app/src/main/res/raw/field_kit_v1.sql)

The public app stores Field Kit records with `FieldKitStore` and Android's `SQLiteOpenHelper`. The planned `LocalDataRepositoryTest`, `ToolsViewModelTest`, and `PosaDatabaseMigrationTest` classes do not exist in this source. The applicable file-backed regression reopens an edited checklist, verifies the shared headlamp and counts, marks it available, and reopens again. The build passed 19 JVM tests, 13 Python tests, and Android lint. Packaged asset verification covered 808 field cards, 19 app assets, and 155 theme files. [Field Kit regression](../../../scripts/test_field_kit_schema.py) · [Build and test commands](../../../README.md#build-and-install)

For a separate clean-install check, we installed the same Day 8 APK on an Android 12 (API 31) emulator with no POSA package installed, airplane mode on, and Wi-Fi off. POSA opened to the welcome screen. **Open Field Kit** showed **New trip** and the invitation to create a checklist.

## My location

On the Pixel 7, Map opened without prompting for location. Tapping **My location** opened Android’s permission dialog. We selected **Precise → Only this time**. Android registered foreground requests for both GPS and its fused location provider. The phone returned no live fix offline or on a second attempt with Wi-Fi on. POSA displayed its retry message, and the saved waypoint count stayed at one. A live outdoor GPS fix on the Pixel remains unverified.

On the Android 12 clean installation, we opened the statewide map offline and supplied test coordinates through the emulator. With precise permission, an in-range Pittsburgh fix centered the map on a blue dot and displayed the fix time and accuracy. A fix outside Pennsylvania displayed its coordinates and left the map in place. Denying permission and switching off Android Location each produced the corresponding message. [Pittsburgh test fix](map-pittsburgh.png) · [Outside map coverage](map-outside-coverage.png)

When only approximate access was granted, Android provided a recent position with ±2,000 m accuracy. POSA labeled it **Recent device fix**. With no new provider update, a second tap 32 seconds later cleared the dot and reported that a fix was unavailable. [Approximate test fix](map-approximate.png)

We also installed the Downtown Pittsburgh map pack, turned connectivity off, and used **My location** on the downloaded map. The in-range test point appeared with a blue marker. [Downloaded map check](map-downtown.png)

## Follow-up on the 90-second GPS request

On the physical Pixel 7, version `0.1.0-preview.8.1-debug` (15) let GPS continue after 30 seconds. We requested a GNSS aiding-data reset with the receiver stopped before each tap, with airplane mode on, Wi-Fi off, and old cached fixes. Android reported the reset and supplied time. The chipset did not expose its full assistance state. A passive observer measured 45.782 s and 52.798 s to the first GPS fix. In each trial, one tap centered the blue marker. Map showed estimated accuracies of ±26 m and ±30 m, respectively. POSA released its GPS request within 15 ms of the first GPS report in both trials.

Leaving Map during acquisition released POSA’s GPS request in 0.600 s. Reopening Map left it idle through the original deadline. An Android 12 emulator with silent providers reached the 90-second timeout and made the button available again. Tested source `d82bda2b0d09a10f73059a2c62abe18af22a6a75`, APK SHA-256 `05a77efb9eb16262d52de413b7722d4765f58215972b854fce1fc88f7b5d6103`.
