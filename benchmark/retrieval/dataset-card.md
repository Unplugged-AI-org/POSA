---
pretty_name: POSA Card Retrieval Benchmark
language:
- en
license: apache-2.0
task_categories:
- text-retrieval
tags:
- benchmark
- embeddings
- offline-search
configs:
- config_name: questions
  default: true
  data_files:
  - split: test
    path: benchmark/retrieval/data/questions.jsonl
- config_name: no_answer
  data_files:
  - split: test
    path: benchmark/retrieval/data/no-answer.jsonl
- config_name: cards
  data_files:
  - split: corpus
    path: app/src/main/assets/cards/field-guide.json
---

# POSA Card Retrieval Benchmark

Find the field card that answers a reader’s question. Five embedding models and the Day 2 keyword control search 808 cards for 100 answerable questions and five no-answer controls. Release **v0.4.0** adds measurements from a physical Pixel 7 for all five embedding models, the released keyword engine, and the keyword app’s search screen.

## Run or contribute

| What you want to do | Where to start |
| --- | --- |
| Compare the five embedding models | Sign in to Colab and choose **Run all**. The notebook runs Snowflake, GTE, BGE, E5 and Granite on all 105 queries and checks each model’s rankings against its published result. You can also download the notebook for local Jupyter. [Open in Colab](https://colab.research.google.com/#fileId=https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/benchmark/retrieval/run.ipynb) · [Notebook on Hugging Face](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/benchmark/retrieval/run.ipynb) |
| Add or change a model | Copy a JSON recipe, set the model revision and prompts, run it, and submit the ranked results in a pull request. [Model recipe](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/models/minilm-l6-v2.json) · [Contributor guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/CONTRIBUTING.md) |
| Add a question or change a label | Edit a copy of the data and freeze it under a new name and version. Share the resulting suite and run, or propose a change to a future official edition. [Worked test edit](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/CONTRIBUTING.md#add-a-question-or-correct-a-label) · [Propose a change](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/discussions/new) |
| Test on a device and post results | Run on your hardware and submit a report with the ranked cards, device model, software, and query timings. [Device testing guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/DEVICE_TESTING.md) · [Community device results](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/main/benchmark/retrieval/device-results) |

## Baselines

The table ranks embedding models by first-place hits, then by top-three hits. The keyword control is listed last. Each method searched all 808 cards for the same queries. The E5, GTE and Granite encoders used the FP32 ONNX weights published by their respective model authors. The earlier BGE, Snowflake and keyword measurements come from the original release. [Original runner and results](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/v0.1.0) · [Models and reproduction commands](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/README.md)

| Method | First / 100 | Top three / 100 | Topic first / top three (50) | Detail first / top three (50) | False returns / 5 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [Snowflake Arctic Embed M v1.5](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/snowflake.json) | 97 | 100 | 50 / 50 | 47 / 50 | 5 |
| [Alibaba GTE small](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/gte.json) | 91 | 99 | 47 / 49 | 44 / 50 | 5 |
| [BAAI BGE small en v1.5](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/bge.json) | 89 | 98 | 47 / 49 | 42 / 49 | 5 |
| [Microsoft E5 small v2](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/e5.json) | 89 | 97 | 47 / 49 | 42 / 48 | 5 |
| [IBM Granite Embedding 30M English](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/granite.json) | 87 | 95 | 47 / 49 | 40 / 46 | 5 |
| [Day 2 keyword](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.2.0/benchmark/retrieval/results/keyword.json) | 0 | 0 | 0 / 0 | 0 / 0 | 0 |

The keyword search returned an empty list for every full-sentence test question. On the single term `shelter`, both the released Android implementation and its Python port found 129 cards and ranked `0821`, **Assess your shelter needs and prepare a campsite**, first.

### Host measurements

All six runs used an Apple M1 Mac. Times cover a single local query after model and index setup. Each run records the first query separately and uses the remaining 104 distinct queries for the warm percentiles. All five dense indexes cover the same 2,523 text windows. Peak memory is the resident memory of the benchmark process sampled during search. The physical Pixel measurements below use Android CPU and Android app runtimes.

| Method | Precision | Warm median / p95 (ms) | Model + tokenizer (MiB) | Serialized index (MiB) | Peak sampled RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: |
| Snowflake Arctic Embed M v1.5 | INT8 | 100.76 / 132.93 | 105.7 | 7.4 | 342.9 |
| Alibaba GTE small | FP32 | 33.80 / 49.34 | 127.6 | 3.7 | 379.8 |
| BAAI BGE small en v1.5 | FP32 | 40.37 / 55.61 | 127.6 | 3.7 | 373.9 |
| Microsoft E5 small v2 | FP32 | 33.50 / 51.00 | 127.6 | 3.7 | 379.0 |
| IBM Granite Embedding 30M English | FP32 | 17.57 / 27.98 | 117.0 | 3.7 | 376.0 |
| Day 2 keyword | — | 0.68 / 1.24 | 0.0 | in memory | 48.2 |

## Physical Pixel 7 results

The five models ran on the Android 17 CPU using the same 808 cards and model-specific indexes as the Mac benchmark. The plot shows each model’s median and 95th-percentile search times across 104 warm queries. The full results include top-three hits within 50 ms, per-query ranks, and peak process memory. [Pixel 7 results and raw reports](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/README.md#physical-google-pixel-7)

![Physical Pixel 7 warm embedding search latency and top-one and top-three hits out of 100.](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/device-results/pixel-7-embedding-comparison.png)

In the released keyword app, the first `shelter` card became visible to Android accessibility in **106.3 ms** at the median and **119.2 ms** at p95 across 20 warm taps. All 20 searches displayed 129 matches and card `0821` first. [UI measurements](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/retrieval/device-results/google-pixel-7-keyword.json) · [Reproduce the phone tests](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/DEVICE_TESTING.md)

## A campsite query in the Mac reference runs

The separate walkthrough asks “Where should I pitch camp tonight?” Card `0821` is **Assess your shelter needs and prepare a campsite**. The table shows each method’s first result and whether that reference card appeared in its top three.

| Method | First result | Rank of card `0821` |
| --- | --- | --- |
| Snowflake Arctic Embed M v1.5 | `0601` · Choose and use a low-impact campsite | 2 |
| Alibaba GTE small | `0601` · Choose and use a low-impact campsite | — |
| BAAI BGE small en v1.5 | `0601` · Choose and use a low-impact campsite | 3 |
| Microsoft E5 small v2 | `0760` · Carry supplies for an unexpected night away from camp | — |
| IBM Granite Embedding 30M English | `0133` · Respect neighboring campsites | — |
| Day 2 keyword | No matching card | — |

## What the data contains

| Viewer configuration | Rows | Contents |
| --- | ---: | --- |
| `cards` | 808 | Stable string ID, title, summary and complete released body. Leading zeroes are part of the card ID. |
| `questions` | 100 | Query ID, query text, group and accepted card IDs. Fifty questions ask about a topic and fifty ask about a specific detail. One accepts two cards. |
| `no_answer` | 5 | Questions that are plausible in the field but whose answers are absent from the released pack. The expected list is empty. |

Unplugged AI originally wrote the 100 questions for a November model comparison on 846 draft cards. For this public edition we mapped accepted titles to public IDs, compared the supporting card text, and reviewed the four questions with changes in their target wording. These are known regression cases. Results describe this corpus and question style. Submit fresh trail questions for a future edition. The manifest pins the three input files by SHA-256. [Input manifest](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.1.0/benchmark/retrieval/manifest.json) · [Original public Android release](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.2)

## How to read a run

A hit at one means the first returned card is accepted. A hit at three means an accepted card appears anywhere in the first three. Report both counts for topic and detail questions. For a no-answer case, returning any card counts as a false return. The released keyword method requires every non-stopword to match. The dense baselines rank cards by exact cosine similarity and always return three, so their five false returns also document the behavior of that retrieval rule. Raw runs include the ranked IDs for all 105 queries and three separate walkthrough searches. [Scorer and protocol](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/README.md)

Unplugged AI licenses its original benchmark and card contributions under Apache 2.0. Third-party source material retains its own terms. [License](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.1.0/LICENSE) · [General Survival Skills notice](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.1.0/app/src/main/assets/notices/GENERAL-SURVIVAL-NOTICE.txt)
