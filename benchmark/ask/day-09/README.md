# Day 9 Ask evidence baseline

On December 9, 2026, an offline Pixel 7 displayed the complete reviewed emergency-kit excerpt and the expected campsite passage. For a fictional campground reservation code, Ask returned three related field cards and gave no indication that the pack lacked the answer. The baseline uses three cases frozen in `b10ffb1`. Two independent questions remain reserved for a later regression run. [Case set](cases.json) · [Pixel 7 observations](pixel-7.json)

| Case | Expected evidence | Observed on the phone | Assessment |
| --- | --- | --- | --- |
| Reviewed emergency kit | `kit.basic-supplies/source/excerpt` | **Reviewed → Show sources (1) → Build A Kit**. The complete displayed excerpt matched the packaged XML. | Reviewed routing and source display passed. |
| Campsite | `0601/body/Method` | **Top 3 related cards** ranked **Choose and use a low-impact campsite** first. Opening it displayed the expected Method paragraph. The entire displayed card body matched the packaged JSON. | Field-card retrieval and passage display passed. |
| Missing reservation code | No supporting passage for the fictional **Juniper Shelf** campground | **Top 3 related cards** offered wilderness campsite, route preparation and campfire-site guidance. Ask displayed neither a code nor an insufficient-evidence message. | The corpus lacks the requested information. Ask identified related cards but did not explain the gap. |

The complete 808-card pack and the reviewed-card source contain zero occurrences of the fictional campground name. A pack without that reservation data cannot supply the requested code. This case exercises how Ask communicates insufficient evidence. No reviewed source or citation appeared for it.

## Reproduce the cases

1. Record the app version, APK SHA-256, device and Android build. The tested APK was **0.1.0-preview.9-debug (16)** on a physical Pixel 7 with Android 17, build `CP3A.261005.002.A1`. Its SHA-256 was `d4a72a4b8c8782bc463d90211b6db96af54b09983a38c469239d3e5b0fe86bd8`. The tested map build and the `29d13fd` baseline share the same Ask implementation, layouts, cards and manifest. A replay on a different build should record its own identity. [Tested source](https://github.com/Unplugged-AI-org/POSA/commit/462420d503d0dd9d735afb4f9edb78c5951d5d63) · [Ask routing](../../../app/src/main/posa/MainActivity.kt) · [Pack inventory](../../../release/public-sample.json)
2. Verify the installed `posa-offline-ask` sample version **2026-12-06.1**, reviewed catalog **2026-11-14.1**, and General Survival Skills **2.0** (808 field cards). The bundled retriever uses Snowflake Arctic Embed M v1.5, upstream revision `e58a8f756156a1293d763f17e3aae643474e9b8a`, and ONNX Runtime Android 1.22.0. The installed APK hash matched the preserved APK; the two card assets and four Snowflake assets in that APK matched the manifest byte hashes. [Snowflake model and index](../../retrieval/indexes/snowflake.npz.json) · [Verified asset hashes](pixel-7.json)
3. Enable airplane mode and turn Wi-Fi off. Confirm there is no active default network and mobile data is inactive. Open a fresh Ask screen before each prompt. On a USB-connected Android test device, `adb shell am force-stop --user current ai.unplugged.posa.debug` followed by launching POSA provides a fresh screen while keeping app data.
4. Enter each prompt from the case set exactly. For the kit, submit **Answer**, tap **Show sources (1)**, and compare the source title and excerpt. For the campsite, submit **Search**, open the expected card, and compare its **Method** text. For the reservation code, submit **Search**, record the status, all result titles, and any message explaining that evidence is absent. Run that last case again from a fresh screen. Leave the held-out prompts unopened for the follow-up.
5. The tested public APK contains the bundled Snowflake embedding model. Its Ask routes are reviewed-card lookup and field-card search. Both missing-evidence trials ran with optional generative models absent. The app offers no model-removal switch or optional generative runtime. A variant with Snowflake removed and a general-document passage/citation route remain untested. The campsite result exercises the cleared field-card passage.

## Community task

Send one sample retrieval failure using the form below. This session's example is the **missing-reservation** row above. Include actual on-screen text so another tester can distinguish a missing passage, a search miss, and a mismatched citation.

```text
Question:
App version and pack version:
Expected source or passage ID and text, if known:
Actual on-screen status, result titles or citation:
Device and connectivity:
```
