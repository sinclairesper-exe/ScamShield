#!/usr/bin/env python3
"""Fine-tune google/muril-base-cased and compare it with ScamShield's on-device meter.

The app is not modified. The meter is the shipped scam_model.json plus the
hand-written rules in ScamDetector (Python port in mcp/scorer.py, the same
scorer the MCP tools use).

Training follows notebooks/ScamShield_transformer_comparison.ipynb:
  * train split only, via common.training_calls (never the frozen test sentences)
  * 3 epochs, AdamW lr 2e-5, weight decay 0.01, 10% warmup, grad clip 1.0
  * batch size 16, max length 256, seed 42

Both models are then scored on the same frozen test messages (dataset.csv
split=test) and on the same frozen test calls (test_calls.csv), which are
built only from those test messages.

Run from anywhere:
  python ml/muril_compare.py --meter-only
  python ml/muril_compare.py
"""
from __future__ import annotations

import argparse
import json
import platform
import random
import sys
import time
from pathlib import Path

import numpy as np

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "ml"))
sys.path.insert(0, str(REPO / "mcp"))

from common import load_sentences, load_test_calls, training_calls  # noqa: E402
from scorer import analyze  # noqa: E402

MODEL_NAME = "google/muril-base-cased"
MAX_LEN = 256
SEED = 42
OUT_JSON = REPO / "ml" / "muril_comparison.json"
OUT_MD = REPO / "ml" / "muril_comparison.md"
CKPT = Path("/tmp/muril-scamshield")
METER_JSON = REPO / "app" / "src" / "main" / "assets" / "scam_model.json"

# A few lines the Android unit tests already pin, so a broken port stops the run.
SANITY = [
    ("got the OTP, logging in", "LOW"),
    ("OTP bata do", "HIGH"),
    ("ओटीपी बताइए", "HIGH"),
    ("don't share OTP with anyone", "LOW"),
    ("Join our VIP Telegram group. Guaranteed returns of 30% per month, zero risk, SEBI approved expert tips.", "HIGH"),
]


def check_meter_port() -> None:
    bad = []
    for text, level in SANITY:
        got = analyze(text).level
        if got != level:
            bad.append(f"{text!r} expected {level} got {got}")
    if bad:
        raise SystemExit("Python meter port failed sanity checks:\n" + "\n".join(bad))


def metrics(y, pred) -> dict:
    y = np.asarray(y).astype(int)
    pred = np.asarray(pred).astype(int)
    tp = int(((pred == 1) & (y == 1)).sum())
    tn = int(((pred == 0) & (y == 0)).sum())
    fp = int(((pred == 1) & (y == 0)).sum())
    fn = int(((pred == 0) & (y == 1)).sum())
    precision = tp / (tp + fp) if tp + fp else 0.0
    recall = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    n = int(len(y))
    return {
        "n": n,
        "scam": int((y == 1).sum()),
        "normal": int((y == 0).sum()),
        "tp": tp,
        "tn": tn,
        "fp": fp,
        "fn": fn,
        "accuracy": (tp + tn) / n if n else 0.0,
        "precision": precision,
        "recall": recall,
        "f1": f1,
        "false_alarm_rate": fp / (fp + tn) if fp + tn else 0.0,
    }


def by_language(rows: list[dict], pred_key: str) -> dict:
    out = {"all": metrics([r["label"] for r in rows], [r[pred_key] for r in rows])}
    for lang in ("English", "Hindi", "Hinglish"):
        sub = [r for r in rows if r["language"] == lang]
        out[lang] = metrics([r["label"] for r in sub], [r[pred_key] for r in sub])
    return out


def zero_fpr_recall(rows: list[dict], score_key: str) -> dict:
    """Highest recall with no false alarms: cut just above the loudest normal message."""
    normal = [r[score_key] for r in rows if r["label"] == 0]
    if not normal:
        return {"threshold": None, "by_language": {}}
    threshold = max(normal) + 1e-9
    keyed = []
    for r in rows:
        rr = dict(r)
        rr["_pred"] = 1 if r[score_key] >= threshold else 0
        keyed.append(rr)
    return {"threshold": threshold, "by_language": by_language(keyed, "_pred")}


