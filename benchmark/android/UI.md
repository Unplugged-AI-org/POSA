# Time the POSA Android search screen

This test opens the installed POSA debug preview on an unlocked Android device. It measures two scored full-sentence queries that produce the empty state in the released keyword search, and a separate positive walkthrough. The query `shelter` returns 129 cards. The first is `0821`, **Assess your shelter needs and prepare a campsite**.

Use the Android SDK and Java setup from the [Android benchmark guide](README.md). Connect the device, turn on USB debugging, and open the Ask screen once. The installed APK must match the published preview’s SHA-256. Start with a complete keyword run from the same device and Android version. The test checks that run’s input hashes, hardware model and APK identity before measuring.

```sh
python3 benchmark/android/run.py --kind physical --output phone-keyword.json
python3 benchmark/android/ui.py --run phone-keyword.json --output phone-ui.json
python3 benchmark/device.py report --run phone-keyword.json --timings phone-ui.json --output phone-with-ui.device.json
python3 benchmark/device.py validate phone-with-ui.device.json
```

The defaults are five process-cold launches, 20 warm scored searches and 20 warm `shelter` searches. Adjust `--cold` or `--warm` for a different number of observations. The runner force-stops only POSA before each cold launch and preserves its saved data. It builds a temporary test JAR, runs it using Android’s shell UI Automator, and removes it when finished.

| Sample | Start | Endpoint |
| --- | --- | --- |
| Cold, alternating `q01` and `n01` | The on-device test issues an activity launch after force-stopping POSA. This includes automated text entry and the tap. | The accessibility tree exposes the visible empty-state text. |
| Warm, alternating `q01` and `n01` | The test begins a stationary touchscreen down/up gesture on Search with the query already entered. | The accessibility tree exposes the visible empty-state text. |
| Warm, `shelter` walkthrough | The same Search gesture after the previous result has been cleared. | The top card’s expected title becomes visible in the accessibility tree. The test also checks the displayed match count. |

The on-device clock covers input dispatch and Android accessibility observation. The test checks POSA’s nodes at five-millisecond polling intervals plus IPC and scheduler time. Display scanout, human typing, and network activity are outside the warm interval. Each sample records the dispatch duration as well as the end-to-end observation. The warm values for empty searches and positive searches are separate.

Where Android permits it, the report records the operating system’s process-wide resident-memory high-water mark for the last launched POSA app process, including its UI and catalog setup. The separate retrieval runner opens the release classes in its own ART process and measures memory in that process. The supplemental timing file is tied to its complete native run by SHA-256.

## Verify semantic top-three search in the installed app

Install the POSA debug APK on a test phone or emulator. Turn on airplane mode, turn off Wi-Fi, and leave the device awake and unlocked. Use Python 3.10 or later and pass the installed APK file so the runner can verify its SHA-256. The runner restarts POSA and preserves app data. A new profile also lets it record the first-use welcome screen.

```sh
python3 benchmark/android/semantic_ui.py --apk app/build/outputs/apk/debug/app-debug.apk --reference-run benchmark/ask/day-12/host-reference.json --output ask-ui.json
```

Use `--serial SERIAL` to select a device and `--user ID` to select the active test profile. The probe submits all 105 frozen prompts and compares the three displayed card IDs, in order, with the Day 12 host reference. It also compares the presence of each evidence notice and records the visible message or `null`. To replay Day 4 or Day 10, omit `--reference-run` to use the original Snowflake rankings. The probe also opens the first campsite result and the reviewed emergency-kit source.

Timing starts immediately before the Search tap and stops when the first result title becomes visible in Android’s accessibility tree. The first search includes model setup. The warm median and p95 use the remaining 104 searches. The probe reads the notice and remaining titles after it stops the timer. [Day 10 Pixel 7 measurements](../ask/day-10/README.md#full-pixel-7-benchmark)
