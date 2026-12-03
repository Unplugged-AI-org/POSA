# Run POSA Bench on your device

Run the same retrieval test on a phone, laptop, or single-board computer and post the resulting JSON to Hugging Face. Every report includes the ranked cards for each question, the model or keyword method, the suite identity, and the device and runtime used. For an Android phone, you can start with the keyword method or try a CPU embedding model. [Browse device reports](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/main/benchmark/retrieval/device-results) · [Upload a report](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/device-results)

The physical Pixel 7 results include all five CPU embedding models plus a separate measurement of the installed keyword app. [Pixel 7 measurements](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/README.md#physical-google-pixel-7)

## Quick start on Android

**With a computer and USB debugging**, you can time the keyword search from the released POSA APK on the phone. From the dataset checkout on your computer, run `python3 benchmark/android/run.py --kind physical --output my-android.json`. It produces the raw rankings and `my-android.device.json` for upload. The Android guide lists the SDK tools and offline option. [Run the Android keyword engine](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/README.md)

**With just the phone**, install Termux, open it and run the commands below. These measure the Python keyword implementation on the phone. `getprop` reads the public manufacturer, model, and Android release. [Termux installation](https://github.com/termux/termux-app#installation)

```sh
pkg install git python
git clone --depth 1 --branch v0.4.0 https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench
cd posa-retrieval-bench
python benchmark/device.py run --kind physical \
  --device "$(getprop ro.product.manufacturer) $(getprop ro.product.model)" \
  --os "Android $(getprop ro.build.version.release)" --conditions 'Termux' \
  --output my-phone-keyword.json -- --method keyword
python benchmark/device.py validate my-phone-keyword.json
```

To open the result in Android's file picker, run `termux-setup-storage`, grant the requested access, and copy the file with `cp my-phone-keyword.json ~/storage/downloads/`. Then use the upload link below. If you use an emulator, choose `--kind emulator` and give its system image and model profile.

## Test an embedding model

Run the following **on the hardware you want to measure**. Use a Python 3.10–3.12 environment on Linux or macOS with CPU wheels for your architecture. Clone the `v0.4.0` dataset as above, then run the commands from its directory. Replace the model label after `--device` with the make and model of your hardware. The first model run downloads the pinned weights, builds that model’s index over the cards, then times the queries.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r benchmark/requirements.txt
python benchmark/device.py run --kind physical --device 'Your hardware model' \
  --output my-device-granite.json -- --method granite
python benchmark/device.py validate my-device-granite.json
```

Choose `bge`, `e5`, `granite`, `gte`, or `snowflake`. For a contributed Sentence Transformers model, install its documented dependencies and replace `--method granite` with `--model-config path/to/model.json`. For changed questions, put `--suite path/to/manifest.json` **before** the `--` separator and use the same `--suite` when validating. [Model setup and example recipe](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/CONTRIBUTING.md#add-a-model-or-change-its-instructions)

**On an ARM64 Android phone with USB debugging**, the native CPU runner uses the same five checkpoints and per-model card indexes as the desktop benchmark. It copies the selected model and index over USB, then tokenizes, encodes, and ranks every query on the device. The guide includes the build and run commands. [Run an embedding model on Android](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/embedding/README.md) · [Download a prepared index](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/v0.4.0/benchmark/retrieval/indexes)

## Read a device report

| Measurement | How to compare it |
| --- | --- |
| Accuracy | The official suite uses 808 cards, 100 answerable questions, and five unsupported questions. Compare any changed suite with runs that use the same manifest. |
| Query latency | The direct runner takes one elapsed time for each scored query after index setup. Read the first query separately from the median and p95 of the remaining 104. These times cover query encoding and retrieval. |
| UI latency | A separately instrumented native app can report the interval from submitting the query to the visible result or empty state. Record the build, start/end events, and cold or warm state with the raw samples. |
| Footprint | The direct embedding runner records vector dimensions and serialized index size. It reports weight and tokenizer bytes for the built-in ONNX models and sampled process RSS when available. A missing value means unmeasured. |
| Hardware | Use the device model, OS version, runtime, threads, and relevant test conditions when comparing results. A hosted notebook times the hosted machine. Use `--kind virtual` for a VM or `--kind emulator` for an emulator. |

## Submit from a different native runtime

If you run an embedding model in your own mobile app, export one ranked card-ID list for every question, with an empty list for each abstention. Use the Android harness's raw run as an example. Its `inputs` identify the exact corpus and questions, `settings` identify the model and runtime, `environment` identifies the observed platform and processor, and `device_capture` identifies the device, kind, OS, artifact, artifact SHA-256, and source revision. You can include `native_search_ms` on every prediction to report engine latency. Include any custom search threshold and prompts in `settings`.

```sh
python3 benchmark/device.py report --run native-run.json --output my-native-device.json
python3 benchmark/device.py validate my-native-device.json
```

To include UI timing, save a JSON object with `scope` set to `native_ui`. Give its `procedure` the start and end events you measured, and set `run_sha256` to the output of `python3 benchmark/device.py digest native-run.json`. Each item in `samples` needs a scored `query_id`, a `phase` (`cold`, `first_after_setup`, or `warm`), and its measured `elapsed_ms`. Pass that file to `report` using `--timings ui-samples.json`. Validation checks its run identity and recomputes the summary by phase.

## Post a result to Hugging Face

1. Validate the report. A reviewer can repeat `python benchmark/device.py validate path/to/report.json` from the same release. Validation recomputes the scores and timing summaries from the supplied data. Hardware and test conditions are reported by the contributor.
2. Give the JSON a unique filename such as `your-handle-device-method-2026-12-03.json`. Use a hardware model name you can share publicly. Keep device serial numbers, account names, and private paths out of the report.
3. Sign in to Hugging Face, open the device results upload page, add the file, and select **Open as a pull request**. In the description, give the device, method, runtime, and any conditions that affected measurement. Merged reports appear in the public directory. [Upload a device report](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/device-results)

To submit the same file from a computer with the Hugging Face CLI, use these commands.

```sh
hf auth login
report=your-handle-device-method-2026-12-03.json
hf upload UnpluggedAI/posa-retrieval-bench "$report" "benchmark/retrieval/device-results/$report" --repo-type dataset --create-pr
```

For a custom model, link its pinned recipe or include it in the pull request. For a custom suite, publish its frozen files and report together on your own dataset, then link its pinned revision in the community discussion. [Contributor guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/CONTRIBUTING.md) · [Community discussions](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/discussions)
