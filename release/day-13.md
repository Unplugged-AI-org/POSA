# Day 13 · POSA Android release candidate

> **December 18, 2026 update.** Google Play released **Build 27** (`0.1.0-preview.18`) to selected U.S. testers. [Join the closed test and try Ask offline](../README.md#join-the-closed-test). This page records the earlier build 20 rehearsal.

**December 13, 2026 · Google Play closed testing is on hold.** We signed version `0.1.0-preview.12` (20) and tested a fresh local install on a Pixel 7. Developer registration is still in progress. We have yet to upload the bundle or submit it for review. The latest public APK is the [Day 10 debug preview](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10).

## Closed-test instructions

**For the current test, use the [Day 15 signup steps](../README.md#join-the-closed-test).** The instructions below were drafted before the track opened on December 14.

1. While online, open the invitation with the Google account that received it. Join the test, follow the Google Play link and install POSA. Record the version shown in Android’s app info.
2. Open POSA and tap **Open Ask** if the welcome screen appears. The emergency kit example comes with the app. You can skip the Pittsburgh map download for this test.
3. Turn on airplane mode and switch off Wi-Fi. Tap **Use emergency kit question → Answer → Show sources (1)**. Check whether you can read **Build A Kit**.
4. Reconnect and [report the result on GitHub](https://github.com/Unplugged-AI-org/POSA/issues/new). Include the phone model, Android version, POSA version, installation channel and the source title or first step that failed. The issue is public. Keep your email address, invitation link and personal locations private.

## What we tested

We built the [merged source at `4b92d9c`](https://github.com/Unplugged-AI-org/POSA/commit/4b92d9c250e14569ddbbd044b115a0e91e2cb60b) using the [release signing steps](../README.md#release-signing). Bundletool 1.18.1 validated the bundle and generated base and arm64 APKs for a physical Pixel 7 running Android 17 (API 37). We installed both over USB with `adb install-multiple` and matched both installed hashes to the generated APKs.

The following checks used airplane mode with Wi-Fi off and no default network. We connected briefly to download and verify Downtown Pittsburgh before testing place search offline.

| Check | Pixel 7 result |
| --- | --- |
| Open the emergency kit source using the steps above | **Reviewed** appeared. All 879 characters of **Build A Kit** matched the bundled excerpt. |
| Search for [sleeping bag storage](../benchmark/ask/day-09/cases.json) and the [replacement zipper slider](../benchmark/retrieval/data/no-answer.jsonl) | **Store a sleeping bag** ranked third and opened the expected passage. For the unsupported zipper question, Ask displayed “The offline guide couldn’t find a passage that answers this question.” |
| Open Pennsylvania, then try **Find on map** before downloading Pittsburgh | The statewide map opened. POSA explained that the area needed both files and kept the downloaded map disabled. |
| Attach Fort Pitt Museum to a draft and tap **Return to place** | The map reopened the museum at 40.44068, −80.00966. Removing the attachment preserved the unsent question. |
| Attach **Pittsburgh overnight**, open **River walk**, go back and tap **Return to checklist** | **Pittsburgh overnight** reopened with **Check map** intact. Removing the checklist preserved the draft. |
| Pause heading updates while GPS continues | The arrow disappeared and the position marker stayed visible as the accepted GPS fix count rose from 3 to 13. |

We skipped absolute compass accuracy for this run. It requires an independent reference bearing. The release upgrade check is open because the earlier public APKs use the separate debug application ID.

## Candidate identity

The release package is `ai.unplugged.posa`. The [public sample manifest](public-sample.json) covers 808 field cards. The inventory check verified 19 app assets and 155 theme files. All 216 bundle payload entries verified against the same signing certificate.

| Artifact | SHA-256 |
| --- | --- |
| `posa-0.1.0-preview.12-release.aab` | `5e0551ceb7926bfb6f18152352e8644353ce008ecb258814bc13e373ed35b685` |
| Local signing certificate | `77e25b763cd61998691d1f99b75b9f31bafd2ca2b8164eb981b68d84160da525` |
| `public-sample.json` | `241791098113edc14017b55fc3e02dc6b9505624e71e4dbf2adfb58eff9e3f8f` |
| `posa-0.1.0-preview.12-pixel7.apks` | `3f7dcb1865f082082246262a08df1f255cc3f3e434ade43a246f51670482ca6c` |
| `base-master.apk` | `99b013d850394c8ffcb825a362f3f2d045abb718ce93b054cdaacba433ba50cf` |
| `base-arm64_v8a.apk` | `ac3ca5fee2b007b67a895837725f378d36ea4ef412155d0659efd427518ee109` |

## Next release step

The **Unplugged AI release owner** will finish developer registration and confirm the package, upload certificate, available version code, store listing, privacy and data declarations, tester group, eligible regions and feedback route. Before uploading to the closed track, the owner will recheck the bundle hash above, then record Play Console validation, upload time and review submission time separately. We’ll announce availability once an invited tester installs from Google Play and confirms the delivered version.
