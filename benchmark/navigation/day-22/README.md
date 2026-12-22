# Day 22 · Returning to a saved checklist

On December 22, 2026, Build 30 debug and the signed GitHub Build 28 both returned to the attached trip after we opened another list on an offline Android 15 emulator. The edited task survived a cold restart. **Renaming the attached trip exposed a display issue.** Ask kept the old trip name after Back, although its return button opened the renamed trip with the correct task.

[Build 31 fixed the old trip name](../build-31/README.md). The observations below describe the earlier builds.

## Repeat the baseline

Use two practice trips so opening the most recent trip by mistake would be obvious.

1. In Ask, select **Open Field Kit**. Create **Pine Loop** with the task **Pack lamp**. Under **Trips → New trip**, create **Lake Walk** with **Pack map**. Leave Lake Walk selected. Force-stop the test app and reopen it.
2. Open Field Kit. Confirm Lake Walk is selected. Choose **Trips → Pine Loop**, edit **Pack lamp** to **Pack lamp batteries** and save.
3. Tap **Attach checklist to Ask**. Expect **Checklist · Pine Loop**. From Ask, tap **Open Field Kit**, select **Lake Walk** under **Trips**, verify **Pack map**, then press Android Back.
4. Check that Ask still names Pine Loop. Tap **Return to checklist** and look for **Pine Loop** and **Pack lamp batteries**.
5. Force-stop the test app, reopen it and tap **Open Field Kit**. Verify that the same trip and edited task appear. This checks saved data. The Ask attachment itself only needs to last for the current session.

## Reproduce the old name in Ask

1. Starting on Pine Loop, tap **Attach checklist to Ask**, then **Return to checklist**.
2. Tap **Rename**, change **Pine Loop** to **Pine Ridge** and save. Confirm the new title in Field Kit. Press Android Back.
3. Expect **Checklist · Pine Ridge**. Ask displayed **Checklist · Pine Loop**. Tap **Return to checklist**. Field Kit opened **Pine Ridge** with **Pack lamp batteries**.
4. Tap **Attach checklist to Ask** again. Ask now shows **Checklist · Pine Ridge**. This is a workaround for the old label.

## Offline emulator results by installation

| Installation | After visiting Lake Walk | After restart | Ask after rename and Back | Return destination | After reattaching |
| --- | --- | --- | --- | --- | --- |
| Build 30 · debug | Pine Loop, edit intact | [Edit intact](build-30/07-reopened.png) | [Pine Loop](build-30/09-after-back.png) | [Pine Ridge](build-30/10-return-after-rename.png) | [Pine Ridge](build-30/11-reattached.png) |
| Build 28 · GitHub | Pine Loop, edit intact | [Edit intact](build-28/07-reopened.png) | [Pine Loop](build-28/09-after-back.png) | [Pine Ridge](build-28/10-return-after-rename.png) | [Pine Ridge](build-28/11-reattached.png) |

We installed each APK separately on one disposable Pixel 7 profile on Android 15 (API 35, arm64, 1080 × 2400, 420 dpi, font scale 1.0). We repeated the same task using Android UI Automator and ADB with the bundled [sample](../../../release/public-sample.json) version `2026-12-14.1`. At each checkpoint we verified airplane mode, disabled Wi-Fi and no default network. No question was submitted.

- [Build 30 source](https://github.com/Unplugged-AI-org/POSA/commit/0e65be0636f8bfd835fc8bc9344706cbda6c2e54) · `ai.unplugged.posa.debug` · `0.1.0-preview.22-debug` · installed APK SHA-256 `8ff1c42366d5cf9dbfb40bd6740441db27fd797d4c4d4129351c5dd8241451ba`.
- [Signed GitHub Build 28](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.20) · [package source](https://github.com/Unplugged-AI-org/POSA/commit/31de541e0b7b327e1acbaad63834faa8e2f81481) · `ai.unplugged.posa.github` · `0.1.0-preview.20` · installed APK SHA-256 `5ec641bd9e1ff731180e3e68d2c1a823fa79d09c7ca353fef0431dc67e14ddc8`.

## Physical Pixel 7 · Android 17

The [recorded UI labels and tasks](pixel-7.json) confirm the same rename issue on the physical Pixel 7. The installed Build 30 debug APK matched the SHA-256 above. In a new Pine Loop trip, we changed **Pack lamp** to **Pack lamp batteries**, attached the checklist and returned to it. After we renamed the trip to **Pine Ridge** and pressed Android Back, Ask still showed **Checklist · Pine Loop**. **Return to checklist** opened Pine Ridge with the edit intact. Reattaching updated the label to **Checklist · Pine Ridge**.

Wi-Fi was on and airplane mode was off. We left GPS tracking active and verified that both saved walk files had identical hashes before and after the test. The phone check covered the rename and return with one sample trip. The two-trip and cold-restart results above are from the emulator. Google Play delivery and unassisted use by a returning volunteer remain unverified.

## Try it on your phone

Use two sample trips. Change one task, take that list into Ask and find your way back. Which trip opened? Was your edit there after reopening POSA? Include your app version, install source, phone model, Android version and the first step where you needed help. Leave out personal trip details and locations.
