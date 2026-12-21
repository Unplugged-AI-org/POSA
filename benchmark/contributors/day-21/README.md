# Day 21 · Reproduce a report about Ask

The [contributor guide](../../../CONTRIBUTING.md) starts with five JVM tests that use fixed scores. Android lint and packaging still verify the map, model and index before reading the generated assets. The two cases below are public development examples. Neither measures accuracy on new questions.

## Worked report for the POSA maintainers

**Question and constraints**

My tent door zipper teeth look fine, but its slider has split. How can I identify the correct replacement slider size and fit it to the zipper?

The user needs sizing and fitting instructions for a replacement slider on existing teeth.

**Classification**

Coverage gap. The [no-answer fixture](../../retrieval/data/no-answer.jsonl) lists no accepted card for `n02`. The notice is the expected response to this gap.

**App and pack**

Build 27, `0.1.0-preview.18-debug`, built from [f9e2bdd](https://github.com/Unplugged-AI-org/POSA/commit/f9e2bddd8410cbfa03e52e033cf3946ad35402bf) and installed with adb. The bundled sample is `posa-offline-ask@2026-12-14.1`, with 808 General Survival Skills cards. [Installed APK and field guide hashes](../day-20/replay.json)

**Device and steps**

Android 16 arm64 phone emulator, 1080 × 2400, 420 dpi, default text. Turn on airplane mode, turn off Wi-Fi and start with an empty Ask screen. Enter the exact question above, tap **Search** and open the first card.

**Expected**

The guide should explain that it cannot answer the question. A passage about choosing zippers for the weather does not tell the user how to replace the slider.

**Observed**

Ask showed **Top 3 related cards** and “The offline guide couldn’t find a passage that answers this question.” The cards appeared in this order.

1. Choose gear zippers for wet, cold conditions
2. Inspect wooden snowshoes before purchase
3. Choose and assess a cold-weather tent

The first card matched the complete text of `0047` in the bundled guide. It covers gear selection. A contributor could propose a reviewed passage on replacing sliders.

## Contrast with a passage the guide contains

Clear Ask and search for “After our trip, should I keep my sleeping bag tightly stuffed all summer?” Open **Store a sleeping bag**. The [expected Goal](../../ask/day-09/cases.json) in `0118` starts with “Put your sleeping bag away dry and uncompressed in a cool, ventilated area.” Build 27 ranked it third without a notice. If the same pack omits that card from the top three, report a retrieval miss. If you cannot establish coverage, choose **Unsure**.

[Original observations](../day-20/README.md) · [Report a different question](../../../CONTRIBUTING.md#report-a-problem)

## Replay on Build 28

A separate automated run used a clean local clone of [aad5b99](https://github.com/Unplugged-AI-org/POSA/commit/aad5b9947dc016b39ab71b9c5d9b492475c44bbb) on the same Mac with its existing SDK and dependency caches. The clone took 2.34 seconds. All five focused tests passed in 6.53 seconds with no asset preparation tasks or generated assets. The first result arrived 9.005 seconds after cloning began. The [Day 20 timing](../day-20/README.md) included a public network clone and a full build, so the times measure different tasks.

An intermediate build exposed a missing Gradle dependency when running lint alongside packaging. After wiring lint to sample verification, the combined README command passed in 77 seconds. All 57 JVM tests and 17 Python tests passed. Debug lint reported four warnings and zero errors. APK verification checked 808 field cards, 20 app assets and 155 theme files.

Using the same emulator and sample, we repeated both questions on `0.1.0-preview.20-debug`. Both result orders, notices and the complete text of both opened cards matched [Build 27](../day-20/replay.json). [Build 28 replay](replay.json) · [Timings and checks](checks.json)

An independent human replay is still open. Try the [quickstart](../../../CONTRIBUTING.md) from a clean checkout and tell the maintainers which step first required help, or share one reproducible search report.
