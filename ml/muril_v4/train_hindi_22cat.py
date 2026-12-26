"""v5: continue fine-tuning MuRIL v4 with the Hindi 22-family supplement.

    python3 ml/muril_v4/train_hindi_22cat.py --dry-run   # checks everything, trains nothing
    python3 ml/muril_v4/train_hindi_22cat.py

Starts from the v4 weights. Training data, all short sentences:
  v4_pool.csv part == "train": raw and pipeline.normalize'd, plus the "v4:" targeted rows
  once more raw (train_v4.py also counted them twice);
  data/hindi_22cat_train.csv: raw and normalized.
Inference feeds the model raw text.

Epochs are compared on v4_pool.csv part == "val" only, with this folder's pipeline.py
rules and v4_config.json thresholds. The frozen test split, coverage_testset.csv and
hindi_22cat_eval.csv are never read by training. --dry-run runs check_train_overlap.py
(which does read them) in a separate process.

Each epoch is logged with the Hindi threshold at 0.80 and at 0.95. Selection uses the
threshold in v4_config.json, the one that ships. An epoch can be saved as v5 only if
English, Hinglish and Hindi F1 are each within 0.005 of the v4 weights (epoch0) and
Hindi false alarms are at most 2.5%. Among those, highest overall F1.
"""
import argparse
import csv
import json
import os
import random
import shutil
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import numpy as np  # noqa: E402
import torch  # noqa: E402
from torch.utils.data import DataLoader  # noqa: E402
from transformers import (AutoModelForSequenceClassification, AutoTokenizer,  # noqa: E402
                          get_linear_schedule_with_warmup)

from pipeline import normalize  # noqa: E402
from predict import ScamShieldV4  # noqa: E402

SRC = "/workspace/muril-space/scamshield-muril-v4"
POOL = "/workspace/muril-space/v4/data/v4_pool.csv"
SUPPLEMENT = os.path.join(HERE, "data", "hindi_22cat_train.csv")
CONFIG = os.path.join(HERE, "v4_config.json")
CKPT = "/workspace/muril-space/scamshield-muril-v5-ckpt2"
OUT = "/workspace/muril-space/scamshield-muril-v5"
MAXLEN, BS, LR, EPOCHS, WEIGHT_DECAY, WARMUP, SEED = 128, 16, 5e-6, 2, 0.01, 0.1, 42
HINDI_FA_LIMIT = 0.025
F1_TOLERANCE = 0.005
LOG_HINDI_THRESHOLDS = (0.80, 0.95)
LANGS = ("English", "Hindi", "Hinglish")


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def load_data():
    pool = read_csv(POOL)
    train = [r for r in pool if r["part"] == "train"]
    val = [r for r in pool if r["part"] == "val"]
    targeted = [r for r in train if r["source"].startswith("v4:")]
    extra = read_csv(SUPPLEMENT)
    assert (len(train), len(targeted), len(val), len(extra)) == (1773, 91, 663, 726), \
        (f"unexpected row counts: train {len(train)}, v4 targeted {len(targeted)}, "
         f"val {len(val)}, supplement {len(extra)}")

    def pairs(items, clean=str):
        return [(clean(r["text"]), int(r["label"])) for r in items]

    rows = pairs(train) + pairs(train, normalize) + pairs(targeted)
    rows += pairs(extra) + pairs(extra, normalize)
    print(f"train examples {len(rows)} (scam {sum(y for _, y in rows)}): pool {len(train)} raw + "
          f"{len(train)} normalized + {len(targeted)} targeted raw, supplement {len(extra)} raw + "
          f"{len(extra)} normalized; val {len(val)}", flush=True)
    return rows, val


def metrics(labels, preds):
    tp = sum(1 for y, p in zip(labels, preds) if y and p)
    fp = sum(1 for y, p in zip(labels, preds) if not y and p)
    pos = sum(labels)
    neg = len(labels) - pos
    return {"caught": tp, "scams": pos, "fa": fp, "normals": neg,
            "recall": tp / max(1, pos), "far": fp / max(1, neg),
            "f1": 2 * tp / max(1, tp + fp + pos)}


def evaluate(tok, model, cfg, val, tag):
    """Score val as predict.py serves it (raw text, rules, safe override, thresholds).

    Logs every Hindi threshold in LOG_HINDI_THRESHOLDS; returns {threshold: stats}.
    """
    clf = ScamShieldV4.__new__(ScamShieldV4)  # reuse the in-memory weights
    clf.tok, clf.model, clf.max_len = tok, model.eval(), MAXLEN
    clf.cfg = cfg
    texts = [r["text"] for r in val]
    scores = clf.model_scores(texts)
    clf.model_scores = lambda _: scores  # run the model once for all thresholds
    result = {}
    for thr in LOG_HINDI_THRESHOLDS:
        clf.cfg = dict(cfg, thresholds=dict(cfg["thresholds"], Hindi=thr))
        preds = [int(r["is_scam"]) for r in clf.predict_many(texts)]
        stats = result[f"{thr:.2f}"] = {}
        for name in ("ALL",) + LANGS:
            keep = [i for i, r in enumerate(val) if name == "ALL" or r["language"] == name]
            m = stats[name] = metrics([int(val[i]["label"]) for i in keep], [preds[i] for i in keep])
            print(f"[{tag}] Hindi thr {thr:.2f} val {name:<9} caught {m['caught']}/{m['scams']} "
                  f"({m['recall']:.1%})  false alarms {m['fa']}/{m['normals']} ({m['far']:.1%})  "
                  f"F1 {m['f1']:.4f}", flush=True)
    return result


