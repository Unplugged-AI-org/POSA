# Day 23 · Two packing lists on the Google Play build

**Passed on December 23, 2026.** On a Pixel 7 running Google Play Build 31, Ask returned to the attached list after we visited another trip. Renaming the attached trip updated Ask on the first Android Back press. The edited task survived a cold restart.

| Check | Observed on the phone |
| --- | --- |
| Restart after creating two trips | Field Kit reopened Lake Walk with **Pack map**. |
| Visit [Lake Walk](07-other-trip.png) while Pine Loop is attached | [Ask still named Pine Loop](08-back-from-lake.png). **Return to checklist** opened [Pine Loop with Pack lamp batteries](09-return-to-attached.png). |
| Restart after editing the task | Pine Loop reopened with **Pack lamp batteries**. |
| Rename Pine Loop to Pine Ridge and press Back | [Ask showed Pine Ridge](14-back-after-rename.png) and kept the unsent emergency kit question. |
| Remove the attachment and visit Field Kit normally | The draft stayed in Ask and the attachment stayed removed. |
| Restart after the rename | [Pine Ridge kept the edited task](20-renamed-trip-after-restart.png). Lake Walk still had **Pack map**. Ask reopened without a draft or attachment. |

All 23 recorded checkpoints had airplane mode on, Wi-Fi and mobile data off, and no default network. Android reported a cold start after each of the three force-stops in the replay. The attachment and question belong to the current session. The trips and tasks persist on the phone.

## Repeat the check

Use two sample trips with different tasks so a return to the last trip you viewed is easy to spot. Stop any active recording before force-stopping the test app. Keep your existing installation and data.

1. Check POSA’s version in Android’s **App info**. Turn on airplane mode, turn off Wi-Fi and confirm mobile data is off. From Ask, open Field Kit. Create **Pine Loop** with **Pack lamp**, then **Lake Walk** with **Pack map**. Leave Lake Walk selected.
2. Force-stop POSA and reopen it. In Field Kit, check which trip opens. Choose **Trips → Pine Loop**, edit the task to **Pack lamp batteries** and save. Tap **Attach checklist to Ask**.
3. From Ask, use **Open Field Kit** to visit Lake Walk. Press Android Back. Check the name in Ask, then tap **Return to checklist**. Record the trip and task. Force-stop POSA, reopen it and check Field Kit again.
4. Attach Pine Loop again. Tap **Use emergency kit question** and leave it unsent. Tap **Return to checklist**, rename the trip **Pine Ridge**, save and press Android Back once. Record the name and question in Ask before reattaching anything.
5. Return to the checklist, check the edited task and go back. Tap **Remove attachment**, open Field Kit normally and tap **Back**. Check the question and attachment state.
6. Force-stop POSA once more. Reopen it and check both saved trips. Restore your connection.

## If you see the old name

On [GitHub Build 28 and debug Build 30](../day-22/README.md), Ask could still say Pine Loop while **Return to checklist** opened Pine Ridge. Open the renamed trip and tap **Attach checklist to Ask** again to refresh the name. [PR #24](https://github.com/Unplugged-AI-org/POSA/pull/24) fixed the display in Build 31. [Earlier debug checks](../build-31/README.md) also covered a submitted answer and an expanded source on the emulator.

**Try step 4 with a practice list.** Which name appeared as soon as you pressed Back? [Tell the team](mailto:Software@unpluggedai.io) what you saw, the installed version, where you installed it from, your phone model and Android version. Leave out personal trips, locations and account information.

## Build and method

The [closed test](../../../README.md#join-the-closed-test) made Build 31 (`0.1.0-preview.23`) available to selected testers on December 22, 2026. Android listed Google Play (`com.android.vending`) as both installer and initiator for `ai.unplugged.posa`. We verified both installed APKs and their source stamps. The v3.0 signing certificate matched the [earlier Play release](../../compatibility/day-17/play-26.json).

- [Build 31 source](https://github.com/Unplugged-AI-org/POSA/commit/c1b7984910f793db753139f58553ba4063811f86) · [Bundled sample](../../../release/public-sample.json) `posa-offline-ask` version `2026-12-14.1`
- [Installer, split checksums and UI observations](pixel-7.json) · Physical Pixel 7, Android 17 (API 37), ADB and UI Automator

The phone already had the Play update. Both sample trips were created afterward. This run covers one existing installation, leaving fresh signup and checklist retention across a Play update untested. We deferred the independent walkthrough and recorded zero volunteer completions. The [signed GitHub download](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.20) remains Build 28 and stores its data separately.
