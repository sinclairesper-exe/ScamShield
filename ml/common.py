"""
Shared code for the ScamShield ML experiments.

Used by:
  build_dataset.py  – builds the dataset and the FROZEN test sets
  train_model.py    – trains the baseline model and exports it to the Android tool
  evaluate.py       – evaluates the baseline and writes a report
  notebooks/ScamShield_transformer_comparison.ipynb – trains MuRIL / DistilmBERT in Colab
                       and evaluates them with exactly the same functions

Every model is evaluated through one interface:
    predict_fn(list_of_texts) -> numpy array of scam probabilities (0..1)
so the baseline and the transformers are measured in exactly the same way.
"""
from __future__ import annotations

import hashlib
import json
import math
import random
import re
import time
from pathlib import Path

import numpy as np
import pandas as pd

ML_DIR = Path(__file__).parent
DATA_DIR = ML_DIR / "data"
RAW_DIR = DATA_DIR / "raw"

# Alert thresholds used by the Android tool
HIGH = 0.70     # loud red alert
MEDIUM = 0.40   # quiet yellow warning

RAW_FILES = {  # file -> (language, label)
    "scam_sentences.txt": ("English", 1),
    "normal_sentences.txt": ("English", 0),
    "scam_sentences_hindi.txt": ("Hindi", 1),
    "normal_sentences_hindi.txt": ("Hindi", 0),
    "scam_sentences_hinglish.txt": ("Hinglish", 1),
    "normal_sentences_hinglish.txt": ("Hinglish", 0),
}
TEST_PERCENT = 20  # share of sentences frozen into the test set


# --------------------------------------------------------------------------------------
# Dataset
# --------------------------------------------------------------------------------------
def frozen_split(text: str) -> str:
    """'test' or 'train', decided by a hash of the sentence itself.
    Adding new sentences later never moves existing ones between train and test."""
    h = int(hashlib.md5(text.strip().lower().encode("utf-8")).hexdigest(), 16)
    return "test" if h % 100 < TEST_PERCENT else "train"


def load_sentences() -> pd.DataFrame:
    return pd.read_csv(DATA_DIR / "dataset.csv")


def load_test_calls() -> pd.DataFrame:
    return pd.read_csv(DATA_DIR / "test_calls.csv")


def load_conversations(name: str) -> list[dict]:
    """name = 'test_conversations' (built from frozen test sentences) or 'demo_scripts'."""
    return json.loads((DATA_DIR / f"{name}.json").read_text(encoding="utf-8"))


def make_calls(sentences: list[str], label: int, n: int, rng: random.Random,
               min_k: int = 1, max_k: int = 4) -> list[tuple[str, int]]:
    """Join 1-4 random sentences of the same class into one 'call transcript'."""
    out = []
    for _ in range(n):
        k = rng.randint(min_k, min(max_k, len(sentences)))
        out.append((" ".join(rng.sample(sentences, k)), label))
    return out


def training_calls(df: pd.DataFrame, per_group: int = 700, seed: int = 0) -> tuple[list[str], list[int]]:
    """Training examples built ONLY from train-split sentences (per language and label)."""
    rng = random.Random(seed)
    rows: list[tuple[str, int]] = []
    train = df[df.split == "train"]
    for (lang, label), g in train.groupby(["language", "label"]):
        rows += make_calls(g.text.tolist(), int(label), per_group, rng)
    # Speech-to-text gives lower-case text without punctuation: train on such a copy of every call too,
    # so "you?" and "you" look the same to the model.
    rows += [(_PUNCT.sub(" ", t.lower()), y) for t, y in rows]
    rng.shuffle(rows)
    return [t for t, _ in rows], [y for _, y in rows]


# --------------------------------------------------------------------------------------
# Speech-to-text style noise (robustness test)
# --------------------------------------------------------------------------------------
_PUNCT = re.compile(r"[^\w\sऀ-ॿ]")


def asr_noise(text: str, rng: random.Random, drop: float = 0.15, typo: float = 0.10) -> str:
    """Imitate speech-to-text mistakes: no punctuation, lower case, ~15% words dropped,
    ~10% words with a letter deleted or swapped."""
    words = _PUNCT.sub(" ", text.lower()).split()
    out = []
    for w in words:
        if rng.random() < drop:
            continue
        if len(w) > 3 and rng.random() < typo:
            i = rng.randrange(len(w) - 1)
            w = w[:i] + w[i + 1:] if rng.random() < 0.5 else w[:i] + w[i + 1] + w[i] + w[i + 2:]
        out.append(w)
    return " ".join(out) if out else text


