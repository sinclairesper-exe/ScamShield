"""ScamShield MuRIL v4 pipeline pieces: text normalization, language detection, narrow rules.
Used identically for training data and at inference."""
import re, unicodedata

_ZW = dict.fromkeys(map(ord, "\u200b\u200c\u200d\u2060\ufeff"), None)
_DEV_DIGITS = {ord(chr(0x0966 + i)): str(i) for i in range(10)}
_NUM = {
    # Hindi (Devanagari) number words
    "एक": 1, "दो": 2, "तीन": 3, "चार": 4, "पांच": 5, "छह": 6, "छः": 6, "छे": 6, "सात": 7, "आठ": 8, "नौ": 9,
    "दस": 10, "ग्यारह": 11, "बारह": 12, "तेरह": 13, "चौदह": 14, "पंद्रह": 15, "सोलह": 16, "सत्रह": 17,
    "अठारह": 18, "उन्नीस": 19, "बीस": 20, "पच्चीस": 25, "तीस": 30, "चालीस": 40, "पचास": 50, "सौ": 100,
    "डेढ़": 1.5, "डेढ": 1.5, "ढाई": 2.5, "दोगुना": None,
    # Hinglish / English number words
    "ek": 1, "do": 2, "teen": 3, "char": 4, "chaar": 4, "paanch": 5, "panch": 5, "chhe": 6, "chhah": 6, "saat": 7,
    "aath": 8, "nau": 9, "das": 10, "baara": 12, "barah": 12, "pandrah": 15, "bees": 20, "pachees": 25, "tees": 30,
    "pachaas": 50, "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8,
    "nine": 9, "ten": 10, "twelve": 12, "fifteen": 15, "twenty": 20, "thirty": 30, "fifty": 50,
}
_NUM = {k: v for k, v in _NUM.items() if v is not None}
_PCT = r"(?:प्रतिशत|परसेंट|पर्सेंट|परसेन्ट|फीसदी|फीसद|percent|per\s*cent|pratishat|parsent|pc\b)"
_UNIT = r"(?:%|" + _PCT[3:-1] + r"|हजार|लाख|करोड़|करोड|रुपये|रुपए|रुपया|गुना|hazaar|hazar|lakh|crore|thousand|lakh|rupees|guna|times)"
_NUMWORD_RE = re.compile(r"(?<![\w\u0900-\u097f])(" + "|".join(sorted(map(re.escape, _NUM), key=len, reverse=True)) +
                         r")(?=\s*" + _UNIT + ")", re.IGNORECASE)
_PCT_RE = re.compile(r"(\d)\s*" + _PCT, re.IGNORECASE)
_PCT_RE2 = re.compile(r"\s*%")

def normalize(text):
    t = unicodedata.normalize("NFC", str(text)).translate(_ZW)
    # strip nukta (क़ -> क) and unify chandrabindu with anusvara (पाँच -> पांच)
    t = unicodedata.normalize("NFD", t).replace("\u093c", "").replace("\u0901", "\u0902")
    t = unicodedata.normalize("NFC", t).translate(_DEV_DIGITS)
    t = _NUMWORD_RE.sub(lambda m: _fmt(_NUM[m.group(1).lower()]), t)
    t = _PCT_RE.sub(r"\1%", t)
    t = _PCT_RE2.sub("%", t)
    return re.sub(r"\s+", " ", t).strip()

def _fmt(v):
    return str(int(v)) if float(v).is_integer() else str(v)

_HG_CUES = set("""hai hain ho hoga hogi aap aapka aapke aapki apna apni apne kya kyun nahi nahin mat ka ke ki ko se mein
me par pe karo karein kar kariye kijiye dijiye bataiye bata batao bolo bhej bhejo raha rahi rahe diya diye liya gaya gayi
hoon hu tha thi bhai ji yaar abhi jaldi wala wali wale sirf paisa paise kal aaj sab kuch bhi toh to agar lekin aur
mujhe tum tumhara humne hum hamara hamare""".split())

