"""
Faithful Python port of ScamModel.kt + ScamDetector.kt (message scoring, v0.3/v0.4).

Source of truth in the app:
  app/src/main/java/com/example/scamshield/ScamModel.kt
  app/src/main/java/com/example/scamshield/ScamDetector.kt

This port is what the MCP `score_message` and `eval_testset` tools use so they
work with only Python (no JDK). Regexes use ASCII \\b/\\w/\\d like Kotlin/Java
defaults, and Unicode letter/mark lookarounds are checked by hand so the Hindi
negation rules stay correct without an extra regex library.

Kotlin's roundToInt (half toward +inf) is used when turning the AI probability
into an integer score.
"""

from __future__ import annotations

import json
import math
import re
import unicodedata
from dataclasses import dataclass, field
from functools import lru_cache
from pathlib import Path

from paths import REPO_ROOT

MODEL_PATH = REPO_ROOT / "app" / "src" / "main" / "assets" / "scam_model.json"
TESTSET_PATH = REPO_ROOT / "app" / "src" / "test" / "resources" / "scoring_testset.csv"

# Java/Kotlin default: \\b, \\w, \\d are ASCII. IGNORECASE covers English letters.
_FLAGS = re.IGNORECASE | re.ASCII

REQUEST_WEIGHT = 60


def _rx(pattern: str) -> re.Pattern:
    return re.compile(pattern, _FLAGS)


def _is_letter_or_mark(ch: str) -> bool:
    return unicodedata.category(ch)[0] in ("L", "M")


def _bounded_search(text: str, pattern: re.Pattern):
    """Search, then drop a match whose edges sit inside a Unicode letter/mark.

    Used only for the Hindi parts of OtpRequest that in Kotlin are written as
    (?<![\\p{L}\\p{M}])...(?![\\p{L}\\p{M}]).
    """
    for m in pattern.finditer(text):
        i, j = m.start(), m.end()
        if i > 0 and _is_letter_or_mark(text[i - 1]):
            continue
        if j < len(text) and _is_letter_or_mark(text[j]):
            continue
        return m
    return None


def kotlin_round_to_int(x: float) -> int:
    """Same as kotlin.math.roundToInt: half toward +infinity."""
    return int(math.floor(x + 0.5))


# ---------------------------------------------------------------------------
# ScamModel (char_wb 2-4 TF-IDF + logistic regression)
# ---------------------------------------------------------------------------
class ScamModel:
    def __init__(self, intercept: float, n_min: int, n_max: int,
                 idf: dict[str, float], weight: dict[str, float]):
        self.intercept = intercept
        self.n_min = n_min
        self.n_max = n_max
        self.idf = idf
        self.weight = weight

    @classmethod
    def from_json_text(cls, text: str) -> "ScamModel":
        root = json.loads(text)
        vocab = root["vocab"]
        idf, weight = {}, {}
        for term, pair in vocab.items():
            idf[term] = float(pair[0])
            weight[term] = float(pair[1])
        return cls(
            float(root["intercept"]),
            int(root.get("ngram_min", 2)),
            int(root.get("ngram_max", 4)),
            idf,
            weight,
        )

    @classmethod
    def from_path(cls, path: Path) -> "ScamModel":
        return cls.from_json_text(path.read_text(encoding="utf-8"))

    def chunks(self, text: str) -> list[str]:
        out: list[str] = []
        for word in text.lower().split():
            if not word:
                continue
            cps = " " + word + " "
            length = len(cps)
            for n in range(self.n_min, self.n_max + 1):
                offset = 0
                end = min(n, length - offset)
                out.append(cps[offset:offset + end])
                while offset + n < length:
                    offset += 1
                    out.append(cps[offset:offset + n])
                if offset == 0:
                    break
        return out

    def predict(self, text: str) -> float:
        counts: dict[str, int] = {}
        for c in self.chunks(text):
            if c in self.idf:
                counts[c] = counts.get(c, 0) + 1
        sum_squares = 0.0
        dot = 0.0
        for term, count in counts.items():
            value = (1.0 + math.log(count)) * self.idf[term]
            sum_squares += value * value
            dot += value * self.weight[term]
        z = self.intercept + (dot / math.sqrt(sum_squares) if sum_squares > 0 else 0.0)
        return 1.0 / (1.0 + math.exp(-z))


