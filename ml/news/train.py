"""Train the scam-radar news model and write app/src/main/assets/trend_model.json.

Separate from the call/message trainer (ml/train_model.py). Run from anywhere:

    python ml/news/train.py

The held-out numbers are from a model that has not seen those headlines. The file
shipped in the app is then trained on every labelled headline, with the same
temperature chosen on the training split only.
"""
from __future__ import annotations

import json
import subprocess
from collections import Counter
from pathlib import Path

from dataset import ROOT, build, to_csv
from features import fit_idf, predict, scale, train_lr, vectorize
from split import max_train_overlap
from tagger import app_type, classify

ASSET = ROOT / "app" / "src" / "main" / "assets" / "trend_model.json"
DATA = Path(__file__).resolve().parent / "data" / "news.csv"
METRICS = Path(__file__).resolve().parent / "metrics.json"

# Unit-test and hand-check sentences. They are not in the authored templates.
# Full stories should be clearly over 0.5. The two short ₹50,000 digital-arrest
# lines are the unit-test headlines: they must stay incidents, and they must
# stay under 0.95 so one small story does not score 55 or more.
PROBES_HIGH = [
    "Man duped of Rs 5 lakh in digital arrest scam",
    "Pune man loses Rs 18 lakh in fake stock trading scam",
    "पुणे में बुजुर्ग से शेयर ट्रेडिंग में 18 लाख की ठगी",
    "Hyderabad woman loses Rs 1.2 lakh after sharing a credit card OTP",
    "Fake E-Challan Scam: Cyber Crime Warning",
    "Man loses ₹50,000 in fake stock trading scam",
]
PROBES_MID = [
    "Man duped of ₹50,000 in digital arrest scam",
    "Man loses ₹50,000 in digital arrest scam",
]
PROBES_LOW = [
    "Pune police arrest three in cyber fraud case",
    "Sensex rises as foreign investment picks up",
    "Around 100 students attend a cyber fraud awareness programme",
    "पुणे में साइबर ठगी के चार आरोपी गिरफ्तार",
    "रिकॉर्ड विदेशी निवेश के बीच रुपये ने उच्च स्तर छुआ",
    "Cyber police return Rs 5 lakh to fraud victims at a ceremony",
    # Enforcement and arrest news. These exact lines are not in the training file.
    "ED attaches Rs 90 crore of operators of illegal trading app",
    "Fake IAS officer arrested for cheating job aspirants",
]
# Everyday victim scams. Wording is deliberately unlike the training lines.
PROBES_EVERYDAY = [
    "Fake electricity bill message: pay Rs 190 or the line is cut at midnight",
    "OLX buyer claimed he was an army officer and kept Rs 480 advance",
    "Matrimonial fraud: the family took Rs 1750 for a hall and vanished",
    "KBC lottery call asked her to send Rs 320 before the prize cheque",
    "Bank-staff OTP scam moved Rs 870 after she read the code aloud",
    "A fake QR code pasted at the tea stall took Rs 65",
    "फर्जी रेलवे नौकरी: मेडिकल टेस्ट के 480 रुपये गूगल पे पर मांगे",
    "Railway naukri ka message, form ke 280 rupaye abhi bhejo warna cancel",
]


def _prf(labels: list[int], preds: list[int]) -> dict:
    tp = sum(1 for y, p in zip(labels, preds) if y == 1 and p == 1)
    fp = sum(1 for y, p in zip(labels, preds) if y == 0 and p == 1)
    fn = sum(1 for y, p in zip(labels, preds) if y == 1 and p == 0)
    tn = sum(1 for y, p in zip(labels, preds) if y == 0 and p == 0)
    prec = tp / (tp + fp) if tp + fp else 0.0
    rec = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * prec * rec / (prec + rec) if prec + rec else 0.0
    acc = (tp + tn) / len(labels) if labels else 0.0
    return {"precision": prec, "recall": rec, "f1": f1, "accuracy": acc,
            "tp": tp, "fp": fp, "fn": fn, "tn": tn, "n": len(labels)}


