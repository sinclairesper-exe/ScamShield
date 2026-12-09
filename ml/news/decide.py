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
    r"customs|कस्टम्स|parcel|पार्सल|ट्रेडिंग ऐप|screen[- ]?share|double return|"
    r"survey link|fill(?: the)? survey|rating task|review task|trading app|bonus call|\bbima\b|सर्वेक्षण",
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
_TRAP = re.compile(r"झांसा|\bjhansa\b|\blure[ds]?\b", re.I)
_ARREST = re.compile(
    r"गिरफ्तार|giraftaar|giraftar|\barrest(?:ed|s)?\b|\bbusted\b|"
    r"(?:gang|गिरोह).{0,30}(?:held|caught|nabbed|पकड़)",
    re.I,
)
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


_PERSON_WORD = re.compile(
    r"\b(?:man|woman|farmer|victim|he|she|his|her|caller|person|shopkeeper|couple)\b|"
    r"आदमी|महिला|किसान|पीड़ित|उसने|उसकी|दुकानदार|दंपति|दम्पति",
    re.I,
)
_PAY_VERB = re.compile(
    r"\b(?:lost|paid|pay|sent|send|cost)\b|भेज|गंवा|kat gaye|पैसे\s*गए|paise gaye|paise kat|"
    r"still out|अब भी बाहर|ab bhi",
    re.I,
)
_PERSON_AMOUNT = re.compile(
    r"(?:rs\.?|₹)\s*\d+(?!\d)(?:\.\d+)?(?:\s*lakh)?(?!\s*crore)|"
    r"\d+(?:\s*लाख)?\s*(?:रुपये|रुपए|rupaye)(?!\s*करोड़)|\d+\s*lakh(?!\s*crore)|\b\d+\s*k\b",
    re.I,
)
_INDEX_NAME = re.compile(
    r"sensex|nifty|निफ्टी|midcap|मिडकैप|सूचकांक|शेयर बाजार|market cap|\bindices\b|\bindex\b|\bwealth\b",
    re.I,
)
_INDEX_VERB = re.compile(
    r"fell|slid|slipped|plunged|wiped|erased|\bdown\b|gira|गिरा|गिर|gir gaya|girne|"
    r"डूब|doob|\blos(?:e|es|t|ing)\b",
    re.I,
)
_FINDINGS = re.compile(
    r"survey finds|survey shows|survey of|survey says|study finds|study shows|study says|study of|"
    r"सर्वे में|सर्वेक्षण में|अध्ययन के|अध्ययन में|report finds|report says|report on|"
    r"रिपोर्ट के अनुसार|रिपोर्ट में|खुलासा|data shows|\bstatistics\b|"
    r"upi fraud.{0,40}(?:cases|rose|up|jump|बढ़)|mutual fund.{0,40}(?:loss|lost|गिरा)|म्यूचुअल फंड|"
    r"यूपीआई.{0,40}(?:ठगी|बढ़|मामले|आंकड़)",
    re.I,
)
_NOBODY_PAID = re.compile(r"nobody paid|no one paid|no fee|kisi ne nahi|कोई शुल्क नहीं", re.I)
_SAVINGS = re.compile(r"\bsavings\b|बचत", re.I)
_CROWD_HIT = re.compile(r"हजारों|हज़ारों|\bthousands\b|\bdozens\b", re.I)
_CROWD_VERB = re.compile(r"ठगे|ठगा|\b(?:cheated|duped|lured)\b|पैसे\s*गए", re.I)
_SCAM_LOSS = re.compile(r"\b(?:scam|fake|fraud)\b|ठगी|नकली|फर्जी", re.I)
_SMALL_LOSS = re.compile(r"lost money|पैसे\s*गए|paise gaye|kat gaye|paise kat", re.I)
_LAKH_CRORE = re.compile(r"lakh crore|लाख करोड़", re.I)
_AGG_WHO = re.compile(r"investor|निवेशक", re.I)


_LURE_APP = re.compile(
    r"\blure[ds]?\b|झांसा|\bjhansa\b|fake app|trading app|फर्जी ऐप|नकली ऐप|nakli app|"
    r"फर्जी ट्रेडिंग|नकली ट्रेडिंग",
    re.I,
)
_ROBBERY = re.compile(r"लूट|लुट|\brobbery\b|\brobbed\b|cash[- ]van|\btheft\b|चोरी|डकैती", re.I)
_BUSINESS = re.compile(
    r"(?:\b(?:firm|company|shop|factory|mill)\b|दुकान|कंपनी|कारखाना).{0,60}"
    r"(?:\blost\b|\bloses\b|\bloss\b|घाटा|नुकसान)",
    re.I,
)
_WARNER = re.compile(r"police|\bbank\b|\bsebi\b|regulator|पुलिस|बैंक|सेबी|नियामक|\brbi\b|\btrai\b", re.I)
_WARN_WORD = re.compile(r"\bwarn(?:s|ed|ing)?\b|\balert(?:s|ed)?\b|चेतावनी|\badvisory\b|सलाह", re.I)


def _has_fraud(text: str) -> bool:
    return bool(_FRAUD.search(text) or _PERSONAL.search(text) or _TRAP.search(text))


_NAMED_SUM = re.compile(r"\blakhs?\b|लाख", re.I)
_STILL_OUT = re.compile(r"still out|अब भी बाहर|ab bhi", re.I)