@lru_cache(maxsize=4)
def load_model(path: str | None = None) -> ScamModel | None:
    p = Path(path) if path else MODEL_PATH
    if not p.exists():
        return None
    return ScamModel.from_path(p)


def reload_models() -> None:
    load_model.cache_clear()


# ---------------------------------------------------------------------------
# OtpRequest
# ---------------------------------------------------------------------------
class OtpRequest:
    # Kotlin: Regex("[.!?\\n;।]+|,\\s+|\\s[-–—]\\s") — real newline in the class.
    SPLIT = re.compile("[.!?\n;।]+|,\\s+|\\s[-–—]\\s")

    SECRET = _rx(r"\botp\b|\bo\.t\.p\b|one.?time.?(password|pin|code)|ओटीपी|\bcvv\b|सीवीवी")
    PIN = _rx(r"\bpin\b(?!\s?code)|पिन(?!\s?कोड)")
    PIN_HINT = _rx(r"\b(card|atm|debit|credit|upi|bank|your|my|apna|aapka|ka)\b|अपना|आपका|कार्ड|एटीएम|बैंक|का पिन")
    CODE = _rx(r"\bcode\b|कोड")
    CODE_HINT = _rx(
        r"(\d|six|four|पाँच|छह)[ -]?digit|\bsms\b|messages?\b|received|\bgot\b|came|just|"
        r"aaya|aayi|aaye|gaya|gayi|आया|आई|आये|गया|verification|security|वेरिफिकेशन|मैसेज|screen"
    )
    VERB = _rx(
        r"\b(share|tell|send|give|read(?: out)?|forward|provide|say|dictate|reveal|disclose|spell|text|whatsapp|type)\b|"
        r"\b(bata ?do|batao|bataiye|bataiyega|bataye|batayein|bata ?dijiye|bata ?de|bata ?dena|batana|"
        r"bhejo|bhejiye|bhejie|bhej ?do|bhej ?dijiye|bhej ?de|bhej ?dena|bhejna|"
        r"de ?do|dedo|dijiye|dijie|dena|dein|den|sunao|suna ?do|sunaiye|padh ?ke|padhkar|padho|likh ?do|likho)\b|"
        r"बताइए|बताइये|बताईए|बताओ|बता ?दो|बता ?दीजिए|बता ?दें|बताना|बताएं|बताएँ|"
        r"भेजो|भेजिए|भेजिये|भेज ?दो|भेज ?दीजिए|भेज ?दें|भेजना|"
        r"दीजिए|दीजिये|दे ?दो|दे ?दीजिए|सुनाइए|सुना ?दो|पढ़कर|पढ़िए|पढ़ो|शेयर|साझा|लिख ?दो"
    )
    NEG_BEFORE_EN = _rx(
        r"\b(never|don'?t|dont|do not|does not|doesn'?t|should not|shouldn'?t|"
        r"must not|mustn'?t|cannot|can'?t|not to|no one|mat|nahi|nahin|nhi|kabhi)\b"
    )
    NEG_BEFORE_HI = re.compile(r"नहीं|कभी|मत|न")

    NEG_PHRASE_EN = _rx(
        r"\bna\s+(karein|kare|karo|dein|den|dena|bataiye|bataye|batana|batayein|bhejiye|bhejna|bhejo|do)\b"
    )
    NEG_PHRASE_HI_TAIL = re.compile(r"करें|दें|बताएं|बताएँ|बताइए|दीजिए|भेजें|भेजिए")

    COERCION = _rx(
        r"\b(if|agar|warna|otherwise|unless)\b.{0,12}(don'?t|do not|dont|nahi|fail)|"
        r"(अगर|वरना).{0,12}(नहीं|न )|don'?t worry|do not worry|no need to worry|"
        r"chinta mat|tension mat|ghabra(o|iye) mat|डरिए मत|चिंता मत"
    )
    CONDITIONAL_ASK = _rx(
        r"\b(if|whenever|when|agar|jab)\b[^,]{0,60}\b(ask|asks|asked|asking|demand|demands|maang\w*|mange|mangta)\b|"
        r"(अगर|जब)[^,]{0,60}(माँग|मांग)"
    )
    FIRST_PERSON = _rx(
        r"\b(i will|i'll|i am|i have|i did|i always|myself|khud|maine|main\b.{0,25}(dunga|dungi)|dunga|dungi)\b|"
        r"खुद|मैंने|दूँगा|दूंगा|दूँगी|दूंगी"
    )
    PAST_QUESTION = _rx(
        r"\b(did|have|has|had|was|were)\b.*\?|\b(kya|क्या)\b.*(diya|di\b|bheja|bataya|दिया|भेजा|बताया)"
    )
    DELIVERY = _rx(
        r"delivery (partner|agent|executive|person|boy|guy|man|rider)|\brider\b|at (your )?door|doorstep|"
        r"डिलीवरी (पार्टनर|एजेंट|वाले)|delivery (wale|wala)"
    )
    PRONOUN = _rx(r"\b(it|this|that|them|those|wo|woh|ise|usse|use|isse)\b|वह|उसे|इसे|इसको|उसको")

    @classmethod
    def _split(cls, text: str) -> list[str]:
        return cls.SPLIT.split(text)

    @classmethod
    def _neg_before(cls, text: str):
        en = cls.NEG_BEFORE_EN.search(text)
        hi = _bounded_search(text, cls.NEG_BEFORE_HI)
        if en and hi:
            return en if en.start() <= hi.start() else hi
        return en or hi

    @classmethod
    def _neg_phrase(cls, text: str) -> bool:
        if cls.NEG_PHRASE_EN.search(text):
            return True
        # (?<![\\p{L}\\p{M}])न\\s+(करें|दें|...)
        start = 0
        while True:
            i = text.find("न", start)
            if i < 0:
                return False
            if not (i > 0 and _is_letter_or_mark(text[i - 1])):
                rest = text[i + 1:]
                m = re.match(r"\s+", rest)
                if m:
                    tail = rest[m.end():]
                    tm = cls.NEG_PHRASE_HI_TAIL.match(tail)
                    if tm:
                        end = i + 1 + m.end() + tm.end()
                        if end >= len(text) or not _is_letter_or_mark(text[end]):
                            return True
            start = i + 1

    @classmethod
    def find(cls, text: str) -> str | None:
        carried = None
        for raw in cls._split(text):
            clause = raw.strip()
            if len(clause) < 4:
                continue
            own = cls.SECRET.search(clause)
            if own is None:
                pin = cls.PIN.search(clause)
                if pin and cls.PIN_HINT.search(clause):
                    own = pin
                else:
                    code = cls.CODE.search(clause)
                    if code and cls.CODE_HINT.search(clause):
                        own = code
                    else:
                        own = None
            verb = cls.VERB.search(clause)
            if own is not None:
                secret = own
            elif verb is not None and carried is not None and cls.PRONOUN.search(clause):
                secret = carried
            else:
                secret = None
            carried = own if (own is not None and verb is None) else None
            if secret is None or verb is None:
                continue
            coerced = cls.COERCION.search(clause) is not None
            reasoned = cls.COERCION.sub(" ", clause) if coerced else clause
            v = cls.VERB.search(reasoned)
            neg = cls._neg_before(reasoned)
            if cls._neg_phrase(reasoned):
                continue
            if neg is not None and (v is None or neg.start() < v.start()):
                continue
            if cls.CONDITIONAL_ASK.search(clause):
                continue
            if cls.FIRST_PERSON.search(clause):
                continue
            if cls.DELIVERY.search(clause):
                continue
            if cls.PAST_QUESTION.search(clause):
                continue
            return clause[:60]
        return None



