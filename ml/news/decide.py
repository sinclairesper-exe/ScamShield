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


_FRAUD = re.compile(
    r"\b(?:scam|fraud|fake|thagi|jhansa|nakli|cheat\w*)\b|"
    r"ठगी|थगी|फर्जी|नकली|झांसा|ठग|"
    r"\botp\b|ओटीपी|\bkyc\b|केवाईसी|\btask\b|"
    r"digital(?:ly)? arrest|virtual arrest|डिजिटल अरेस्ट|वर्चुअल अरेस्ट|"
    r"customer care|कस्टमर केयर|भर्ती|\bbharti\b|\bapk\b|\bhack(?:ed|ing)?\b|हैक|"
    r"loan\s*app|लोन\s*ऐप|सट्ट|\bsatta\b|anydesk|एनीडेस्क|deepfake|डीपफेक|"
    r"voice clone|cloned voice|nakli awaz|banawati awaz|नकली आवाज|"
    r"part[- ]?time|पार्ट\s*टाइम|\bsim\b|सिम|"
    r"whatsapp|telegram|\bkbc\b|lottery|sextort\w*|income-?tax|chit fund|\bchit\b|"
    r"customs|parcel|screen[- ]?share|double return",
    re.I,
)
_CHEAT = re.compile(
    r"\b(?:duped|duping|cheated|lure[ds]?|conned|swindl\w*)\b|"
    r"झांसा|\bjhansa\b|ठगे|ठगा|ठगी\s*का\s*शिकार",
    re.I,
)
_PERSONAL = re.compile(
    r"\b(?:duped|duping|cheated|lure[ds]?)\b|झांसा|\bjhansa\b|ठगे|ठगा",
    re.I,
)
_BARE_LOSS = re.compile(
    r"\b(?:loses|lost|losing|lose|sank|sunk|paid|sent)\b|"
    r"डूब|doob\w*|\bgayab\b|गायब|पैसे\s*गए|paise gaye|गंवा|\bganwa\w*|"
    r"gawaye|kat gaye|kat gayi|kaat gaye|swaha|लूट|हड़प|\btheg\b|hadap",
    re.I,
)
_FEE = re.compile(
    r"registration fee|रजिस्ट्रेशन\s*(?:फीस|शुल्क)|पंजीकरण\s*शुल्क|शुल्क\s*मांग",
    re.I,
)
_BALANCE = re.compile(r"बैलेंस\s*\d|\bbalance\b.{0,20}\d", re.I)
_SUM = re.compile(
    r"(?:rs\.?|₹)\s*\d|\d[\d,]*\s*(?:रुपये|रुपए|rupaye|rupay|lakh|lakhs|crore|crores|लाख|करोड़)|"
    r"\b(?:lakh|lakhs|crore|crores)\b|लाख|करोड़",
    re.I,
)
_CROWD = re.compile(
    r"हजारों|हज़ारों|\bthousands\b|\bdozens\b|"
    r"\d+\s+(?:[^\W\d_]+\s+){0,2}?(?:people|persons|customers|investors|victims|users|"
    r"लोग\w*|ग्राहक\w*|निवेशक\w*|log\w*)",
    re.I,
)
_MARKET = re.compile(
    r"sensex|\bnifty\b|शेयर बाजार|सूचकांक|stock market|share market|market cap|"
    r"\bindices\b|\bindex\b|बाजार|bazaar|sensex gira",
    re.I,
)
_CROP = re.compile(
    r"बाढ़|फसल|चक्रवात|\bfloods?\b|\bcyclones?\b|\bcrops?\b|\bmonsoon\b|खेत",
    re.I,
)
_MISSING = re.compile(
    r"लापता|गुमशुदा|missing (?:person|girl|boy|man|woman|youth)|"
    r"युवक.{0,24}गायब|लड़की.{0,24}गायब|"
    r"\b(?:ladka|ladki|yuva).{0,30}\bgayab\b",
    re.I,
)
_LOK = re.compile(r"लोक\s*अदालत|lok adalat|\bcompensation\b", re.I)
_TRAP = re.compile(
    r"झांसा|\bjhansa\b|\blure[ds]?\b|"
    r"(?:फर्जी|\bfake\b).{0,40}(?:offer|ऑफर|योजना)|"
    r"(?:offer|ऑफर).{0,40}(?:फर्जी|\bfake\b)",
    re.I,
)
_ARREST = re.compile(r"गिरफ्तार|giraftaar|giraftar|\barrest(?:ed|s)?\b", re.I)
_COURT = re.compile(r"अदालत|कोर्ट|सुप्रीम|supreme court|\bcourt\b", re.I)
_REFUND_SCAM = re.compile(
    r"income-?tax.{0,40}refund|refund.{0,24}(?:mail|email|e-mail|call|message|sms)|"
    r"screen[- ]?share|anydesk|any desk",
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
    r"अध्ययन|सर्वेक्षण|सर्वे(?!\s*task)|survey(?!\s+task)|खुलासा|\bkhulasa\b|आंकड़|"
    r"\bstatistics\b|\bstatistical\b|report finds|report says|रिपोर्ट के अनुसार|रिपोर्ट बता|"
    r"जागरूकता|\bawareness\b",
    re.I,
)
_RETURNED = re.compile(
    r"\breturn(?:ed|s)?\b|\b(?:refunded|recovered)\b|money back|"
    r"\bhanded\b.{0,30}\bback\b|वापस|लौटा|lautay\w*|dilaya|दिलाया|दिलवाया|"
    r"\brefund\b.{0,30}\bvictims?\b|\bvictims?\b.{0,30}\brefund\b",
    re.I,
)
_RESCUE = re.compile(r"\brescued?\b|बचाए|बचाया|बचा लि|bachaye|bacha li\w*|compound se", re.I)
_NOT_BACK = re.compile(
    r"वापस.{0,16}(?:नहीं|नही)|(?:not|never|nahi).{0,24}(?:refund|return|वापस)",
    re.I,
)
_COMP = re.compile(r"मुआवज|\bcompensation\b", re.I)
_TIP = re.compile(
    r"\bpatch(?:es)?\b|safety tip|जागरूकता|\bawareness\b|\bhelpline\b|हेल्पलाइन|\bproposal\b|प्रस्ताव",
    re.I,
)
_VERDICT = re.compile(
    r"\bsentenced\b|\bconvicted\b|\bverdict\b|सजा सुना|फैसला|मुआवज",
    re.I,
)
_PRICE = re.compile(r"सोने का भाव|gold price|gold rate|\bbullion\b", re.I)


