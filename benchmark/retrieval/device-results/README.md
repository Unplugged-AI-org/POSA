# Community device results

Each submitted JSON file contains a run on the official POSA test suite, its device information, ranked card IDs, and timing measurements. Open a file to inspect the hardware, runtime and timing scope. Contributors can submit physical, emulator and virtual-machine runs. Use the recorded device kind and timing scope when comparing measurements.

| Worked report | Search measured | Warm median / p95 |
| --- | --- | ---: |
| [MacBook Air M1, physical](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/retrieval/device-results/macbook-air-m1-granite.json) | IBM Granite, CPU query encoding and card ranking using a prepared index | 20.95 / 40.69 ms |
| [Android 12, ARM64 emulator](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/retrieval/device-results/android12-emulator-keyword.json) | Released Android keyword engine, search call after catalog setup | 0.46 / 0.92 ms |

Each of the two runs above used all 105 queries and matched its published reference rankings. The warm figures use the 104 queries after the first.

## Physical Google Pixel 7

One physical Google Pixel 7 (GS201) ran Android 17, API 37. For each embedding model, the benchmark used its own frozen tokenizer, ONNX weights and prepared card index. All query tokenization, encoding and ranking took place on the phone’s CPU. Each model completed the same 100 answerable questions and five unsupported questions in one pass. Warm times use the last 104 queries. The 50 ms column counts answerable questions where an accepted card appeared in the top three and that particular query finished within 50 ms, including the first query. All five embedding methods returned three cards on every unsupported question.

| Method | First / 100 | Top three / 100 | Top three within 50 ms / 100 | Warm median | Warm p95 | M1 rankings matched / 105 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Snowflake Arctic M v1.5](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-snowflake.json) | 97 | 100 | 99 | 32.34 ms | 38.05 ms | 105 |
| [Alibaba GTE small](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-gte.json) | 91 | 99 | 99 | 17.73 ms | 20.65 ms | 105 |
| [BAAI BGE small v1.5](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-bge.json) | 89 | 98 | 98 | 20.34 ms | 23.82 ms | 105 |
| [Microsoft E5 small v2](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-e5.json) | 89 | 97 | 97 | 18.32 ms | 21.28 ms | 105 |
| [IBM Granite 30M](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-granite.json) | 87 | 95 | 95 | 9.38 ms | 11.16 ms | 105 |
| [Released keyword search](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-keyword.json) | 0 | 0 | 0 | 0.40 ms | 0.80 ms | 105 |

[Run the embedding benchmark](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/embedding/README.md) · [Prepared card indexes](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/v0.4.0/benchmark/retrieval/indexes)

### Model loading and peak memory

Each model started a new native process. Setup covers parsing the test specification and loading the host-prepared index, tokenizer and ONNX session. Each memory reading is the operating system’s resident-memory high-water mark for that process, including setup and all 105 searches. Android recorded thermal status 0 before and after each pass.

| Model | Setup | First query after setup | Peak process RSS |
| --- | ---: | ---: | ---: |
| Snowflake | 352.4 ms | 100.97 ms | 238.1 MiB |
| GTE | 429.1 ms | 32.20 ms | 257.3 MiB |
| BGE | 361.3 ms | 39.82 ms | 255.9 MiB |
| E5 | 383.7 ms | 35.45 ms | 255.9 MiB |
| Granite | 392.8 ms | 49.93 ms | 235.9 MiB |

### Installed app UI

| Released keyword app | Repetitions | Median | p95 |
| --- | ---: | ---: | ---: |
| Process-cold launch through first empty state, including automated entry and tap | 5 | 3.912 s | 3.942 s |
| Warm Search tap through empty state | 20 | 61.91 ms | 92.55 ms |
| Warm `shelter` tap through first visible card | 20 | 106.27 ms | 119.16 ms |

The warm empty-state samples alternate two full questions, `q01` and `n01`. In all 20 positive walkthroughs, `shelter` returned 129 cards, with card `0821` first. UI timing stops when the expected visible element appears in Android’s accessibility tree. Cold timing includes automated text entry after launching the process on an already-onboarded device. The final app process reached **929.0 MiB** peak resident memory across launch and warm tests. [Raw UI and keyword samples](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-keyword.json) · [Repeat the UI test](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/UI.md)

## Submit a run

To add yours, generate and validate a report, give it a unique filename, and upload it here as a pull request. For a custom question set, share the report alongside the frozen suite in your own dataset and link the experiment in a discussion. [Device testing guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/DEVICE_TESTING.md) · [Upload a device result](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/device-results) · [Discuss a device run](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/discussions/new)