# ---------------------------------------------------------------------------
# Red-flag rules (same names, weights, patterns, weak flags as ScamDetector.kt)
# ---------------------------------------------------------------------------
@dataclass(frozen=True)
class Rule:
    red_flag: str
    weight: int
    patterns: tuple[re.Pattern, ...]
    weak: bool = False


def _p(*patterns: str) -> tuple[re.Pattern, ...]:
    return tuple(_rx(p) for p in patterns)


RULES: tuple[Rule, ...] = (
    Rule("Pretends to be police / government agency", 30, _p(
        r"\bcbi\b", "narcotics", "enforcement directorate", r"\bED (officer|team)\b",
        r"\b(i am|i'm|this is|calling from|speaking from|we are from|main)\s+(?!at\b)(an?\s+|the\s+|from\s+|with\s+)?"
        r"((?!at\b)\w+\s+){0,2}(police|inspector|customs|trai|rbi|income tax|cyber ?(cell|crime))\b(?!\s+(station|office|verification|portal))",
        "सीबीआई", "साइबर क्राइम", "नारकोटिक्स", "ईडी अधिकारी", "प्रवर्तन निदेशालय",
        r"(पुलिस|इंस्पेक्टर|कस्टम्स).{0,15}(से बोल|बोल रहा|बोल रही)",
    )),
    Rule("'Digital arrest' / legal threat", 40, _p(
        r"digital(ly)? arrest", "arrest warrant", r"(will|going to) be arrested", "or you will be arrested",
        r"case (has been )?(registered|filed) against you", "money laundering", "fir against you",
        r"(investigated|investigation) (by|of) (the )?(ed|cbi|enforcement|police|cyber)",
        "डिजिटल अरेस्ट", "गिरफ्तार", r"giraftaa?r", r"giriftaa?r", "मनी लॉन्ड्रिंग", "वारंट", "एफआईआर",
        "case darj", "केस दर्ज", "जाँच में हैं", "investigation mein",
    )),
    Rule("Asks for money to be sent or moved", 30, _p(
        r"transfer (the )?(money|amount|funds)", r"transfer (all )?(your )?savings", "safe account",
        r"pay (a |the )?(\w+ )?(fine|fee|penalty)", r"(fine|penalty) (bharo|bhejo|jama)", "जुर्माना",
        "gift card", "refundable deposit", "security deposit into",
        r"(पैसे|पैसा|रकम|राशि).{0,25}(ट्रांसफर|भेज|डाल)", r"खाते में (डाल|ट्रांसफर|जमा)",
        r"(paise|paisa) (bhejo|bhej do|daal do|transfer karo)", "transfer karo", "एफडी तोड़", "fd tod",
        "सेफ़ अकाउंट", "सेफ अकाउंट",
    )),
    Rule("Asks for your UPI PIN / bank details", 35, _p(
        r"(enter|type|put|daal\w*|dalo)\w* (your |apna )?(upi )?pin",
        r"upi pin (daal|dalo|enter|bata|bhej)\w*",
        r"(enter|share|send|give) (your )?(bank|card|account|debit|credit) (details|number)",
        r"(यूपीआई|upi) ?पिन (डालिए|डालें|डालो|बताइए)", "पिन डालिए",
    )),
    Rule("Asks to install an app / share screen", 35, _p(
        "anydesk", "teamviewer", r"quick ?support", r"screen ?shar", r"install (this|an|the) app",
        r"download (this|the) app", r"\bapk\b",
        "एनीडेस्क", "स्क्रीन शेयर", "screen share kar", "ऐप डाउनलोड कीजिए", "app download karo",
    )),
    Rule("Rushes you (limited time / last chance)", 15, _p(
        r"within (\d+|one|two|24) (minutes|hours)", "last chance",
        r"only (\d+|one|two|three|four|five|few|ten) (slots?|plots?|seats?)( are)? left",
        r"slots? (are )?left", "offer closes", "closes tonight", "once in a lifetime",
        r"decide (now|in the next)", r"will never (come back|get this)", r"do not (waste time|take time)",
        r"(\d+|दो|तीन|चौबीस) घंटे में", r"(\d+|do|teen) ghante mein", "स्लॉट बचे", r"slots? bache",
        "आज रात तक", "aaj raat tak", "मौका दोबारा नहीं", "mauka dobara nahi", "jaldi decide",
    )),
    Rule("Threatens to block account / SIM", 20, _p(
        r"account (will be )?(blocked|suspended|frozen|closed)",
        r"sim (card )?(will be )?(blocked|deactivated)",
        "ब्लॉक हो जाएगा", r"बंद (हो जाएगा|कर दिया जाएगा)", "block ho jayega", "band ho jayega",
        "deactivate ho jayega", "फ्रीज़",
    )),
    Rule("Demands secrecy / stay on call", 25, _p(
        r"don'?t (tell|inform) (anyone|your family)", r"do not (disconnect|cut the call)",
        r"do not leave the (video )?call", r"stay on (the )?(call|video)",
        r"keep (this|it) (secret|confidential)", "keep this case confidential",
        r"किसी को (कुछ )?(मत|न) बता", r"kisi ko (kuch )?mat bata", "कॉल मत काट", "call mat kaat",
        "गोपनीय", r"ghar walon ko .{0,30}mat batana", r"परिवार को .{0,30}मत बता",
        "कॉल पर बने रहिए", "call par bane rahiye", "do not disconnect",
    )),
    Rule("Drugs / illegal-items parcel story", 25, _p("drugs", "illegal items", "ड्रग्स")),
    Rule("Promises guaranteed / very high returns", 35, _p(
        r"guaranteed? (returns?|profit|income)", r"assured (returns?|profit|income)", r"fixed returns?",
        r"(double|triple) (your|the) money", "money will double",
        r"\d+ ?(%|percent) (return |profit )?(per|every|a) (day|week|month)",
        r"\d+ ?(%|percent) (daily|weekly|monthly)", r"returns? (are |is )?guaranteed",
        r"\d+ ?% (returns?|profit) in (a|one|\d+) (day|week|month)",
        r"(zero|no) risk", r"never (lose|loses)", r"sure ?shot", "multibagger", "100% accura",
        "डबल हो जाएगा", "दोगुना", "कोई रिस्क नहीं", "koi risk nahi", "double ho jayega",
        "paisa double", "full guarantee", "फिक्स रिटर्न", "fixed return",
        r"(\d+|पाँच|सात|तीस|बीस) प्रतिशत (हर|रोज़)", "गारंटीड", r"guaranteed (returns|profit)",
        r"returns? pao", r"(\d+) ?(%|percent) (returns?|profit) (har|pao)", "मुनाफ़ा मिलेगा",
        "profit milega", "सौ प्रतिशत सटीक",
    )),
    Rule("Asks for a fee to withdraw / unlock profit", 35, _p(
        r"(pay|deposit).{0,40}(to|before you can) (withdraw|unlock|release)",
        r"withdrawal (fee|charge|tax)", r"(tax|fee|charge)s? (first )?to withdraw",
        "upgrade fee", r"(verification|compliance|conversion|clearance) (fee|charge)",
        r"recharge .{0,20}to complete", r"must (first )?pay .{0,30}(fee|tax)",
        r"pay (the )?(tax|fees?|charges?|processing fee) (first|to claim|to receive)", "processing fee",
        r"निकालने के लिए.{0,40}(फीस|टैक्स|चार्ज)", r"nikalne ke liye.{0,40}(fee|tax|charge)",
        r"withdraw karne ke liye.{0,40}(fee|tax|charge)", "विड्रॉल फीस", "withdrawal fees",
        "वेरिफिकेशन फीस", "verification fee", r"(fee|tax|charge) (pehle )?bhar",
        "clearance fee", "registration fee", "रजिस्ट्रेशन फीस", "रजिस्ट्रेशन शुल्क",
    )),
    Rule("Recruit friends / referral income (Ponzi sign)", 25, _p(
        r"(add|bring|invite|refer) .{0,20}(friends|people|relatives|members)", r"referral (bonus|income)",
        "commission on", "build your team", "passive income", r"multi ?level",
        "दोस्तों को जोड़", "doston ko add", "commission kamao", "team banao", "ज़्यादा लोग लाएँगे",
    )),
    Rule("Moves you to private group or unofficial app", 25, _p(
        r"telegram (vip )?group", "whatsapp vip group", "vip group", r"not on the play ?store",
        "premium members only", r"personal (upi|account)", r"institutional (trading )?account",
        r"premium (whatsapp )?(vip )?group",
        r"टेलीग्राम (वीआईपी |प्रीमियम )?ग्रुप", "प्ले स्टोर पर नहीं", "play store pe nahi",
        "पर्सनल खाते", "personal account mein", "वीआईपी ग्रुप", "vip group",
    )),
    Rule("Fake proof / big claims (screenshots, 'SEBI expert')", 25, _p(
        r"screenshots? of (members|people|profits?)", r"profit screenshots?",
        r"sebi (certified|approved) (expert|advisor|mentor)", r"government approv(ed|al)",
        "success rate", "testimonials", r"bank statements? of (our )?members", r"appears? on (tv|business)",
        "screenshots dekho", "सेबी सर्टिफाइड", "sebi certified", "सरकार से मंज़ूर",
        "government approved scheme", "टीवी पर भी आते",
    )),
    Rule("Risky property deal (no papers / no RERA / pay today)", 30, _p(
        r"rera (number |registration )?(is )?(still )?(in process|will come later)",
        "no need to visit", r"documents? (will come )?(only )?after (full )?payment",
        "no paperwork", "not registered under rera", r"papers? (after|later)", "registry later",
        r"(token|booking|advance) amount (today|now|tonight)", "half the market price", r"pre ?launch offer",
        "आधे दाम", "aadhe daam", r"कागज़ात .{0,30}बाद", r"papers .{0,30}baad",
        "रेरा नंबर अभी प्रोसेस", "rera number abhi process", "साइट देखने की ज़रूरत नहीं",
        "site dekhne ki zaroorat nahi", "रजिस्ट्री बाद", r"रेरा नंबर.{0,10}प्रोसेस में",
    )),
    Rule("Too-good-to-be-true offer", 20, _p(
        "lottery", "you have won", r"\bprize\b", r"part ?time job", "double your money",
        r"earn \d+ daily", "task job",
        "लॉटरी", "घर बैठे", "ghar baithe", r"roz \d+ kamao", r"रोज़ .{0,10}कमाइए",
    )),
    Rule("Fake KYC / SIM block", 25, _p(
        r"\bkyc\b.{0,60}(expire|expired|block|update (immediately|now)|link)",
        r"(expire|expired|block|link|update).{0,60}\bkyc\b",
        r"केवाईसी.{0,40}(एक्सपायर|ब्लॉक|लिंक|अपडेट)", r"(एक्सपायर|ब्लॉक|लिंक|अपडेट).{0,40}केवाईसी",
        r"sim .{0,30}(deactivat|block)", r"सिम .{0,30}बंद", r"(call|contact) this number", "is number par call",
    )),
    Rule("Mentions an OTP / PIN / password", 10, _p(
        r"\botp\b", "one time password", r"\bcvv\b", "verification code", "security code",
        r"\bpin\b(?!\s?code)", r"\bpassword\b",
        "ओटीपी", "सीवीवी", r"पिन(?!\s?कोड)", "पासवर्ड",
    ), weak=True),
    Rule("Uses urgency words", 10, _p(
        "immediately", "right now", r"\burgent(ly)?\b", "tonight",
        "तुरंत", "turant", "ज़रूरी", "jaldi",
    ), weak=True),
    Rule("Mentions a parcel / courier", 10, _p(
        "parcel", "courier", "fedex", "पार्सल", "कूरियर",
    ), weak=True),
    Rule("Mentions an authority / tax / KYC", 10, _p(
        r"\bpolice\b", r"\bcustoms\b", r"\btrai\b", r"\brbi\b", "income tax", "inspector",
        r"\bkyc\b", r"cyber ?(cell|crime)",
        "पुलिस", "कस्टम्स", "ट्राई", "इंस्पेक्टर", "केवाईसी", "आयकर",
    ), weak=True),
    Rule("Mentions UPI / profit / commission / prizes", 10, _p(
        r"\bupi\b", "cashback", "मुनाफ", "गारंटी", "कमीशन", "स्क्रीनशॉट", "टेलीग्राम", "इनाम", "ईनाम", "inaam",
    ), weak=True),
)


