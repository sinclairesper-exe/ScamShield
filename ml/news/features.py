"""Char n-gram TF-IDF + logistic regression, matching ScamModel.kt.

The phone model (assets/trend_model.json) lower-cases text, cuts each word into
character chunks of 2–4 with a space at each end, then applies sublinear TF,
smooth IDF and L2 normalisation. This file repeats that maths so a model trained
here can be dropped into trend_model.json without changing the app.
"""
from __future__ import annotations

import math
import random
from collections import Counter


def chunks(text: str, n_min: int = 2, n_max: int = 4) -> list[str]:
    out: list[str] = []
    for word in text.lower().split():
        if not word:
            continue
        w = f" {word} "
        for k in range(n_min, n_max + 1):
            off = 0
            out.append(w[off:off + k])
            while off + k < len(w):
                off += 1
                out.append(w[off:off + k])
            if off == 0:
                break
    return out


def fit_idf(docs: list[str], min_df: int = 2, n_min: int = 2, n_max: int = 4) -> dict[str, float]:
    df: Counter[str] = Counter()
    for doc in docs:
        df.update(set(chunks(doc, n_min, n_max)))
    n_docs = len(docs)
    return {t: math.log((1 + n_docs) / (1 + c)) + 1 for t, c in df.items() if c >= min_df}


def vectorize(doc: str, idf: dict[str, float], n_min: int = 2, n_max: int = 4) -> dict[str, float]:
    counts = Counter(c for c in chunks(doc, n_min, n_max) if c in idf)
    vec = {t: (1 + math.log(c)) * idf[t] for t, c in counts.items()}
    norm = math.sqrt(sum(x * x for x in vec.values())) or 1.0
    return {t: x / norm for t, x in vec.items()}


def train_lr(
    rows: list[dict[str, float]],
    labels: list[int],
    *,
    C: float = 4.0,
    epochs: int = 30,
    lr: float = 0.4,
    seed: int = 7,
) -> tuple[dict[str, float], float]:
    """SGD logistic regression. C is the same strength as scikit-learn's C (larger = less smoothing)."""
    rng = random.Random(seed)
    weights: dict[str, float] = {}
    bias = 0.0
    n = len(rows)
    order = list(range(n))
    for epoch in range(epochs):
        rng.shuffle(order)
        step = lr / (1 + epoch * 0.08)
        for i in order:
            z = bias
            row = rows[i]
            for term, value in row.items():
                z += weights.get(term, 0.0) * value
            z = max(-30.0, min(30.0, z))
            pred = 1 / (1 + math.exp(-z))
            grad = pred - labels[i]
            bias -= step * grad
            penalty = 1.0 / (C * n)
            for term, value in row.items():
                w = weights.get(term, 0.0)
                weights[term] = w - step * (grad * value + w * penalty)
    return weights, bias


def predict(weights: dict[str, float], bias: float, vec: dict[str, float]) -> float:
    z = bias + sum(weights.get(term, 0.0) * value for term, value in vec.items())
    z = max(-30.0, min(30.0, z))
    return 1 / (1 + math.exp(-z))


def scale(weights: dict[str, float], bias: float, temperature: float) -> tuple[dict[str, float], float]:
    """Divide the score by [temperature]. Above 1 pulls probabilities toward 0.5."""
    if temperature <= 0:
        raise ValueError("temperature must be positive")
    return {t: w / temperature for t, w in weights.items()}, bias / temperature
