"""
Evaluates the baseline model (the one inside the Android tool) on the frozen test sets
and writes results/baseline_report.md + results/baseline_results.json.

Tests:
  * Test calls (900, from frozen test sentences): accuracy, precision, recall, F1,
    false-alarm rate, ROC-AUC – overall and per language
  * Speech-to-text noise: the same calls with dropped words, typos, no punctuation
  * Test conversations (180): played sentence by sentence like a live call
      - scam detection rate, average sentences until HIGH (early detection)
      - false-alarm and warning rate on normal conversations
  * Demo scripts (17 hand-written calls used in the tool's demo)
  * Model size and speed (ms per prediction)

The transformer models are evaluated with the same functions in the Colab notebook.

Run:  python evaluate.py
"""
import json

from common import ML_DIR, baseline_predict_fn, evaluate_model, export_baseline, load_sentences, \
    summary_row, train_baseline, training_calls

RESULTS = ML_DIR / "results"
RESULTS.mkdir(exist_ok=True)

df = load_sentences()
texts, labels = training_calls(df)
vec, clf = train_baseline(texts, labels)
size_mb = export_baseline(vec, clf, RESULTS / "_tmp_model.json")
(RESULTS / "_tmp_model.json").unlink()

res = evaluate_model("Baseline: char TF-IDF + LogReg", baseline_predict_fn(vec, clf), size_mb=size_mb)
(RESULTS / "baseline_results.json").write_text(json.dumps(res, indent=1, ensure_ascii=False), encoding="utf-8")


def pct(x):
    return f"{x * 100:.1f}%"


t = res["test_calls"]
lines = [
    "# ScamShield baseline – evaluation report",
    "",
    "Model: character-chunk TF-IDF + Logistic Regression (the model inside the Android tool).",
    f"Trained on {len(texts)} calls built from {int((df.split == 'train').sum())} train sentences. "
    f"Tested on sentences it has never seen ({int((df.split == 'test').sum())} frozen test sentences).",
    "",
    "## 1. Test calls (900)",
    "",
    "| Metric | Value | Meaning |",
    "|---|---|---|",
    f"| Accuracy | {pct(t['accuracy'])} | calls classified correctly |",
    f"| Precision | {pct(t['precision'])} | of calls flagged as scam, how many really were |",
    f"| Recall | {pct(t['recall'])} | of real scams, how many were caught |",
    f"| F1 | {t['f1']:.3f} | balance of precision and recall |",
    f"| False-alarm rate | {pct(t['false_alarm_rate'])} | normal calls wrongly flagged |",
    f"| ROC-AUC | {t['roc_auc']:.3f} | 1.0 = perfect ranking of scam above normal |",
    "",
    "## 2. By language",
    "",
    "| Language | Accuracy | Recall | False alarms | F1 |",
    "|---|---|---|---|---|",
]
for lang, m in res["by_language"].items():
    lines.append(f"| {lang} | {pct(m['accuracy'])} | {pct(m['recall'])} | {pct(m['false_alarm_rate'])} | {m['f1']:.3f} |")
n = res["asr_noise"]
c = res["conversations"]
d = res["demo_scripts"]
lines += [
    "",
    "## 3. Robustness to speech-to-text mistakes",
    "",
    f"With ~15% words dropped, ~10% typos and no punctuation: F1 **{n['f1']:.3f}** "
    f"(clean: {t['f1']:.3f}), recall {pct(n['recall'])}, false alarms {pct(n['false_alarm_rate'])}.",
    "",
    "## 4. Live-call simulation (early detection)",
    "",
    "Each conversation is fed sentence by sentence, like the live tool. HIGH = 70%.",
    "",
    "| Test set | Scams reaching HIGH | Avg sentences to HIGH | Normal calls reaching HIGH | Normal calls reaching MEDIUM |",
    "|---|---|---|---|---|",
    f"| 180 test conversations | {pct(c['scam_detection_rate'])} | {c['avg_turns_to_detect']:.2f} | "
    f"{pct(c['normal_false_alarm_rate'])} | {pct(c['normal_warning_rate'])} |",
    f"| 17 demo scripts | {pct(d['scam_detection_rate'])} | {d['avg_turns_to_detect']:.2f} | "
    f"{pct(d['normal_false_alarm_rate'])} | {pct(d['normal_warning_rate'])} |",
    "",
    "Demo scripts in detail (score after each sentence):",
    "",
]
for r in d["per_conversation"]:
    tag = "scam" if r["label"] else "normal"
    lines.append(f"- {r['name']} ({tag}): {' → '.join(f'{int(v * 100)}' for v in r['curve'])}"
                 f"  | first HIGH at sentence {r['first_high_turn'] or 'never'}")
lines += [
    "",
    "## 5. Size and speed",
    "",
    f"Model file {res['size_mb']:.2f} MB; {res['latency_ms']:.2f} ms per prediction on this computer (Python).",
    "",
    "## Limitations",
    "",
    "- Sentences are hand-written (synthetic), not recordings of real calls.",
    "- The Hindi and Hinglish test sets are small (12–20 sentences per class), so their numbers are less certain.",
    "- Test calls are built by joining random test sentences, so their order is less natural than real calls.",
    "",
    "## Summary row (for the comparison table)",
    "",
    "```",
    json.dumps(summary_row(res), indent=1, ensure_ascii=False),
    "```",
]
(RESULTS / "baseline_report.md").write_text("\n".join(lines), encoding="utf-8")
print("\n".join(lines[:40]))
print(f"\nFull report: {RESULTS / 'baseline_report.md'}")