# ---------------------------------------------------------------------------
# ScamDetector.analyze
# ---------------------------------------------------------------------------
@dataclass
class ScamResult:
    score: int
    level: str
    reasons: list[str] = field(default_factory=list)
    used_ai: bool = False
    signals: int = 0
    flagged: bool = False
    request: str | None = None
    ai_percent: int | None = None

    def to_dict(self) -> dict:
        return {
            "score": self.score,
            "level": self.level,
            "reasons": self.reasons,
            "used_ai": self.used_ai,
            "signals": self.signals,
            "flagged": self.flagged,
            "otp_request": self.request,
            "ai_percent": self.ai_percent,
        }


def analyze(text: str, model: ScamModel | None | object = "default") -> ScamResult:
    """Score a message the way the app does (model + rules).

    model='default' loads assets/scam_model.json; pass None for rules-only;
    or pass a ScamModel / path string.
    """
    if model == "default":
        model = load_model()
    elif isinstance(model, (str, Path)):
        model = load_model(str(model))

    if not text or not text.strip():
        return ScamResult(0, "LOW", [], used_ai=model is not None)

    strong_pts = 0
    weak_pts = 0
    otp_only = False
    strong_reasons: list[str] = []
    weak_reasons: list[str] = []
    request = OtpRequest.find(text)
    if request is not None:
        strong_pts += REQUEST_WEIGHT
        strong_reasons.append(f'Asks you to hand over an OTP / PIN / CVV / code  (heard: "{request}")')
    for rule in RULES:
        match = None
        for pat in rule.patterns:
            match = pat.search(text)
            if match:
                break
        if match is None:
            continue
        line = f'{rule.red_flag}  (heard: "{match.group(0)}")'
        if rule.weak:
            weak_pts += rule.weight
            weak_reasons.append(line)
            if rule.red_flag.startswith("Mentions an OTP"):
                otp_only = True
        else:
            strong_pts += rule.weight
            strong_reasons.append(line)
    weak_only = strong_pts == 0 and len(weak_reasons) > 0
    points = strong_pts + (min(weak_pts, 20) if strong_pts > 0 else 0)

    used_ai = model is not None
    ai_percent = None
    if model is not None:
        raw = model.predict(text) * 100
        score = kotlin_round_to_int(raw)
        ai_percent = score
        if request is not None:
            score = max(score, 85)
        elif points >= 45:
            score = max(score, 72)
        elif strong_pts >= 30:
            score = max(score, 55)
        elif weak_only and otp_only:
            score = min(score, 30)
        elif weak_only:
            score = 60 if score >= 70 else min(score, 39)
    else:
        score = min(strong_pts + min(weak_pts, 20), 100)

    if (score >= 70 and used_ai) or (score >= 60 and not used_ai):
        level = "HIGH"
    elif (score >= 40 and used_ai) or (score >= 30 and not used_ai):
        level = "MEDIUM"
    else:
        level = "LOW"

    reasons = strong_reasons + (weak_reasons if (strong_reasons or level != "LOW") else [])
    return ScamResult(score, level, reasons, used_ai=used_ai, signals=strong_pts,
                      request=request, ai_percent=ai_percent)