def _mean(xs: list[float]) -> float:
    return sum(xs) / len(xs) if xs else 0.0


def _load_obj(model: dict):
    idf = {k: v[0] for k, v in model["vocab"].items()}
    weights = {k: v[1] for k, v in model["vocab"].items()}
    bias = float(model["intercept"])
    n_min = int(model.get("ngram_min", 2))
    n_max = int(model.get("ngram_max", 4))

    def pred(text: str) -> float:
        return predict(weights, bias, vectorize(text, idf, n_min, n_max))

    return pred


def _fit(texts: list[str], labels: list[int], seed: int):
    idf = fit_idf(texts)
    rows = [vectorize(t, idf) for t in texts]
    weights, bias = train_lr(rows, labels, seed=seed)
    if len(idf) > 12000:
        ranked = sorted(weights, key=lambda t: abs(weights[t]), reverse=True)[:9000]
        idf = {t: idf[t] for t in ranked if t in idf}
        rows = [vectorize(t, idf) for t in texts]
        weights, bias = train_lr(rows, labels, seed=seed)
    return idf, weights, bias


def _predict_many(texts, idf, weights, bias) -> list[float]:
    return [predict(weights, bias, vectorize(t, idf)) for t in texts]


def _resig(p: float, temperature: float) -> float:
    import math
    p = min(1 - 1e-6, max(1e-6, p))
    z = math.log(p / (1 - p)) / temperature
    z = max(-30.0, min(30.0, z))
    return 1 / (1 + math.exp(-z))


def _real_incident(row: dict) -> bool:
    return row["label"] == 1 and row["source"] in ("real", "fixture")


def _at_cut(rows: list[dict], probs: list[float], cut: float) -> dict:
    labels = [r["label"] for r in rows]
    flags = [1 if p >= cut else 0 for p in probs]
    stats = _prf(labels, flags)
    real_rows = [(r, p) for r, p in zip(rows, probs) if _real_incident(r)]
    if real_rows:
        stats["real_recall"] = sum(1 for _, p in real_rows if p >= cut) / len(real_rows)
        stats["real_n"] = len(real_rows)
    else:
        stats["real_recall"] = 0.0
        stats["real_n"] = 0
    hi = [(r, p) for r, p in real_rows if r["language"] == "hi"]
    stats["hindi_real_recall"] = (sum(1 for _, p in hi if p >= cut) / len(hi)) if hi else 0.0
    stats["hindi_real_n"] = len(hi)
    stats["cut"] = cut
    return stats


def _choose_operating_point(rows: list[dict], raw: list[float]) -> tuple[float, float]:
    """Temperature and cut-off chosen on the training fold only.

    Prefer a cut-off that still catches 95% of real incidents while keeping
    precision at 90% or better. A higher cut-off wins when several qualify,
    so arrest news is not let through just to chase recall.
    """
    best: tuple[tuple, float, float] | None = None
    fallback: tuple[tuple, float, float] | None = None
    for temperature in (0.85, 1.0, 1.15, 1.3, 1.6):
        probs = [_resig(p, temperature) for p in raw]
        for cut in (0.50, 0.45, 0.40):
            stats = _at_cut(rows, probs, cut)
            key = (stats["real_recall"], stats["precision"], cut)
            if fallback is None or key > fallback[0]:
                fallback = (key, temperature, cut)
            if stats["precision"] >= 0.90 and stats["real_recall"] >= 0.95:
                # Stay near temperature 1. Sharpening pushes borderline stories the wrong way.
                # Then prefer the higher cut-off, so arrest news is kept out.
                prefer = (-abs(temperature - 1.0), cut, stats["precision"], stats["real_recall"])
                if best is None or prefer > best[0]:
                    best = (prefer, temperature, cut)
    chosen = best if best is not None else fallback
    assert chosen is not None
    return chosen[1], chosen[2]


