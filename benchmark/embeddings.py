"""CPU embedding adapters and exhaustive card search for POSA Bench."""

import hashlib
import importlib.metadata
import json
import re
from pathlib import Path


QUERY_PREFIX = "Represent this sentence for searching relevant passages: "
BODY_WORDS = 128
MODELS = {
    "bge": {
        "id": "BAAI/bge-small-en-v1.5",
        "revision": "5c38ec7c405ec4b44b94cc5a9bb96e735b38267a",
        "weights": "onnx/model.onnx",
        "weights_sha256": "828e1496d7fabb79cfa4dcd84fa38625c0d3d21da474a00f08db0f559940cf35",
        "tokenizer_sha256": "d241a60d5e8f04cc1b2b3e9ef7a4921b27bf526d9f6050ab90f9267a1f9e5c66",
        "output": "last_hidden_state",
        "precision": "FP32",
    },
    "snowflake": {
        "id": "Snowflake/snowflake-arctic-embed-m-v1.5",
        "revision": "e58a8f756156a1293d763f17e3aae643474e9b8a",
        "weights": "onnx/model_int8.onnx",
        "weights_sha256": "a18f437b2466863901a0bdc14904cf93246f5ecce0b656fc773bc2b7b2f84f6e",
        "tokenizer_sha256": "91f1def9b9391fdabe028cd3f3fcc4efd34e5d1f08c3bf2de513ebb5911a1854",
        "output": "token_embeddings",
        "precision": "INT8",
    },
    "e5": {
        "id": "intfloat/e5-small-v2",
        "revision": "ffb93f3bd4047442299a41ebb6fa998a38507c52",
        "weights": "model.onnx",
        "weights_sha256": "4b8205be2a3c5fc53c6534d76a2012064f7309c162b806f2889c6ec8ec4fdcba",
        "tokenizer_sha256": "d241a60d5e8f04cc1b2b3e9ef7a4921b27bf526d9f6050ab90f9267a1f9e5c66",
        "output": "last_hidden_state",
        "precision": "FP32",
        "pooling": "attention-masked mean",
        "query_prefix": "query: ",
        "document_prefix": "passage: ",
    },
    "gte": {
        "id": "thenlper/gte-small",
        "revision": "17e1f347d17fe144873b1201da91788898c639cd",
        "weights": "onnx/model.onnx",
        "weights_sha256": "0b01312b59bec0a2558a626f2937be4cbe4bb16d1511560153f598cec488f1f8",
        "tokenizer_sha256": "da0e79933b9ed51798a3ae27893d3c5fa4a201126cef75586296df9b4d2c62a0",
        "output": "last_hidden_state",
        "precision": "FP32",
        "pooling": "attention-masked mean",
        "query_prefix": "",
        "document_prefix": "",
    },
    "granite": {
        "id": "ibm-granite/granite-embedding-30m-english",
        "revision": "9b5b096411652ec1189c68fcfb90d0a82c5b45af",
        "weights": "model.onnx",
        "weights_sha256": "3a85876825c5144a646dd4da8d05271e2536774481849e8825102ca2126770fc",
        "tokenizer_sha256": "33465117406b9007673e8ba283f7f1383d9b5094df947481af60eec94ed7d7bd",
        "output": "logits",
        "precision": "FP32",
        "pooling": "CLS",
        "query_prefix": "",
        "document_prefix": "",
        "pad_token": "<pad>",
    },
}


def file_sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def onnx_adapter(method, model_dir, threads):
    import numpy as np
    import onnxruntime as ort
    from tokenizers import Tokenizer

    spec = MODELS[method]
    def asset(name, expected):
        if model_dir is None:
            from huggingface_hub import hf_hub_download
            path = Path(hf_hub_download(spec["id"], name, revision=spec["revision"]))
        else:
            path = model_dir / name
        if file_sha256(path) != expected:
            raise ValueError(f"{name} does not match {spec['id']} at {spec['revision']}")
        return path

    weights = asset(spec["weights"], spec["weights_sha256"])
    vocab = asset("tokenizer.json", spec["tokenizer_sha256"])
    tokenizer = Tokenizer.from_file(str(vocab))
    pad_token = spec.get("pad_token", "[PAD]")
    pad_id = tokenizer.token_to_id(pad_token)
    if pad_id is None:
        raise ValueError(f"tokenizer does not contain padding token {pad_token}")
    tokenizer.enable_padding(pad_id=pad_id, pad_token=pad_token)
    tokenizer.enable_truncation(max_length=512)
    options = ort.SessionOptions()
    options.intra_op_num_threads = threads
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(weights), options, providers=["CPUExecutionProvider"])
    input_names = [field.name for field in session.get_inputs()]

    def encode(texts):
        tokens = tokenizer.encode_batch(texts)
        fields = {"input_ids": "ids", "attention_mask": "attention_mask", "token_type_ids": "type_ids"}
        inputs = {
            name: np.asarray([getattr(t, fields[name]) for t in tokens], dtype=np.int64)
            for name in input_names
        }
        hidden = session.run([spec["output"]], inputs)[0]
        if spec.get("pooling") == "attention-masked mean":
            mask = inputs["attention_mask"][..., None].astype(hidden.dtype)
            return (hidden * mask).sum(axis=1) / mask.sum(axis=1)
        return hidden[:, 0]

    settings = dict(spec, runtime="ONNX Runtime CPU", pooling=spec.get("pooling", "CLS"), max_tokens=512,
                    query_prefix=spec.get("query_prefix", QUERY_PREFIX), threads=threads)
    settings["versions"] = {lib: importlib.metadata.version(lib) for lib in
                            ("numpy", "onnxruntime", "tokenizers")}
    return encode, settings, weights.stat().st_size + vocab.stat().st_size