def _amount_was_lost(text: str) -> bool:
    return bool(_AMOUNT.search(text) and _TAKING.search(text))


def _victim_with_fraud(text: str) -> bool:
    if _CHEAT.search(text) or _amount_was_lost(text) or _BALANCE.search(text):
        return True
    if not _FRAUD.search(text):
        return False
    return bool(_BARE_LOSS.search(text) or _CROWD.search(text) or _FEE.search(text))


def _money_given_back(text: str) -> bool:
    if _TRAP.search(text) or _PERSONAL.search(text) or _REFUND_SCAM.search(text):
        return False
    if _NOT_BACK.search(text):
        return False
    body = re.sub(r"double return|high-?return", " ", text, flags=re.I)
    return bool(_RETURNED.search(body) or _LOK.search(text))


def _follow_up(text: str) -> bool:
    if _TRAP.search(text) or _PERSONAL.search(text):
        return False
    body = _SCAM_ARREST_NAME.sub(" ", text)
    if _ARREST.search(body) or _RESCUE.search(text):
        return True
    if _STUDY.search(text) or _CROP.search(text) or _MISSING.search(text) or _PRICE.search(text):
        return True
    lived = bool(_FRAUD.search(text) and _BARE_LOSS.search(text))
    if not lived and (_COURT.search(text) or _VERDICT.search(text) or _LOK.search(text) or _COMP.search(text)):
        return True
    if _money_given_back(text):
        return True
    if lived:
        return False
    framed = bool(_ACTOR.search(text) and _ACTION.search(text))
    return framed or bool(_TIP.search(text))


def _victim_signal(text: str) -> bool:
    body = _SCAM_ARREST_NAME.sub(" ", text)
    if _victim_with_fraud(body):
        return True
    if _ENFORCEMENT.search(body) or _RECOVERY.search(body):
        return False
    if _FRAUD.search(body) and _VICTIM.search(body):
        return True
    return bool(_SCAM_VERB.search(body) and _AMOUNT.search(body))


def _policy_without_loss(text: str) -> bool:
    if not (_POLICY_ACTOR.search(text) and _POLICY_ACTION.search(text)):
        return False
    if _AMOUNT.search(text) or _VICTIM.search(text):
        return False
    return not (_SCAM_VERB.search(text) and _AMOUNT.search(text))


def counts_as_threat(text: str, p: float) -> bool:
    # An index fall drops even at a high score, unless the line is a lure.
    # A court, study, arrest, rescue, or vendor note drops unless someone was duped.
    if p < 0.30:
        return False
    if _MARKET.search(text) and not _TRAP.search(text):
        return False
    if _follow_up(text):
        return False
    if _victim_with_fraud(text):
        return True
    if p >= 0.50:
        return True
    if _BACKGROUND.search(text) or _policy_without_loss(text):
        return False
    return _victim_signal(text)
