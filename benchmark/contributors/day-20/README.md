# Day 20 · A first contribution from a clean checkout

All five [ranking tests](../../../app/src/test/java/ai/unplugged/posa/SnowflakeResultsTest.kt) passed. The biggest setup obstacle was that even a test using fixed scores required the Pennsylvania map and search assets. A Gradle dry run confirmed that [`preBuild` at the tested revision](https://github.com/Unplugged-AI-org/POSA/blob/f9e2bddd8410cbfa03e52e033cf3946ad35402bf/app/build.gradle.kts#L120-L143) required both preparation tasks and sample verification.

## Setup

We cloned [the public repository at f9e2bdd](https://github.com/Unplugged-AI-org/POSA/commit/f9e2bddd8410cbfa03e52e033cf3946ad35402bf) into an empty directory on macOS arm64. The machine already had JDK 21.0.10, Python 3.10.13, Android SDK platform 36, Build Tools 35.0.0 and Gradle, SDK and Hugging Face caches.

| Elapsed from start | Completed |
| --- | --- |
| 7 s | Clone |
| 144 s | Debug APK, JVM suite and lint |
| 146 s | 17 Python tests and APK verification |
| 152 s | Focused run of `SnowflakeResultsTest` |

All setup commands succeeded. The 152 seconds include the [full README build](https://github.com/Unplugged-AI-org/POSA/blob/f9e2bddd8410cbfa03e52e033cf3946ad35402bf/README.md#build-and-install) before the focused command. This was one run with existing caches.

```sh
./gradlew :app:testDebugUnitTest --tests 'ai.unplugged.posa.SnowflakeResultsTest'
```

In a separate walkthrough, an AI agent simulating a newcomer found the test by inspecting files. It found a [report outline in Day 9](../../ask/day-09/README.md#report-a-retrieval-failure), but the README gave no clear route to the intended reviewers, the [POSA maintainers on GitHub](https://github.com/Unplugged-AI-org/POSA/issues). We have no timing from a human contributor.

## Offline replay

We ran two known development cases on an Android 16 emulator with Build 27 debug, pack `posa-offline-ask@2026-12-14.1`, airplane mode on and Wi-Fi off. The [replay record](replay.json) includes exact questions, APK and card hashes, ranked titles and notices.

| Case | Observation |
| --- | --- |
| Sleeping bag storage | **Store a sleeping bag** ranked third. Its full text matched card `0118`, including the expected Goal. Omitting this available passage would be a retrieval miss. |
| Tent zipper slider | The pack lacks sizing and fitting instructions. Ask displayed the expected notice above three related cards. This is a coverage gap. |

An earlier emulator probe missed a tap acknowledgment. Repeating the check with the existing benchmark tap method succeeded. Both result orders and notices matched the [Day 12 reference](../../ask/day-12/pixel-7-follow-ups.json).
