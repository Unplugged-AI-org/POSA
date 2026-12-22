# Test offline search in POSA

You can check how Ask ranks cards on your computer. To try the questions with the current source, use a phone or emulator running Android 11 or newer. Both examples use the public sample that ships with POSA.

## Run the focused test

Follow [Build and install](README.md#build-and-install) for the Android toolchain and clone commands. Start on `main` and stay online the first time so Gradle can fetch its dependencies.

For map changes, see the [Android 11 tracking checks](benchmark/compatibility/android-11/README.md) and the [Build 30 trail tests](benchmark/compatibility/build-30/README.md). The latter cover simulated routes, drift at rest, camera movement and offline recording.

Run this from the repository root before the full build. It skips the map, model and search index. Building the APK later prepares about 390 MB of [map and search assets](release/public-sample.json).

```sh
./gradlew :app:testDebugUnitTest --tests 'ai.unplugged.posa.SnowflakeResultsTest'
```

Look for `BUILD SUCCESSFUL`. Open `app/build/reports/tests/testDebugUnitTest/index.html` and check that **5 tests passed**. If setup fails, record the first failing command, its error, your tool versions and how long you spent getting there.

[SnowflakeResultsTest](app/src/test/java/ai/unplugged/posa/SnowflakeResultsTest.kt) feeds fixed scores to [SnowflakeResults](app/src/main/posa/SnowflakeResults.kt). Two tests check that the storage card ranks third and that the zipper question triggers a notice. On Android, [SnowflakeSearch](app/src/main/posa/SnowflakeSearch.kt) computes the scores from your question and [MainActivity](app/src/main/posa/MainActivity.kt) displays the results. The JVM test skips those steps.

## Try the two questions offline

1. Finish the [debug build and installation](README.md#build-and-install). Record the commit with `git rev-parse HEAD` and the pack’s top-level `id` and `version` in [public-sample.json](release/public-sample.json) from that checkout.
2. On the device, turn on airplane mode and turn off Wi-Fi. Open POSA and tap **Open Ask** if the welcome screen appears. Skip location access and map downloads.
3. Paste each question into an empty question box and tap **Search**. Record the status, any notice and the result titles in order. Tap a title to inspect the passage, then **Back to results**. Clear the question before the next search.

**Sleeping bag storage**

> After our trip, should I keep my sleeping bag tightly stuffed all summer?

Look for **Store a sleeping bag** in the top three. Its [field guide](app/src/main/assets/cards/field-guide.json) entry `0118/body/Goal` reads “Put your sleeping bag away dry and uncompressed in a cool, ventilated area.” If the pack contains that passage and Ask leaves it out of the results, report a **retrieval miss**.

**Tent zipper repair**

> My tent door zipper teeth look fine, but its slider has split. How can I identify the correct replacement slider size and fit it to the zipper?

The sample lacks instructions for sizing and fitting the slider. This is a **coverage gap** ([case `n02`](benchmark/retrieval/data/no-answer.jsonl)). Expect “The offline guide couldn’t find a passage that answers this question.” Related cards may still appear. Record whether the notice appeared.

## Report a problem

Send one question to the **POSA maintainers** through the [Ask retrieval or coverage issue form](https://github.com/Unplugged-AI-org/POSA/issues/new?template=ask-retrieval.yml). If the form is unavailable, open a [new issue](https://github.com/Unplugged-AI-org/POSA/issues/new) with the headings in the [worked report](benchmark/contributors/day-21/README.md). If you can’t verify whether the pack contains an answer, choose **Unsure**. A notice alone cannot establish coverage.

Include the question and constraints, app and pack versions, device and Android version, connectivity, expected passage if known and what appeared. Use a reproducible public example and omit personal locations, trip notes, account details and device identifiers.

[Worked report and replay](benchmark/contributors/day-21/README.md) · [Original setup check](benchmark/contributors/day-20/README.md) · [Contribute a benchmark model or dataset change](benchmark/CONTRIBUTING.md)
