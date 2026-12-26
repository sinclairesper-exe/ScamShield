"""Run the live MuRIL v4 weights + the repo pipeline on three labelled sets.

    python3 ml/muril_v4/eval_hindi_22cat.py
    python3 ml/muril_v4/eval_hindi_22cat.py --model-dir DIR --out-json out.json

Only the weights and tokenizer come from --model-dir. The rules, safe override and
thresholds always come from this folder (pipeline.py, v4_config.json), so an older
copy of pipeline.py next to the weights is never used.

Sets:
  a) frozen test split   scores/final_test_scores_v4.csv (text and label only)
  b) coverage Hindi rows app/src/test/resources/coverage_testset.csv
  c) balanced Hindi 22   data/hindi_22cat_eval.csv

A message counts as flagged only when the pipeline says is_scam. The "suspicious"
band is not counted as a catch or as a false alarm; it is shown in the lists.
"""
import argparse
import csv
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)

from predict import ScamShieldV4  # noqa: E402  (imports pipeline.py from HERE)

DEFAULT_MODEL_DIR = "/workspace/muril-space/scamshield-muril-v4"
CONFIG = os.path.join(HERE, "v4_config.json")
FROZEN = os.path.join(HERE, "scores", "final_test_scores_v4.csv")
COVERAGE = os.path.join(ROOT, "app", "src", "test", "resources", "coverage_testset.csv")
BALANCED = os.path.join(HERE, "data", "hindi_22cat_eval.csv")
RECALL_TARGET = 0.97  # at least this share of scams caught
FA_TARGET = 0.05      # strictly less than this share of normal messages flagged

FAMILY = dict(enumerate([
    "Authority impersonation", "Service and utility impersonation", "Family and friend",
    "UPI and payments", "Banking and card", "Investment and trading", "Crypto",
    "Ponzi pyramid MLM", "Jobs and earning", "Loans", "Shopping and marketplace",
    "SMS WhatsApp social", "Email and business", "Tech support and malware",
    "Romance matrimony sextortion", "Lottery and advance fee", "AI and deepfake",
    "Telecom tricks", "Property rental travel", "Charity education health",
    "Gambling and gaming", "Offline and identity theft",
], start=1))


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def evaluate(clf, rows):
    out = []
    for row, res in zip(rows, clf.predict_many([r["text"] for r in rows])):
        out.append({
            "family": int(row["family"]) if row.get("family") else None,
            "label": int(row["label"]),
            "text": row["text"],
            "pred": int(res["is_scam"]),
            "model_score": res["model_score"],
            "score": res["score"],
            "language": res["language"],
            "threshold": res["threshold"],
            "rules_fired": res["rules_fired"],
            "safe_override": res["safe_override"],
            "verdict": res["label"],
        })
    return out


def summary(rows):
    scams = [r for r in rows if r["label"] == 1]
    normals = [r for r in rows if r["label"] == 0]
    tp = sum(r["pred"] for r in scams)
    fp = sum(r["pred"] for r in normals)
    return {
        "n": len(rows),
        "scams": len(scams),
        "caught": tp,
        "recall": tp / len(scams) if scams else None,
        "normals": len(normals),
        "false_alarms": fp,
        "false_alarm_rate": fp / len(normals) if normals else None,
        "accuracy": (tp + len(normals) - fp) / len(rows) if rows else None,
    }


def frac(k, n):
    return f"{k}/{n} ({k / n:.1%})" if n else "0/0 (n/a)"


def line(name, s):
    return (f"  {name:<9} scams caught {frac(s['caught'], s['scams']):<16} "
            f"false alarms {frac(s['false_alarms'], s['normals']):<14} "
            f"accuracy {s['accuracy']:.1%}")


def show(row):
    fam = f"f{row['family']:<2} " if row["family"] else ""
    rules = ",".join(row["rules_fired"]) or "-"
    safe = ",".join(row["safe_override"]) or "-"
    print(f"  {fam}model={row['model_score']:.4f} thr={row['threshold']} lang={row['language']} "
          f"verdict={row['verdict']} rules={rules} safe={safe}\n      {row['text']}")


def show_errors(rows):
    misses = [r for r in rows if r["label"] == 1 and not r["pred"]]
    alarms = [r for r in rows if r["label"] == 0 and r["pred"]]
    print(f"\nMissed scams ({len(misses)}):")
    for r in misses:
        show(r)
    print(f"\nFalse alarms ({len(alarms)}):")
    for r in alarms:
        show(r)


def family_report(title, rows):
    print(f"\n{'=' * 100}\n{title}\n{'=' * 100}")
    print(f"{'#':>2}  {'family':<34} {'scams caught':<16} {'false alarms':<16} targets missed")
    families = {}
    for n, name in FAMILY.items():
        s = summary([r for r in rows if r["family"] == n])
        missed = []
        if s["recall"] is not None and s["recall"] < RECALL_TARGET:
            missed.append("recall")
        if s["false_alarm_rate"] is not None and s["false_alarm_rate"] >= FA_TARGET:
            missed.append("false-alarm")
        families[n] = dict(s, name=name, targets_missed=missed)
        print(f"{n:>2}  {name:<34} {frac(s['caught'], s['scams']):<16} "
              f"{frac(s['false_alarms'], s['normals']):<16} {', '.join(missed) or '-'}")
    total = summary(rows)
    print(line("OVERALL", total))
    show_errors(rows)
    return {"overall": total, "families": families, "rows": rows}


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--model-dir", default=DEFAULT_MODEL_DIR)
    parser.add_argument("--out-json")
    args = parser.parse_args()

    clf = ScamShieldV4(args.model_dir)
    with open(CONFIG, encoding="utf-8") as f:
        clf.cfg = json.load(f)  # replace the copy that sits next to the weights
    print(f"weights: {args.model_dir}\nconfig:  {CONFIG}\nthresholds: {clf.cfg['thresholds']}")

    frozen_in = read_csv(FROZEN)
    frozen = evaluate(clf, frozen_in)
    # Language groups use the dataset's own label, as in score_saved.py.
    frozen_stats = {"ALL": summary(frozen)}
    for lang in ("Hindi", "English", "Hinglish"):
        frozen_stats[lang] = summary([p for p, r in zip(frozen, frozen_in) if r["language"] == lang])
    print(f"\n{'=' * 100}\n(a) Frozen test split\n{'=' * 100}")
    for name, s in frozen_stats.items():
        print(line(name, s))
    show_errors(frozen)

    coverage = evaluate(clf, [r for r in read_csv(COVERAGE) if r["lang"] == "hi"])
    cov = family_report("(b) coverage_testset.csv, Hindi rows", coverage)
    bal = family_report("(c) hindi_22cat_eval.csv (balanced, held out)", evaluate(clf, read_csv(BALANCED)))

    if args.out_json:
        result = {
            "model_dir": args.model_dir,
            "config": clf.cfg,
            "targets": {"recall_min": RECALL_TARGET, "false_alarm_below": FA_TARGET},
            "frozen_test": {"stats": frozen_stats, "rows": frozen},
            "coverage_hindi": cov,
            "hindi_22cat_eval": bal,
        }
        with open(args.out_json, "w", encoding="utf-8") as f:
            json.dump(result, f, ensure_ascii=False, indent=1)
        print(f"\nwrote {args.out_json}")


if __name__ == "__main__":
    main()
