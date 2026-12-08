# News model for the scam radar

This folder trains `app/src/main/assets/trend_model.json`. It does not train the
call and message model (`scam_model.json`).

```bash
python ml/news/train.py
```

`data/news.csv` is the labelled headlines (the saved RSS fixtures plus original
English, Hindi and Hinglish lines). Label 1 is a scam incident an ordinary
person could still fall for. Label 0 is arrest news, a market or tech story,
an awareness camp, or money already returned.

`metrics.json` is the last held-out precision, recall and scam-type accuracy.
The phone still tags the scam type with the keyword lists in `TrendCatalog.kt`.
A second type model is measured here and is not shipped in the app.