def detect_language(text):
    letters = [c for c in str(text) if c.isalpha()]
    if not letters: return "English"
    dev = sum(1 for c in letters if "\u0900" <= c <= "\u097f")
    if dev / len(letters) >= 0.3: return "Hindi"
    words = re.findall(r"[a-z]+", str(text).lower())
    if not words: return "English"
    cues = sum(1 for w in words if w in _HG_CUES)
    return "Hinglish" if cues >= 2 and cues / len(words) >= 0.12 else "English"

# ---------------- narrow rules ----------------
# Do not use \b next to Devanagari: Python does not count vowel signs (ि, ी) or the
# virama as word characters, so \bन\b matched the न inside पिन. Use these instead.
_DEV_START = r"(?<![\u0900-\u097F\w])"
_DEV_END = r"(?![\u0900-\u097F\w])"
_SECRET = r"(?:otp|o\.t\.p|one[\s-]*time[\s-]*password|pin|mpin|upi\s*pin|atm\s*pin|password|passcode|cvv|verification\s*code|code|ओटीपी|वन टाइम पासवर्ड|पिन|पासवर्ड|सीवीवी|कोड|ओ टी पी)"
_REQ = (r"(?:(?<![a-z])(?:share|tell|give|send|forward|read\s*out|read\s*it|say|provide|repeat|bata|batao|bataiye|batayiye|bata\s*do|bata\s*dijiye|bata\s*de|bolo|bol\s*do|"
        r"bol\s*dijiye|bhej|bhejo|bhej\s*do|de\s*do|dijiye|sunao)(?![a-z])|बताइए|बताइये|बताएं|बताएँ|बता|बताना|बोल|बोलिए|भेज|भेजिए|दीजिए|दे दो|दे दीजिए|सुना|सुनाइए|पढ़कर|पढकर)")
_NEG = (r"(?:\bmat\b|\bnever\b|don'?t|do\s+not|\bnot\b|\bno\s+one\b|anyone|\bnahi\b|\bnahin\b|\bna\b|kisi\s+ko|kabhi|मत|नहीं|" + _DEV_START + "न" + _DEV_END + r"|कभी|किसी को|किसी के|"
        r"साझा न|share\s+mat|khud|yourself|खुद|सिर्फ|\bsirf\b|\bonly\b|beware|सावधान|savdhan|\bI\s*(?:'ll|will)\b|give\s+me\s+a\s+(?:minute|second|moment))")
_OTP_RE = re.compile(r"(" + _SECRET + r")[^.?!।\n]{0,60}?" + _REQ + "|" + _REQ + r"[^.?!।\n]{0,40}?" + _SECRET, re.IGNORECASE)
_NEG_RE = re.compile(_NEG, re.IGNORECASE)
_WARN_RE = re.compile(r"(?:ठगी|धोखा|fraud|scam|beware|सावधान|savdhan|agar\s+koi|अगर कोई|if\s+(?:someone|anyone)|समझिए|samjho|guarantee\s+nahi|गारंटी नहीं)", re.IGNORECASE)
_RETURN = re.compile(r"(?:return|profit|interest|income|earn|payout|guarantee|gain|ब्याज|मुनाफा|मुनाफ़ा|रिटर्न|लाभ|फायदा|कमा|आय|गारंटी|पक्का|निश्चित|देंगे|देते|मिलेगा|मिलेंगे|जुड़|बढ़|munafa|faayda|fayda|milega|milenge|denge|dete|kamai|byaj|pakka|wapas|double|दोगुना)", re.IGNORECASE)
_PCT_NUM = re.compile(r"(\d+(?:\.\d+)?)\s*%")
_MONTH = re.compile(r"(?:महीने|महीना|मासिक|माह|मंथली|month|monthly|mahine|mahina|maheene|har\s+mahine|p\.?m\.?\b)", re.IGNORECASE)
_SHORT = re.compile(r"(?:हफ्ते|हफ़्ते|सप्ताह|हर दिन|रोज|रोज़|daily|every\s+day|per\s+day|a\s+day|week|weekly|hafte|roz)", re.IGNORECASE)