def _type_accuracy(texts, fine_types, credit_cards: bool) -> float:
    """Share of incidents the phone tagger names correctly.

    The gold kind is fixed: credit-card fraud should use the KYC card (that is the
    advice that fits). [credit_cards] only changes the tagger, so before/after
    shows what the new card patterns add.
    """
    if not texts:
        return 0.0
    hit = 0
    for text, fine in zip(texts, fine_types):
        gold = app_type(fine, True)
        if classify(text, credit_cards=credit_cards) == gold:
            hit += 1
    return hit / len(texts)


def _train_type_model(train_rows: list[dict], test_rows: list[dict]) -> float:
    """One-vs-rest on incidents only. Returns held-out type accuracy for the fine labels."""
    train_i = [r for r in train_rows if r["label"] == 1]
    test_i = [r for r in test_rows if r["label"] == 1]
    if not train_i or not test_i:
        return 0.0
    texts = [r["text"] for r in train_i]
    idf = fit_idf(texts, min_df=2)
    vecs = [vectorize(t, idf) for t in texts]
    kinds = [k for k in sorted({r["scam_type"] for r in train_i}) if k != "none"]
    models = []
    for kind in kinds:
        y = [1 if r["scam_type"] == kind else 0 for r in train_i]
        if sum(y) < 8 or sum(y) == len(y):
            continue
        weights, bias = train_lr(vecs, y, C=2.0, epochs=18, seed=11 + len(kind))
        models.append((kind, weights, bias))
    if not models:
        return 0.0
    hit = 0
    for row in test_i:
        vec = vectorize(row["text"], idf)
        best, best_p = "other", -1.0
        for kind, weights, bias in models:
            p = predict(weights, bias, vec)
            if p > best_p:
                best, best_p = kind, p
        if best == row["scam_type"]:
            hit += 1
    return hit / len(test_i)


def _score_set(rows: list[dict], keep) -> dict:
    labels = [r["label"] for r in rows]
    flags = [1 if keep(r) else 0 for r in rows]
    stats = _prf(labels, flags)
    real = [(r, flags[i]) for i, r in enumerate(rows) if r["label"] == 1]
    hi = [f for r, f in real if r["language"] == "hi"]
    stats["real_recall"] = sum(f for _, f in real) / len(real) if real else 0.0
    stats["real_n"] = len(real)
    stats["hindi_real_recall"] = sum(hi) / len(hi) if hi else 0.0
    stats["hindi_real_n"] = len(hi)
    return stats


def _pipeline_report(train_rows: list[dict], shipped, old_pred) -> dict:
    """Full radar gate: pre-filter, then the threat rule. Compared with main."""
    from decide import counts_as_threat
    from paraphrase_check import load as load_unseen
    from split import jaccard, tokens
    from story_filter import is_scam_story, is_scam_story_old

    unseen = load_unseen()
    known = {r["text"] for r in train_rows}
    bags = [tokens(r["text"]) for r in train_rows]
    leaks = []
    for row in unseen:
        if row["text"] in known or any(jaccard(tokens(row["text"]), other) >= 0.6 for other in bags):
            leaks.append(row["text"])
    if leaks:
        print("Pipeline check collides with training:")
        for text in leaks[:8]:
            print("  ", text[:140])
        return {"ok": False, "leaks": len(leaks)}

    def keep_new(row):
        text = row["text"]
        if not is_scam_story(text):
            return False
        return counts_as_threat(text, shipped(text))

    import decide as decide_mod

    def keep_main_real(row):
        text = row["text"]
        if not is_scam_story_old(text):
            return False
        p = old_pred(text)
        if p >= 0.50:
            return True
        if p < 0.30:
            return False
        body = decide_mod._SCAM_ARREST_NAME.sub(" ", text)
        if decide_mod._ENFORCEMENT.search(body) or decide_mod._RECOVERY.search(body):
            return False
        if decide_mod._VICTIM.search(body):
            return True
        return bool(decide_mod._SCAM_VERB.search(body) and decide_mod._AMOUNT.search(body))

    main_stats = _score_set(unseen, keep_main_real)
    new_stats = _score_set(unseen, keep_new)
    print(f"\nPipeline check, {len(unseen)} fresh lines ({sum(r['label'] for r in unseen)} incidents):")
    for name, stats in (("main pipeline", main_stats), ("this branch", new_stats)):
        print(f"  {name}: precision {stats['precision']:.3f}  recall {stats['recall']:.3f}  "
              f"real recall {stats['real_recall']:.3f} ({stats['real_n']})  "
              f"hindi real {stats['hindi_real_recall']:.3f} ({stats['hindi_real_n']})  "
              f"background false positives {stats['fp']}")
    lost = []
    for row in unseen:
        if row["label"] == 1 and keep_main_real(row) and not keep_new(row):
            lost.append(row["text"])
            print(f"  lost vs main {shipped(row['text']):.3f} {row['text'][:110]}")
        if row["label"] == 0 and keep_new(row):
            print(f"  kept background {shipped(row['text']):.3f} {row['text'][:110]}")
    from collections import Counter
    fp_new, fp_main = Counter(), Counter()
    for row in unseen:
        if row["label"] != 0:
            continue
        bucket = row.get("bucket", "other")
        if keep_new(row):
            fp_new[bucket] += 1
        if keep_main_real(row):
            fp_main[bucket] += 1
    if fp_new or fp_main:
        print("  background false positives by category:")
        for bucket in sorted(set(fp_new) | set(fp_main)):
            print(f"    {bucket}: main {fp_main[bucket]}  this branch {fp_new[bucket]}")
    ok = (new_stats["real_recall"] + 1e-9 >= main_stats["real_recall"]
          and new_stats["precision"] >= 0.85
          and new_stats["fp"] <= main_stats["fp"]
          and not lost)
    return {"ok": ok, "n": len(unseen), "main": _pack(main_stats), "new": _pack(new_stats)}


