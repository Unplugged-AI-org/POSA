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

Install the new POSA debug APK in a clean Android test profile or disposable emulator. Turn on airplane mode, turn off Wi-Fi, and leave the device awake and unlocked. Run the probe before opening Ask for the first time to capture onboarding. Pass the APK you installed so the probe can check its SHA-256.

```sh
python3 benchmark/android/semantic_ui.py --apk app/build/outputs/apk/debug/app-debug.apk --output ask-ui.json
```

For an emulator or a particular USB device, add `--serial SERIAL`. For an APK installed in a visible Android test profile, add `--user ID` to select that profile for package verification and activity launch. The probe enters each of the 105 frozen questions through Ask and maps the visible result titles, in order, to their catalog IDs. It checks every list against the published Snowflake reference, opens a related card, and opens the reviewed emergency-kit source. A separate walkthrough checks the three results for “Where should I pitch camp tonight?” and opens the first card. The report records the device kind, Android build, power and thermal conditions, offline checks, whether the welcome screen was observed, APK digest, and raw timings. The first search follows a process restart. The warm median and p95 use the following 104 searches. Timing starts immediately before the Search tap and ends when the first result title appears in Android's accessibility tree.