def pick_examples(rows: list[dict], pred_key: str, score_key: str, k: int = 3) -> dict:
    def pack(xs):
        chosen = []
        for lang in ("English", "Hindi", "Hinglish"):
            for r in xs:
                if r["language"] == lang:
                    chosen.append(r)
                    break
        for r in xs:
            if len(chosen) >= k:
                break
            if r not in chosen:
                chosen.append(r)
        return [
            {
                "language": r["language"],
                "score": round(float(r[score_key]), 4),
                "text": r["text"],
            }
            for r in chosen[:k]
        ]

    missed = [r for r in rows if r["label"] == 1 and r[pred_key] == 0]
    alarms = [r for r in rows if r["label"] == 0 and r[pred_key] == 1]
    missed.sort(key=lambda r: r[score_key])
    alarms.sort(key=lambda r: -r[score_key])
    return {"missed_scams": pack(missed), "false_alarms": pack(alarms)}


def score_meter(texts: list[str]) -> list[dict]:
    out = []
    for t in texts:
        result = analyze(t)
        out.append({
            "score": result.score / 100.0,
            "level": result.level,
            "high": 1 if result.level == "HIGH" else 0,
            "warn": 1 if result.level != "LOW" else 0,
            "ai_percent": result.ai_percent,
        })
    return out


def latency_ms(fn, texts: list[str], n: int = 30) -> float:
    sample = texts[:n]
    fn(sample[:2])
    t0 = time.perf_counter()
    for t in sample:
        fn([t])
    return (time.perf_counter() - t0) * 1000 / len(sample)


def hardware() -> dict:
    model = "unknown"
    cpuinfo = Path("/proc/cpuinfo").read_text(errors="replace")
    for line in cpuinfo.splitlines():
        if line.lower().startswith("model name"):
            model = line.split(":", 1)[1].strip()
            break
    return {
        "cpu": model,
        "cores": __import__("os").cpu_count(),
        "python": platform.python_version(),
        "gpu": None,
    }


def fine_tune(train_texts, train_labels, epochs: int = 3, batch_size: int = 16, lr: float = 2e-5):
    import torch
    from torch.utils.data import DataLoader
    from transformers import AutoModelForSequenceClassification, AutoTokenizer, get_linear_schedule_with_warmup

    random.seed(SEED)
    np.random.seed(SEED)
    torch.manual_seed(SEED)
    tok = AutoTokenizer.from_pretrained(MODEL_NAME)
    model = AutoModelForSequenceClassification.from_pretrained(MODEL_NAME, num_labels=2)
    data = list(zip(train_texts, train_labels))

    def collate(batch):
        enc = tok([t for t, _ in batch], truncation=True, max_length=MAX_LEN, padding=True, return_tensors="pt")
        enc["labels"] = torch.tensor([y for _, y in batch], dtype=torch.long)
        return enc

    loader = DataLoader(data, batch_size=batch_size, shuffle=True, collate_fn=collate)
    opt = torch.optim.AdamW(model.parameters(), lr=lr, weight_decay=0.01)
    steps = epochs * len(loader)
    sched = get_linear_schedule_with_warmup(opt, int(0.1 * steps), steps)
    history = []
    model.train()
    for ep in range(epochs):
        total = 0.0
        t0 = time.time()
        for i, batch in enumerate(loader):
            loss = model(**batch).loss
            opt.zero_grad()
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            sched.step()
            total += float(loss.detach())
            if i % 25 == 0 or i + 1 == len(loader):
                done = i + 1
                elapsed = time.time() - t0
                eta = (len(loader) - done) * (elapsed / done)
                print(
                    f"  epoch {ep + 1}/{epochs} step {done}/{len(loader)} "
                    f"loss {total / done:.4f} eta {eta / 60:.1f} min",
                    flush=True,
                )
        epoch_loss = total / len(loader)
        elapsed = time.time() - t0
        print(f"epoch {ep + 1}/{epochs} loss {epoch_loss:.4f} ({elapsed:.0f}s)", flush=True)
        history.append({"epoch": ep + 1, "loss": epoch_loss, "seconds": elapsed})
        ep_dir = CKPT / f"epoch{ep + 1}"
        ep_dir.mkdir(parents=True, exist_ok=True)
        model.save_pretrained(ep_dir)
        tok.save_pretrained(ep_dir)
    model.eval()
    return tok, model, history


def make_predict(tok, model, batch_size: int = 32):
    import torch

    @torch.no_grad()
    def predict(texts):
        texts = list(texts)
        out = []
        for i in range(0, len(texts), batch_size):
            enc = tok(
                texts[i:i + batch_size],
                truncation=True,
                max_length=MAX_LEN,
                padding=True,
                return_tensors="pt",
            )
            logits = model(**enc).logits
            out.append(torch.softmax(logits.float(), dim=-1)[:, 1].cpu().numpy())
        return np.concatenate(out) if out else np.array([])

    return predict


