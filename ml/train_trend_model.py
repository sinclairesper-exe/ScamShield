"""
Train the Scam radar "trend threat" model (Step 1 of the trend threat score).

Same recipe as the call/message model (char 2-4 chunk TF-IDF + Logistic Regression, see
train_model.py), but trained on NEWS HEADLINES instead of calls:

  label 1 = a live scam that is hurting people now (victims cheated, money lost, a gang
            still calling people, police warning about a new trick)
  label 0 = news that is not an active threat (general safety tips, unrelated crime,
            money refunded / case closed, ordinary business or city news)

The headlines are generated from templates in English, Hindi and Hinglish with random cities,
amounts and victim counts, so the model learns the *shape* of a threatening scam story rather
than any one city. Exported to app/src/main/assets/trend_model.json, read by ScamModel.kt.

Run:  python train_trend_model.py
"""
import json
import random
from pathlib import Path

ML_DIR = Path(__file__).parent
OUT = ML_DIR.parent / "app" / "src" / "main" / "assets" / "trend_model.json"
rng = random.Random(7)

CITIES = ["Pune", "Mumbai", "Navi Mumbai", "Thane", "Nagpur", "Nashik", "Delhi", "Noida", "Gurugram",
          "Bengaluru", "Hyderabad", "Chennai", "Kolkata", "Ahmedabad", "Surat", "Jaipur", "Lucknow",
          "Indore", "Bhopal", "Patna", "Chandigarh", "Kochi", "Coimbatore", "Vadodara", "Aurangabad"]
CITIES_HI = ["पुणे", "मुंबई", "ठाणे", "नागपुर", "दिल्ली", "नोएडा", "जयपुर", "लखनऊ", "इंदौर", "भोपाल", "पटना"]
WHO = ["senior citizen", "retired teacher", "techie", "doctor", "student", "homemaker", "businessman",
       "retired bank officer", "woman", "75-year-old man", "engineer", "college student"]
WHO_HI = ["बुज़ुर्ग", "रिटायर्ड शिक्षक", "छात्र", "महिला", "व्यापारी", "डॉक्टर", "इंजीनियर"]
SCAM_EN = ["digital arrest", "fake KYC update", "OTP fraud", "part-time job task", "stock market investment",
           "fake electricity bill", "e-challan APK", "AnyDesk remote access", "courier parcel drugs",
           "fake CBI officer", "fake police video call", "plot booking", "crypto trading app",
           "YouTube like task", "fake customs officer", "sextortion video call", "loan app"]
SCAM_HI = ["डिजिटल अरेस्ट", "केवाईसी अपडेट", "ओटीपी ठगी", "पार्ट टाइम जॉब", "शेयर बाजार निवेश",
           "फर्जी बिजली बिल", "ई-चालान", "एनीडेस्क", "पार्सल", "फर्जी सीबीआई अधिकारी", "प्लॉट बुकिंग"]


def amt():
    if rng.random() < 0.5:
        return f"Rs {rng.choice([1.2, 2.5, 4, 7.8, 12, 18, 25, 36, 48, 65, 90])} lakh"
    return f"Rs {rng.choice([1.1, 1.6, 2.3, 3.4, 5, 11])} crore"


def amt_hi():
    return f"{rng.choice([2, 5, 8, 12, 25, 40, 70])} लाख" if rng.random() < 0.7 else f"{rng.choice([1, 2, 3])} करोड़"


def n():
    return rng.choice([3, 5, 8, 12, 17, 24, 40, 63, 120, 250, 400])