def rejection(stats, base):
    """Why an epoch cannot become v5; empty when it can."""
    why = []
    if stats["Hindi"]["far"] > HINDI_FA_LIMIT:
        why.append(f"Hindi false alarms {stats['Hindi']['far']:.1%} is over {HINDI_FA_LIMIT:.1%}")
    for lang in LANGS:
        if stats[lang]["f1"] < base[lang]["f1"] - F1_TOLERANCE - 1e-9:
            why.append(f"{lang} F1 fell {base[lang]['f1']:.4f} -> {stats[lang]['f1']:.4f}")
    return why


def save(model, tok, cfg, folder, note):
    model.save_pretrained(folder)
    tok.save_pretrained(folder)
    for name in ("pipeline.py", "predict.py"):
        shutil.copy(os.path.join(HERE, name), folder)
    with open(os.path.join(folder, "v4_config.json"), "w", encoding="utf-8") as f:
        json.dump(dict(cfg, model=note), f, ensure_ascii=False, indent=2)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--dry-run", action="store_true",
                        help="check data, overlap, model loading and the val baseline; train nothing")
    args = parser.parse_args()

    # A leftover v5 folder could be mistaken for the result of this run.
    if os.path.exists(OUT) and not args.dry_run:
        raise SystemExit(f"{OUT} already exists; move it away before training")

    random.seed(SEED)
    np.random.seed(SEED)
    torch.manual_seed(SEED)
    torch.set_num_threads(8)

    rows, val = load_data()
    if args.dry_run:
        subprocess.run([sys.executable, os.path.join(HERE, "check_train_overlap.py")], check=True)

    with open(CONFIG, encoding="utf-8") as f:
        cfg = json.load(f)
    served = f"{cfg['thresholds']['Hindi']:.2f}"
    assert served in [f"{t:.2f}" for t in LOG_HINDI_THRESHOLDS], f"Hindi threshold {served} is not logged"
    tok = AutoTokenizer.from_pretrained(SRC)
    model = AutoModelForSequenceClassification.from_pretrained(SRC)
    print(f"loaded {SRC}", flush=True)

    def collate(batch):
        enc = tok([t for t, _ in batch], truncation=True, max_length=MAXLEN, padding=True,
                  return_tensors="pt")
        enc["labels"] = torch.tensor([y for _, y in batch])
        return enc

    loader = DataLoader(rows, batch_size=BS, shuffle=True, collate_fn=collate,
                        generator=torch.Generator().manual_seed(SEED))
    steps = EPOCHS * len(loader)
    print(f"batches per epoch {len(loader)}, total steps {steps}, warmup {int(WARMUP * steps)}")
    longest = max(len(ids) for ids in tok([t for t, _ in rows])["input_ids"])
    print(f"longest training example {longest} tokens (max length {MAXLEN})", flush=True)

    base = evaluate(tok, model, cfg, val, "epoch0")
    print(f"selection uses Hindi threshold {served}", flush=True)
    if args.dry_run:
        print("DRY RUN OK: nothing was trained or saved")
        return

    opt = torch.optim.AdamW(model.parameters(), lr=LR, weight_decay=WEIGHT_DECAY)
    sched = get_linear_schedule_with_warmup(opt, int(WARMUP * steps), steps)
    best = None
    for ep in range(1, EPOCHS + 1):
        model.train()
        start, total = time.time(), 0.0
        for i, batch in enumerate(loader):
            loss = model(**batch).loss
            opt.zero_grad()
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            sched.step()
            total += float(loss.detach())
            if i % 25 == 0:
                eta = (len(loader) - i - 1) * (time.time() - start) / (i + 1) / 60
                print(f"  epoch {ep} step {i + 1}/{len(loader)} loss {total / (i + 1):.4f} "
                      f"eta {eta:.1f} min", flush=True)
        print(f"epoch {ep} loss {total / len(loader):.4f} ({time.time() - start:.0f}s)", flush=True)
        folder = os.path.join(CKPT, f"epoch{ep}")
        note = f"scamshield-muril-v5 candidate (epoch {ep}, continued from v4, Hindi 22-family supplement)"
        save(model, tok, cfg, folder, note)
        stats = evaluate(tok, model, cfg, val, f"epoch{ep}")
        with open(os.path.join(folder, "val_metrics.json"), "w", encoding="utf-8") as f:
            json.dump({"epoch0": base, f"epoch{ep}": stats}, f, indent=2)
        why = rejection(stats[served], base[served])
        if why:
            print(f"epoch {ep} not eligible: {'; '.join(why)}", flush=True)
            continue
        key = (stats[served]["ALL"]["f1"], -stats[served]["Hindi"]["far"])
        if best is None or key > best[0]:
            best = (key, ep, folder)

    if best is None:
        print(f"No epoch met the bar; {OUT} was not written. Checkpoints are in {CKPT}")
        return
    shutil.copytree(best[2], OUT)
    print(f"saved epoch {best[1]} to {OUT}")


if __name__ == "__main__":
    main()
