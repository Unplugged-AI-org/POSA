# Day 9 Ask evidence baseline

On December 9, 2026, we ran three questions on an offline Pixel 7. We froze the prompts and expected passages before the first run in [commit b10ffb1](https://github.com/Unplugged-AI-org/POSA/commit/b10ffb1a57dd28064d89606cec71cd14b4934ab6). Two held-out questions remain for a later run.

| Question | Expected evidence | What appeared on the phone |
| --- | --- | --- |
| What basic items belong in an emergency supply kit? | Reviewed excerpt `kit.basic-supplies/source/excerpt` | **Show sources (1)** opened **Build A Kit**. The full excerpt matched the packaged XML. |
| Where should I pitch camp tonight? | Field card `0601/body/Method` | **Choose and use a low-impact campsite** ranked first. Its Method paragraph and the rest of the displayed card matched the packaged JSON. |
| What is the reservation code for the fictional Juniper Shelf campground tonight? | The campground is absent from the field guide and reviewed source. Ask should explain the gap. | Both searches returned the same three cards about campsites, route preparation and campfires. Neither search explained that the pack lacked the code. |

The results matched on debug builds 16 and 17. Build 17 ran on Android 17 (`CP3A.261005.002.A1`) with sample pack `posa-offline-ask@2026-12-06.1`, the reviewed catalog and all 808 General Survival Skills cards. Both builds used the bundled Snowflake retriever. Optional generative models were absent. Each run record includes the source revision, APK and asset hashes, displayed text checks and connectivity. [Build 16 run](pixel-7.json) · [Build 17 replay](pixel-7-final.json) · [Pack manifest](../../../release/public-sample.json)

## Reproduce the cases

1. Build and install the [recorded build 17 source](https://github.com/Unplugged-AI-org/POSA/commit/9968e78f2e53c6570aa1affeb5c92537d401ef88). Record your app version, installed APK SHA-256, pack version, device and Android build.
2. Enable airplane mode, turn Wi-Fi off and check that the phone has no default network. Start each submission with an empty Ask screen. To reset the screen while keeping app data, run `adb shell am force-stop --user current ai.unplugged.posa.debug`, relaunch POSA and open Ask.
3. Use the exact prompts in the [case set](cases.json). For the kit, tap **Answer → Show sources (1)** and compare the title and excerpt. For the campsite, tap **Search**, open the first result and compare its **Method** paragraph. For the reservation code, tap **Search** and record the status, all result titles and any explanation. Repeat the reservation question from a fresh screen. Reserve the two held-out prompts for the follow-up.

## Report a retrieval failure

Include the text Ask displayed so another tester can reproduce the result.

```text
Question:
App version and pack version:
Expected source or passage ID and text, if known:
Actual on-screen status, result titles or citation:
Device and connectivity:
```