POS_EN = [
    lambda: f"{rng.choice(CITIES)} {rng.choice(WHO)} loses {amt()} in {rng.choice(SCAM_EN)} scam",
    lambda: f"{rng.choice(CITIES)}: {n()} people duped of {amt()} in {rng.choice(SCAM_EN)} fraud",
    lambda: f"Cyber police warn of new {rng.choice(SCAM_EN)} scam targeting {rng.choice(WHO)}s in {rng.choice(CITIES)}",
    lambda: f"{rng.choice(WHO).capitalize()} kept under digital arrest for {rng.choice([2, 3, 5, 9])} days, cheated of {amt()}",
    lambda: f"Fraudsters posing as {rng.choice(['CBI', 'ED', 'customs', 'TRAI', 'RBI', 'police'])} officers con {rng.choice(WHO)} of {amt()}",
    lambda: f"{n()} complaints in a week: {rng.choice(SCAM_EN)} racket hits {rng.choice(CITIES)}",
    lambda: f"Gang running {rng.choice(SCAM_EN)} scam busted, {n()} victims across {rng.choice(['3', '5', '7', 'several'])} states",
    lambda: f"{rng.choice(CITIES)} residents receive fake {rng.choice(['electricity bill', 'KYC', 'e-challan', 'courier'])} messages, many lose money",
    lambda: f"Surge in {rng.choice(SCAM_EN)} cases in {rng.choice(CITIES)}, victims lost {amt()} this month",
    lambda: f"I4C issues advisory on rising {rng.choice(SCAM_EN)} fraud after {n()} victims",
    lambda: f"RBI cautions public against {rng.choice(['fake loan apps', 'KYC fraud', 'fake RBI officials', 'unauthorised forex apps'])} as complaints rise",
    lambda: f"{rng.choice(WHO).capitalize()} duped of {amt()} after installing {rng.choice(['APK file', 'AnyDesk', 'screen sharing app', 'fake bank app'])}",
    lambda: f"Woman in {rng.choice(CITIES)} loses {amt()} to fake stock trading WhatsApp group",
    lambda: f"Part-time job scam: {rng.choice(WHO)} told to like YouTube videos, loses {amt()}",
    lambda: f"{rng.choice(CITIES)} police arrest {rng.choice([2, 3, 4, 6])} for cheating {n()} people via {rng.choice(SCAM_EN)}",
]
POS_HI = [
    lambda: f"{rng.choice(CITIES_HI)} में {rng.choice(WHO_HI)} से {rng.choice(SCAM_HI)} के नाम पर {amt_hi()} की ठगी",
    lambda: f"{rng.choice(SCAM_HI)} ठगी: {n()} लोगों से {amt_hi()} रुपये ठगे गए",
    lambda: f"साइबर पुलिस की चेतावनी, {rng.choice(CITIES_HI)} में {rng.choice(SCAM_HI)} के नए मामले",
    lambda: f"{rng.choice(WHO_HI)} को {rng.choice([2, 3, 5])} दिन डिजिटल अरेस्ट रखकर {amt_hi()} ठगे",
    lambda: f"फर्जी पुलिस बनकर ठगों ने {rng.choice(WHO_HI)} से {amt_hi()} लूटे",
    lambda: f"{rng.choice(CITIES_HI)}: ऑनलाइन ठगी गिरोह पकड़ा, {n()} लोगों को बनाया शिकार",
]
POS_HINGLISH = [
    lambda: f"{rng.choice(CITIES)} mein {rng.choice(SCAM_EN)} scam, {n()} logon se {amt()} ki thagi",
    lambda: f"Digital arrest karke {rng.choice(WHO)} se {amt()} thage, police ne kiya alert",
    lambda: f"Fake KYC call se {rng.choice(CITIES)} ke log pareshaan, kai logon ka paisa gaya",
    lambda: f"Online thagi ka naya tarika: {rng.choice(SCAM_EN)}, {rng.choice(CITIES)} police ki warning",
]

TOPICS = ["traffic", "metro line", "water supply", "school admissions", "IPL match", "monsoon", "property tax",
          "flyover", "festival", "power cut", "election", "budget", "Sensex", "smartphone launch", "hospital"]
NEG_EN = [
    lambda: f"{rng.choice(CITIES)} {rng.choice(TOPICS)} update: what you need to know",
    lambda: f"{rng.choice(CITIES)} civic body announces new {rng.choice(TOPICS)} plan",
    lambda: f"5 simple tips to keep your bank account safe online",
    lambda: f"How to use UPI safely: a beginner's guide",
    lambda: f"Bank launches new savings account with {rng.choice([6, 7, 7.5])}% interest",
    lambda: f"{rng.choice(CITIES)} man gets back {amt()} after cyber police freeze fraud account",
    lambda: f"Court sentences accused in {rng.choice(['2019', '2020', '2021'])} cheating case",
    lambda: f"{rng.choice(CITIES)}: two-wheeler theft gang arrested, {rng.choice([5, 8, 12])} bikes recovered",
    lambda: f"Startup raises {amt()} to build fintech fraud-prevention tools",
    lambda: f"Cyber awareness week held at {rng.choice(CITIES)} college",
    lambda: f"RBI keeps repo rate unchanged at {rng.choice([6.25, 6.5])}%",
    lambda: f"{rng.choice(CITIES)} weather: light rain expected this {rng.choice(['weekend', 'evening', 'week'])}",
    lambda: f"New {rng.choice(TOPICS)} rules come into effect from next month",
    lambda: f"Police refund {amt()} to {n()} fraud victims at {rng.choice(CITIES)} ceremony",
    lambda: f"{rng.choice(CITIES)} bank branch wins award for customer service",
    lambda: f"Government launches Sanchar Saathi portal features to block lost phones",
    lambda: f"Students win national hackathon with app for {rng.choice(['farmers', 'traffic', 'health'])}",
    lambda: f"Doorstep KYC camp for pensioners at {rng.choice(CITIES)} post office",
]
NEG_HI = [
    lambda: f"{rng.choice(CITIES_HI)} में {rng.choice(['बारिश', 'मेट्रो', 'पानी की सप्लाई', 'ट्रैफिक'])} को लेकर नया अपडेट",
    lambda: "ऑनलाइन बैंकिंग सुरक्षित रखने के 5 आसान तरीके",
    lambda: f"साइबर पुलिस ने ठगी के {amt_hi()} रुपये पीड़ितों को लौटाए",
    lambda: f"{rng.choice(CITIES_HI)} में स्कूलों में दाखिले शुरू",
    lambda: "आरबीआई ने रेपो रेट में कोई बदलाव नहीं किया",
]
NEG_HINGLISH = [
    lambda: f"{rng.choice(CITIES)} mein metro ka naya route shuru",
    lambda: "UPI safe tarike se kaise use karein, aasaan tips",
    lambda: f"{rng.choice(CITIES)} police ne fraud victims ko paisa wapas dilaya",
    lambda: f"{rng.choice(CITIES)} mein aaj halki baarish ki sambhavna",
]


