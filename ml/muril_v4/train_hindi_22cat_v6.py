"""v6: continue fine-tuning MuRIL v5 with new Hindi 22-category data (offline-fraud focus).

Starts from /workspace/muril-space/scamshield-muril-v5 (read-only, never modified).
Replays v4_pool train + hindi_22cat_train.csv + new clean v6 supplement, with extra weight
on Category 22 (Offline and identity theft).
"""
import argparse
import csv
import hashlib
import json
import os
import random
import shutil
import sys
import time

REPO_ML = "/workspace/muril-hindi-22cat/ScamShield/ml/muril_v4"
sys.path.insert(0, REPO_ML)

import numpy as np  # noqa: E402
import torch  # noqa: E402
from torch.utils.data import DataLoader  # noqa: E402
from transformers import (AutoModelForSequenceClassification, AutoTokenizer,  # noqa: E402
                          get_linear_schedule_with_warmup)

from pipeline import normalize  # noqa: E402
from predict import ScamShieldV4  # noqa: E402

SRC = "/workspace/muril-space/scamshield-muril-v5"
POOL = "/workspace/muril-space/v4/data/v4_pool.csv"
SUPP_V5 = os.path.join(REPO_ML, "data", "hindi_22cat_train.csv")
CONFIG = os.path.join(REPO_ML, "v4_config.json")
MAXLEN, BS, WEIGHT_DECAY, WARMUP, SEED = 128, 16, 0.01, 0.1, 42
HINDI_FA_LIMIT = 0.025
F1_TOLERANCE = 0.005
LOG_HINDI_THRESHOLDS = (0.80, 0.95)
LANGS = ("English", "Hindi", "Hinglish")


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def load_data(extra_csv, cat22_boost=1):
    pool = read_csv(POOL)
    train = [r for r in pool if r["part"] == "train"]
    val = [r for r in pool if r["part"] == "val"]
    targeted = [r for r in train if r["source"].startswith("v4:")]
    v5_supp = read_csv(SUPP_V5)
    v6_extra = read_csv(extra_csv)
    cat22_extra = [r for r in v6_extra if int(r["family"]) == 22]

    def pairs(items, clean=str):
        return [(clean(r["text"]), int(r["label"])) for r in items]

    rows = pairs(train) + pairs(train, normalize) + pairs(targeted)
    rows += pairs(v5_supp) + pairs(v5_supp, normalize)
    rows += pairs(v6_extra) + pairs(v6_extra, normalize)
    for _ in range(cat22_boost):
        rows += pairs(cat22_extra)

    print(
        f"train examples {len(rows)} (scam {sum(y for _, y in rows)}): "
        f"pool {len(train)}x2+{len(targeted)}, v5_supp {len(v5_supp)}x2, "
        f"v6_extra {len(v6_extra)}x2, cat22_boost +{len(cat22_extra)}x{cat22_boost}; val {len(val)}",
        flush=True,
    )
    return rows, val


def metrics(labels, preds):
    tp = sum(1 for y, p in zip(labels, preds) if y and p)
    fp = sum(1 for y, p in zip(labels, preds) if not y and p)
    pos = sum(labels)
    neg = len(labels) - pos
    return {
        "caught": tp, "scams": pos, "fa": fp, "normals": neg,
        "recall": tp / max(1, pos), "far": fp / max(1, neg),
        "f1": 2 * tp / max(1, tp + fp + pos),
    }


def evaluate(tok, model, cfg, val, tag):
    clf = ScamShieldV4.__new__(ScamShieldV4)
    clf.tok, clf.model, clf.max_len = tok, model.eval(), MAXLEN
    clf.cfg = cfg
    texts = [r["text"] for r in val]
    scores = clf.model_scores(texts)
    clf.model_scores = lambda _: scores
    result = {}
    for thr in LOG_HINDI_THRESHOLDS:
        clf.cfg = dict(cfg, thresholds=dict(cfg["thresholds"], Hindi=thr))
        preds = [int(r["is_scam"]) for r in clf.predict_many(texts)]
        stats = result[f"{thr:.2f}"] = {}
        for name in ("ALL",) + LANGS:
            keep = [i for i, r in enumerate(val) if name == "ALL" or r["language"] == name]
            m = stats[name] = metrics([int(val[i]["label"]) for i in keep], [preds[i] for i in keep])
            print(
                f"[{tag}] Hindi thr {thr:.2f} val {name:<9} caught {m['caught']}/{m['scams']} "
                f"({m['recall']:.1%})  false alarms {m['fa']}/{m['normals']} ({m['far']:.1%})  "
                f"F1 {m['f1']:.4f}",
                flush=True,
            )
    return result


