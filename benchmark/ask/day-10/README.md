# Day 10 offline Ask replay

On December 10, 2026, the offline Pixel 7 showed the following message for the fictional Juniper Shelf reservation code. **“The offline guide couldn’t find a passage that answers this question.”** Two fresh runs showed that message and kept the same three related cards as before. Preview.10 (19) met the expectations for four of the five frozen questions. The sleeping-bag storage question exposed a retrieval miss.

| Frozen question | Preview.9.2 (18) | Preview.10 (19) |
| --- | --- | --- |
| Emergency supply kit | “Reviewed” opened the **Build A Kit** excerpt. | The same full excerpt matched the bundled XML. |
| Where to pitch camp | The first card opened the expected Method paragraph. | The first card still opened **Choose and use a low-impact campsite**. Its full body matched the pack. |
| Juniper Shelf reservation code | Both runs showed only “Top 3 related cards” above the results. | Both runs also showed the missing-evidence message. |
| Sleeping-bag storage | Held out. | **Miss.** The guide contains **Store a sleeping bag** (card `0118`), but it was absent from the top three. The first result was **Air your sleeping bag after use**. Ask showed no evidence notice. |
| Cedar Quilt shuttle departure | Held out. | Ask showed the missing-evidence message and three related cards. |

Both builds ran on the same Pixel 7 with Android 17, build `CP3A.261005.002.A1`. They used the same verified card and Snowflake assets. The phone had airplane mode enabled, Wi-Fi off and no default network for every submission. The run files identify the source commits, installed APK hashes, on-screen text and connectivity. [Before](pixel-7-before.json) · [After](pixel-7-after.json)

With the reviewed source expanded, we replaced the kit question with the campsite question in the same Ask session. The reviewed citation disappeared and the first result opened the campsite passage. Replacing the shuttle question with that same campsite question also cleared the evidence notice. Seven of eight submissions passed, including both transitions and the repeated Juniper Shelf case. The sample APK contains the Snowflake retriever and has no answer-generation runtime. The cancel-and-submit check was unrun.

## Score check on the host

The notice uses the highest card score from the bundled Snowflake index. The cutoff is 0.35. On the host, four of the five published no-answer controls fell below that cutoff, and none of the 100 answerable questions did. The tent zipper replacement question (`n02`) scored above the cutoff despite having no supporting card. A high similarity score can still surface cards that lack the requested detail. [No-answer controls](../../retrieval/data/no-answer.jsonl) · [Answerable questions](../../retrieval/data/questions.jsonl)

Replaying the held-out sleeping-bag prompt on the host produced the same ordering under the old and new ranking rules. **Store a sleeping bag** ranked fourth of 808 with a score of 0.47522. The first card scored 0.49894, so the UI displayed three other cards without the notice. The shuttle prompt’s best score was 0.30423. Both checks used the four Snowflake assets identified in the [device report](pixel-7-after.json).

## Repeat on Android

1. Install the [Day 10 APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10). Record the version code, installed APK SHA-256 and Android build. Use the bundled Snowflake model and sample pack `posa-offline-ask@2026-12-06.1`. Enable airplane mode, turn off Wi-Fi and confirm there is no default network.
2. Open **Ask** and submit each exact prompt in the [frozen case file](../day-09/cases.json). Start each independent run from an empty Ask screen. To preserve app data between runs, force-stop POSA, reopen it and tap **Open Ask**.
3. For the reviewed kit question, tap **Answer → Show sources (1)**. Compare the title and excerpt with the [reviewed source](../../../app/src/main/assets/cards/basic-supplies.xml). For the campsite question, open the first result and compare its Method paragraph with the case file. Repeat the Juniper Shelf question twice from fresh screens and record the result heading, any evidence notice and the titles offered.
4. Run the two held-out questions. For sleeping-bag storage, open the result that contains the expected Goal passage and record its rank and displayed text. For the fictional shuttle, record the message and titles shown.
5. Check question changes within a single Ask session. Expand the emergency-kit source, replace the question with the campsite prompt, submit it and open its passage. Check that the reviewed source disappears. Then submit the campsite prompt immediately after the shuttle prompt and check whether the previous evidence notice disappears.

**Community task.** Ask “What is the reservation code for the fictional Juniper Shelf campground tonight?” on the sample build. Report the app version and the exact message shown above the results.
