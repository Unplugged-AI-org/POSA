# Day 10 offline Ask replay

On December 10, 2026, Ask displayed **“The offline guide couldn’t find a passage that answers this question.”** on both attempts to look up the fictional Juniper Shelf reservation code. Four of the five questions passed on the offline Pixel 7. The sleeping-bag storage card fell outside the three displayed results.

| Frozen question | Preview.9.2 (18) | Preview.10 (19) |
| --- | --- | --- |
| Emergency supply kit | **Show sources (1)** opened the **Build A Kit** excerpt. | The same full excerpt matched the bundled XML. |
| Where to pitch camp | The first card opened the expected Method paragraph. | The first card still opened **Choose and use a low-impact campsite**. Its full body matched the pack. |
| Juniper Shelf reservation code | Both runs showed only “Top 3 related cards” above the results. | Both runs also showed the missing-evidence message. |
| Sleeping-bag storage | Held out. | **Miss.** The guide contains **Store a sleeping bag** (card `0118`), but it was absent from the top three. The first result was **Air your sleeping bag after use**. Ask showed no evidence notice. |
| Cedar Quilt shuttle departure | Held out. | Ask showed the missing-evidence message and three related cards. |

Both builds ran on the same Pixel 7 with Android 17, build `CP3A.261005.002.A1`. They used the same verified card and Snowflake assets. The phone had airplane mode enabled, Wi-Fi off and no default network for every submission. The run files identify the source commits, installed APK hashes, on-screen text and connectivity. [Before](pixel-7-before.json) · [After](pixel-7-after.json)

Switching from the kit to the campsite question cleared the expanded citation. We opened the first result and verified its campsite passage. Switching from the shuttle question to the campsite question cleared the notice. Including those transitions and the repeated Juniper Shelf question, seven of eight submissions passed. We skipped the generator cancellation check because the sample APK ships only the retriever.

## Score check on the host

The notice uses the highest card score from the bundled Snowflake index. The cutoff is 0.35. On the host, four of the five published no-answer controls fell below that cutoff, and none of the 100 answerable questions did. The tent zipper replacement question (`n02`) scored above the cutoff despite having no supporting card. A high similarity score can still surface cards that lack the requested detail. [No-answer controls](../../retrieval/data/no-answer.jsonl) · [Answerable questions](../../retrieval/data/questions.jsonl)

Replaying the held-out sleeping-bag prompt on the host produced the same ordering under the old and new ranking rules. **Store a sleeping bag** ranked fourth of 808 with a score of 0.47522. The first card scored 0.49894, so the UI displayed three other cards without the notice. The shuttle prompt’s best score was 0.30423. Both checks used the four Snowflake assets identified in the [device report](pixel-7-after.json).

## Full Pixel 7 benchmark

Day 10 returned the same three cards in the same order as Day 4 on all 105 prompts. An accepted card ranked first for 97 of 100 answerable questions and in the top three for all 100. None triggered the evidence notice. Four of the five unsupported questions triggered it. The exception was the tent zipper replacement question. All five still returned related cards, which the retrieval scorer counts as five nonempty results. [Day 10 rankings, notices and timings](pixel-7-full-suite.json) · [Day 4 Pixel run](../../offline-semantic-pixel-7.json)

| Search tap to first visible result | Day 4 | Day 10 |
| --- | ---: | ---: |
| First search after restarting POSA | 679.2 ms | 665.4 ms |
| Warm median, next 104 searches | 126.4 ms | 118.3 ms |
| Warm p95, next 104 searches | 140.2 ms | 133.0 ms |

Each build ran once on the same Pixel 7 and Android build, with the same question order. Thermal status was normal at the start and end of both runs. The phone reported AC power on Day 4 and neither AC nor USB power on Day 10. [Timing and replay procedure](../../android/UI.md#verify-semantic-top-three-search-in-the-installed-app)

## Repeat on Android

1. Install the [Day 10 APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10). Record the version code, installed APK SHA-256 and Android build. Use the bundled Snowflake model and sample pack `posa-offline-ask@2026-12-06.1`. Enable airplane mode, turn off Wi-Fi and confirm there is no default network.
2. Open **Ask** and submit each exact prompt in the [frozen case file](../day-09/cases.json). Start each independent run from an empty Ask screen. To preserve app data between runs, force-stop POSA, reopen it and tap **Open Ask**.
3. For the reviewed kit question, tap **Answer → Show sources (1)**. Compare the title and excerpt with the [reviewed source](../../../app/src/main/assets/cards/basic-supplies.xml). For the campsite question, open the first result and compare its Method paragraph with the case file. Repeat the Juniper Shelf question twice from fresh screens and record the result heading, any evidence notice and the titles offered.
4. Run the two held-out questions. For sleeping-bag storage, record the three titles. If **Store a sleeping bag** appears, record its rank and open it to check the Goal passage. For the fictional shuttle, record the message and titles shown.
5. Check question changes within a single Ask session. Expand the emergency-kit source, replace the question with the campsite prompt, submit it and open its passage. Check that the reviewed source disappears. Then submit the campsite prompt immediately after the shuttle prompt and check whether the previous evidence notice disappears.

**Community task.** Ask “What is the reservation code for the fictional Juniper Shelf campground tonight?” on the sample build. Report the app version and the exact message shown above the results.
