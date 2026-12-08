"""Whether a headline is a live threat, same rule as TrendRepo.countsAsThreat.

An announcement or quiet background line is dropped at any score when nobody
was cheated and no sum was lost. Otherwise a score of 0.50 or more is enough.
Between 0.30 and 0.50 the story is kept only when it clearly describes a victim.
"Digital arrest" is the name of a scam, so that phrase is not a police arrest.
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
    r"(?:rs\.?|₹)\s*\d|\d[\d,]*\s*(?:रुपये|रुपए|rupaye|rupay)(?!\w)",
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


# Stems, not exact words. A bare "victims" in a helpline note is not enough.
_LOSS = re.compile(
    r"\b(?:duped|duping|loses|lost|losing|lose|cheated|conned|swindl\w*|sank|sunk)\b|"
    r"\bcosts?\b.{0,24}(?:rs\.?|₹|\d)|"
    r"ठगे|ठगा|ठगी\s*की|ठगी\s*के|गंवा|डूब|पैसे\s*गए|लूट|हड़प|"
    r"paise gaye|doob\w*|\btheg(?:\s+li\w*)?|\bganwa\w*|\bgayab\b|"
    r"ठगी\s*का\s*शिकार|शिकार|"
    r"\b(?:thagi ka shikar|shikaar|shikar)\b",
    re.I,
)
_SUM = re.compile(
    r"(?:rs\.?|₹)\s*\d|\d[\d,]*\s*(?:रुपये|रुपए|rupaye|rupay|lakh|lakhs|crore|crores|लाख|करोड़)|"
    r"\b(?:lakh|lakhs|crore|crores)\b|लाख|करोड़",
    re.I,
)
_CROWD = re.compile(
    r"\d+\s+(?:\S+\s+){0,4}?(?:people|persons|customers|investors|victims|users|"
    r"लोग\w*|ग्राहक\w*|निवेशक\w*|log\w*)|"
    r"dozens of (?:people|customers|investors|victims|users)",
    re.I,
)
_TRAP = re.compile(
    r"झांसा|\bjhansa\b|\blure\b|"
    r"(?:फर्जी|\bfake\b).{0,40}(?:offer|ऑफर|योजना)|"
    r"(?:offer|ऑफर).{0,40}(?:फर्जी|\bfake\b)",
    re.I,
)
_TAKING = re.compile(
    r"हड़प|\btheg\b|\bthag\b|\bdoob\b|\bgayab\b|saaf kar|uda li|vanish|fleeced|siphon|"
    r"भेज|मांग|गंवा|चूना|hadap|ganwa|"
    r"\b(?:paid|pay|sent|send|kept|took|add)\b",
    re.I,
)
_ACTOR = re.compile(
    r"regulator|\btrai\b|\brbi\b|\bsebi\b|\bdot\b|\bcompan(?:y|ies)\b|vendor|\bfirm\b|"
    r"\bbanks?\b|\btelecom\b|नियामक|ट्राई|सेबी|कंपनी|कम्पनी|वेंडर|बैंक|दूरसंचार",
    re.I,
)
_ACTION = re.compile(
    r"warns? users|warning users|\bwarnings?\b|\badvis(?:e|es|ed|ory)\b|told to|\bto add\b|"
    r"rolls? out|rolled out|new feature|\balert(?:s|ing|ed)?\b|helpline|\bproposal\b|\brules?\b|\bdeadline\b|"
    r"चेतावनी|आगाह|सलाह|कहा गया|नया फीचर|अलर्ट|हेल्पलाइन|प्रस्ताव|नियम|समय[- ]?सीमा|"
    r"जोड़ दी|jod di",
    re.I,
)
_STUDY = re.compile(
    r"अध्ययन|खुलासा|\bkhulasa\b|survey report|data shows|आंकड़|"
    r"\bstatistics\b|\bstatistical\b|report finds|report says|रिपोर्ट के अनुसार|रिपोर्ट बता",
    re.I,
)
_RETURNED = re.compile(
    r"\brefund(?:ed|s)?\b|\brecovered\b|\breturned\b|money back|"
    r"\bhanded\b.{0,30}\bback\b|वापस मिल|लौटा|lautaya|lautaaya|रिफंड",
    re.I,
)
_RESCUE = re.compile(r"\brescued?\b|बचाए|बचाया", re.I)
_VERDICT = re.compile(
    r"\bsentenced\b|\bconvicted\b|\bverdict\b|सजा सुना|फैसला|मुआवज",
    re.I,
)
_PRICE = re.compile(r"सोने का भाव|gold price|gold rate|\bbullion\b", re.I)


def _amount_was_lost(text: str) -> bool:
    return bool(_AMOUNT.search(text) and _TAKING.search(text))


def _crowd_lost(text: str) -> bool:
    return bool(_SUM.search(text) and _CROWD.search(text))


def _someone_harmed(text: str) -> bool:
    return bool(_LOSS.search(text) or _amount_was_lost(text) or _crowd_lost(text))


def _pure_policy(text: str) -> bool:
    if _someone_harmed(text) or _SUM.search(text) or _AMOUNT.search(text):
        return False
    return bool(_ACTOR.search(text) and _ACTION.search(text))


def _announcement_or_background(text: str) -> bool:
    if _someone_harmed(text):
        return False
    if _ACTOR.search(text) and _ACTION.search(text):
        return True
    money_back = (not _TRAP.search(text)) and bool(_RETURNED.search(text) or _VERDICT.search(text))
    return bool(_STUDY.search(text) or money_back or _RESCUE.search(text) or _PRICE.search(text))


def _victim_signal(text: str) -> bool:
    body = _SCAM_ARREST_NAME.sub(" ", text)
    if _someone_harmed(body) or _TRAP.search(body):
        return True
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
    # Below 0.30 is a no. From 0.90 up, only a pure feature or policy note with
    # no sum is dropped. Any line that describes a victim or a loss stays.
    if p < 0.30:
        return False
    if p >= 0.90 and not _pure_policy(text):
        return True
    if _announcement_or_background(text):
        return False
    if p >= 0.50 or _someone_harmed(text):
        return True
    if _BACKGROUND.search(text) or _policy_without_loss(text):
        return False
    return _victim_signal(text)