# ---------------------------------------------------------------------------
# Test-set metrics (same definitions as TestSet.kt)
# ---------------------------------------------------------------------------
@dataclass
class TestRow:
    set: str
    label: int
    lang: str
    cat: str
    text: str


def load_testset(path: Path | None = None) -> list[TestRow]:
    p = path or TESTSET_PATH
    rows: list[TestRow] = []
    for line in p.read_text(encoding="utf-8").splitlines()[1:]:
        if not line.strip():
            continue
        parts = line.split(",", 4)
        text = parts[4].strip()
        if text.startswith('"') and text.endswith('"'):
            text = text[1:-1].replace('""', '"')
        rows.append(TestRow(parts[0], int(parts[1]), parts[2], parts[3], text))
    return rows


def metrics_for(rows: list[TestRow], name: str, model="default") -> dict:
    n0 = sum(1 for r in rows if r.label == 0)
    n1 = sum(1 for r in rows if r.label == 1)
    fp_med = fp_high = tp_high = tp_med = 0
    mistakes: list[dict] = []
    for r in rows:
        result = analyze(r.text, model=model)
        lvl = result.level
        if r.label == 0:
            if lvl != "LOW":
                fp_med += 1
            if lvl == "HIGH":
                fp_high += 1
            if lvl != "LOW":
                mistakes.append({"kind": "FALSE-ALARM", "set": r.set, "cat": r.cat,
                                 "level": lvl, "score": result.score, "text": r.text})
        else:
            if lvl == "HIGH":
                tp_high += 1
            if lvl != "LOW":
                tp_med += 1
            if lvl != "HIGH":
                mistakes.append({"kind": "MISSED", "set": r.set, "cat": r.cat,
                                 "level": lvl, "score": result.score, "text": r.text})

    def f1(tp: int, fp: int) -> float:
        prec = 0.0 if tp + fp == 0 else tp / (tp + fp)
        rec = 0.0 if n1 == 0 else tp / n1
        return 0.0 if prec + rec == 0 else 2 * prec * rec / (prec + rec)

    fpr_warn = fp_med / n0 if n0 else 0.0
    fpr_high = fp_high / n0 if n0 else 0.0
    recall_high = tp_high / n1 if n1 else 0.0
    recall_warn = tp_med / n1 if n1 else 0.0
    return {
        "name": name,
        "normal": n0,
        "scam": n1,
        "fpr_warn": fpr_warn,
        "fpr_high": fpr_high,
        "recall_high": recall_high,
        "recall_warn": recall_warn,
        "f1_high": f1(tp_high, fp_high),
        "f1_warn": f1(tp_med, fp_med),
        "summary": (
            f"{name:8} normal={n0} scam={n1} | "
            f"FPR(>=MED)={fpr_warn * 100:.1f}% FPR(HIGH)={fpr_high * 100:.1f}% | "
            f"recall(HIGH)={recall_high * 100:.1f}% recall(>=MED)={recall_warn * 100:.1f}% | "
            f"F1(HIGH)={f1(tp_high, fp_high):.3f} F1(>=MED)={f1(tp_med, fp_med):.3f}"
        ),
        "mistakes": mistakes,
    }


def evaluate_testset(model="default") -> dict:
    rows = load_testset()
    out = {"total": len(rows)}
    for name in ("dev", "holdout", "all"):
        subset = rows if name == "all" else [r for r in rows if r.set == name]
        out[name] = metrics_for(subset, name, model=model)
    return out