def make(gens, k):
    return [rng.choice(gens)() for _ in range(k)]


texts, labels = [], []
for gens, lab, k in [(POS_EN, 1, 900), (POS_HI, 1, 350), (POS_HINGLISH, 1, 250),
                     (NEG_EN, 0, 900), (NEG_HI, 0, 300), (NEG_HINGLISH, 0, 250)]:
    texts += make(gens, k)
    labels += [lab] * k

# ---------------------------------------------------------------------------------------
# Pure-Python TF-IDF (char_wb 2-4, sublinear tf, smooth idf, L2 norm) + Logistic Regression.
# Identical maths to scikit-learn's TfidfVectorizer / LogisticRegression(C=1), written out by
# hand so it runs on machines where numpy/scipy DLLs are blocked. ScamModel.kt repeats it.
# ---------------------------------------------------------------------------------------
import math
from collections import Counter


def chunks(text, n_min=2, n_max=4):
    out = []
    for word in text.lower().split():
        w = f" {word} "
        for k in range(n_min, n_max + 1):
            off = 0
            out.append(w[off:off + k])
            while off + k < len(w):
                off += 1
                out.append(w[off:off + k])
            if off == 0:
                break
    return out


def fit_idf(docs, min_df=2):
    df = Counter()
    for d in docs:
        df.update(set(chunks(d)))
    n_docs = len(docs)
    return {t: math.log((1 + n_docs) / (1 + c)) + 1 for t, c in df.items() if c >= min_df}


def vectorize(doc, idf):
    counts = Counter(c for c in chunks(doc) if c in idf)
    v = {t: (1 + math.log(c)) * idf[t] for t, c in counts.items()}
    norm = math.sqrt(sum(x * x for x in v.values())) or 1.0
    return {t: x / norm for t, x in v.items()}


def train_lr(X, y, C=0.003, epochs=40, lr=0.5):
    w, b = {}, 0.0
    n = len(X)
    order = list(range(n))
    for ep in range(epochs):
        rng.shuffle(order)
        step = lr / (1 + ep * 0.1)
        for i in order:
            z = b + sum(w.get(t, 0.0) * x for t, x in X[i].items())
            p = 1 / (1 + math.exp(-max(-30, min(30, z))))
            g = p - y[i]
            b -= step * g
            for t, x in X[i].items():
                w[t] = w.get(t, 0.0) - step * (g * x + w.get(t, 0.0) / (C * n))
    return w, b


def predict(w, b, v):
    z = b + sum(w.get(t, 0.0) * x for t, x in v.items())
    return 1 / (1 + math.exp(-z))


idx = list(range(len(texts)))
rng.shuffle(idx)
cut = int(len(idx) * 0.8)
tr, te = idx[:cut], idx[cut:]
idf = fit_idf([texts[i] for i in tr])
w, b = train_lr([vectorize(texts[i], idf) for i in tr], [labels[i] for i in tr])
acc = sum((predict(w, b, vectorize(texts[i], idf)) >= 0.5) == labels[i] for i in te) / len(te)
print(f"Held-out accuracy: {acc:.3f} on {len(te)} headlines")

# Retrain on everything for export
idf = fit_idf(texts)
w, b = train_lr([vectorize(t, idf) for t in texts], labels)
model = {
    "intercept": round(b, 5),
    "analyzer": "char_wb", "ngram_min": 2, "ngram_max": 4, "sublinear_tf": True,
    "purpose": "Scam radar: probability that a news headline is an active scam threat",
    "test_accuracy": round(acc, 3),
    "vocab": {t: [round(i, 4), round(w.get(t, 0.0), 4)] for t, i in idf.items()},
}
OUT.write_text(json.dumps(model, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
print(f"Exported {len(idf)} features -> {OUT} ({OUT.stat().st_size / 1e6:.2f} MB)")

for h in ["Pune senior citizen loses Rs 48 lakh in digital arrest scam",
          "5 simple tips to keep your bank account safe online",
          "पुणे में बुज़ुर्ग से डिजिटल अरेस्ट के नाम पर 25 लाख की ठगी",
          "Pune metro line 3 opens next month",
          "Fake KYC calls hit Nashik, 14 people lose money"]:
    print(f"{predict(w, b, vectorize(h, idf)):.2f}  {h}")