def _fresh_victim_loss(text: str) -> bool:
    if _index_move(text) and not _LURE_APP.search(text):
        return False
    if _money_given_back(text) and not re.search(r"\blost\b|\bpaid\b|\bduped\b|ठगे|गंवा|kat gaye|still out|अब भी बाहर|ab bhi", text, re.I):
        return False
    named = bool(_PERSON_AMOUNT.search(text) or _NAMED_SUM.search(text))
    if _police_arrest_frame(text) and not (_PERSON_WORD.search(text) and named and not _LAKH_CRORE.search(text)):
        return False
    if (_WARNER.search(text) and _WARN_WORD.search(text) and _PERSON_WORD.search(text)
            and _PAY_VERB.search(text) and named and not _LAKH_CRORE.search(text)):
        return True
    if (_PERSON_WORD.search(text) and _STILL_OUT.search(text) and named and not _LAKH_CRORE.search(text)):
        return True
    cleaned = _NOBODY_PAID.sub(" ", text)
    if not _has_fraud(cleaned):
        return False
    summed = bool(_PERSON_AMOUNT.search(cleaned) or _SAVINGS.search(cleaned) or _NAMED_SUM.search(cleaned))
    if _PERSONAL.search(cleaned) and _PERSON_AMOUNT.search(cleaned) and not _LAKH_CRORE.search(cleaned):
        return True
    if _PERSON_WORD.search(cleaned) and _PAY_VERB.search(cleaned) and summed and not _LAKH_CRORE.search(cleaned):
        return True
    if _PERSON_WORD.search(cleaned) and _PERSON_AMOUNT.search(cleaned) and not _LAKH_CRORE.search(cleaned):
        return True
    if not _police_arrest_frame(text) and _CROWD_HIT.search(cleaned) and _CROWD_VERB.search(cleaned):
        return True
    if not _police_arrest_frame(text) and re.search(r"ठगे|ठगा|\b(?:duped|cheated|lured)\b", cleaned, re.I) and re.search(
        r"लाख|lakh|रुपये|rs\.?|₹", cleaned, re.I
    ) and not _LAKH_CRORE.search(cleaned):
        return True
    if _amount_was_lost(cleaned) and not _LAKH_CRORE.search(cleaned) and not _police_arrest_frame(text):
        return True
    crore_pile = bool(re.search(r"\d+\s*crore|करोड़", cleaned, re.I)) and not _PERSON_WORD.search(cleaned)
    if _FRAUD.search(cleaned) and _PERSON_AMOUNT.search(cleaned) and not _police_arrest_frame(text) and not _index_move(text) and not crore_pile:
        return True
    if _SMALL_LOSS.search(cleaned):
        return True
    return bool(
        re.search(r"डूब|doob|\blost\b", cleaned, re.I)
        and re.search(r"crore|lakh|रुपये|rupaye|rs\.?|₹", cleaned, re.I)
        and not _LAKH_CRORE.search(cleaned)
    )


def _index_move(text: str) -> bool:
    if _INDEX_NAME.search(text) and _INDEX_VERB.search(text):
        return True
    return bool(_LAKH_CRORE.search(text) and _AGG_WHO.search(text) and _INDEX_VERB.search(text))


def _police_arrest_frame(text: str) -> bool:
    body = _SCAM_ARREST_NAME.sub(" ", text)
    body = re.sub(
        r"fake arrest|threatened with arrest|arrest warrant|गिरफ्तारी की धमकी|arrest ki dhamki",
        " ",
        body,
        flags=re.I,
    )
    return bool(_ARREST.search(body))


def _money_given_back(text: str) -> bool:
    if _TRAP.search(text) or _PERSONAL.search(text) or _REFUND_SCAM.search(text):
        return False
    if _NOT_BACK.search(text):
        return False
    body = re.sub(r"double return|high-?return", " ", text, flags=re.I)
    return bool(_RETURNED.search(body) or _LOK.search(text))


def _compensation_order(text: str) -> bool:
    money = bool(_COMP.search(text))
    bench = bool(re.search(r"अदालत|कोर्ट|\bcourt\b|forum|फोरम|आदेश|\bordered\b", text, re.I))
    return money and bench


def _follow_up(text: str) -> bool:
    if _fresh_victim_loss(text) or _TRAP.search(text):
        return False
    if _index_move(text) or _FINDINGS.search(text) or _police_arrest_frame(text):
        return True
    if _CROP.search(text) or _MISSING.search(text) or _PRICE.search(text):
        return True
    if _compensation_order(text) or _VERDICT.search(text):
        return True
    if _COURT.search(text) and re.search(r"remarks|observed|\bsaid\b|टिप्पणी|ने कहा|hearing", text, re.I):
        return True
    if _money_given_back(text) or _RESCUE.search(text):
        return True
    if _ROBBERY.search(text) and not _has_fraud(text):
        return True
    if _BUSINESS.search(text) and not _has_fraud(text):
        return True
    if _WARNER.search(text) and _WARN_WORD.search(text):
        return True
    framed = bool(_ACTOR.search(text) and _ACTION.search(text))
    tip = bool(re.search(
        r"\bpatch(?:es)?\b|safety tip|\bhelpline\b|हेल्पलाइन|\bproposal\b|प्रस्ताव|alert feature",
        text,
        re.I,
    ))
    return framed or tip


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
    # A person who lost or paid beats an arrest, a survey, a court, or an index.
    if _index_move(text) and not _LURE_APP.search(text):
        return False
    if _fresh_victim_loss(text):
        return True
    if p < 0.30:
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
