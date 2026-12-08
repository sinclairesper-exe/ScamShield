"""Labelled news headlines for the scam-radar model.

Two sources:

1. The saved Google News fixtures in app/src/test/resources/rss (29 Nov 2026).
   Each headline is labelled incident vs not, plus a scam type.
2. Original English, Hindi and Hinglish headlines written for this training.
   They repeat the same cities and scam words on BOTH sides, so the model has to
   learn "someone lost money" apart from "police arrested someone", a market
   story, or an awareness camp. Amounts used in the unit-test probes are left
   out, so those sentences stay unseen.

A headline is an incident (label 1) when an ordinary person could still be
cheated by what it describes: a victim lost money, or police/I4C warned about a
trick that is happening now. Arrest roundups, money already returned, awareness
camps, markets, tech and city news are label 0.
"""
from __future__ import annotations

import hashlib
import random
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RSS = ROOT / "app" / "src" / "test" / "resources" / "rss"
FEEDS = ("pune_cyber_fraud_en.xml", "maharashtra_cyber_crime_en.xml", "pune_thagi_hi.xml")

# Fine types. credit_card / sextortion / ecommerce are the I4C kinds the six
# on-phone cards do not name on their own. The phone maps credit cards onto the
# KYC card; the other two stay "other" and use the story-built tips.
TYPES = (
    "investment",
    "digital_arrest",
    "credit_card",
    "sextortion",
    "ecommerce",
    "kyc_otp",
    "job_task",
    "bill_challan",
    "remote_app",
    "other",
)

CITIES = ["Pune", "Mumbai", "Nagpur", "Nashik", "Delhi", "Noida", "Jaipur", "Lucknow",
          "Indore", "Bhopal", "Patna", "Hyderabad", "Chennai", "Bengaluru", "Kolkata",
          "Ahmedabad", "Surat", "Coimbatore", "Visakhapatnam", "Gurugram"]
CITIES_HI = ["पुणे", "मुंबई", "नागपुर", "दिल्ली", "नोएडा", "जयपुर", "लखनऊ", "इंदौर", "पटना", "हैदराबाद"]
WHO = ["retired teacher", "shopkeeper", "college student", "homemaker", "engineer", "nurse",
       "small trader", "retired clerk", "young father", "school teacher"]
WHO_HI = ["बुजुर्ग", "रिटायर्ड शिक्षक", "दुकानदार", "छात्र", "महिला", "इंजीनियर", "व्यापारी", "नर्स"]
# Probe amounts (18 lakh, 50,000, 5 lakh, 1.2 lakh, 90,000) are intentionally absent.
AMTS = ["Rs 12 lakh", "Rs 15 lakh", "Rs 22 lakh", "Rs 27 lakh", "Rs 33 lakh", "Rs 41 lakh",
        "Rs 56 lakh", "Rs 64 lakh", "Rs 7 lakh", "Rs 9 lakh", "Rs 1.4 crore", "Rs 2.6 crore"]
AMTS_HI = ["7 लाख", "9 लाख", "14 लाख", "21 लाख", "26 लाख", "35 लाख", "48 लाख", "63 लाख", "1.4 करोड़"]
NS = [4, 6, 9, 11, 14, 19, 23, 31, 37, 52]


def frozen_split(text: str) -> str:
    """'test' or 'train' from a hash of the headline. New lines never move old ones."""
    digest = int(hashlib.md5(text.strip().lower().encode("utf-8")).hexdigest(), 16)
    return "test" if digest % 100 < 20 else "train"


def _devanagari(text: str) -> bool:
    return any("\u0900" <= ch <= "\u097F" for ch in text)


def _row(text: str, label: int, scam_type: str, language: str, source: str) -> dict:
    if label == 0:
        scam_type = "none"
    return {
        "text": text.strip(),
        "label": int(label),
        "scam_type": scam_type,
        "language": language,
        "source": source,
        "split": frozen_split(text),
    }


# --- fixture gold -----------------------------------------------------------
# First matching override wins. Then the ordered rules. Arrest-led headlines
# are not incidents even when they name an amount; a victim-led headline that
# only mentions an arrest at the end still is.

