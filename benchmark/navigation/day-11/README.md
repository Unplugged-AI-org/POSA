# Day 11 · Returning to an unsent Ask draft

On December 11, an offline Pixel 7 showed the same unsent question after returning from Map and Field Kit. The selected place had no action to open guidance in Ask, and the saved checklist had no action to attach it to Ask. [Phone record](pixel-7.json) · [Test cases](cases.json)

| Walkthrough | Result on the phone |
| --- | --- |
| Map areas, before downloading Downtown Pittsburgh | The screen said **Download both files to use this area offline.** Place search was hidden and **Open downloaded map** was disabled. Back returned to Pennsylvania map, then to the draft in Ask. |
| Map areas, with the pack installed | Ask’s **Open Map** button opened Pennsylvania map. Place search was under **Map areas**. **Fort Pitt Museum** returned one match, and the selected map showed the same name and coordinates (40.44068, −80.00966). Back returned to the search result, Pennsylvania map, then Ask. Reopening Map showed Pennsylvania map with no selected place. |
| Field Kit | **Pittsburgh overnight** showed two unfinished tasks and zero missing items. Android Back and the checklist’s **Back** button both returned to the draft. [Sample checklist](kit-sample.png) |

Ask showed the original text and no answer on each return. The missing actions prevented checks of the attached context, automatic submission on attachment, context removal, and return from Ask to the selected place or checklist. [Ask after returning from Map](ask-return.png)

## Repeat on preview.10

Use preview.10 (version code 19). The test ran on Android 17, build `CP3A.261005.002.A1`. The installed APK matched the Day 10 SHA-256. The phone had airplane mode on, Wi-Fi off and no default network at all 24 recorded screens. Wi-Fi was enabled between runs to download the pack. [Tested APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.10) · [APK source](https://github.com/Unplugged-AI-org/POSA/commit/7b07ae3f54efea96d28c98f8b95610fb9bceed32)

1. **Map without a pack.** Start offline in a test profile without the Pittsburgh pack. Type `What should I pack for Juniper Shelf` in Ask and leave it unsent. Tap **Open Map → Map areas**, check the download message, and press Android Back twice. Compare the text in Ask with the original draft.
2. **Map with a pack.** In **Map areas**, turn on Wi-Fi and tap **Download area**. Wait for **Ready offline. Map and place index verified.** Turn Wi-Fi off, confirm there is no default network, and return to Ask. From the draft, tap **Open Map → Map areas**, enter **Fort Pitt Museum**, then tap **Search places**. Select the match and inspect the available actions. Press Android Back three times to reach Ask. [Pittsburgh pack manifest](../../../tools/map-packs/pittsburgh/manifest.json)
3. **Saved checklist.** From the unsent draft, tap **Open Field Kit → Trips → Pittsburgh overnight**. Use the Day 7 sample trip with the headlamp marked **Available**. Inspect the checklist for an attachment action, then return to Ask. Repeat once to check both the in-app and Android Back buttons. [Sample trip setup](../../field-kit-pixel-7/README.md) · [Headlamp update](../../field-kit-pixel-7/day-8/README.md)

## Day 12 retest

- **Map.** Verify that Ask opens place search directly, guidance in Ask identifies the selected museum, and returning opens that museum on the downloaded map. Repeat the no-pack check.
- **Field Kit.** Attach one of two named trips to Ask. Set the other trip as the most recently opened trip in the test setup, then use the return action. Check the trip name and tasks.
- **Both attachments.** Check the draft text before and after attaching. On a second run, remove the attachment before submitting. Verify that the context disappears, the draft remains, and Ask waits for the tester to submit.

**Community check.** On preview.10, type a short draft in Ask, tap **Open Map**, then press Back. Report your app version and whether your draft is still there.
