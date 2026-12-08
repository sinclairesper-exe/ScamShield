"""The on-phone scam-type tagger (TrendCatalog.classify), repeated in Python so the
news pipeline can measure type accuracy without starting the Android tests.

Patterns match TrendCatalog.kt. [credit_cards] adds the credit/debit card lines from
this change; leave it off to measure the tagger as it was before.
"""
from __future__ import annotations

import re

KINDS = ("digital_arrest", "kyc_otp", "job_task", "investment", "bill_challan", "remote_app")

_DIGITAL = [
    r"digital(ly)? arrest",
    r"fake (cbi|ed|police|cops|customs|trai)",
    r"pos(e|es|ed|ing) as (an? )?(cbi|ed|ats|police|customs|trai|narcotics|ips)",
    r"(cbi|ed|customs|narcotics) officer",
    r"money laundering",
    r"courier.{0,30}drugs",
    r"parcel.{0,30}(drugs|illegal)",
    r"डिजिटल अरेस्ट",
    r"फर्जी (पुलिस|सीबीआई)",
    r"मनी लॉन्ड्रिंग",
]
_KYC = [
    r"\bkyc\b",
    r"\botp\b",
    r"account (will be )?(blocked|suspended|frozen)",
    r"sim (will be )?(blocked|deactivated)",
    r"केवाईसी",
    r"ओटीपी",
    r"खाता बंद",
]
_KYC_CARD = [r"credit card", r"debit card", r"क्रेडिट कार्ड", r"डेबिट कार्ड"]
_JOB = [
    r"part[- ]?time job",
    r"work from home",
    r"(like|rate|review) (youtube|videos|hotels|products)",
    r"task (scam|fraud|based)",
    r"\btasks?\b.{0,30}(earn|pay|deposit)",
    r"पार्ट टाइम जॉब",
    r"घर बैठे",
    r"ghar baithe",
]
_INVEST = [
    r"stock (market|trading|tips)",
    r"share[- ]?(market|trading)",
    r"trading (app|fraud|scam)",
    r"investment (scam|fraud)",
    r"\bipo\b",
    r"crypto",
    r"guaranteed returns?",
    r"\bplots?\b",
    r"\brera\b",
    r"शेयर",
    r"निवेश",
    r"प्लॉट",
    r"मुनाफ",
    r"ट्रेडिंग",
    r"invest",
]
_BILL = [
    r"electricity bill",
    r"power (will be )?(cut|disconnected)",
    r"e-?challan",
    r"traffic challan",
    r"bijli bill",
    r"बिजली (बिल|कनेक्शन)",
    r"चालान",
    r"\bapk\b",
]
_REMOTE = [
    r"anydesk",
    r"teamviewer",
    r"quick ?support",
    r"screen ?shar",
    r"remote (access|app)",
    r"एनीडेस्क",
    r"स्क्रीन शेयर",
]


def _compile(parts: list[str]) -> list[re.Pattern[str]]:
    return [re.compile(p, re.IGNORECASE) for p in parts]


PATTERNS = {
    "digital_arrest": _compile(_DIGITAL),
    "kyc_otp": _compile(_KYC),
    "job_task": _compile(_JOB),
    "investment": _compile(_INVEST),
    "bill_challan": _compile(_BILL),
    "remote_app": _compile(_REMOTE),
}
CARD_PATTERNS = _compile(_KYC_CARD)


def classify(text: str, credit_cards: bool = False) -> str:
    """Most matching kind wins, same as TrendCatalog.classify. Else 'other'."""
    best = "other"
    best_hits = 0
    for kind in KINDS:
        pats = PATTERNS[kind]
        if credit_cards and kind == "kyc_otp":
            pats = pats + CARD_PATTERNS
        hits = sum(1 for p in pats if p.search(text))
        if hits > best_hits:
            best = kind
            best_hits = hits
    return best


def app_type(fine_type: str, credit_cards: bool) -> str:
    """Map a dataset type onto the kind the phone can show.

    Credit-card fraud uses the KYC / OTP card once those patterns exist, because the
    advice (never share an OTP or card number) is the one that fits. Sextortion and
    shopping scams stay "other": they keep the story-built card rather than a wrong one.
    """
    if fine_type == "credit_card":
        return "kyc_otp" if credit_cards else "other"
    if fine_type in ("sextortion", "ecommerce", "other", "none"):
        return "other" if fine_type != "none" else "none"
    return fine_type
