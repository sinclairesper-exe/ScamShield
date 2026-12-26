"""Re-score saved MuRIL v4 model outputs with the current rules. No weights needed.

Tune on validation and the fresh Hindi checking set only. Score the frozen test
split once, after the rules are fixed:

    python ml/muril_v4/score_saved.py --split val
    python ml/muril_v4/score_saved.py --split fresh
    python ml/muril_v4/score_saved.py --split test
"""
import argparse
import csv
import os
import sys
from collections import defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from pipeline import detect_language, rule_monthly_return, rule_otp_request, rule_safe_normal

THRESHOLDS = {"English": 0.80, "Hindi": 0.95, "Hinglish": 0.95}
RULE_SCORE = 0.99

SPLITS = {
    "val": ("scores/scores_val_all.csv", "e2_raw"),
    "fresh": ("scores/fresh_hindi_scores_v4.csv", "v4_model"),
    "test": ("scores/final_test_scores_v4.csv", "v4_model"),
}


def load_rows(split):
    rel, score_key = SPLITS[split]
    path = os.path.join(HERE, rel)
    with open(path, encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    return rows, score_key


def decide(text, model_score, use_new_rules):
    lang = detect_language(text)
    thr = THRESHOLDS[lang]
    p = float(model_score)
    fired = []
    if rule_otp_request(text):
        fired.append("otp_request")
    if rule_monthly_return(text):
        fired.append("monthly_return")
    safe = bool(use_new_rules and rule_safe_normal(text) and not fired)
    if safe:
        return False, min(p, max(thr - 0.01, 0.0)), fired, ["safe_normal"], lang
    is_scam = bool(fired) or p >= thr
    score = max(p, RULE_SCORE) if fired else p
    return is_scam, score, fired, [], lang


def old_otp_request(text):
    """The v4 OTP rule before the delivery / first-person skip."""
    from pipeline import _NEG_RE, _OTP_RE, _clauses, normalize
    t = normalize(text)
    for c in _clauses(t):
        if _OTP_RE.search(c) and not _NEG_RE.search(c):
            return True
    return False


def decide_before(text, model_score):
    lang = detect_language(text)
    thr = THRESHOLDS[lang]
    p = float(model_score)
    fired = []
    if old_otp_request(text):
        fired.append("otp_request")
    if rule_monthly_return(text):
        fired.append("monthly_return")
    is_scam = bool(fired) or p >= thr
    score = max(p, RULE_SCORE) if fired else p
    return is_scam, score, fired, [], lang


def metrics(rows, score_key, decide_fn):
    stats = defaultdict(lambda: {"n": 0, "tp": 0, "fp": 0, "tn": 0, "fn": 0, "scam": 0, "norm": 0})
    details = []
    for r in rows:
        text = r["text"]
        label = int(float(r["label"]))
        lang = r["language"]
        is_scam, score, fired, safe, det = decide_fn(text, r[score_key])
        pred = 1 if is_scam else 0
        for key in ("ALL", lang):
            s = stats[key]
            s["n"] += 1
            if label == 1:
                s["scam"] += 1
                if pred:
                    s["tp"] += 1
                else:
                    s["fn"] += 1
            else:
                s["norm"] += 1
                if pred:
                    s["fp"] += 1
                else:
                    s["tn"] += 1
        details.append({
            "text": text, "label": label, "language": lang, "pred": pred,
            "score": score, "model": float(r[score_key]), "fired": fired, "safe": safe,
        })
    return stats, details


def print_stats(title, stats):
    print(title)
    for key in ("ALL", "Hindi", "English", "Hinglish"):
        if key not in stats:
            continue
        s = stats[key]
        acc = (s["tp"] + s["tn"]) / s["n"] if s["n"] else 0.0
        caught = f"{s['tp']}/{s['scam']}" if s["scam"] else "0/0"
        fa = f"{s['fp']}/{s['norm']}" if s["norm"] else "0/0"
        rec = (s["tp"] / s["scam"]) if s["scam"] else 0.0
        far = (s["fp"] / s["norm"]) if s["norm"] else 0.0
        print(f"  {key}: accuracy {acc:.1%}  scams caught {caught} ({rec:.1%})  "
              f"false alarms {fa} ({far:.1%})")


def previously_caught_now_missed(before, after):
    lost = []
    for b, a in zip(before, after):
        if b["label"] == 1 and b["pred"] == 1 and a["pred"] == 0:
            lost.append(a["text"])
    return lost


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--split", choices=sorted(SPLITS), required=True)
    args = parser.parse_args()
    rows, score_key = load_rows(args.split)
    before_stats, before = metrics(rows, score_key, decide_before)
    after_stats, after = metrics(rows, score_key, lambda t, p: decide(t, p, True))
    print(f"Split: {args.split}  ({len(rows)} messages)")
    print_stats("BEFORE", before_stats)
    print_stats("AFTER", after_stats)
    lost = previously_caught_now_missed(before, after)
    print(f"Previously caught scams now missed: {len(lost)}")
    for text in lost:
        print("  MISS", text)
    print("AFTER false alarms:")
    for row in after:
        if row["label"] == 0 and row["pred"] == 1:
            print(f"  FA [{row['language']}] {row['text']}")
    print("AFTER misses:")
    for row in after:
        if row["label"] == 1 and row["pred"] == 0:
            print(f"  MISS [{row['language']}] {row['text']}")


if __name__ == "__main__":
    main()