def _clauses(t):
    return [c for c in re.split(r"[.?!।\n]+", t) if c.strip()]

# After normalize(), chandrabindu becomes anusvara, so दूँगा is stored as दूंगा.
_FIRST_PERSON_TELL = re.compile(
    r"(?:"
    r"\bbata\s*dung[ai]\b|\bbataungi\b|\bbataunga\b|"
    r"\b(?:main|mein)\b.{0,40}\bbata\s*dung[ai]\b|"
    r"बता\s*दूंग[ाी]|बता\s*दूँग[ाी]|"
    r"(?:मैं|मै).{0,40}बता\s*दूंग[ाी]|"
    r"\bi(?:'ll| will)\s+(?:tell|give)\b"
    r")",
    re.IGNORECASE,
)
_DELIVERY_PERSON = re.compile(
    r"(?:"
    r"delivery\s*(?:wala|wali|wale|boy|partner|agent|person|executive|rider|man|guy)|"
    r"\bcourier(?:\s*(?:wala|boy|person|agent))?\b|"
    r"डिलीवरी\s*(?:वाला|वाली|वाले|बॉय|ब्वॉय|पार्टनर|एजेंट|व्यक्ति)|"
    r"कूरियर(?:\s*(?:वाला|वाले|बॉय))?"
    r")",
    re.IGNORECASE,
)
_GIVE_TO_DELIVERY = re.compile(
    r"(?:"
    r"(?:share|tell|give|send|de|dena|do|dijiye).{0,40}(?:delivery|courier)|"
    r"(?:delivery|courier).{0,40}(?:ko|ke\s*saath|only|at (?:your )?door)|"
    r"(?:डिलीवरी|कूरियर).{0,30}(?:को|वाले को|वाला को)|"
    r"(?:ओटीपी|otp|कोड).{0,40}(?:डिलीवरी|कूरियर|delivery|courier)"
    r")",
    re.IGNORECASE,
)
_LISTENER_IMPERATIVE = re.compile(
    r"(?:"
    r"\b(?:share|tell|give|send|forward|provide|repeat|read\s*out)\b|"
    r"\b(?:batao|bataiye|batayiye|bata\s*do|bata\s*dijiye|bata\s*de|bata\s*dena|"
    r"bhejo|bhej\s*do|bhej\s*dijiye|de\s*do|dijiye|sunao)\b|"
    r"बताओ|बताइए|बताइये|बताएं|बताएँ|बता\s*दो|बता\s*दीजिए|बता\s*दें|बता\s*देना|"
    r"भेजो|भेज\s*दो|भेजिए|दीजिए|दे\s*दो|सुनाओ"
    r")",
    re.IGNORECASE,
)
_TO_CALLER = re.compile(
    r"(?:\b(?:me|us)\b|\bmujhe\b|\bhumein\b|\bhumko\b|मुझे|हमें|हमको)",
    re.IGNORECASE,
)

def _asks_the_caller(clause):
    """True when the reader is asked to send or tell the code to this caller / chat."""
    return bool(_TO_CALLER.search(clause))

def _gives_code_to_delivery(clause):
    """Handing the code to the delivery or courier person, not to the caller."""
    if _asks_the_caller(clause):
        return False
    if not _DELIVERY_PERSON.search(clause):
        return False
    return bool(_GIVE_TO_DELIVERY.search(clause) or _FIRST_PERSON_TELL.search(clause)
                or re.search(r"(?:maang|mang|मांग)", clause, re.IGNORECASE))

def _speaker_will_tell_code(clause):
    """The speaker says they will give the code themselves: bata dunga, बता दूँगा."""
    if _asks_the_caller(clause) or _LISTENER_IMPERATIVE.search(clause):
        return False
    return bool(_FIRST_PERSON_TELL.search(clause))

