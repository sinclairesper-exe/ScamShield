# News model for the scam radar

This folder trains `app/src/main/assets/trend_model.json`. It does not train the
call and message model (`scam_model.json`).

```bash
python ml/news/train.py
```

`data/news.csv` is the labelled headlines: saved RSS fixtures, hand-written
lines, and a smaller set of templates. Label 1 is a scam incident an ordinary
person could still fall for. Label 0 is arrest or seizure news, a market or
tech story, an awareness camp, or money already returned.

The train/test split keeps near-duplicates together. Digits are normalised,
and headlines with a word overlap of 0.6 or more go in the same fold, so a
test line is not a copy of a training line.

`metrics.json` is the last held-out precision, recall and scam-type accuracy.
The phone still tags the scam type with the keyword lists in `TrendCatalog.kt`.
A second type model is measured here and is not shipped in the app.
