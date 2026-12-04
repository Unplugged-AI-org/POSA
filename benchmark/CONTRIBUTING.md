# Contribute to the POSA retrieval benchmark

Run the benchmark in a browser, try a different model, or change the questions on your own copy. Downloading the public data and runner is anonymous. Sign in to Hugging Face to send a change for review or publish a dataset under your own account.

To measure a phone, laptop, or single-board computer, run the device benchmark on that hardware and post the resulting JSON in the community device results directory. [Device testing guide](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/DEVICE_TESTING.md) · [Submit a device report](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/device-results)

## Reproduce a published result

Sign in to Colab or open `benchmark/retrieval/run.ipynb` in local Jupyter. Choose **Run all** to score Snowflake, GTE, BGE, E5 and Granite on 100 answerable questions and five no-answer controls from the v0.4.0 release. The notebook compares each model’s ranked card IDs with its published run. To try one method, change `METHOD = "all"` to a model name such as `"granite"`, `"custom"` for a recipe, or `"keyword"`. [Open in Colab](https://colab.research.google.com/#fileId=https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/benchmark/retrieval/run.ipynb) · [Notebook on Hugging Face](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/main/benchmark/retrieval/run.ipynb)

For a terminal keyword run, use the commands below with the Python standard library. For an embedding baseline, install the CPU dependencies in a Python 3.10–3.12 environment and use its method name in both commands. The reference check compares the ordered card IDs for every scored query, including empty results. Elapsed time and memory depend on the machine. [Embedding methods and install commands](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/README.md)

```sh
git clone --depth 1 --branch v0.4.0 https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench
cd posa-retrieval-bench
python3 benchmark/run.py --method keyword --output my-run.json
python3 benchmark/score.py --run my-run.json --reference-run benchmark/retrieval/results/keyword.json
```

## Add a model or change its instructions

Copy the MiniLM example and edit its JSON. It contains a public Sentence Transformers model ID, a full 40-character revision from the model's commit history, and optional query and document prefixes. Spaces at the end of a prefix count. The released models use their documented prompts and pooling. The custom model path uses the checkpoint's Sentence Transformers modules on CPU. [Example model recipe](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.3.0/benchmark/retrieval/models/minilm-l6-v2.json)

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r benchmark/requirements.txt "sentence-transformers==2.7.0" "transformers==4.40.2" "torch==2.7.1"
cp benchmark/retrieval/models/minilm-l6-v2.json my-model.json
python benchmark/run.py --model-config my-model.json --output my-model-run.json
python benchmark/score.py --run my-model-run.json
```

To share a model, submit the recipe and its run JSON. Give the result a unique filename such as `handle-model-name.json`. Include the model revision, why you chose the prompts, the device, and whether the benchmark questions influenced the configuration. Models needing a different runtime or pooling implementation can propose a code change to the runner and include a focused test.

## Add a question or correct a label

Each question has a unique string ID, wording, a group (`topic`, `detail` or `no_answer`), and an array of accepted public card IDs. Card IDs are strings with leading zeroes. Check the target card's text when assigning a label. Include all accepted cards if more than one answers the question. A no-answer control has `"accepted_card_ids":[]` and belongs in the no-answer file. [Browse the cards and questions](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench)

This example adds one question to a copy of the official set and uses the released 808 cards. For a correction, edit the wording or labels in the copied file. You can also supply your own corpus and no-answer controls.

```sh
mkdir -p work
cp benchmark/retrieval/data/questions.jsonl work/questions.jsonl
cat >> work/questions.jsonl <<'JSON'
{"id":"community-camp-01","query":"How should I pick a tent site that limits damage to plants?","group":"topic","accepted_card_ids":["0601"]}
JSON
python3 benchmark/suite.py freeze --name low-impact-camping --version 1.0.0 \
  --corpus app/src/main/assets/cards/field-guide.json \
  --queries work/questions.jsonl --negatives benchmark/retrieval/data/no-answer.jsonl \
  --output work/low-impact-v1
python3 benchmark/suite.py validate work/low-impact-v1/manifest.json
python3 benchmark/run.py --suite work/low-impact-v1/manifest.json --method keyword --output work/run.json
python3 benchmark/score.py --suite work/low-impact-v1/manifest.json --run work/run.json
```

This run has **101 answerable questions and five controls**. Share the frozen suite directory with its manifest and the run JSON so another person can score it. Give subsequent test changes a new version. For a public experiment, choose **Duplicate this dataset** in the Hub's menu and upload the suite to your own copy, for example under `suites/low-impact-v1/`. In the notebook, set `DATASET_REPO` to your copy, `DATASET_REVISION` to its commit, and `SUITE_MANIFEST` to `suites/low-impact-v1/manifest.json`. [Hugging Face duplication guide](https://huggingface.co/docs/hub/repositories-next-steps#how-to-duplicate-a-repo)

## Send a change on Hugging Face

- **A model run on the official questions.** Upload the JSON to `benchmark/retrieval/results/` and select **Open as a pull request**. A reviewer can recompute its scores. [Upload a result](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/upload/main/benchmark/retrieval/results)
- **A new or changed model configuration.** Put a JSON recipe under `benchmark/retrieval/models/` with an identifying filename. To propose an edit to an existing recipe, use the file's edit button and open a pull request. [Browse model recipes](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/main/benchmark/retrieval/models)
- **A test change.** Open a discussion with the proposed query, the card IDs you accept, and a sentence explaining the supporting passage. For a file change, edit the relevant JSONL file in the Hub and open a pull request. Mention which test edition you used. Maintainers can incorporate accepted changes into a new official edition. [Propose a question or correction](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/discussions/new) · [Browse test files](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/tree/main/benchmark/retrieval/data)

For a recipe and result in one pull request, run the following from the clone after signing in with the Hugging Face CLI. Set `entry` to a filename unique to your submission. For a run on modified questions, share the versioned suite and result together on your own dataset and link them in the discussion.

```sh
entry=my-handle-model-name
mkdir -p work/pr/benchmark/retrieval/models work/pr/benchmark/retrieval/results
cp my-model.json "work/pr/benchmark/retrieval/models/$entry.json"
cp my-model-run.json "work/pr/benchmark/retrieval/results/$entry.json"
hf upload UnpluggedAI/posa-retrieval-bench work/pr . --repo-type dataset --create-pr
```

Before merging an official-set run, a maintainer can check out the pull request, run the scorer on its JSON, and reproduce the rankings from the submitted model recipe. A change in questions, labels or corpus should be compared within its own versioned suite. [Hub pull request workflow](https://huggingface.co/docs/hub/repositories-pull-requests-discussions)
