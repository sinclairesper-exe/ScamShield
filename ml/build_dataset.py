"""
Builds the ScamShield dataset and the FROZEN test sets.

Input:  data/raw/*.txt          (one sentence per line; file name gives language + label)
        data/demo_scripts.json  (the tool's demo calls – kept out of training)
Output: data/dataset.csv            every sentence with language, label, split (train/test)
        data/test_calls.csv         1-4 sentence "calls" built ONLY from test sentences
        data/test_conversations.json multi-sentence conversations from test sentences,
                                    played turn by turn for the early-detection metric

The train/test split is decided by a hash of each sentence (see common.frozen_split),
so the test set stays frozen when you add new sentences later.

Run:  python build_dataset.py
"""
import json
import random

import pandas as pd

from common import DATA_DIR, RAW_DIR, RAW_FILES, frozen_split, load_conversations, make_calls

rows, seen = [], set()
demo_lines = {t.strip().lower() for c in load_conversations("demo_scripts") for t in c["turns"]}

for fname, (lang, label) in RAW_FILES.items():
    for line in (RAW_DIR / fname).read_text(encoding="utf-8").splitlines():
        text = line.strip()
        key = text.lower()
        if not text or key in seen:
            continue  # skip blanks and duplicates
        seen.add(key)
        split = "demo_only" if key in demo_lines else frozen_split(text)
        rows.append({"text": text, "label": label, "language": lang, "split": split, "source": fname})

df = pd.DataFrame(rows)
df.insert(0, "id", range(len(df)))
df.to_csv(DATA_DIR / "dataset.csv", index=False)

# ---- frozen test calls (for accuracy / precision / recall / F1 / false alarms) ----
rng = random.Random(2026)
calls = []
for (lang, label), g in df[df.split == "test"].groupby(["language", "label"]):
    for text, y in make_calls(g.text.tolist(), int(label), 150, rng):
        calls.append({"text": text, "label": y, "language": lang})
pd.DataFrame(calls).to_csv(DATA_DIR / "test_calls.csv", index=False)

# ---- frozen test conversations (for early detection: how many sentences until HIGH) ----
rng = random.Random(2027)
convs = []
for (lang, label), g in df[df.split == "test"].groupby(["language", "label"]):
    sents = g.text.tolist()
    for i in range(30):
        k = rng.randint(3, min(6, len(sents)))
        convs.append({"name": f"{lang}_{'scam' if label else 'normal'}_{i}", "language": lang,
                      "label": int(label), "turns": rng.sample(sents, k)})
(DATA_DIR / "test_conversations.json").write_text(json.dumps(convs, ensure_ascii=False, indent=1),
                                                  encoding="utf-8")

print("Sentences per split / language / label:")
print(df.pivot_table(index=["language", "label"], columns="split", values="id", aggfunc="count", fill_value=0))
print(f"\nTest calls: {len(calls)}   Test conversations: {len(convs)}")