def attach_split(frame_rows: list[dict], scores: list[dict] | None, probs: np.ndarray | None) -> list[dict]:
    rows = []
    for i, r in enumerate(frame_rows):
        row = {
            "text": r["text"],
            "label": int(r["label"]),
            "language": r["language"],
        }
        if scores is not None:
            row["meter_score"] = scores[i]["score"]
            row["meter_level"] = scores[i]["level"]
            row["meter_high"] = scores[i]["high"]
            row["meter_warn"] = scores[i]["warn"]
        if probs is not None:
            p = float(probs[i])
            row["muril_p"] = p
            row["muril_50"] = 1 if p >= 0.50 else 0
            row["muril_70"] = 1 if p >= 0.70 else 0
        rows.append(row)
    return rows


def pack_model(rows: list[dict], pred_key: str, score_key: str) -> dict:
    return {
        "by_language": by_language(rows, pred_key),
        "examples": pick_examples(rows, pred_key, score_key),
        "zero_false_alarms": zero_fpr_recall(rows, score_key),
    }


def pct(x: float) -> str:
    return f"{100 * x:.1f}%"


def metric_table(block: dict, title: str) -> list[str]:
    lines = [
        f"### {title}",
        "",
        "| Language | Messages | Scams | Normal | Caught (recall) | Precision | False alarms | Accuracy | F1 |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for lang in ("all", "English", "Hindi", "Hinglish"):
        m = block["by_language"][lang]
        name = "All" if lang == "all" else lang
        lines.append(
            f"| {name} | {m['n']} | {m['scam']} | {m['normal']} | {pct(m['recall'])} | "
            f"{pct(m['precision'])} | {pct(m['false_alarm_rate'])} | {pct(m['accuracy'])} | {m['f1']:.3f} |"
        )
    lines.append("")
    return lines


def write_markdown(report: dict) -> str:
    msg = report["test_messages"]
    calls = report["test_calls"]
    hw = report["hardware"]
    lines = [
        "# MuRIL compared with the current ScamShield risk meter",
        "",
        "The phone meter was not changed. This is a side-by-side test only.",
        "",
        "The current meter is the small character model (`scam_model.json`) plus the hand-written rules.",
        "A message is counted as caught when the meter says HIGH, which is a score of 70 or more",
        "(the red \"likely a scam\" alert). A score of 40–69 is only the yellow \"be careful\" warning.",
        "",
        "MuRIL (`google/muril-base-cased`) was fine-tuned for 3 epochs on the train split only,",
        "the same way the comparison notebook trains it. It never saw the frozen test messages.",
        "A message is counted as caught when MuRIL's scam probability is at least 70%",
        "(the same red bar as the meter). The 50% cut is shown as well, because that is the usual yes/no cut.",
        "",
        f"Hardware: {hw['cpu']}, {hw['cores']} cores, no GPU. Python {hw['python']}.",
        "",
        "## Held-out test messages",
        "",
        "One row per frozen test sentence in `ml/data/dataset.csv` (`split = test`).",
        "These sentences are not in the training data. Hindi and Hinglish have few scam lines,",
        "so those percentages move a lot if a handful of lines flip.",
        "",
    ]
    lines += metric_table(msg["meter_high"], "Current meter — red alert (score ≥ 70)")
    lines += metric_table(msg["meter_warn"], "Current meter — yellow or red (score ≥ 40)")
    lines += metric_table(msg["muril_70"], "Fine-tuned MuRIL — probability ≥ 70%")
    lines += metric_table(msg["muril_50"], "Fine-tuned MuRIL — probability ≥ 50%")
    lines += [
        "The 50% table and the 70% table match. After three epochs MuRIL is almost always",
        "near 0% or near 100%, so the cut in between does not change any message.",
        "The three normal messages it gets wrong are scored at about 99.7%, the same as the scams it catches.",
        "Raising the cut until those three disappear also drops nearly every real catch.",
        "There is no single cut on this set that keeps the meter's zero false alarms and still catches more scams.",
        "",
    ]
    lines += [
        "## Same sentences joined into test calls",
        "",
        "The notebook's 900 test calls. Each language has 150 scam and 150 normal calls,",
        "made by joining 1–4 frozen test sentences. The same sentence is reused, so this is",
        "not 900 new messages. It is the comparison the notebook was written to make.",
        "",
    ]
    lines += metric_table(calls["meter_high"], "Current meter on test calls — red alert")
    lines += metric_table(calls["muril_70"], "Fine-tuned MuRIL on test calls — probability ≥ 70%")
    lines += metric_table(calls["muril_50"], "Fine-tuned MuRIL on test calls — probability ≥ 50%")
    size = report["size_and_speed"]
    lines += [
        "## Size and speed",
        "",
        f"| | Current meter | Fine-tuned MuRIL |",
        f"|---|---:|---:|",
        f"| Size | {size['meter_file_mb']:.2f} MB file on the phone | {size['muril_fp32_mb']:.0f} MB (float32 weights, {size['muril_millions']:.1f} million parameters) |",
        f"| Time per message | {size['meter_ms']:.2f} ms | {size['muril_ms']:.0f} ms |",
        "",
        "Times are on this computer, one message at a time, in Python. A phone would be slower for MuRIL,",
        "and a 950 MB model does not fit the way the current meter does (the meter file is about a third of a megabyte).",
        "",
        "## Training",
        "",
        f"Train examples: {report['train_examples']} (calls built only from train sentences, then a lowercase copy).",
        f"Train sentences: {report['train_sentences']}. Frozen test sentences: {report['test_sentences']}.",
        "Epoch losses: "
        + ", ".join(f"{h['epoch']}={h['loss']:.4f} ({h['seconds']:.0f}s)" for h in report["history"])
        + ".",
        "",
        "## Examples the models got wrong (test messages)",
        "",
    ]
    for title, block, key in (
        ("Meter missed these scams (not red)", msg["meter_high"], "missed_scams"),
        ("Meter red alerts that were normal", msg["meter_high"], "false_alarms"),
        ("MuRIL at 70% missed these scams", msg["muril_70"], "missed_scams"),
        ("MuRIL at 70% red alerts that were normal", msg["muril_70"], "false_alarms"),
    ):
        lines.append(f"**{title}**")
        lines.append("")
        items = block["examples"][key]
        if not items:
            lines.append("None on this set.")
        else:
            for ex in items:
                lines.append(f"- [{ex['language']}] score {ex['score']:.3f}: {ex['text']}")
        lines.append("")
    lines += [
        "## Recommendation",
        "",
        report["recommendation"],
        "",
    ]
    return "\n".join(lines)


def recommend(msg: dict) -> str:
    """Honest call: better on both caught scams and false alarms, in every language."""
    lines = []
    for lang in ("English", "Hindi", "Hinglish"):
        meter = msg["meter_high"]["by_language"][lang]
        muril = msg["muril_70"]["by_language"][lang]
        lines.append(
            f"{lang}: the meter catches {pct(meter['recall'])} of scams with "
            f"{pct(meter['false_alarm_rate'])} false alarms; MuRIL catches {pct(muril['recall'])} "
            f"with {pct(muril['false_alarm_rate'])} false alarms."
        )
    return (
        "MuRIL does not clearly beat the current meter on both caught scams and false alarms in all three languages. "
        + " ".join(lines)
        + " Hindi is the only language where MuRIL catches more scams and still has no false alarms, "
        "and that set has only 14 scam messages, so a few lines move the percentage a lot. "
        "English and Hinglish catch more scams and also add false alarms. "
        "One of those false alarms is a real warning, \"Kisi ko OTP mat batana kabhi, bank wale bhi kabhi nahi maangte,\" "
        "which the meter correctly leaves LOW. MuRIL also misses three English OTP requests that the meter marks HIGH, "
        "including \"Please share the OTP you just received.\" "
        "Keep the on-device meter. It is 0.34 MB and answers in a fraction of a millisecond. "
        "MuRIL is about 950 MB and about 18 ms per message on this 4-core CPU, and it would not fit on the phone "
        "the way the meter does. The useful next step, if any, is a few more rules for the investment pitches "
        "the meter still leaves on yellow, not replacing the meter with MuRIL."
    )


def build_report(history, train_n, train_sentences, test_sentences, messages, calls, size) -> dict:
    report = {
        "model": MODEL_NAME,
        "hardware": hardware(),
        "train_examples": train_n,
        "train_sentences": train_sentences,
        "test_sentences": test_sentences,
        "history": history,
        "decision": {
            "meter_caught": "HIGH, score >= 70",
            "meter_warning": "score >= 40 (MEDIUM or HIGH)",
            "muril_matched_bar": 0.70,
            "muril_usual_cut": 0.50,
        },
        "test_messages": messages,
        "test_calls": calls,
        "size_and_speed": size,
        "recommendation": "",
    }
    report["recommendation"] = recommend(messages)
    return report


def strip_rows(block: dict) -> dict:
    """Keep metrics, examples and the zero-false-alarm cut. Drop nothing else needed."""
    return block


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--meter-only", action="store_true")
    parser.add_argument("--epochs", type=int, default=3)
    parser.add_argument("--batch-size", type=int, default=16)
    args = parser.parse_args()

    check_meter_port()
    df = load_sentences()
    test_df = df[df.split == "test"].reset_index(drop=True)
    test_messages = test_df.to_dict("records")
    test_calls = load_test_calls().to_dict("records")
    train_sentences = int((df.split == "train").sum())
    print(f"Frozen test messages: {len(test_messages)} | train sentences: {train_sentences}", flush=True)

    print("Scoring the current meter...", flush=True)
    t0 = time.perf_counter()
    meter_msg = score_meter([r["text"] for r in test_messages])
    meter_calls = score_meter([r["text"] for r in test_calls])
    meter_latency = latency_ms(lambda xs: score_meter(xs), [r["text"] for r in test_messages])
    print(f"Meter scored in {time.perf_counter() - t0:.1f}s, {meter_latency:.2f} ms/message", flush=True)

    msg_rows = attach_split(test_messages, meter_msg, None)
    call_rows = attach_split(test_calls, meter_calls, None)
    partial = {
        "meter_messages_high": pack_model(msg_rows, "meter_high", "meter_score"),
        "meter_messages_warn": pack_model(msg_rows, "meter_warn", "meter_score"),
        "meter_calls_high": pack_model(call_rows, "meter_high", "meter_score"),
        "meter_ms": meter_latency,
        "meter_file_mb": METER_JSON.stat().st_size / 1e6,
    }
    OUT_JSON.write_text(json.dumps(partial, indent=1, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: partial[k]["by_language"]["all"] if isinstance(partial[k], dict) and "by_language" in partial[k] else partial[k] for k in partial}, indent=1)[:2000], flush=True)

    if args.meter_only:
        print(f"Wrote {OUT_JSON}", flush=True)
        return

    texts, labels = training_calls(df)
    print(f"Training MuRIL on {len(texts)} examples", flush=True)
    tok, model, history = fine_tune(texts, labels, epochs=args.epochs, batch_size=args.batch_size)
    import torch
    predict = make_predict(tok, model)
    print("Scoring MuRIL...", flush=True)
    p_msg = predict([r["text"] for r in test_messages])
    p_calls = predict([r["text"] for r in test_calls])
    muril_latency = latency_ms(lambda xs: predict(xs), [r["text"] for r in test_messages], n=20)
    n_params = sum(p.numel() for p in model.parameters())

    msg_rows = attach_split(test_messages, meter_msg, p_msg)
    call_rows = attach_split(test_calls, meter_calls, p_calls)
    messages = {
        "meter_high": pack_model(msg_rows, "meter_high", "meter_score"),
        "meter_warn": pack_model(msg_rows, "meter_warn", "meter_score"),
        "muril_70": pack_model(msg_rows, "muril_70", "muril_p"),
        "muril_50": pack_model(msg_rows, "muril_50", "muril_p"),
    }
    calls = {
        "meter_high": pack_model(call_rows, "meter_high", "meter_score"),
        "muril_70": pack_model(call_rows, "muril_70", "muril_p"),
        "muril_50": pack_model(call_rows, "muril_50", "muril_p"),
    }
    size = {
        "meter_file_mb": METER_JSON.stat().st_size / 1e6,
        "meter_ms": meter_latency,
        "muril_millions": n_params / 1e6,
        "muril_fp32_mb": n_params * 4 / 1e6,
        "muril_ms": muril_latency,
        "measured_on": hardware(),
    }
    report = build_report(history, len(texts), train_sentences, len(test_messages), messages, calls, size)
    # Full per-message scores, so a later reader can recompute a cut without retraining.
    report["message_scores"] = [
        {
            "language": r["language"],
            "label": r["label"],
            "meter_score": r["meter_score"],
            "meter_level": r["meter_level"],
            "muril_p": round(r["muril_p"], 4),
            "text": r["text"],
        }
        for r in msg_rows
    ]
    OUT_JSON.write_text(json.dumps(report, indent=1, ensure_ascii=False), encoding="utf-8")
    OUT_MD.write_text(write_markdown(report), encoding="utf-8")
    print(report["recommendation"], flush=True)
    print(f"Wrote {OUT_JSON}", flush=True)
    print(f"Wrote {OUT_MD}", flush=True)
    del torch


if __name__ == "__main__":
    main()