def custom_adapter(model_id, revision, query_prefix, threads):
    import torch
    from sentence_transformers import SentenceTransformer

    if not model_id or not re.fullmatch(r"[0-9a-f]{40}", revision or ""):
        raise ValueError("custom requires --model-id and --revision with a full HF commit SHA")
    torch.set_num_threads(threads)
    model = SentenceTransformer(model_id, revision=revision, device="cpu", trust_remote_code=False)
    model.float()
    def encode(texts):
        return model.encode(texts, prompt="", show_progress_bar=False, convert_to_numpy=True)

    settings = dict(id=model_id, revision=revision, runtime="SentenceTransformers CPU",
                    precision="FP32", pooling="checkpoint modules", max_tokens=model.max_seq_length,
                    query_prefix=query_prefix, threads=threads)
    settings["versions"] = {lib: importlib.metadata.version(lib) for lib in
                            ("numpy", "torch", "transformers", "sentence-transformers")}
    return encode, settings, None


def card_passages(cards):
    """Identical, deterministic text windows for every embedding method."""
    passages, starts = [], []
    for card in cards:
        starts.append(len(passages))
        header = card["title"] + "\n" + card["summary"]
        body = card["body"].split()
        for start in range(0, max(len(body), 1), BODY_WORDS):
            passages.append(header + "\n" + " ".join(body[start:start + BODY_WORDS]))
    return passages, starts


def normalized(rows):
    import numpy as np
    rows = np.asarray(rows, dtype=np.float32)
    if rows.ndim != 2:
        raise ValueError("encoder must return a matrix with one vector per input")
    norms = np.linalg.norm(rows, axis=1, keepdims=True)
    if not np.all(np.isfinite(norms)) or np.any(norms == 0):
        raise ValueError("encoder returned a nonfinite or zero vector")
    return rows / norms


class EmbeddingSearch:
    def __init__(self, cards, encode, query_prefix, batch_size, threshold, document_prefix=""):
        import numpy as np
        passages, self.starts = card_passages(cards)
        # Batch similar lengths to reduce padding. Restore corpus order before searching.
        order = sorted(range(len(passages)), key=lambda i: len(passages[i]))
        self.index = None
        for offset in range(0, len(order), batch_size):
            indices = order[offset:offset + batch_size]
            rows = normalized(encode([document_prefix + passages[i] for i in indices]))
            if len(rows) != len(indices):
                raise ValueError("encoder returned a different number of rows than inputs")
            if self.index is None:
                self.index = np.empty((len(passages), rows.shape[1]), dtype=np.float32)
            self.index[indices] = rows
        self.ids = [c["id"] for c in cards]
        self.encode, self.prefix, self.threshold = encode, query_prefix, threshold

    def search(self, text):
        import numpy as np
        query = normalized(self.encode([self.prefix + text]))[0]
        similarity = np.maximum.reduceat(self.index @ query, self.starts)
        order = sorted(range(len(similarity)), key=lambda i: (-float(similarity[i]), self.ids[i]))
        if self.threshold is not None and similarity[order[0]] < self.threshold:
            return []
        return [self.ids[i] for i in order[:3]]

    @classmethod
    def load(cls, path, cards, encode, query_prefix, threshold):
        import numpy as np
        obj = cls.__new__(cls)
        with np.load(path, allow_pickle=False) as data:
            obj.index = data["vectors"]
            obj.ids = data["card_ids"].tolist()
            obj.starts = data["starts"].tolist()
        passages, starts = card_passages(cards)
        if (obj.ids != [c["id"] for c in cards] or obj.starts != starts
                or obj.index.ndim != 2 or len(obj.index) != len(passages)
                or obj.index.dtype != np.float32 or not np.isfinite(obj.index).all()):
            raise ValueError("index does not match the corpus or expected vector format")
        obj.encode, obj.prefix, obj.threshold = encode, query_prefix, threshold
        return obj

    def save(self, path):
        import numpy as np
        # Store the vectors and their mapping so the serialized index can be searched.
        with path.open("wb") as target:
            np.savez(target, vectors=self.index, card_ids=self.ids, starts=self.starts)


def index_manifest(path, corpus_sha256, settings, batch_size):
    return {"format": 1, "corpus_sha256": corpus_sha256, "encoder": settings, "batch_size": batch_size,
            "body_words": BODY_WORDS, "index_sha256": file_sha256(path)}


def manifest_path(path):
    return path.with_name(path.name + ".json")


def record_index(path, corpus_sha256, settings, batch_size):
    metadata = index_manifest(path, corpus_sha256, settings, batch_size)
    manifest_path(path).write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
