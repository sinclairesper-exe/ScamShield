"""
Train the ScamShield baseline AI model and export it for the Android tool.

Model: character-chunk TF-IDF + Logistic Regression
  1. Every word is cut into small letter chunks of 2-4 characters ("character n-grams"),
     e.g. " otp " -> " o", "ot", "tp", "p ", " ot", "otp", "tp ", " otp", "otp ".
     Chunks work for English, Hindi (देवनागरी) and Hinglish alike and survive spelling changes.
  2. TF-IDF turns the chunks into numbers (how important each chunk is).
  3. Logistic Regression learns a weight for every chunk (positive = scam-like).
  4. The vocabulary + weights are exported to app/src/main/assets/scam_model.json;
     ScamModel.kt repeats the same maths on the phone (offline).

IMPORTANT: trained on the TRAIN split only (see build_dataset.py), so the frozen test set
is never seen – the model in the tool is exactly the model that evaluate.py measures.

Run:  python build_dataset.py   (after adding sentences)
      python train_model.py
      python evaluate.py        (full report)
"""
import numpy as np

from common import ML_DIR, export_baseline, load_sentences, train_baseline, training_calls

OUT = ML_DIR.parent / "app" / "src" / "main" / "assets" / "scam_model.json"

df = load_sentences()
texts, labels = training_calls(df)
print(f"Training on {len(texts)} calls built from {int((df.split == 'train').sum())} train sentences")
vec, clf = train_baseline(texts, labels)
size = export_baseline(vec, clf, OUT)
print(f"Exported {len(vec.vocabulary_)} features -> {OUT} ({size:.2f} MB)")

terms = vec.get_feature_names_out()
order = np.argsort(clf.coef_[0])
print("Top scam chunks  :", " | ".join(terms[order[-20:]][::-1]))
print("Top normal chunks:", " | ".join(terms[order[:20]]))
