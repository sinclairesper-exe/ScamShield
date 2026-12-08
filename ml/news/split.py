"""Put near-duplicate headlines in the same train/test fold.

A headline that shares 60% of its words with another, after digits are
normalised, is not a fair test of the first. Folds are assigned to whole
groups, so a test line never has a near-copy in the training lines.
"""
from __future__ import annotations

import hashlib
import re

TEST_PERCENT = 20
JACCARD = 0.6


def tokens(text: str) -> set[str]:
    lowered = text.lower()
    lowered = re.sub(r"\d+", "0", lowered)
    lowered = re.sub(r"[^\w\u0900-\u097f]+", " ", lowered)
    return {word for word in lowered.split() if word}


def jaccard(left: set[str], right: set[str]) -> float:
    if not left or not right:
        return 0.0
    shared = len(left & right)
    return shared / (len(left) + len(right) - shared)


def assign_splits(rows: list[dict]) -> None:
    """Group near-duplicates, then send each group wholly to train or to test."""
    bags = [tokens(row["text"]) for row in rows]
    parent = list(range(len(rows)))

    def find(i: int) -> int:
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    def union(i: int, j: int) -> None:
        ri, rj = find(i), find(j)
        if ri != rj:
            parent[rj] = ri

    for i in range(len(rows)):
        if not bags[i]:
            continue
        for j in range(i + 1, len(rows)):
            if jaccard(bags[i], bags[j]) >= JACCARD:
                union(i, j)

    groups: dict[int, list[int]] = {}
    for i in range(len(rows)):
        groups.setdefault(find(i), []).append(i)

    for members in groups.values():
        key = min(re.sub(r"\d+", "0", rows[i]["text"].strip().lower()) for i in members)
        digest = int(hashlib.md5(key.encode("utf-8")).hexdigest(), 16)
        split = "test" if digest % 100 < TEST_PERCENT else "train"
        group_id = f"{digest % 10**8:08d}"
        for i in members:
            rows[i]["split"] = split
            rows[i]["group"] = group_id


def max_train_overlap(rows: list[dict]) -> float:
    """Highest word-overlap between a test headline and any training headline."""
    train = [tokens(r["text"]) for r in rows if r["split"] == "train"]
    best = 0.0
    for row in rows:
        if row["split"] != "test":
            continue
        bag = tokens(row["text"])
        for other in train:
            score = jaccard(bag, other)
            if score > best:
                best = score
    return best