_OVERRIDES: list[tuple[str, int, str]] = [
    ("IAS dreams", 0, "none"),
    ("Bareilly", 1, "digital_arrest"),
    ("ऑनलाइन ट्रेडिंग में मुनाफे", 1, "investment"),
    ("Terror Scam", 1, "digital_arrest"),
]

_ZERO = re.compile(
    r"awareness|hackathon|tech teams|fight against|proposes tougher|cybercrime challenge|"
    r"rescue|rescued|slavery|trafficked|crore back|recovers|recovered|"
    r"जागरूक|जवाबदेही|वापस मिलेगी",
    re.I,
)
# "अरेस्ट" on its own is an arrest story, but the same letters sit inside "डिजिटल अरेस्ट",
# which is a victim story. The lookbehind keeps those headlines on the incident side.
_ARREST = re.compile(
    r"police arrest|\barrested\b|\bheld\b|\bbusts?\b|\bbusted\b|more held|more arrested|"
    r"accused|आरोपी|(?<!डिजिटल )अरेस्ट|गिरफ्तार",
    re.I,
)
_INVEST = re.compile(r"share|trading|investment|crypto|\bipo\b|शेयर|ट्रेडिंग|निवेश|मुनाफ", re.I)
_DIGITAL = re.compile(r"digital arrest|डिजिटल अरेस्ट", re.I)
_BILL = re.compile(r"challan|चालान", re.I)
_ECOM = re.compile(r"e-?commerce|used car|customer care|कस्टमर", re.I)
_VICTIM = re.compile(
    r"\bduped\b|\bduping\b|\bloses\b|\blose\b|\blost\b|\bcheated\b|\bconned\b|"
    r"\btraps\b|\bvanishes\b|ठगी|ठगे|गंवा|चूना|झांसा|निशाना",
    re.I,
)


def label_fixture(title: str) -> tuple[int, str]:
    for needle, label, kind in _OVERRIDES:
        if needle.lower() in title.lower() or needle in title:
            return label, kind
    if _ZERO.search(title):
        return 0, "none"
    if _ARREST.search(title):
        return 0, "none"
    if _INVEST.search(title) and (_VICTIM.search(title) or re.search(r"scam|fraud|ठगी", title, re.I)):
        return 1, "investment"
    if _DIGITAL.search(title):
        return 1, "digital_arrest"
    if _BILL.search(title):
        return 1, "bill_challan"
    if _ECOM.search(title) and _VICTIM.search(title):
        return 1, "ecommerce"
    if _VICTIM.search(title):
        return 1, "other"
    return 0, "none"


def _clean_title(raw: str, source: str) -> str:
    title = raw.strip()
    suffix = f" - {source}"
    if source and title.endswith(suffix):
        title = title[: -len(suffix)].strip()
    return title


def load_fixtures() -> list[dict]:
    rows = []
    seen: set[str] = set()
    for name in FEEDS:
        tree = ET.parse(RSS / name)
        for item in tree.findall(".//item"):
            raw = (item.findtext("title") or "").strip()
            source = (item.findtext("source") or "").strip()
            title = _clean_title(raw, source)
            if not title or title in seen:
                continue
            seen.add(title)
            label, kind = label_fixture(title)
            lang = "hi" if _devanagari(title) else "en"
            rows.append(_row(title, label, kind, lang, "fixture"))
    return rows


# --- authored headlines -----------------------------------------------------

def _fill(rng: random.Random, templates: list[str], n: int, hi: bool) -> list[str]:
    cities = CITIES_HI if hi else CITIES
    who = WHO_HI if hi else WHO
    amts = AMTS_HI if hi else AMTS
    out = []
    for _ in range(n):
        out.append(rng.choice(templates).format(
            city=rng.choice(cities), who=rng.choice(who), amt=rng.choice(amts),
            n=rng.choice(NS),
        ))
    return out


