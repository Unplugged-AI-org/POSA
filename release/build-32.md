# POSA for Android · Build 32

`0.1.0-preview.24` · [Installation options](../README.md#get-posa-for-android)

**GitHub** · [Download the signed APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.24/posa-0.1.0-preview.24-github.apk) for Android 11 or newer. Open the file to install **POSA (GitHub)**. If you have GitHub Build 28, choose **Update** and leave the existing app installed to keep your data.

**Google Play** · Build 32 reached the closed Alpha on December 24, 2026. [Update POSA through Play](https://play.google.com/store/apps/details?id=ai.unplugged.posa) with the account you used to join the test. The two editions store trips, maps and waypoints separately.

## Changes since the last GitHub APK

You can now [record and retrace a trail offline](../README.md#record-and-retrace-a-trail-offline). **Follow** keeps your location in view. Renaming an attached trip in Field Kit updates its name in Ask when you go back.

**Open Field Kit**, **Open Map** and **Find on map** now stay at the bottom of Ask as you scroll through answers and sources. The shortcuts hide while the keyboard is open and return when you dismiss it.

The welcome screen explains what works offline and when to download a map. In Field Kit, **Attach checklist to Ask** sits below the trip name. Separate headings and icons mark the checklist, gear and field note.

## Try the shortcuts offline

1. Turn on airplane mode and switch off Wi-Fi. Open Ask and tap the question box. Dismiss the keyboard to bring the three shortcuts back.
2. Tap **Use emergency kit question → Answer → Show sources (1)**. Scroll through **Build A Kit**. The shortcuts should stay in view without covering the passage.
3. Tap **Open Field Kit**, then **Back**. Check that your question and the expanded source are still there.
4. Scroll back to your question and tap it. The text box should stay visible when the keyboard opens. Replace the question with “sleeping bag storage” and search. Check that Ask received all three words.

## GitHub APK verification

The [GitHub APK and Play bundle](https://github.com/Unplugged-AI-org/POSA/commit/1cf21ca6ca28dd51b4cf5c8fc10dfc3e828b3439) share the same source. The compiled app code, 175 bundled assets and eight native libraries matched byte for byte. The [GitHub packaging script](github/standalone.gradle) sets the separate app name and package ID, `ai.unplugged.posa.github`. The signing certificate matches GitHub Build 28.

The APK is 468,324,721 bytes. Its [SHA-256](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.24/posa-0.1.0-preview.24-github.apk.sha256) is `34f8b34f51f1c8072683ceef259dc8ea6dfacdbc9d33523a6b763980ba5e2492`.

We installed the signed GitHub APK with ADB on two arm64 emulators with airplane mode on, Wi-Fi off and no active network. Both installed copies matched the APK checksum.

| Install | What we observed |
| --- | --- |
| Android 11 · Fresh install | Ask opened **Build A Kit** and kept the passage open after a visit to Field Kit. Both [search examples](../README.md#retrieval-benchmark) opened the expected cards. The Pennsylvania map rendered and zoomed without location access. |
| Android 16 · Update from [GitHub Build 28](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.20) | Both trips and their tasks survived the update. An edited task survived a restart. After we renamed Pine Loop to Pine Ridge, Ask showed the new name and returned to the correct list. |
