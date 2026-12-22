# Build 31 · Ask shows the saved trip name

On [Build 30](../day-22/README.md), saving **Pine Ridge** and pressing Android Back left **Checklist · Pine Loop** in Ask. On Build 31, the same steps showed **Checklist · Pine Ridge** without reattaching. **Return to checklist** opened the renamed trip with **Pack lamp batteries** intact.

## Pixel 7 · Android 17

On December 22, 2026, we updated the existing debug installation from Build 30 to Build 31 (`0.1.0-preview.23-debug`) over USB. The installed APK matched SHA-256 `06d32327c51da87e19cde665d5c850e7ef43755291b7115758b76c4fc31e838a`. Wi-Fi was on. The update stopped live tracking. The Field Kit database and both saved walk files had identical checksums immediately before and after the update.

1. Open the saved [Day 22 sample](../day-22/pixel-7.json). Check that **Pine Ridge** still has **Pack lamp batteries**, then rename the trip back to **Pine Loop** to repeat the original case.
2. Tap **Attach checklist to Ask**, then **Use emergency kit question**. Leave the question unsent.
3. Tap **Return to checklist**, rename the trip **Pine Ridge**, save and press Android Back. Verify that Ask shows the new name and the same draft.
4. Return to the checklist again and check its title and task. Go back, remove the attachment, open Field Kit and use its Back button. The draft should remain with no attachment.
5. With tracking off, force-stop the app, reopen it and open Field Kit. Check the saved trip and task again.

All five checks passed. [Recorded Pixel 7 observations](pixel-7.json)

## Offline regression test · Android 15 emulator

The [instrumentation test](../../../app/src/androidTest/java/ai/unplugged/posa/ChecklistRenameTest.kt) submits the example and expands the source before renaming the trip. It checks the new label after system Back, visits **Lake Walk**, returns to **Pine Ridge** and checks the question, reviewed answer and expanded source. It also removes the attachment and checks an ordinary visit to Field Kit. Build 30 failed at the updated label. Build 31 passed.

Use a fresh, English-language emulator with an empty Field Kit. Select the emulator serial explicitly. The test creates and removes two sample trips. Run from the repository root.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
export ANDROID_SERIAL=emulator-5554
adb install app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell 'cmd connectivity airplane-mode enable; svc wifi disable; svc data disable'
adb shell am instrument -w -e checklistRename true \
  -e class ai.unplugged.posa.ChecklistRenameTest \
  ai.unplugged.posa.debug.test/androidx.test.runner.AndroidJUnitRunner
```

These checks used local debug builds. Google Play and GitHub release APKs have separate delivery and verification records.