_POS: dict[str, dict[str, list[str]]] = {
    "investment": {
        "en": [
            "{city} {who} loses {amt} in a fake stock-trading WhatsApp group",
            "{n} people in {city} duped of {amt} by a crypto trading app",
            "Fake IPO allotment: {city} {who} cheated of {amt}",
            "{city} couple lose {amt} after a 'SEBI expert' group shows fake profits",
            "Share-trading scam in {city}: {who} loses {amt}, cannot withdraw",
            "Police warn {city} residents of a new guaranteed-return investment scam after {n} complaints",
            "{who} in {city} loses {amt} to a plot booking that was never registered",
        ],
        "hi": [
            "{city} में {who} से फर्जी शेयर ट्रेडिंग ऐप में {amt} की ठगी",
            "{city}: व्हाट्सऐप ग्रुप में मुनाफे का झांसा, {who} के {amt} गए",
            "क्रिप्टो ट्रेडिंग ठगी: {city} में {n} लोगों से {amt} हड़पे",
            "{city} में फर्जी आईपीओ अलॉटमेंट, {who} से {amt} की ठगी",
            "साइबर पुलिस की चेतावनी, {city} में शेयर निवेश के नए मामले, {n} लोगों का नुकसान",
        ],
        "hg": [
            "{city} mein {who} ne fake share trading app mein {amt} ganvaye",
            "{city}: WhatsApp group mein profit ka jhansa, {n} logon se {amt} ki thagi",
            "Crypto trading scam {city} mein, {who} ka {amt} phas gaya",
        ],
    },
    "digital_arrest": {
        "en": [
            "{city} {who} kept on a video call for days in a digital arrest scam, loses {amt}",
            "Fake CBI officer dupes {city} {who} of {amt} in a digital arrest trap",
            "{who} in {city} loses {amt} after callers pose as customs over a parcel",
            "Digital arrest in {city}: {who} threatened with arrest, transfers {amt}",
            "Police warn of fake ED video calls in {city} after {n} people lose money",
        ],
        "hi": [
            "{city} में {who} को डिजिटल अरेस्ट में रखकर {amt} ठगे",
            "फर्जी सीबीआई अधिकारी बनकर {city} में {who} से {amt} की ठगी",
            "{city}: कस्टम्स का वास्ता देकर {who} से {amt} हड़पे, वीडियो कॉल घंटों चली",
            "साइबर पुलिस की चेतावनी, {city} में डिजिटल अरेस्ट के {n} नए मामले",
        ],
        "hg": [
            "{city} mein {who} ko digital arrest karke {amt} thage",
            "Fake CBI ban kar {city} ke {who} se {amt} ki thagi, video call par rakha",
            "{city} police ki warning: digital arrest calls se {n} logon ka paisa gaya",
        ],
    },
    "credit_card": {
        "en": [
            "{city} {who} loses {amt} in a credit card scam",
            "Debit card fraud in {city}: {who} cheated of {amt} after a fake bank call",
            "{n} {city} shoppers lose money to a credit card cloning racket",
            "{who} in {city} loses {amt} after reading a credit card number to a caller",
        ],
        "hi": [
            "{city} में क्रेडिट कार्ड फ्रॉड, {who} से {amt} की ठगी",
            "{city}: डेबिट कार्ड घोटाले में {who} के {amt} उड़े",
            "फर्जी बैंक कॉल पर क्रेडिट कार्ड नंबर बताकर {city} के {who} ने {amt} गंवाए",
        ],
        "hg": [
            "{city} mein credit card fraud, {who} se {amt} ki thagi",
            "Debit card scam: {city} ke {who} ne caller ko number bata kar {amt} ganvaye",
        ],
    },
    "sextortion": {
        "en": [
            "{city} student loses {amt} in a video-call sextortion scam",
            "Sextortion racket dupes {who} in {city} of {amt} with a fake nude clip",
            "Honey trap on a video call: {city} {who} loses {amt}",
            "Police warn {city} students of sextortion calls after {n} complaints",
        ],
        "hi": [
            "{city} में वीडियो कॉल पर सेक्सटॉर्शन, {who} से {amt} की ठगी",
            "अश्लील वीडियो का डर दिखाकर {city} में {who} से {amt} वसूले",
            "{city} पुलिस की चेतावनी, सेक्सटॉर्शन कॉल से {n} छात्रों का नुकसान",
        ],
        "hg": [
            "{city} mein video call par sextortion, {who} se {amt} thage",
            "Fake nude clip dikha kar {city} ke {who} se {amt} ki thagi",
        ],
    },
    "ecommerce": {
        "en": [
            "{city} {who} loses {amt} trying to sell a used car online",
            "Fake e-commerce customer care dupes {city} {who} of {amt} over a refund",
            "OLX buyer in {city} cheats {who} of {amt} with a fake payment page",
            "{who} in {city} loses {amt} on an online shopping site that never sends the order",
        ],
        "hi": [
            "{city} में ऑनलाइन पुरानी कार बेचते {who} से {amt} की ठगी",
            "फर्जी ई-कॉमर्स कस्टमर केयर ने {city} के {who} से {amt} हड़पे",
            "{city}: ऑनलाइन शॉपिंग का ऑर्डर नहीं आया, {who} के {amt} डूब गए",
        ],
        "hg": [
            "{city} mein used car online bechte {who} se {amt} ki thagi",
            "Fake customer care ne {city} ke {who} se refund ke naam par {amt} le liye",
        ],
    },
    "kyc_otp": {
        "en": [
            "{city} {who} loses {amt} after sharing an OTP on a fake KYC call",
            "Fake KYC update dupes {n} people in {city}, one {who} loses {amt}",
            "{who} in {city} told their SIM will be blocked, shares OTP, loses {amt}",
            "Police warn {city} of KYC calls that ask for the bank OTP",
        ],
        "hi": [
            "{city} में फर्जी केवाईसी कॉल, {who} से ओटीपी लेकर {amt} की ठगी",
            "{city}: सिम बंद होने का डर दिखाकर {who} से {amt} हड़पे",
            "ओटीपी बताकर {city} के {who} ने {amt} गंवाए, पुलिस ने चेताया",
        ],
        "hg": [
            "{city} mein fake KYC call, {who} se OTP lekar {amt} nikaale",
            "SIM band hone ka darr dikha kar {city} ke {who} se {amt} ki thagi",
        ],
    },
    "job_task": {
        "en": [
            "Part-time job scam in {city}: {who} pays to unlock tasks, loses {amt}",
            "{who} in {city} loses {amt} liking YouTube videos for a 'work from home' offer",
            "{n} students in {city} duped of {amt} by a Telegram task group",
            "Fake job offer asks {city} {who} to deposit {amt} before joining",
        ],
        "hi": [
            "{city} में पार्ट टाइम जॉब ठगी, {who} से {amt} लिए गए",
            "घर बैठे कमाई का झांसा: {city} में {who} से {amt} की ठगी",
            "{city} के {n} छात्रों से टेलीग्राम टास्क में {amt} हड़पे",
        ],
        "hg": [
            "{city} mein part-time job scam, {who} ne task unlock karne {amt} de diye",
            "Ghar baithe kamai ka jhansa, {city} ke {who} se {amt} ki thagi",
        ],
    },
    "bill_challan": {
        "en": [
            "{city} {who} loses {amt} to a fake electricity bill SMS",
            "Fake e-challan link dupes {who} in {city} of {amt}",
            "Traffic challan APK steals {amt} from a {who} in {city}",
            "Cyber police warn {city} of fake power-cut bill messages after {n} losses",
        ],
        "hi": [
            "{city} में फर्जी बिजली बिल पर {who} से {amt} की ठगी",
            "नकली ई-चालान लिंक से {city} के {who} के {amt} कटे",
            "{city} पुलिस की चेतावनी, फर्जी चालान मैसेज से {n} लोगों का नुकसान",
        ],
        "hg": [
            "{city} mein fake bijli bill SMS, {who} se {amt} ki thagi",
            "Fake e-challan link se {city} ke {who} ne {amt} ganvaye",
        ],
    },
    "remote_app": {
        "en": [
            "{city} {who} loses {amt} after installing AnyDesk for a fake bank officer",
            "Screen-share app used to empty {who}'s account in {city}, loss {amt}",
            "{who} in {city} installs TeamViewer on a call, loses {amt}",
            "Police warn {city}: do not install a remote-access app a caller names",
        ],
        "hi": [
            "{city} में एनीडेस्क इंस्टॉल करवाकर {who} से {amt} की ठगी",
            "स्क्रीन शेयर कराकर {city} के {who} का खाता खाली, नुकसान {amt}",
            "{city} पुलिस की चेतावनी, कॉलर के कहने पर रिमोट ऐप न लगाएं",
        ],
        "hg": [
            "{city} mein AnyDesk install karwa kar {who} se {amt} thage",
            "Screen share karke {city} ke {who} ka {amt} nikal liya",
        ],
    },
    "other": {
        "en": [
            "{city} firm loses {amt} to a fake boss message asking for an urgent transfer",
            "{who} in {city} loses {amt} on a fake hotel booking number",
            "Online ludo scam: {city} student loses {amt}",
            "Fake pension-card app traps {city} {who}, loss {amt}",
            "{who} in {city} loses {amt} to a wrong-UPI-transfer trick",
        ],
        "hi": [
            "{city} में कंपनी मालिक बनकर {amt} की ठगी, {who} निशाना बने",
            "फर्जी होटल बुकिंग नंबर पर {city} के {who} से {amt} की ठगी",
            "{city} में पेंशन ऐप के नाम पर {who} से {amt} हड़पे",
        ],
        "hg": [
            "{city} mein fake boss message se company ka {amt} transfer kar diya",
            "Pension app ke naam par {city} ke {who} se {amt} ki thagi",
        ],
    },
}