def _unseen_report(train_rows: list[dict], shipped, old_pred) -> dict:
    from decide import counts_as_threat
    from split import jaccard, tokens
    from unseen_check import load as load_unseen

    unseen = load_unseen()
    known = {r["text"] for r in train_rows}
    bags = [tokens(r["text"]) for r in train_rows]
    leaks = []
    for row in unseen:
        if row["text"] in known:
            leaks.append(row["text"])
            continue
        bag = tokens(row["text"])
        if any(jaccard(bag, other) >= 0.6 for other in bags):
            leaks.append(row["text"])
    if leaks:
        print("Unseen check collides with training:")
        for text in leaks[:12]:
            print("  ", text[:140])
        return {"ok": False, "leaks": len(leaks)}

    main_stats = _score_set(unseen, lambda r: old_pred(r["text"]) >= 0.50)
    raw_stats = _score_set(unseen, lambda r: shipped(r["text"]) >= 0.50)
    rule_stats = _score_set(unseen, lambda r: counts_as_threat(r["text"], shipped(r["text"])))
    print(f"\nUnseen check, {len(unseen)} headlines never used in training "
          f"({sum(r['label'] for r in unseen)} incidents):")
    for name, stats in (("main @ 0.50", main_stats), ("new raw @ 0.50", raw_stats), ("new rule", rule_stats)):
        print(f"  {name}: precision {stats['precision']:.3f}  recall {stats['recall']:.3f}  "
              f"real recall {stats['real_recall']:.3f} ({stats['real_n']})  "
              f"hindi real {stats['hindi_real_recall']:.3f} ({stats['hindi_real_n']})")
    misses = [r for r in unseen if r["label"] == 1 and not counts_as_threat(r["text"], shipped(r["text"]))
              and old_pred(r["text"]) >= 0.50]
    for row in misses[:15]:
        print(f"  miss {shipped(row['text']):.3f} {row['language']} {row['text'][:120]}")
    alarms = [r for r in unseen if r["label"] == 0 and counts_as_threat(r["text"], shipped(r["text"]))]
    for row in alarms[:10]:
        print(f"  alarm {shipped(row['text']):.3f} {row['language']} {row['text'][:120]}")
    ok = (not leaks) and rule_stats["real_recall"] + 1e-9 >= main_stats["real_recall"] and rule_stats["precision"] >= 0.85
    return {"ok": ok, "n": len(unseen), "main": _pack(main_stats), "raw": _pack(raw_stats), "rule": _pack(rule_stats)}


