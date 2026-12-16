# Can you read the whole question before tapping Answer?

**December 15, 2026 · Pixel 7 · Android 17 (API 37)**

On first use, tapping **Use emergency kit question** filled in all 51 characters. Build 24 scrolled the start of the question out of sight. Build 25 wraps the question onto two lines on this phone and keeps the keyboard’s Search action.

| Build 24 · Locally signed | Build 25 · Local debug |
| --- | --- |
| [<img src="question-24.png" width="255" alt="The beginning of the question is offscreen.">](question-24.png) | [<img src="question-25.png" width="255" alt="The whole question fits on two lines above Answer.">](question-25.png) |

## Local comparison

The automated walkthrough used a separate Android user with fresh POSA data, portrait orientation, a 1080 × 2400 display at 420 dpi and the default font size. The [test case](../../offline-source.json) uses the [bundled emergency kit passage](../../../app/src/main/assets/cards/basic-supplies.xml).

1. Open POSA while online. Tap **Open Ask**. Leave location permissions off and skip map downloads.
2. Enable airplane mode and turn off Wi-Fi. Confirm Android has no default network.
3. Tap **Use emergency kit question**. Read the question from “What” through “kit?” without scrolling sideways. The button changes from **Search** to **Answer**.
4. Tap **Answer**, check for **Reviewed**, then tap **Show sources (1)**. Compare **Build A Kit** with the bundled passage.
5. Force-stop only the test app, reopen it while still offline and repeat from step 3. The app should open directly to Ask.

| Check | Build 24 | Build 25 |
| --- | --- | --- |
| Whole example visible on first use | Beginning clipped | Pass |
| Reviewed answer and source on first use | [879 characters matched](source-24.png) | 879 characters matched |
| Cold restart offline | Opened Ask, same source matched | Opened Ask, same source matched |

The build 24 run used the installed APKs with fresh data in the test profile. The build 25 debug run used a [separate application ID](isolated.gradle) to preserve the existing debug app. Android reported no default network and no fine or coarse location permission during the checks. [Builds and recorded results](pixel-7.json)

## Repeat the layout regression test

With one unlocked test device connected, run these commands from the repository root. The Gradle script gives the test app its own package name.

```sh
./gradlew -I benchmark/first-use/day-15/isolated.gradle :app:connectedDebugAndroidTest
```

The [device test](../../../app/src/androidTest/java/ai/unplugged/posa/FirstUseTest.kt) checks the text, scroll position, line bounds, keyboard action, reviewed label and source title. With the original field layout the horizontal offset was 167 pixels. With the fix it was zero on both fresh and returning launches. The separate offline walkthrough above checks connectivity and the complete excerpt.

## Google Play and independent first use

On December 15, 2026, Google Play updated an enrolled Pixel 7 from Build 24 to **Build 25** (`0.1.0-preview.15`) in place. The question fit on two lines. All 879 characters of the source passage matched offline, both immediately after the update and after a cold restart.

Earlier, a nonmember saw a permissions warning in Google Groups and **App not available** on Play. The [signup guide](../../../README.md#join-the-closed-test) now starts on the group’s About page and links directly to the Play invitation.

The next check is for someone new to POSA to join, install through Google Play, confirm the version and open the passage without coaching. Record their first pause and any help they needed, then repeat with a second person after correcting the instructions.