_NEG: dict[str, dict[str, list[str]]] = {
    "arrest": {
        "en": [
            "{city} police arrest {n} in a cyber fraud case",
            "Three held in {city} for a stock-trading fraud racket",
            "{city} crime branch busts a mule-account gang, {n} arrested",
            "Key accused in a {city} digital-arrest case held, phones seized",
            "Six more arrested in {city} investment-scam probe",
            "{city} police bust a credit-card cloning lab, two arrested",
        ],
        "hi": [
            "{city} में साइबर ठगी के {n} आरोपी गिरफ्तार",
            "{city} पुलिस ने शेयर ट्रेडिंग ठगी के आरोपी को गिरफ्तार किया",
            "डिजिटल अरेस्ट केस में {city} से {n} आरोपी अरेस्ट",
            "{city} में क्रेडिट कार्ड धोखाधड़ी का आरोपी गिरफ्तार",
        ],
        "hg": [
            "{city} police ne cyber fraud ke {n} logon ko arrest kiya",
            "{city} mein share trading scam ke accused held",
        ],
    },
    "awareness": {
        "en": [
            "{n} students in {city} attend a cyber fraud awareness programme",
            "{city} college holds a camp on digital arrest and KYC calls",
            "Police awareness rally in {city} explains stock-trading scams, no one lost money",
            "{city} bank branch hosts a session on credit card safety",
        ],
        "hi": [
            "{city} में साइबर ठगी के खिलाफ जागरूकता शिविर, {n} छात्र शामिल",
            "{city} कॉलेज में डिजिटल अरेस्ट पर जागरूकता कार्यक्रम",
            "{city} पुलिस का युवाओं के लिए साइबर अपराध जागरूक अभियान",
        ],
        "hg": [
            "{city} mein cyber fraud awareness camp, {n} students aaye",
            "{city} college mein digital arrest par jaankari session",
        ],
    },
    "market": {
        "en": [
            "Sensex rises as foreign investment picks up, traders in {city} cheer",
            "Rupee touches a fresh high on record foreign investment inflows",
            "{city} startup raises {amt} to build fraud-detection software",
            "New smartphone launch in {city} draws crowds at the mall",
            "RBI keeps the repo rate unchanged, home loans in {city} stay steady",
        ],
        "hi": [
            "रिकॉर्ड विदेशी निवेश के बीच रुपये ने उच्च स्तर छुआ",
            "{city} में शेयर बाजार तेज, सेंसेक्स ऊपर बंद",
            "{city} की कंपनी ने फ्रॉड पकड़ने वाला सॉफ्टवेयर बनाने के लिए पैसा जुटाया",
        ],
        "hg": [
            "Foreign investment badhne se rupee upar, {city} traders khush",
            "{city} mein Sensex rally, market green",
        ],
    },
    "recovery": {
        "en": [
            "{city} police return {amt} to fraud victims at a ceremony",
            "Bank in {city} refunds {amt} after a cyber complaint is closed",
            "Court in {city} convicts the accused in a 2019 cheating case",
            "{city} firm gets {amt} back months after a boss-scam transfer",
        ],
        "hi": [
            "{city} साइबर पुलिस ने ठगी के {amt} रुपये पीड़ितों को लौटाए",
            "{city} में पुराने ठगी मामले में अदालत ने सजा सुनाई",
            "बैंक ने {city} के पीड़ित को {amt} वापस किए, मामला बंद",
        ],
        "hg": [
            "{city} police ne fraud victims ko {amt} wapas dilaya",
            "{city} bank ne complaint ke baad {amt} refund kar diya",
        ],
    },
    "city": {
        "en": [
            "{city} metro line to open a new station next month",
            "Light rain expected in {city} this weekend",
            "{city} civic body announces a property-tax camp",
            "Three killed as a truck hits a car in {city}",
            "{city} school admissions begin for the new year",
        ],
        "hi": [
            "{city} में बारिश को लेकर नया अपडेट",
            "{city} में मेट्रो का नया रूट मंजूर",
            "{city} में स्कूलों के दाखिले शुरू",
            "{city} में ट्रक की टक्कर में तीन की मौत",
        ],
        "hg": [
            "{city} mein aaj halki baarish ki sambhavna",
            "{city} metro ka naya route shuru",
        ],
    },
    "policy": {
        "en": [
            "{city} panel proposes tougher laws against recruitment scams",
            "I4C says national cyber-fraud losses fell after a publicity drive",
            "Government adds a feature on Sanchar Saathi to block a lost phone",
            "US committee debates a bill on overseas scam centres, no India victim named",
        ],
        "hi": [
            "साइबर ठगी की रकम समय पर वापस मिले, {city} में बैंकों को हिदायत",
            "भर्ती घोटालों पर सख्त कानून का प्रस्ताव, {city} में चर्चा",
        ],
        "hg": [
            "{city} panel ne recruitment scam par sakht law propose kiya",
            "Sanchar Saathi par lost phone block karne ka naya option",
        ],
    },
}


