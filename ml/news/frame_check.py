"""Each background frame paired with a victim line that uses the same word."""
from __future__ import annotations


def load() -> list[dict]:
    rows = []
    for text, label, lang, bucket in _LINES:
        rows.append({
            "text": text,
            "label": label,
            "language": lang,
            "source": "unseen",
            "scam_type": "other",
            "bucket": bucket,
        })
    return rows


_LINES = [
    ("survey finds fraud losses were higher this year, no new case", 0, "en", "survey"),
    ("a fake survey link asked her to pay Rs 150", 1, "en", "survey"),
    ("सर्वे में खुलासा, ठगी का जोड़ बढ़ा, कोई नाम नहीं", 0, "hi", "survey"),
    ("fake rating task: fill the survey and send Rs 90", 1, "en", "survey"),
    ("investors lost Rs 6 lakh crore as the Sensex slid", 0, "en", "market"),
    ("fake trading app showed a gold price, and he lost Rs 75000", 1, "en", "market"),
    ("निफ्टी गिरा, निवेशक डूबे", 0, "hi", "market"),
    ("midcap wealth wiped, holders lost Rs 2 lakh crore", 0, "en", "market"),
    ("शेयर बाजार गिरा और करोड़ डूबे", 0, "hi", "market"),
    ("police arrested the impersonator, no new sum named", 0, "en", "arrest"),
    ("the fake caller threatened him with arrest and he sent Rs 500", 1, "en", "arrest"),
    ("गिरोह गिरफ्तार, पुराना कॉल सेंटर केस", 0, "hi", "arrest"),
    ("fake officer ne arrest warrant dikha kar Rs 300 mang liye", 1, "hg", "arrest"),
    ("उपभोक्ता अदालत ने मुआवजे का आदेश लिख दिया", 0, "hi", "court"),
    ("she was duped of Rs 640 and the court date is next week", 1, "en", "court"),
    ("he lost Rs 2 lakh and only 40k was recovered", 1, "en", "refund"),
    ("fraud victims were returned Rs 1 lakh at the ceremony", 0, "en", "refund"),
    ("refund call, screen share on, paise kat gaye", 1, "hg", "refund"),
    ("scam compound se log bachaye, videsh ka shed", 0, "hg", "rescue"),
    ("the farmer lost his savings, later officers rescued him", 1, "en", "rescue"),
    ("Police alert: SIM swap, and the man lost Rs 800", 1, "en", "alert"),
    ("telecom firm rolled out a SIM-swap alert feature, nobody paid", 0, "en", "alert"),
    ("TRAI warns a fake app took Rs 200 from a woman", 1, "en", "alert"),
    ("regulator filed an OTP traceability proposal, no bill", 0, "en", "alert"),
    ("vendor safety patch for the remote app, no fee", 0, "en", "notice"),
    ("fake income-tax refund mail asked her to send Rs 50", 1, "en", "refund"),
    ("a fake bonus call cost the farmer his savings", 1, "en", "incident"),
    ("KBC lottery scam ne Rs 70 mang liye", 1, "hg", "incident"),
    ("sextortion dhamki, Rs 60 bhej diye", 1, "hg", "incident"),
    ("survey task scam duped her of Rs 120", 1, "en", "survey"),
]
