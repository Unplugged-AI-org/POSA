# POSA Card Retrieval Benchmark

Which search method finds the card a reader needs on an offline phone? The v0.4.0 toolkit runs five embedding models and the Day 2 keyword search on the frozen 0.1.0 test set. Every method searches the same 808 cards from the Android preview. The suite contains 50 questions about choosing a card by topic, 50 about a specific detail and five separately scored questions that the pack cannot answer. [Public dataset and results](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench)

The Android UI benchmark records the cards and missing-evidence messages shown on the phone, plus the time from tapping Search to the first visible result. The Day 10 report compares all 105 rankings with Day 4. A separate five-question replay checks the actual passages and citations. [Day 10 Pixel 7 results](ask/day-10/README.md) · [Day 9 citation baseline](ask/day-09/README.md)

The Day 11 walkthrough follows an unsent Ask draft through Map and Field Kit on preview.10. [Offline navigation results](navigation/day-11/README.md)

The [Day 16 Android compatibility benchmark](compatibility/day-16/README.md) tests offline source reading, map rendering and checklist persistence on a small Android 12 phone emulator and an Android 15 tablet emulator.

The [Day 17 Pixel 7 walkthrough](compatibility/day-17/README.md) covers the Google Play update from Build 25 to 26, four ways to test Stop tracking, offline Ask and Map, and saved data checks on separate installations.

The [Day 22 checklist walkthrough](navigation/day-22/README.md) found an old trip name in Ask after a rename. The [Build 31 checks](navigation/build-31/README.md) repeat the rename on a Pixel 7 and verify that the answer stays visible on an offline emulator.

## Run a baseline

Sign in to Colab or open the notebook in local Jupyter. Choose **Run all** to compare Snowflake, GTE, BGE, E5 and Granite on the same 105 queries. Each model downloads its weights on first use. The notebook scores the returned cards and checks their order against each model’s published run. To run one method, change `METHOD = "all"` in the first code cell to a model name, `"custom"` for a recipe, or `"keyword"`. [Open in Colab](https://colab.research.google.com/#fileId=https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/benchmark/retrieval/run.ipynb) · [Notebook in this checkout](retrieval/run.ipynb)

Start in the POSA repository root or clone the tagged dataset edition, which also contains the runner. The keyword baseline runs with Python 3.10 or newer and the standard library.

```sh
git clone --depth 1 --branch v0.4.0 https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench
cd posa-retrieval-bench
python3 benchmark/run.py --method keyword --output keyword-run.json
python3 benchmark/score.py --run keyword-run.json --reference-run benchmark/retrieval/results/keyword.json
```

To reproduce an embedding baseline locally, use Python 3.10–3.12 in a fresh environment and install the CPU dependencies. Each method downloads pinned ONNX weights and a tokenizer on its first run. Choose one of the five commands below.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r benchmark/requirements.txt
python benchmark/run.py --method bge --output bge-run.json
python benchmark/run.py --method snowflake --output snowflake-run.json
python benchmark/run.py --method e5 --output e5-run.json
python benchmark/run.py --method gte --output gte-run.json
python benchmark/run.py --method granite --output granite-run.json
```

| CLI method | Model | Organization |
| --- | --- | --- |
| `bge` | [BGE small en v1.5](https://huggingface.co/BAAI/bge-small-en-v1.5) | Beijing Academy of Artificial Intelligence |
| `snowflake` | [Arctic Embed M v1.5](https://huggingface.co/Snowflake/snowflake-arctic-embed-m-v1.5) | Snowflake |
| `e5` | [E5 small v2](https://huggingface.co/intfloat/e5-small-v2) | Microsoft Research |
| `gte` | [GTE small](https://huggingface.co/thenlper/gte-small) | Alibaba DAMO Academy |
| `granite` | [Granite Embedding 30M English](https://huggingface.co/ibm-granite/granite-embedding-30m-english) | IBM |

## Try another model

Use a public Sentence Transformers model by copying the example JSON recipe and changing its model ID, frozen revision, query prefix or document prefix. The runner records the configuration and its hash in the run file. [Example recipe](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/retrieval/models/minilm-l6-v2.json)

```sh
python -m pip install -r benchmark/requirements.txt "sentence-transformers==2.7.0" "transformers==4.40.2" "torch==2.7.1"
python benchmark/run.py --model-config benchmark/retrieval/models/minilm-l6-v2.json --output submission.json
python benchmark/score.py --run submission.json
```

## What gets scored

Each answerable query lists the public card IDs that the annotators accepted. One question has two accepted IDs. A hit at one credits the first card. A hit at three credits any accepted ID in the first three ranks, once per question. A no-answer query earns credit for an explicit empty list. A missing prediction makes a submission incomplete. Scores include counts overall and by question group. The runner also saves three demonstration searches outside the scored set.

The keyword baseline follows the released Android scoring function and requires every non-stopword in the query to appear in the card. For embedding models, split each card body into consecutive 128-word windows and prepend its title and summary to each. Rank all 808 cards by their best window’s cosine similarity to the query. The default dense baselines return the nearest cards on every query. A submitted run that uses an abstention threshold must disclose its value and how it was chosen.

The 100 questions were authored for an earlier 846-card collection and previously used in model evaluations. Their accepted IDs and supporting text were checked against the released catalog. Edition 0.1.0 is a public regression suite. New questions proposed by contributors can be reviewed for a future edition. The manifest identifies the exact inputs by SHA-256. [Input manifest](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.1.0/benchmark/retrieval/manifest.json)

## Contribute

The contributor guide covers editing a model recipe, freezing a changed test set, rescoring it, and sharing a result through a Hugging Face pull request. It includes a complete example that adds one question about campsite selection. [Contributor guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/CONTRIBUTING.md) · [Upload an official-suite run for review](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/results)

Compare search timings on matching hardware and software. Host measurements cover query encoding and retrieval from a prepared index. Pixel 7 measurements should identify the exact Android build and time from tapping Search to the list or empty state. Label the first search after a cold start and the median and 95th percentile across repeated warm searches. Report the model download, index size and peak memory with their units and measurement method. [Device testing and submissions](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/DEVICE_TESTING.md)
