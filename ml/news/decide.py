"""Whether a headline is a live threat, same rule as TrendRepo.countsAsThreat.

A score of 0.50 or more is enough on its own. Between 0.30 and 0.50 the story
is kept only when it clearly describes a victim losing money, and it is not an
arrest, a rescue, a refund or a policy note. "Digital arrest" is the name of a
scam, so that phrase is not treated as a police arrest.
"""
from __future__ import annotations

import re

_SCAM_ARREST_NAME = re.compile(
    r"digital(?:ly)? arrest|virtual arrest|डिजिटल अरेस्ट|वर्चुअल अरेस्ट",
    re.I,
)
_ENFORCEMENT = re.compile(
    r"\barrest(?:ed|s)?\b|\bwere held\b|\bheld in\b|\bheld for\b|\bbust(?:ed|s)?\b|\bseiz\w*\b|"
    r"\battaches\b|\battached\b|\bcustody\b|charge sheet|\brescued?\b|"
    r"गिरफ्तार|जब्त|कुर्क|हिरासत|रिहा|बचाए|अरेस्ट",
    re.I,
)
_RECOVERY = re.compile(
    r"\brefund(?:ed|s)?\b|\brecovered\b|\breturned\b|money back|paise wapas|wapas kiya|"
    r"\bgave\b.{0,40}\bback\b|\bhanded\b.{0,30}\bback\b|"
    r"वापस|लौटा|lautaya|lautaaya",
    re.I,
)
_VICTIM = re.compile(
    r"\b(?:duped|duping|loses|lost|cheated|conned|swindl\w*|extort\w*)\b|"
    r"ठगी|ठगे|ठगा|गंवा|चूना|झांसा|शिकार|"
    r"\b(?:thagi|thage|ganva\w*|jhansa|shikaar|shikar)\b|"
    r"मांग|भेज|रख लि|रखे|रखा|रक्ख|\brakh\b|\bmaang\b|\btheg\b|\bthag\b|ganwa|"
    r"\bmorphed\b|\bblackmail\b|\bdoob\b|\bgayab\b|saaf kar|uda li|"
    r"सिम\s*बंद|sim swap|सिम स्वैप|\bsim\b.{0,30}\b(?:block|band|swap)|"
    r"swap(?:ped)?(?:\s+\w+){0,4}\s+sim\b|customer care|कस्टमर केयर|\bhelpdesk\b|"
    r"बैलेंस\s*\d|\bbalance\b.{0,20}\d|"
    r"\b(?:kept|took|paid|pay|sent|send)\b.{0,40}(?:rs\.?|₹|\d)|"
    r"(?:rs\.?|₹)\s*\d.{0,40}\b(?:paid|pay|sent|send|kept|took)\b",
    re.I,
)
_SCAM_VERB = re.compile(
    r"\b(?:scam|fraud|cheat\w*|fake)\b|ठगी|थगी|फर्जी|नकली|\bnakli\b|\bthagi\b",
    re.I,
)
_AMOUNT = re.compile(
    r"(?:rs\.?|₹)\s*\d|\d[\d,]*\s*(?:रुपये|रुपए|rupaye|rupay)\b",
    re.I,
)


# Study and statistics wording. Not the word "survey", and not layoff / छंटनी.
# मुआवज matches मुआवजा and मुआवजे.
_BACKGROUND = re.compile(
    r"अध्ययन|आंकड़|\bstatistics\b|\bstatistical\b|report finds|report says|रिपोर्ट के अनुसार|"
    r"उपभोक्ता\s*(?:अदालत|फोरम|कमीशन)|consumer\s*(?:court|forum|commission)|मुआवज|"
    r"सजा सुना|\bsentenced\b|\bconvicted\b|"
    r"सोने का भाव|gold price|gold rate|\bbullion\b|"
    r"1930.{0,50}(?:वापस|वापसी|refund|returned|मिल गए)",
    re.I,
)
_POLICY_ACTOR = re.compile(
    r"regulator|\btrai\b|\brbi\b|\bsebi\b|\bdot\b|company|vendor|\bfirm\b|"
    r"नियामक|ट्राई|सेबी|कंपनी|वेंडर",
    re.I,
)
_POLICY_ACTION = re.compile(
    r"\brules?\b|\bdeadline\b|\bproposal\b|\badvisory\b|\bupdate\b|\bextended\b|"
    r"नियम|समय सीमा|प्रस्ताव|अपडेट",
    re.I,
)


def _victim_signal(text: str) -> bool:
    body = _SCAM_ARREST_NAME.sub(" ", text)
    if _ENFORCEMENT.search(body) or _RECOVERY.search(body):
        return False
    if _VICTIM.search(body):
        return True
    return bool(_SCAM_VERB.search(body) and _AMOUNT.search(body))


def _policy_without_loss(text: str) -> bool:
    if not (_POLICY_ACTOR.search(text) and _POLICY_ACTION.search(text)):
        return False
    if _AMOUNT.search(text) or _VICTIM.search(text):
        return False
    return not (_SCAM_VERB.search(text) and _AMOUNT.search(text))


def counts_as_threat(text: str, p: float) -> bool:
    # A sure score is kept. Study, court, price and policy notes apply only
    # while the model is unsure.
    if p >= 0.50:
        return True
    if p < 0.30:
        return False
    if _BACKGROUND.search(text) or _policy_without_loss(text):
        return False
    return _victim_signal(text)
