# Time an embedding search on an Android phone

The CPU benchmark reads the same normalized card vectors used in the published Mac run. On the phone, it tokenizes each question, runs the frozen ONNX encoder, normalizes the result, searches all 2,523 windows and ranks the 808 cards by their best window. All five models use two ONNX intra-op threads and one inter-op thread. Each phone run starts its own process and reports the first search separately from the remaining 104 queries. It uses a temporary directory under the Android shell account. It needs USB debugging and Android 12+ on ARM64.

## Build on a computer

Use Linux x86-64 or macOS with the Android SDK Platform Tools, NDK 28.2.13676358, Python 3.10–3.12, and Rust with Cargo. Start from the POSA repository or the tagged benchmark dataset checkout and set `ANDROID_HOME` to your SDK. The build obtains Microsoft's ONNX Runtime Android 1.22.0 AAR from Maven Central and verifies its SHA-256. Rust dependencies, including Hugging Face Tokenizers 0.19.1, are pinned in `Cargo.lock`.

```sh
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
rustup target add aarch64-linux-android
bash benchmark/android/embedding/build.sh work/android-embedding
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r benchmark/requirements.txt
```

## Run one model

Connect and authorize the phone. Choose `granite`, `snowflake`, `e5`, `bge` or `gte`. In a GitHub checkout, [download the selected index](../../retrieval/indexes/README.md) before running the command below. Use its released NPZ with the matching adjacent `.npz.json` manifest. You can also generate a new index with the stock `benchmark/run.py --method MODEL --index-output PATH --output host-run.json` command. Results include the actual index digest so readers can check its provenance. Index construction is done before the timed phone run.

```sh
python benchmark/android/embedding/run.py --model granite \
  --index benchmark/retrieval/indexes/granite.npz --build work/android-embedding \
  --kind physical --output pixel-granite.json
python benchmark/device.py validate pixel-granite.json
```

Add `--conditions 'USB connected, screen on'` if those conditions apply. Each report records observed Android build, CPU, battery and thermal readings when available, model and index hashes, per-question ranks and elapsed times, setup duration, and process-wide peak resident memory. Startup covers loading the benchmark input, index, tokenizer and CPU session. Retrieval timing begins before query tokenization and ends after selecting the top three. Neither includes USB transfers. The benchmark calls the model through a native shell executable. App launch and screen rendering have separate UI measurements.
