# Test the Android preview’s keyword search

Use a computer with Python 3.10+, a JDK (17 or 21), and the Android SDK. Install SDK Platform 36, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK. The phone needs Android 12 or later, a USB connection with debugging enabled, and authorization for that computer. Running `adb devices -l` should list it as `device`. [Android device setup](https://developer.android.com/studio/run/device)

From the benchmark checkout, run this command for a physical phone. Set `--conditions` to what you observed during the run.

```sh
python3 benchmark/android/run.py --kind physical --output my-android.json \
  --conditions "USB connected, phone charging, screen on"
```

The computer downloads the 3.15 MB preview APK from the POSA release and checks its SHA-256. It compiles a small probe, copies it and the APK into a temporary directory on the device, and starts Android Runtime (`app_process`) through ADB. The probe calls the released app’s `FieldGuide.search` using the APK’s own 808-card catalog. The temporary directory is removed after the run. It runs independently of any installed POSA app. The phone can be in airplane mode.

To work fully offline, download the APK beforehand and pass its path with `--apk`. When several devices are connected, select one with `--serial`. For a standard Android emulator, omit `--kind` and the probe records `emulator`. Otherwise the default is `unknown` until the runner identifies the hardware with `--kind`. Use `--suite PATH` to test a frozen alternative set of questions against this APK’s catalog. [Pinned Android APK](https://github.com/Unplugged-AI-org/POSA/releases/download/v0.1.0-preview.2/posa-0.1.0-preview.2-debug.apk)

`my-android.json` records the first three card IDs and on-device elapsed time for each of the 105 scored queries. The three walkthrough examples follow separately. A timer surrounds each reflective search call after the catalog is loaded. Timings exclude ADB transfers and screen rendering. When available, the memory figure is the process-wide resident-memory high-water mark, including startup and catalog loading.

`my-android.device.json` contains the complete run and device report. Upload it using a unique filename and choose **Open as a pull request**. You can check the file locally first. [Upload a device result](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/device-results)

```sh
python3 benchmark/device.py validate my-android.device.json
python3 benchmark/score.py --run my-android.json --reference-run benchmark/retrieval/results/keyword.json
```

To time the installed keyword app from Search to a result, follow the UI measurement procedure. To compare the five embedding models on a phone, use the separate ARM64 CPU runner. [Measure the keyword screen](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/UI.md) · [Measure embedding search](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/embedding/README.md)
