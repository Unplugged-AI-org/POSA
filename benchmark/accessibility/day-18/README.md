# Day 18 · Read a source and return to Ask

When you tap **Show sources (1)** in Build 27, the screen scrolls to **Hide sources** with the passage below it. You can close the passage immediately. If you scroll farther down to read, scroll back up to find the button again.

[Build 27 source](https://github.com/Unplugged-AI-org/POSA/commit/cc88753b93addb0f0e226270d9132fe72e41cddc) · [Offline question](../../offline-source.json) · [Test results and APK hashes](results.json)

## What changed

On the [Android 16 emulator in Build 26](../../compatibility/day-17/android-16-source.png), opening the source cut off part of the button. On a Pixel 7 with either default or maximum text, the entire button scrolled above the screen. The full 879-character excerpt was still accessible.

| Android 16 · Build 26 | Android 16 · Build 27 |
| --- | --- |
| <img src="../../compatibility/day-17/android-16-source.png" width="260" alt="The top of Hide sources is clipped by the status bar."> | <img src="android-16-source.png" width="260" alt="The complete Hide sources button appears above the citation panel."> |

The [source control](../../../app/src/main/posa/MainActivity.kt) exposes its expanded or collapsed state to accessibility services. An early test found that Android could hide it behind the status bar when recreating Ask. The app now waits for the system bar insets before restoring the scroll position. We repeated recreation at each fixed font size.

The question box can grow to six lines. [Field Kit](../../../app/src/main/posa/FieldKitActivity.kt) lets trip, task and gear names wrap without changing the keyboard action. The text fields have a 48 dp minimum height. On the Pixel at default size, the name field grew from 118 to 126 pixels at 420 dpi. We saved a sample trip on the isolated Build 26, updated it in place, and reopened the trip on Build 27. At maximum text, a longer draft wrapped onto four lines and Cancel preserved the original name.

| Pixel 7 · Maximum text | Pixel 7 · Rename trip |
| --- | --- |
| <img src="pixel-7-source.png" width="260" alt="Hide sources and Build A Kit at the largest Android text size."> | <img src="pixel-7-field.png" width="260" alt="A four-line trip name with both Cancel and Save visible."> |

## Device results

We used sideloaded Build 27 debug APKs in airplane mode with Wi-Fi off and no default network. Each cell counts the three Android tests below. Android 12 offered a maximum font scale of 1.30 on our small phone image. The other devices offered 2.00.

| Device | Default | Largest |
| --- | --- | --- |
| Pixel 7 · Android 17 · 1080 × 2400 | 3/3 | 3/3 |
| Android 12 phone emulator · 720 × 1280 | 3/3 | 3/3 |
| Android 15 tablet emulator · 1280 × 800 | 3/3 | 3/3 |
| Android 16 phone emulator · 1080 × 2400 | 3/3 | 3/3 |

On the Pixel and Android 16 emulator we also ran the full offline walkthrough at both sizes. Each run reached the title, matched all 879 characters, reached the attribution, closed the panel and returned to the original question. [Android 16 at maximum text](android-16-large.png) shows the button and the start of the passage. The small Android 12 phone and Android 15 tablet ran the automated tests only.

## Repeat the offline check

1. Record the device, Android version, POSA build, installation channel and text size. Use portrait on a phone. Turn on airplane mode and switch off Wi-Fi. The example comes with POSA.
2. Open Ask and tap **Use emergency kit question**. Check the full question, then tap **Answer**. Look for **Reviewed**.
3. Tap **Show sources (1)**. Check that **Hide sources** is fully visible. Read **Build A Kit**, scroll through the passage to the Ready.gov credit, then return to the button.
4. Collapse the source. Verify **Show sources (1)** returns, the passage is hidden and the question is intact. Repeat at the largest text size available in Android Settings.
5. With TalkBack on, navigate to the button, activate it, read the source title and passage, then return and collapse it. Report the first label, word or control you cannot reach, along with the setting you used. Restore your preferred settings afterward.

On the offline Pixel 7 with TalkBack 17.2 enabled, keyboard navigation moved focus between the button, [passage](pixel-7-passage.png) and attribution. Enter reopened the source and Shift+Tab returned from the passage to the button. After closing, [focus stayed on Show sources](pixel-7-collapsed.png). We checked the visible focus indicator and the Android accessibility node states. The spoken wording and touch-only TalkBack gestures still need a listener.

## Run the Android tests

Use one connected test device and the [isolated package](isolated.gradle) to leave other installations intact. The first run can advance the welcome screen of this test copy. Set the desired Android text size before each run.

```sh
./gradlew -I benchmark/accessibility/day-18/isolated.gradle :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class ai.unplugged.posa.SourceAccessibilityTest,ai.unplugged.posa.FirstUseTest,ai.unplugged.posa.FieldKitInputTest ai.unplugged.posa.day18.debug.test/androidx.test.runner.AndroidJUnitRunner
```

[SourceAccessibilityTest](../../../app/src/androidTest/java/ai/unplugged/posa/SourceAccessibilityTest.kt) verifies the control bounds, accessible state, title and question across expansion, recreation and collapse. [FirstUseTest](../../../app/src/androidTest/java/ai/unplugged/posa/FirstUseTest.kt) checks the example and keyboard action. [FieldKitInputTest](../../../app/src/androidTest/java/ai/unplugged/posa/FieldKitInputTest.kt) wraps a 120-character trip name without saving it. For the emulator package, omit the Gradle init script and use `ai.unplugged.posa.debug.test` in the instrumentation command.