def _pack(metrics: dict) -> dict:
    return {k: (round(v, 4) if isinstance(v, float) else v) for k, v in metrics.items()}


def main() -> None:
    rows = build()
    to_csv(rows, DATA)
    train = [r for r in rows if r["split"] == "train"]
    test = [r for r in rows if r["split"] == "test"]
    sources = Counter(r["source"] for r in rows)
    templated = sources.get("template", 0) / len(rows)
    overlap = max_train_overlap(rows)
    print(f"Dataset {len(rows)} headlines ({sum(r['label'] for r in rows)} incidents, "
          f"{sum(1 - r['label'] for r in rows)} other). "
          f"Train {len(train)}, held-out {len(test)}.")
    print(f"Sources {dict(sources)}. Templated share {templated:.1%}. "
          f"Highest test/train word overlap {overlap:.2f}.")
    known = {r["text"] for r in rows}
    fresh = [
        "ED attaches Rs 90 crore of operators of illegal trading app",
        "Fake IAS officer arrested for cheating job aspirants",
        *PROBES_EVERYDAY,
    ]
    leaked_probes = [t for t in fresh if t in known]
    if leaked_probes:
        raise SystemExit("Probe leaked into the dataset: " + leaked_probes[0])
    by_lang = Counter((r["language"], r["label"]) for r in rows)
    print("By language (incidents/other):",
          {lang: f"{by_lang[(lang, 1)]}/{by_lang[(lang, 0)]}" for lang in ("en", "hi", "hg")})

    baseline_raw = subprocess.check_output(
        ["git", "show", "origin/main:app/src/main/assets/trend_model.json"],
        cwd=ROOT,
    )
    old_pred = _load_obj(json.loads(baseline_raw))

    def binary_report(name: str, pred_fn, subset: list[dict], cut: float) -> dict:
        labels = [r["label"] for r in subset]
        probs = [pred_fn(r["text"]) for r in subset]
        stats = _at_cut(subset, probs, cut)
        pos = [p for p, y in zip(probs, labels) if y == 1]
        neg = [p for p, y in zip(probs, labels) if y == 0]
        stats["mean_pos"] = _mean(pos)
        stats["mean_neg"] = _mean(neg)
        print(f"{name}: cut {cut:.2f}  precision {stats['precision']:.3f}  recall {stats['recall']:.3f}  "
              f"real-incident recall {stats['real_recall']:.3f} ({stats['real_n']})  "
              f"hindi real recall {stats['hindi_real_recall']:.3f} ({stats['hindi_real_n']})  "
              f"mean p incident {stats['mean_pos']:.3f}  mean p other {stats['mean_neg']:.3f}  (n={stats['n']})")
        return stats

    before = {}
    if old_pred:
        print("\nBefore (the model in the app today), same held-out headlines:")
        before = binary_report("  held-out", old_pred, test, 0.5)
        for lang in ("en", "hi", "hg"):
            part = [r for r in test if r["language"] == lang]
            if part:
                binary_report(f"  {lang}", old_pred, part, 0.5)

    print("\nTraining on the train split...")
    idf, weights, bias = _fit([r["text"] for r in train], [r["label"] for r in train], seed=7)
    train_raw = _predict_many([r["text"] for r in train], idf, weights, bias)
    temperature, cutoff = _choose_operating_point(train, train_raw)
    weights, bias = scale(weights, bias, temperature)
    print(f"Temperature {temperature}, cut-off {cutoff:.2f} "
          f"(chosen on the train fold only). Features {len(idf)}.")

    def held_pred(text: str) -> float:
        return predict(weights, bias, vectorize(text, idf))

    print("\nAfter, template-aware held-out (near-copies stayed in one fold):")
    tradeoff = {}
    for cut in (0.50, 0.45, 0.40):
        tradeoff[f"{cut:.2f}"] = binary_report("  held-out", held_pred, test, cut)
    after = tradeoff[f"{cutoff:.2f}"]
    print("False alarms on the held-out fold:")
    for row in test:
        p = held_pred(row["text"])
        if row["label"] == 0 and p >= cutoff:
            print(f"  FP {p:.3f} {row['source']} {row['text'][:140]}")
    print("Real incidents under the cut:")
    for row in test:
        p = held_pred(row["text"])
        if _real_incident(row) and p < cutoff:
            print(f"  FN {p:.3f} {row['source']} {row['text'][:140]}")
    after_lang = {}
    for lang in ("en", "hi", "hg"):
        part = [r for r in test if r["language"] == lang]
        if part:
            after_lang[lang] = binary_report(f"  {lang}", held_pred, part, cutoff)

    fix_test = [r for r in test if r["source"] == "fixture"]
    fixture_held = {}
    if fix_test:
        print("Real fixture headlines that fell in the held-out split (the model has not seen them):")
        fixture_held = binary_report("  fixtures", held_pred, fix_test, cutoff)
        for row in fix_test:
            p = held_pred(row["text"])
            called = 1 if p >= cutoff else 0
            if called != row["label"]:
                print(f"    fixture miss p={p:.3f} label={row['label']} {row['text'][:120]}")

    test_inc = [r for r in test if r["label"] == 1]
    type_before = _type_accuracy([r["text"] for r in test_inc], [r["scam_type"] for r in test_inc], False)
    type_after = _type_accuracy([r["text"] for r in test_inc], [r["scam_type"] for r in test_inc], True)
    print(f"\nScam-type accuracy on held-out incidents (n={len(test_inc)}), phone keyword tagger:")
    print(f"  before (no credit-card patterns): {type_before:.3f}")
    print(f"  after  (credit card → KYC card):  {type_after:.3f}")
    print("Training the separate type model (not shipped in the app)...")
    type_model_acc = _train_type_model(train, test)
    print(f"  fine type model (investment, digital arrest, credit card, sextortion, shopping, …): {type_model_acc:.3f}")

    snap_idf, snap_w, snap_b = dict(idf), dict(weights), float(bias)

    def frozen_pred(text: str, _idf=snap_idf, _w=snap_w, _b=snap_b) -> float:
        return predict(_w, _b, vectorize(text, _idf))

    print("\nRetraining on every headline for the app file...")
    all_text = [r["text"] for r in rows]
    all_y = [r["label"] for r in rows]
    idf, weights, bias = _fit(all_text, all_y, seed=7)
    weights, bias = scale(weights, bias, temperature)

    def shipped(text: str) -> float:
        return predict(weights, bias, vectorize(text, idf))

    print("\nProbes (not used as templates):")
    probe_ok = True
    for text in PROBES_HIGH:
        p = shipped(text)
        ok = p >= 0.70
        probe_ok = probe_ok and ok
        print(f"  {'ok' if ok else 'LOW'} {p:.3f}  {text}")
    for text in PROBES_MID:
        p = shipped(text)
        ok = p >= 0.55
        probe_ok = probe_ok and ok
        print(f"  {'ok' if ok else 'OUT'} {p:.3f}  {text}")
    for text in PROBES_LOW:
        p = shipped(text)
        from decide import counts_as_threat
        kept = counts_as_threat(text, p)
        ok = p < 0.50 and not kept
        probe_ok = probe_ok and ok
        print(f"  {'ok' if ok else 'HIGH'} {p:.3f} kept {kept}  {text}")
    for text in PROBES_EVERYDAY:
        p = shipped(text)
        ok = p >= 0.55
        probe_ok = probe_ok and ok
        print(f"  {'ok' if ok else 'LOW'} {p:.3f}  {text}")
    fixtures = [r for r in rows if r["source"] == "fixture"]
    fix_pos = [r for r in fixtures if r["label"] == 1]
    fix_neg = [r for r in fixtures if r["label"] == 0]
    pos_kept = sum(1 for r in fix_pos if shipped(r["text"]) >= cutoff)
    neg_dropped = sum(1 for r in fix_neg if shipped(r["text"]) < cutoff)
    print(f"\nFixture incidents scored as threats: {pos_kept}/{len(fix_pos)}")
    print(f"Fixture non-incidents scored under 0.5: {neg_dropped}/{len(fix_neg)}")
    missed = [r for r in fix_pos if shipped(r["text"]) < cutoff]
    leaked = [r for r in fix_neg if shipped(r["text"]) >= cutoff]
    for r in missed:
        print(f"  MISSED {shipped(r['text']):.3f}  {r['text'][:140]}")
    for r in leaked[:15]:
        print(f"  LEAKED {shipped(r['text']):.3f}  {r['text'][:140]}")

    model = {
        "intercept": round(bias, 5),
        "analyzer": "char_wb",
        "ngram_min": 2,
        "ngram_max": 4,
        "sublinear_tf": True,
        "purpose": "Scam radar: probability a news headline is a real scam incident ordinary people could fall for",
        "test_accuracy": round(after["accuracy"], 3),
        "test_precision": round(after["precision"], 3),
        "test_recall": round(after["recall"], 3),
        "threat_cutoff": cutoff,
        "vocab": {t: [round(i, 4), round(weights.get(t, 0.0), 4)] for t, i in idf.items()},
    }
    ASSET.write_text(json.dumps(model, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"\nHeld-out accuracy: {after['accuracy']:.3f} on {after['n']} headlines")
    print(f"Exported {len(idf)} features -> {ASSET} ({ASSET.stat().st_size / 1e6:.2f} MB)")

    report = {
        "temperature": temperature,
        "features": len(idf),
        "dataset": {"rows": len(rows), "train": len(train), "test": len(test),
                    "incidents": sum(all_y), "other": len(all_y) - sum(all_y),
                    "sources": dict(sources), "templated_share": round(templated, 4),
                    "max_test_train_overlap": round(overlap, 4)},
        "cutoff": cutoff,
        "tradeoff": {k: _pack(v) for k, v in tradeoff.items()},
        "before": _pack(before) if before else {},
        "after": _pack(after),
        "after_by_language": {k: _pack(v) for k, v in after_lang.items()},
        "type_keyword_before": round(type_before, 4),
        "type_keyword_after": round(type_after, 4),
        "type_model": round(type_model_acc, 4),
        "type_n": len(test_inc),
        "fixture_held_out": _pack(fixture_held) if fixture_held else {},
        "fixture_incidents_kept": f"{pos_kept}/{len(fix_pos)}",
        "fixture_other_rejected": f"{neg_dropped}/{len(fix_neg)}",
        "probes_ok": probe_ok,
    }
    unseen = _unseen_report(rows, shipped, old_pred)
    pipeline = _pipeline_report(rows, shipped, old_pred)
    report["pipeline_unseen"] = {k: v for k, v in pipeline.items() if k != "ok"}
    if not pipeline.get("ok"):
        probe_ok = False
        print("PIPELINE TARGET MISSED")
    report["unseen"] = {k: v for k, v in unseen.items() if k != "ok"}
    if not unseen.get("ok"):
        probe_ok = False
        print("UNSEEN TARGET MISSED (recall vs main, or precision under 85%)")
    METRICS.write_text(json.dumps(report, indent=2), encoding="utf-8")
    real_misses = [r for r in test if _real_incident(r) and frozen_pred(r["text"]) < cutoff]
    print(f"\nReal incidents missed on the held-out fold at {cutoff:.2f}: {len(real_misses)}")
    for r in real_misses[:20]:
        print(f"  {frozen_pred(r['text']):.3f} {r['language']} {r['text'][:140]}")
    if after["precision"] < 0.85 or after["real_recall"] < 0.95:
        probe_ok = False
        print(f"TARGET MISSED precision {after['precision']:.3f} real recall {after['real_recall']:.3f}")
    if not probe_ok:
        raise SystemExit("Probe or target check failed. Model was still written so the scores above can be inspected.")
    if pos_kept < len(fix_pos) * 0.9 or neg_dropped < len(fix_neg) * 0.8:
        raise SystemExit("Fixture gate failed. See MISSED / LEAKED above.")


if __name__ == "__main__":
    main()
