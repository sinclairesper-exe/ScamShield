"""Zero-leakage check for data/hindi_22cat_train.csv against every Hindi evaluation set.

    python3 ml/muril_v4/check_train_overlap.py

Fails (exit 1) on any exact match or any word Jaccard >= 0.45. Both sides go through
pipeline.normalize, then lower-casing and punctuation removal. Words are split with an
explicit Devanagari range: \\w+ would break words apart at every vowel sign and
give wrong Jaccard values. Only training rows are printed, never evaluation text.
"""
import csv
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)

from pipeline import normalize  # noqa: E402

TRAIN = os.path.join(HERE, "data", "hindi_22cat_train.csv")
EVAL_SETS = [
    os.path.join(HERE, "scores", "final_test_scores_v4.csv"),
    os.path.join(ROOT, "app", "src", "test", "resources", "coverage_testset.csv"),
    os.path.join(HERE, "data", "hindi_22cat_eval.csv"),
    os.path.join(HERE, "scores", "fresh_hindi_scores_v4.csv"),
]
LIMIT = 0.45
# Latin letters, digits and Devanagari (without the danda marks U+0964/U+0965).
_WORD = re.compile(r"[a-z0-9\u0900-\u0963\u0966-\u097f]+")


def words(text):
    return _WORD.findall(normalize(text).lower())


def read_texts(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return [r["text"] for r in csv.DictReader(f)]


def jaccard(a, b):
    return len(a & b) / len(a | b) if a | b else 0.0


def check(train_texts, eval_paths=EVAL_SETS):
    """Return (per-set report, offending training rows)."""
    train = [(" ".join(w), set(w)) for w in map(words, train_texts)]
    report, bad = [], []
    for path in eval_paths:
        rows = [(" ".join(w), set(w)) for w in map(words, read_texts(path))]
        if not rows:
            raise SystemExit(f"no rows in {path}; the check would be empty")
        exact_set = {s for s, _ in rows}
        worst, exact = 0.0, 0
        for i, (s, w) in enumerate(train):
            top = max(jaccard(w, other) for _, other in rows)
            same = s in exact_set
            exact += same
            worst = max(worst, top)
            if same or top >= LIMIT:
                bad.append((os.path.basename(path), i, top, train_texts[i]))
        report.append((os.path.basename(path), len(rows), exact, worst))
    return report, bad


def main():
    texts = read_texts(TRAIN)
    report, bad = check(texts)
    print(f"training rows: {len(texts)}")
    for name, n, exact, worst in report:
        print(f"  {name:<30} eval rows {n:<4} exact matches {exact}  max word Jaccard {worst:.3f}")
    for name, i, score, text in bad:
        print(f"  TOO CLOSE to {name}: csv line {i + 2}, Jaccard {score:.3f}: {text}")
    print("FAIL" if bad else f"PASS: no exact match and every Jaccard is below {LIMIT}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
