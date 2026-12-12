# Day 12 offline Ask replay

On the offline Pixel 7, **Store a sleeping bag** appeared third, and opening it showed the full bundled storage card. Ask displayed “The offline guide couldn’t find a passage that answers this question.” above the three related cards for the tent-zipper question. The phone ran Android 17 with debug preview.12 (20), airplane mode on, Wi-Fi off and no default network. [Pixel evidence, APK hash and frozen prompts](pixel-7-follow-ups.json)

The phone matched all 105 host predictions for the order of the three cards and the presence of the notice. Across 100 answerable questions, an accepted card ranked first 97 times and appeared in the first three all 100 times. All five unsupported controls produced the notice. No answerable control produced it. [Pixel suite](pixel-7-full-suite.json) · [Host reference](host-reference.json) · [Frozen questions](../day-09/cases.json)

The app gives the best-matching passage 75% of each card’s score and its opening passage 25%. The opening passage includes the card’s goal and method. A notice appears when the best card scores below 0.45 and the three displayed scores average below 0.36. The team used the published suite and the earlier held-out storage and shuttle questions to select and check the rule. The counts describe this known English sample set. Accuracy on new prompts awaits an independent evaluation. Twenty of the 105 ordered result lists changed from the Day 10 baseline. [Day 10 Pixel results](../day-10/README.md)

## Reproduce on the host

Install the pinned benchmark requirements and download the Snowflake index to the documented path. From the repository root, run the following commands. The first command also uses the pinned Snowflake query encoder and tokenizer. [Index setup](../../retrieval/indexes/README.md)

```sh
python3 benchmark/ask/day-12/replay.py --output day-12-host.json
python3 benchmark/score.py --run day-12-host.json --reference-run benchmark/ask/day-12/host-reference.json
```

## Verify on Android

Run the 105-question UI replay on the installed debug build. It compares both the displayed card order and the presence of a notice for each search. Also submit the held-out storage question and open the third card. Its goal begins “Put your sleeping bag away dry and uncompressed in a cool, ventilated area.” Record the visible notice for the zipper question. [Android procedure](../../android/UI.md#verify-semantic-top-three-search-in-the-installed-app)