def _one_each(rng: random.Random, templates: list[str], hi: bool) -> list[str]:
    """One filled headline per template. Extra fills were near-copies and leaked into the test fold."""
    cities = CITIES_HI if hi else CITIES
    who = WHO_HI if hi else WHO
    amts = AMTS_HI if hi else AMTS
    out = []
    for template in templates:
        out.append(template.format(
            city=rng.choice(cities), who=rng.choice(who), amt=rng.choice(amts), n=rng.choice(NS),
        ))
    return out


def _templates(rng: random.Random) -> list[dict]:
    rows: list[dict] = []
    for kind, langs in _POS.items():
        for lang, templates in langs.items():
            hi = lang == "hi"
            for text in _one_each(rng, templates, hi):
                rows.append(_row(text, 1, kind, "hi" if hi else ("hg" if lang == "hg" else "en"), "template"))
    for _group, langs in _NEG.items():
        for lang, templates in langs.items():
            hi = lang == "hi"
            for text in _one_each(rng, templates, hi):
                rows.append(_row(text, 0, "none", "hi" if hi else ("hg" if lang == "hg" else "en"), "template"))
    return rows


def build(seed: int = 7) -> list[dict]:
    from families import load as load_families
    from gate_lines import load as load_gate
    from real_headlines import load as load_real
    from split import assign_splits

    rng = random.Random(seed)
    by_text: dict[str, dict] = {}
    for row in _templates(rng):
        by_text.setdefault(row["text"], row)
    for item in load_real() + load_families() + load_gate():
        row = _row(item["text"], item["label"], item["scam_type"], item["language"], "real")
        by_text.setdefault(row["text"], row)
    for row in load_fixtures():
        by_text[row["text"]] = row  # a saved feed headline keeps its hand label
    rows = list(by_text.values())
    assign_splits(rows)
    rows.sort(key=lambda r: (r["source"], r["language"], r["label"], r["text"]))
    return rows


def to_csv(rows: list[dict], path: Path) -> None:
    import csv
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(
            f, fieldnames=["text", "label", "scam_type", "language", "source", "split", "group"],
        )
        writer.writeheader()
        writer.writerows(rows)


if __name__ == "__main__":
    rows = build()
    fixtures = [r for r in rows if r["source"] == "fixture"]
    print(f"rows {len(rows)} fixtures {len(fixtures)} "
          f"pos {sum(r['label'] for r in rows)} neg {sum(1 - r['label'] for r in rows)}")
    print("--- fixture labels ---")
    for r in fixtures:
        flag = "INC " if r["label"] else "----"
        print(f"{flag} {r['scam_type']:16} {r['text'][:160]}")