# --------------------------------------------------------------------------------------
# Metrics
# --------------------------------------------------------------------------------------
def roc_auc(y: np.ndarray, p: np.ndarray) -> float:
    """Area under the ROC curve (rank-based, no sklearn needed)."""
    y = np.asarray(y)
    pos, neg = p[y == 1], p[y == 0]
    if len(pos) == 0 or len(neg) == 0:
        return float("nan")
    order = np.argsort(np.concatenate([pos, neg]))
    ranks = np.empty(len(order))
    ranks[order] = np.arange(1, len(order) + 1)
    # average ranks for ties
    allp = np.concatenate([pos, neg])
    for v in np.unique(allp):
        idx = np.where(allp == v)[0]
        if len(idx) > 1:
            ranks[idx] = ranks[idx].mean()
    return float((ranks[: len(pos)].sum() - len(pos) * (len(pos) + 1) / 2) / (len(pos) * len(neg)))


def classification_metrics(y, p, threshold: float = 0.5) -> dict:
    y = np.asarray(y).astype(int)
    p = np.asarray(p, dtype=float)
    pred = (p >= threshold).astype(int)
    tp = int(((pred == 1) & (y == 1)).sum())
    tn = int(((pred == 0) & (y == 0)).sum())
    fp = int(((pred == 1) & (y == 0)).sum())
    fn = int(((pred == 0) & (y == 1)).sum())
    precision = tp / (tp + fp) if tp + fp else 0.0
    recall = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    return {
        "accuracy": (tp + tn) / len(y),
        "precision": precision,
        "recall": recall,             # share of scams caught
        "f1": f1,
        "false_alarm_rate": fp / (fp + tn) if fp + tn else 0.0,   # normal calls wrongly flagged
        "roc_auc": roc_auc(y, p),
        "tp": tp, "tn": tn, "fp": fp, "fn": fn,
    }


def conversation_metrics(convs: list[dict], predict_fn) -> dict:
    """Plays each conversation turn by turn (cumulative transcript, like the live tool).
    Scam calls:   detected = reached HIGH at some turn; turns_to_detect = first such turn.
    Normal calls: false alarm = reached HIGH at any turn; warning = reached MEDIUM."""
    prefixes, owners = [], []
    for ci, c in enumerate(convs):
        text = ""
        for t in c["turns"]:
            text = (text + " " + t).strip()
            prefixes.append(text)
            owners.append(ci)
    probs = np.asarray(predict_fn(prefixes), dtype=float)
    per_conv: dict[int, list[float]] = {}
    for ci, pr in zip(owners, probs):
        per_conv.setdefault(ci, []).append(float(pr))

    scam_turns, scam_detected, normal_alarm, normal_warn = [], [], [], []
    rows = []
    for ci, c in enumerate(convs):
        curve = per_conv[ci]
        first_high = next((i + 1 for i, v in enumerate(curve) if v >= HIGH), None)
        if c["label"] == 1:
            scam_detected.append(first_high is not None)
            if first_high is not None:
                scam_turns.append(first_high)
        else:
            normal_alarm.append(first_high is not None)
            normal_warn.append(any(v >= MEDIUM for v in curve))
        rows.append({"name": c.get("name", f"conv{ci}"), "language": c.get("language", ""),
                     "label": c["label"], "first_high_turn": first_high,
                     "final_prob": round(curve[-1], 3), "curve": [round(v, 3) for v in curve]})
    return {
        "scam_detection_rate": float(np.mean(scam_detected)) if scam_detected else float("nan"),
        "avg_turns_to_detect": float(np.mean(scam_turns)) if scam_turns else float("nan"),
        "normal_false_alarm_rate": float(np.mean(normal_alarm)) if normal_alarm else float("nan"),
        "normal_warning_rate": float(np.mean(normal_warn)) if normal_warn else float("nan"),
        "per_conversation": rows,
    }


def measure_latency_ms(predict_fn, texts: list[str], repeats: int = 3) -> float:
    """Average milliseconds to score ONE text (one at a time, like the live tool)."""
    sample = texts[:50]
    predict_fn(sample[:2])  # warm-up
    t0 = time.perf_counter()
    for _ in range(repeats):
        for t in sample:
            predict_fn([t])
    return (time.perf_counter() - t0) * 1000 / (repeats * len(sample))


