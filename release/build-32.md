# POSA for Android · Build 32

December 25, 2026 · `0.1.0-preview.24` · Android 11 or newer · [Installation options](../README.md#get-posa-for-android)

**Developer preview.** Build 32 is available through the GitHub prerelease and Google Play closed Alpha. Google Play production is on hold while the POSA team completes the [closed test](../README.md#join-the-closed-test). Our next priority is to see whether new testers can install POSA and open a source offline without coaching.

**GitHub** · [Download the signed APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.24/posa-0.1.0-preview.24-github.apk) and open it on your phone to install **POSA (GitHub)**. If you have GitHub Build 28, leave it installed and choose **Update**.

**Google Play** · Build 32 reached the U.S. closed Alpha on December 24. [Join the test](../README.md#join-the-closed-test) or [update through Play](https://play.google.com/store/apps/details?id=ai.unplugged.posa) with your enrolled account.

Update through the same channel to keep your data. Each edition stores trips, maps and waypoints separately. Uninstalling an edition erases its data.

## Changes since the last GitHub APK

You can now [record and retrace a trail offline](../README.md#record-and-retrace-a-trail-offline). **Follow** keeps your location in view. Renaming an attached trip in Field Kit updates its name in Ask when you go back.

**Open Field Kit**, **Open Map** and **Find on map** now stay at the bottom of Ask as you scroll. The shortcuts hide while the keyboard is open and return when you dismiss it. We fixed a reported problem where the question box lost focus as the keyboard opened.

The welcome screen explains what works offline and when to download a map. In Field Kit, **Attach checklist to Ask** sits below the trip name. Separate headings and icons mark the checklist, gear and field note.

## Try the shortcuts offline

The example and Pennsylvania map come with POSA. You can skip downloads and location access for this check.

1. Turn on airplane mode and switch off Wi-Fi. Tap **Open Ask** if the welcome screen appears. Tap the question box and dismiss the keyboard to bring the three shortcuts back.
2. Tap **Use emergency kit question → Answer**. Look for **Reviewed** and tap **Show sources (1)**. Scroll through **Build A Kit**. The shortcuts should stay in view without covering the passage.
3. Tap **Open Field Kit**, then **Back**. Check that your question and the expanded source are still there.
4. Scroll back to your question and tap it. The text box should stay visible when the keyboard opens. Replace the question with “sleeping bag storage” and search. Check that Ask received all three words.

## Offline checks

Maintainers used Android UI automation on one physical Pixel 7 and three emulated Android versions. The offline checks ran after installation, with airplane mode on, Wi-Fi off and no active network. On first launch in each edition on the Pixel, Ask showed 808 cards and the **Reviewed** example opened the complete **Build A Kit** passage with its Ready.gov credit.

| Date and device | Installation | What passed |
| --- | --- | --- |
| Dec 24 · Pixel 7, Android 17 | Play Store update from Build 31 | Both trips and tasks survived. Ask kept the source open, accepted the full replacement query and showed the renamed trip. We found a place in an existing map download, attached it to Ask and reopened it. |
| Dec 25 · Pixel 7, Android 17 | Fresh GitHub install through Files after USB transfer | All 879 characters of **Build A Kit** matched the source. The Pennsylvania map rendered and zoomed without location access. The keyboard and search check passed. |
| Dec 25 · Same Pixel 7 | Existing Play files with fresh app storage in a separate profile | The same passage and map checks passed. A renamed checklist and completed task survived a cold restart. |
| Dec 25 · Android 11 emulator | Fresh GitHub install via ADB | Ask kept the source open after a visit to Field Kit. Both [search examples](../README.md#retrieval-benchmark) opened the expected cards. The map rendered and zoomed. |
| Dec 25 · Android 16 emulator | GitHub update from [Build 28](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.20) via ADB | Both trips and tasks survived. Ask showed the new trip name and returned to the correct list. The edit survived a restart. |
| Dec 24 · Android 15 emulator | Separate debug build | Six interface tests passed at both default and 200% text size, including keyboard focus, shortcuts and source visibility. |

## Known limitations

The checks above passed. We found no blocking failure in those workflows. These limits affect how you prepare and what you can rely on offline.

- **First use and devices.** Files already had permission to install APKs. The on-phone browser download, first permission prompt, new Play enrollment and fresh Play Store download remain untested. Android 11 coverage comes from an emulator. If you try another phone, [tell us where you paused](../README.md#try-ask-offline). Please omit account details and locations.
- **Ask.** Search can return a related card that leaves your question unanswered. Read the passage and check whether it supports the answer. The [two search examples](../README.md#retrieval-benchmark) include an unsupported repair question. We did not assess every card.
- **Maps and storage.** The bundled Pennsylvania map needs about 271 MB of additional space when first opened. Statewide place search requires a [state download](../README.md#download-a-state-map), even in Pennsylvania. Allow about twice the listed download size during installation. Map and place data can come from different dates. Check the area and search offline before leaving coverage. We checked the [catalog](../app/src/main/assets/maps/states.json) against published file sizes and checksums. A fresh state download on Build 32 remains untested.
- **Tracking and privacy.** POSA saves one trail on the phone when you choose **Record trail**. **Stop recording** leaves tracking on. **Stop tracking** ends both and keeps the saved trail. Use **Saved trail → Clear trail** to delete it. [Privacy policy](https://sites.google.com/view/posa-privacy-policy)
- **Navigation.** Weak GPS can leave gaps or miss short movements. Distance to Start is a straight-line estimate. The recorded line provides no turn-by-turn directions. We have yet to test a complete outdoor return walk or measure compass accuracy against a reference on Build 32. Earlier [cycling and driving tests](../benchmark/compatibility/build-30/README.md) used simulated locations. Carry an independent navigation aid.

## GitHub APK verification

Both editions came from [commit `1cf21ca`](https://github.com/Unplugged-AI-org/POSA/commit/1cf21ca6ca28dd51b4cf5c8fc10dfc3e828b3439), tagged [`v0.1.0-preview.24`](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.24). The [GitHub packaging script](github/standalone.gradle) sets the separate app name and package ID. The compiled code, 175 bundled assets and eight native libraries matched byte for byte. The GitHub signing certificate matches Build 28.

- **GitHub APK** · `ai.unplugged.posa.github` · 468,324,721 bytes<br>
  `posa-0.1.0-preview.24-github.apk`<br>
  [SHA-256](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.24/posa-0.1.0-preview.24-github.apk.sha256) `34f8b34f51f1c8072683ceef259dc8ea6dfacdbc9d33523a6b763980ba5e2492`
- **Play upload** · `ai.unplugged.posa` · 325,834,242 bytes<br>
  `posa-0.1.0-preview.24-release.aab`<br>
  SHA-256 `cb9ba8cf51639b009199e2a5797a31192b4bab15fa5a34fd2cf26280126d3036`

The APK checksum matched the public download and all three GitHub installations above. The Play digest identifies the uploaded bundle. Google Play delivers device-specific APKs with their own checksums.

The [bundled content manifest](public-sample.json) identifies the field guide and its sources. To check the APK on macOS, save the APK and its checksum file in the same folder, then run this command there. Expect the APK filename followed by `OK`.

```sh
shasum -a 256 -c posa-0.1.0-preview.24-github.apk.sha256
```
