# Day 19 · Hear the source title before the passage

On December 20 we repeated the [Day 18 check](../day-18/README.md) on a Pixel 7 with Android 17 and TalkBack 17.2. Both builds were tested in portrait orientation with airplane mode, Wi-Fi off and no default network. The phone ran Google Play Build 27 for the baseline and an isolated debug copy of **Build 28** for the new check. [Source revision](https://github.com/Unplugged-AI-org/POSA/commit/aad5b9947dc016b39ab71b9c5d9b492475c44bbb) · [Test record](results.json)

| Gesture | Build 27 | Build 28 |
| --- | --- | --- |
| Swipe right once from **Hide sources** | TalkBack skipped the title on all three attempts. Touching it directly read the title. | TalkBack read the citation heading, including “Build A Kit.” |
| Swipe left twice from the Ready.gov credit at maximum text | Focus reached the general Ask section. | Focus returned through the passage to the citation heading. One more left swipe reached **Hide sources**. |

All four spoken walkthroughs passed on Build 28, covering two questions at default and maximum text. The Pixel 7 and Android 16 emulator each passed three Android tests at each size.

The first fix gave the heading its own stop. When only the bottom of the heading was visible on the way back, TalkBack read just “Basic emergency supply kit.” The [complete label](../../../app/src/main/posa/MainActivity.kt) now includes the title even when that line is off screen.

| First right swipe at maximum text | After returning and closing |
| --- | --- |
| <img src="pixel-7-heading.png" width="260" alt="TalkBack focus surrounds the heading that includes Build A Kit, above the source passage."> | <img src="pixel-7-collapsed.png" width="260" alt="The source panel is closed and focus surrounds Show sources (1)."> |

## Repeat with TalkBack

1. Open Ask offline. Choose **Use emergency kit question**, then **Answer**. Move to **Show sources (1)** and double-tap. Listen for “Expanded.”
2. Swipe right once. Listen for “Build A Kit” in the heading. Two more right swipes should reach the passage beginning “To assemble your kit” and the Ready.gov credit.
3. Swipe left three times. Expect the passage, the heading including the title, then **Hide sources**. Double-tap. Listen for “Collapsed” and check that focus stays on **Show sources (1)**.
4. Check that the original question is intact. Repeat with “What should a basic emergency kit include?” and at the largest text size. Both prompts use the same [reviewed card](../../../app/src/main/assets/cards/basic-supplies.xml). Restore your preferred settings.

We used simulated touchscreen gestures and listened to the phone’s TalkBack audio. Moving to the next stop interrupts speech. The [Android regression test](../../../app/src/androidTest/java/ai/unplugged/posa/SourceAccessibilityTest.kt) separately checks the complete 879-character passage, credit, heading, control visibility, recreation, second question and collapse. It cannot verify pronunciation or swipe behavior.

## Run the Android checks

Use a test device or emulator. These commands install a separate debug copy and advance its welcome screen. Set the text size before each run. Use the [build prerequisites](../../../README.md#build-and-install) and put Android SDK Platform Tools on your path.

```sh
./gradlew -I benchmark/accessibility/day-19/isolated.gradle :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class ai.unplugged.posa.SourceAccessibilityTest,ai.unplugged.posa.FirstUseTest,ai.unplugged.posa.FieldKitInputTest ai.unplugged.posa.day20.debug.test/androidx.test.runner.AndroidJUnitRunner
```