def evaluate_model(name: str, predict_fn, size_mb: float | None = None,
                   external: list[dict] | None = None, noise_seed: int = 7) -> dict:
    """Runs every test on one model and returns a results dict."""
    calls = load_test_calls()
    p = np.asarray(predict_fn(calls.text.tolist()), dtype=float)
    res = {"model": name, "size_mb": size_mb}
    res["test_calls"] = classification_metrics(calls.label, p)
    res["by_language"] = {lang: classification_metrics(g.label, p[g.index])
                          for lang, g in calls.groupby("language")}
    rng = random.Random(noise_seed)
    noisy = [asr_noise(t, rng) for t in calls.text]
    res["asr_noise"] = classification_metrics(calls.label, predict_fn(noisy))
    res["conversations"] = conversation_metrics(load_conversations("test_conversations"), predict_fn)
    res["demo_scripts"] = conversation_metrics(load_conversations("demo_scripts"), predict_fn)
    if external:
        texts = [" ".join(c["turns"]) for c in external]
        res["external_full"] = classification_metrics([c["label"] for c in external], predict_fn(texts))
        res["external_conversations"] = conversation_metrics(external, predict_fn)
    res["latency_ms"] = measure_latency_ms(predict_fn, calls.text.tolist())
    return res


def summary_row(r: dict) -> dict:
    """One line of the comparison table."""
    row = {
        "Model": r["model"],
        "Size (MB)": None if r["size_mb"] is None else round(r["size_mb"], 1),
        "F1": round(r["test_calls"]["f1"], 3),
        "Accuracy": round(r["test_calls"]["accuracy"], 3),
        "Scams caught (recall)": round(r["test_calls"]["recall"], 3),
        "False alarms": round(r["test_calls"]["false_alarm_rate"], 3),
        "AUC": round(r["test_calls"]["roc_auc"], 3),
        "F1 English": round(r["by_language"]["English"]["f1"], 3),
        "F1 Hindi": round(r["by_language"]["Hindi"]["f1"], 3),
        "F1 Hinglish": round(r["by_language"]["Hinglish"]["f1"], 3),
        "F1 with speech noise": round(r["asr_noise"]["f1"], 3),
        "Conv. detected": round(r["conversations"]["scam_detection_rate"], 3),
        "Avg sentences to HIGH": round(r["conversations"]["avg_turns_to_detect"], 2),
        "Normal conv. false alarm": round(r["conversations"]["normal_false_alarm_rate"], 3),
        "Latency (ms)": round(r["latency_ms"], 2),
    }
    if "external_full" in r:
        row["External F1 (BothBosu)"] = round(r["external_full"]["f1"], 3)
        row["External false alarms"] = round(r["external_full"]["false_alarm_rate"], 3)
    return row


# --------------------------------------------------------------------------------------
# External dataset (needs internet – used in Colab)
# --------------------------------------------------------------------------------------
def load_bothbosu() -> list[dict]:
    """BothBosu/scam-dialogue (Apache-2.0): ~1,600 synthetic English phone dialogues,
    written by other people (US-style scams). Never used for training here – only as
    an outside test of how well each model generalises."""
    base = "https://huggingface.co/datasets/BothBosu/scam-dialogue/resolve/refs%2Fconvert%2Fparquet/default"
    df = pd.concat([pd.read_parquet(f"{base}/{s}/0000.parquet") for s in ("train", "test")], ignore_index=True)
    convs = []
    for i, r in df.iterrows():
        turns = [t.strip() for t in re.split(r"\s*(?=\b(?:caller|receiver):)", r.dialogue) if t.strip()]
        convs.append({"name": f"bothbosu_{i}", "language": "English", "label": int(r.label),
                      "scam_type": r.type, "turns": turns})
    return convs


# --------------------------------------------------------------------------------------
# Baseline model: character-chunk TF-IDF + Logistic Regression (the one in the Android tool)
# --------------------------------------------------------------------------------------
NGRAM_MIN, NGRAM_MAX = 2, 4


def train_baseline(texts: list[str], labels: list[int]):
    from sklearn.feature_extraction.text import TfidfVectorizer
    from sklearn.linear_model import LogisticRegression
    vec = TfidfVectorizer(lowercase=True, analyzer="char_wb",
                          ngram_range=(NGRAM_MIN, NGRAM_MAX), sublinear_tf=True)
    clf = LogisticRegression(C=2.0, max_iter=3000, class_weight="balanced")
    clf.fit(vec.fit_transform(texts), labels)
    return vec, clf


def baseline_predict_fn(vec, clf):
    return lambda texts: clf.predict_proba(vec.transform(list(texts)))[:, 1]


def export_baseline(vec, clf, path: Path) -> float:
    """Writes the model in the format ScamModel.kt reads. Returns size in MB."""
    terms = vec.get_feature_names_out()
    model = {
        "intercept": round(float(clf.intercept_[0]), 5),
        "analyzer": "char_wb", "ngram_min": NGRAM_MIN, "ngram_max": NGRAM_MAX, "sublinear_tf": True,
        "vocab": {t: [round(float(i), 4), round(float(w), 4)]
                  for t, i, w in zip(terms, vec.idf_, clf.coef_[0])},
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(model, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return path.stat().st_size / 1e6