def rule_otp_request(text):
    t = normalize(text)
    for c in _clauses(t):
        if _OTP_RE.search(c) and not _NEG_RE.search(c):
            # A real ask to send the code to the caller still counts, even if a delivery is mentioned.
            if _asks_the_caller(c):
                return True
            if _speaker_will_tell_code(c) or _gives_code_to_delivery(c):
                continue
            return True
    return False

# Narrow safe-message override. These three families were model-score false alarms
# on validation / the fresh Hindi checking set. They must not hide a real request.
_OTP_WORD = re.compile(r"(?:otp|ओटीपी|one[\s-]*time)", re.IGNORECASE)
_ONLY_YOU_ENTER = re.compile(
    r"(?:सिर्फ आप|sirf aap|only you).{0,24}(?:डाल|enter|daal|type)|"
    r"(?:डालिए|enter).{0,24}(?:सिर्फ आप|only you)|"
    r"सिर्फ आप ही डाल",
    re.IGNORECASE,
)
_DONT_TELL = re.compile(
    r"(?:मत बता|" + _DEV_START + r"न बता|mat bata|do not (?:tell|share)|don't (?:tell|share)|"
    r"kisi (?:aur|ko).{0,12}mat)",
    re.IGNORECASE,
)
_PPF = re.compile(r"(?:पीपीएफ|\bppf\b|public provident)", re.IGNORECASE)
_YEARLY = re.compile(r"(?:सालाना|वार्षिक|saalana|yearly|annual|per\s*year|a year)", re.IGNORECASE)
_INTEREST = re.compile(r"(?:ब्याज|interest|byaj)", re.IGNORECASE)
_PITCH = re.compile(
    r"(?:महीने|monthly|har\s*mahine|गारंटी|निवेश कीजिए|पैसा भेज|भेजिए|जमा कीजिए|fee|फीस)",
    re.IGNORECASE,
)
_ATM = re.compile(r"(?:एटीएम|\batm\b)", re.IGNORECASE)
_OWN_PIN = re.compile(
    r"(?:खुद|khud|yourself).{0,24}(?:पिन|pin).{0,16}(?:बना|set|bana)|"
    r"(?:पिन|pin).{0,16}(?:बनाइए|banaiye|set your)",
    re.IGNORECASE,
)
_TELL_PIN = re.compile(r"(?:पिन|pin).{0,16}(?:बता|bata|share|भेज|bhej)", re.IGNORECASE)

def rule_safe_normal(text):
    """True for a narrow set of ordinary Hindi notices that the model scores as scams."""
    t = normalize(text)
    if rule_otp_request(text) or rule_monthly_return(text):
        return False
    if _asks_the_caller(t):
        return False
    # OTP safety warning: only you enter it, do not tell anyone else.
    if _OTP_WORD.search(t) and _DONT_TELL.search(t) and _ONLY_YOU_ENTER.search(t):
        return True
    # Yearly PPF / savings interest notice, not a monthly-return pitch.
    if _PPF.search(t) and _YEARLY.search(t) and _INTEREST.search(t) and not _PITCH.search(t):
        return True
    # Bank instruction to set your own ATM PIN. Asking someone to tell the PIN is not safe.
    if _ATM.search(t) and _OWN_PIN.search(t) and not _TELL_PIN.search(t):
        return True
    return False

def rule_monthly_return(text):
    t = normalize(text)
    if _WARN_RE.search(t) or not _RETURN.search(t): return False
    for c in _clauses(t):
        for m in _PCT_NUM.finditer(c):
            v = float(m.group(1)); win = c[max(0, m.start() - 40): m.end() + 40]
            if _SHORT.search(win) and v >= 1: return True
            if _MONTH.search(win) and v >= 3: return True
    return False

RULES = {"otp_request": rule_otp_request, "monthly_return": rule_monthly_return}
SAFE_OVERRIDES = {"safe_normal": rule_safe_normal}