def rejection(stats, base):
    why = []
    if stats["Hindi"]["far"] > HINDI_FA_LIMIT:
        why.append(f"Hindi false alarms {stats['Hindi']['far']:.1%} is over {HINDI_FA_LIMIT:.1%}")
    for lang in LANGS:
        if stats[lang]["f1"] < base[lang]["f1"] - F1_TOLERANCE - 1e-9:
            why.append(f"{lang} F1 fell {base[lang]['f1']:.4f} -> {stats[lang]['f1']:.4f}")
    return why


def save(model, tok, cfg, folder, note):
    os.makedirs(folder, exist_ok=True)
    model.save_pretrained(folder)
    tok.save_pretrained(folder)
    for name in ("pipeline.py", "predict.py"):
        shutil.copy(os.path.join(REPO_ML, name), folder)
    with open(os.path.join(folder, "v4_config.json"), "w", encoding="utf-8") as f:
        json.dump(dict(cfg, model=note), f, ensure_ascii=False, indent=2)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--extra-csv", required=True)
    parser.add_argument("--ckpt-dir", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--lr", type=float, default=5e-6)
    parser.add_argument("--epochs", type=int, default=2)
    parser.add_argument("--cat22-boost", type=int, default=1)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    v5_sha_before = sha256_file(os.path.join(SRC, "model.safetensors"))
    print(f"v5 sha256 before: {v5_sha_before}", flush=True)

    random.seed(args.seed)
    np.random.seed(args.seed)
    torch.manual_seed(args.seed)
    torch.set_num_threads(8)

    rows, val = load_data(args.extra_csv, cat22_boost=args.cat22_boost)
    with open(CONFIG, encoding="utf-8") as f:
        cfg = json.load(f)
    served = f"{cfg['thresholds']['Hindi']:.2f}"

    tok = AutoTokenizer.from_pretrained(SRC)
    model = AutoModelForSequenceClassification.from_pretrained(SRC)
    print(f"loaded {SRC} (lr={args.lr}, epochs={args.epochs}, cat22_boost={args.cat22_boost})", flush=True)

    enc = tok([t for t, _ in rows], truncation=True, padding=True, max_length=MAXLEN, return_tensors="pt")
    labels = torch.tensor([y for _, y in rows], dtype=torch.long)

    class DS(torch.utils.data.Dataset):
        def __len__(self):
            return len(labels)
        def __getitem__(self, i):
            return {k: v[i] for k, v in enc.items()} | {"labels": labels[i]}

    loader = DataLoader(DS(), batch_size=BS, shuffle=True, generator=torch.Generator().manual_seed(args.seed))
    steps = len(loader) * args.epochs
    print(f"batches per epoch {len(loader)}, total steps {steps}, warmup {int(WARMUP * steps)}", flush=True)

    base = evaluate(tok, model, cfg, val, "epoch0_v5")

    opt = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=WEIGHT_DECAY)
    sched = get_linear_schedule_with_warmup(opt, int(WARMUP * steps), steps)
    best = None

    for ep in range(1, args.epochs + 1):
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
            if i % 50 == 0:
                eta = (len(loader) - i - 1) * (time.time() - start) / (i + 1) / 60
                print(f"  epoch {ep} step {i + 1}/{len(loader)} loss {total / (i + 1):.4f} eta {eta:.1f} min", flush=True)
        print(f"epoch {ep} loss {total / len(loader):.4f} ({time.time() - start:.0f}s)", flush=True)
        folder = os.path.join(args.ckpt_dir, f"epoch{ep}")
        note = f"scamshield-muril-v6 candidate (epoch {ep}, continued from v5, Hindi 22-cat + offline focus)"
        save(model, tok, cfg, folder, note)
        stats = evaluate(tok, model, cfg, val, f"epoch{ep}")
        with open(os.path.join(folder, "val_metrics.json"), "w", encoding="utf-8") as f:
            json.dump({"epoch0": base, f"epoch{ep}": stats}, f, indent=2)
        why = rejection(stats[served], base[served])
        if why:
            print(f"epoch {ep} val gate warning: {'; '.join(why)}", flush=True)
        else:
            key = (stats[served]["ALL"]["f1"], -stats[served]["Hindi"]["far"])
            if best is None or key > best[0]:
                best = (key, ep, folder)

    v5_sha_after = sha256_file(os.path.join(SRC, "model.safetensors"))
    assert v5_sha_before == v5_sha_after, "v5 weights changed!"
    print(f"v5 sha256 verified unchanged: {v5_sha_after}", flush=True)

    if best is not None:
        if os.path.exists(args.out_dir):
            shutil.rmtree(args.out_dir)
        shutil.copytree(best[2], args.out_dir)
        print(f"selected epoch {best[1]} -> {args.out_dir}", flush=True)
    else:
        print(f"no epoch passed strict val gate; inspect checkpoints in {args.ckpt_dir}", flush=True)


if __name__ == "__main__":
    main()
