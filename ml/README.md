# ScamShield – ML pipeline

```
data/raw/*.txt ──► build_dataset.py ──► data/dataset.csv          (every sentence + train/test split)
                                    ├─► data/test_calls.csv        (900 frozen test calls)
                                    └─► data/test_conversations.json (180 frozen live-call tests)
data/demo_scripts.json  (17 demo calls of the tool, kept out of training)

train_model.py ──► app/src/main/assets/scam_model.json   (baseline model inside the Android tool)
evaluate.py    ──► results/baseline_report.md            (all metrics for the baseline)
notebooks/ScamShield_transformer_comparison.ipynb  (Colab: MuRIL + DistilmBERT vs baseline)
common.py      ──  shared code: dataset, metrics, baseline – used by all of the above
```

## Step 1 – Dataset and evaluation

| File | What it holds |
|---|---|
| `data/raw/scam_sentences*.txt`, `normal_sentences*.txt` | one sentence per line, English / Hindi (देवनागरी) / Hinglish |
| `data/dataset.csv` | id, text, label (1 = scam), language, split, source file |
| `data/test_calls.csv` | 900 calls (1–4 sentences) built **only from test sentences** |
| `data/test_conversations.json` | 180 conversations (3–6 sentences) from test sentences, scored sentence by sentence |
| `data/demo_scripts.json` | the 17 demo calls in the tool (English, Hindi, Hinglish, normal) |

**Frozen test set:** each sentence goes to *test* (20%) or *train* (80%) based on a hash of its own text.
Adding new sentences later never moves old ones, so the test set stays the same and results stay comparable.
Sentences that appear in the demo scripts are kept out of training (`split = demo_only`).

**Metrics** (`common.py`):

| Metric | Why it matters for scam detection |
|---|---|
| Accuracy, precision, recall, F1, ROC-AUC | standard classification quality |
| **False-alarm rate** | normal calls wrongly flagged; a tool that cries wolf gets uninstalled |
| **Per language** | English vs Hindi vs Hinglish |
| **Speech-to-text noise** | same calls with ~15% words dropped, ~10% typos, no punctuation |
| **Early detection** | in a live call, how many sentences until the red alert (HIGH ≥ 70%) |
| **Normal calls turning yellow/red** | false alarms during a live call |
| **Outside dataset** (Colab) | BothBosu/scam-dialogue, written by other people: does the model generalise? |
| Size, latency | can it run on a phone? |

## Step 2 – Transformers vs baseline (Google Colab)

1. Zip this `ml` folder → `ml.zip`.
2. Open `notebooks/ScamShield_transformer_comparison.ipynb` in Google Colab
   (colab.research.google.com → File → Upload notebook).
3. Runtime → Change runtime type → **T4 GPU**.
4. Runtime → **Run all**, and upload `ml.zip` when asked. About 20–30 minutes.
5. You get: the comparison table, 4 charts, demo-call scores per model, the transformer's mistakes,
   the best model saved to Google Drive (for step 3), and `scamshield_results.zip`.

## Workflow when you add data

```
python build_dataset.py   # rebuild dataset + frozen test sets
python train_model.py     # retrain + export the tool's model
python evaluate.py        # new report in results/baseline_report.md
```
Then rebuild the Android tool in Android Studio.

## Honest limitations

- All sentences are hand-written (synthetic); the outside dataset is synthetic too.
- The Hindi and Hinglish test sets are small (12–20 sentences per class), so their scores are less certain.
- Test calls join random test sentences, so their order is less natural than real calls.

## Note (v0.3): benign OTP examples
`data/raw/normal_sentences*.txt` now contain many normal OTP / PIN / password / urgent / parcel sentences (own login OTPs,
bank OTP SMS, "never share your OTP" warnings), and `scam_sentences*.txt` contain more "tell / read out / send me the OTP, PIN, CVV"
requests, so the model stops treating the word OTP itself as a scam. The old "delivery OTP, please tell me" lines were removed from the
normal class because they look exactly like a scam OTP request. The app does not rely on the model alone: see "How a message gets its
score" in the main README.
