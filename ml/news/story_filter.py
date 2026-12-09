"""The on-phone isScamStory check, old list and the widened list.

Mirrors NewsTagger in ScamTrends.kt, including the foreign-money exception.
"""
from __future__ import annotations

import re

_OLD = re.compile(
    r"scam|fraud|dupe[ds]?\b|duping|cheat|con(ned)?\b|swindl|thug|phishing|extort|"
    r"sextortion|honey ?trap|impersonat|posing as|digital(ly)? arrest|fake(?! news)|"
    r"cyber ?(crime|criminal|slavery)|\blos(e|es|t|ing)\b.{0,30}(rs\.?|₹|lakh|crore|money)|"
    r"ठगी|धोखाधड़ी|ठग|झांसा|साइबर अपराध|डिजिटल अरेस्ट|गंवा|thagi",
    re.I,
)
_STEM = re.compile(
    r"हड़प|लूट|फँस|फंस|चूना|शिकार|डूब|उड़ा|"
    r"\btheg\b|\bthag\b|ganwaye|ganvaye|\bganwa\w*|hadap|doob\w*|\bjhansa\b|\blure\b|paise gaye|"
    r"vanish(?:es|ed)?|fleeced|siphon|morphed|blackmail|"
    r"ओटीपी|\botp\b|केवाईसी|\bkyc\b|सिम\s*बंद|\bsim\b.{0,30}\b(?:block|band|swap)|"
    r"एनीडेस्क|\banydesk\b|सेक्सटॉर्शन|क्यूआर|लोन\s*ऐप|loan\s*app|सट्टा|"
    r"सट्ट|\bsatta\b|\bbharti\b|मैट्रिमोनि|deepfake|डीपफेक|part[- ]?time|पार्ट\s*टाइम|भर्ती|"
    r"हैक|\bhack(?:ed|ing)?\b|फर्जी|नकली|वर्चुअल अरेस्ट|virtual arrest|"
    r"voice clone|cloned voice|nakli awaz|banawati awaz|नकली आवाज|"
    r"\bdoob\b|\bgayab\b|saaf kar|uda li|customer care|कस्टमर केयर|\bhelpdesk\b|care team|"
    r"wedding card|शादी का कार्ड|shaadi card|\bapk\b|sim swap|सिम स्वैप|"
    r"swap(?:ped)?(?:\s+\w+){0,4}\s+sim\b|taken[- ]over chat|"
    r"\blure[ds]?\b|gawaye|kat gaye|kat gayi|swaha|\bkbc\b|lottery|sextort\w*|"
    r"income-?tax|whatsapp|telegram|chit fund|screen[- ]?share|customs|parcel|"
    r"\bnakli\b|survey link|fill(?: the)? survey|rating task|review task|trading app|ट्रेडिंग ऐप|"
    r"bonus call|\bbima\b|customs|कस्टम्स|parcel|पार्सल|सर्वेक्षण|"
    r"still out.{0,30}(?:rs\.?|₹|lakhs?|money)|अब भी बाहर|ab bhi.{0,20}bahar",
    re.I,
)
_FOREIGN = re.compile(r"[$£€]|\busd\b|\bdollars?\b", re.I)
_INDIAN = re.compile(r"\b(india|indian|rs\.?|inr|lakh|crore)\b|₹", re.I)


def _india_ok(text: str) -> bool:
    return not (_FOREIGN.search(text) and not _INDIAN.search(text))


def is_scam_story_old(text: str) -> bool:
    return bool(_OLD.search(text)) and _india_ok(text)


def is_scam_story(text: str) -> bool:
    return bool(_OLD.search(text) or _STEM.search(text)) and _india_ok(text)
