# Frozen card indexes

Each model encoded the same 808 field cards into 2,523 text windows. Its NPZ file holds normalized float32 vectors, card IDs, and the first window offset for each card. The adjacent `.npz.json` manifest identifies the model revision, prompts, corpus and file checksum. Use the matching index for the query encoder you select. [Bench protocol](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/README.md) · [Run on Android](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/blob/v0.4.0/benchmark/android/embedding/README.md)

| CLI model | Dimensions | NPZ bytes | Frozen index |
| --- | ---: | ---: | --- |
| BGE (`bge`) | 384 | 3,895,480 | [bge.npz](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/bge.npz) |
| E5 (`e5`) | 384 | 3,895,480 | [e5.npz](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/e5.npz) |
| Granite (`granite`) | 384 | 3,895,480 | [granite.npz](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/granite.npz) |
| GTE (`gte`) | 384 | 3,895,480 | [gte.npz](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/gte.npz) |
| Snowflake (`snowflake`) | 768 | 7,770,808 | [snowflake.npz](https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/snowflake.npz) |

From a GitHub checkout, download the index you want from the tagged Hugging Face release. The matching checksum manifest is already in this directory. Run the following from the repository root.

```sh
model=granite
curl -fL "https://huggingface.co/datasets/UnpluggedAI/posa-retrieval-bench/resolve/v0.4.0/benchmark/retrieval/indexes/$model.npz" -o "benchmark/retrieval/indexes/$model.npz"
```

With the index in place, install the pinned requirements in a Python 3.10–3.12 environment. This example verifies Granite's index and encoder configuration, runs all 105 queries, and checks each ordered result against the published run. Substitute any model in the table.

```sh
python -m pip install -r benchmark/requirements.txt
model=granite
python benchmark/run.py --method "$model" --index-input "benchmark/retrieval/indexes/$model.npz" --output work/run.json
python benchmark/score.py --run work/run.json --reference-run "benchmark/retrieval/results/$model.json"
```

To rebuild an index and its manifest from the cards, choose a new output directory and run the same model with `--index-output`.

```sh
python benchmark/run.py --method "$model" --index-output "work/rebuilt/$model.npz" --output work/rebuilt/run.json
python benchmark/score.py --run work/rebuilt/run.json --reference-run "benchmark/retrieval/results/$model.json"
```
