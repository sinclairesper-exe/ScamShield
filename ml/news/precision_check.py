"""Market, court, rescue, and notice lines mixed with incidents. Not training text."""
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


# bucket is the background category, or "incident".
_LINES = [
    ("shareholders lost Rs 3 lakh crore as the market cap slid", 0, "en", "market"),
    ("Nifty slipped and crore doobe for the big holders", 0, "hg", "market"),
    ("शेयर बाजार गिरा, निवेशकों के करोड़ डूबे", 0, "hi", "market"),
    ("indices fell, investors lost money, no new trick", 0, "en", "market"),
    ("उपभोक्ता अदालत ने ठगी का मुआवजा लिख दिया", 0, "hi", "court"),
    ("Supreme Court made remarks on digital arrest files", 0, "en", "court"),
    ("survey of fraud losses put the ten-year total higher", 0, "en", "study"),
    ("सर्वे में ठगी का वार्षिक जोड़ छपा, नया मामला नहीं", 0, "hi", "study"),
    ("call centre gang giraftar in a fraud raid", 0, "hg", "arrest"),
    ("गिरोह गिरफ्तार, कॉल सेंटर की ठगी का पुराना केस", 0, "hi", "arrest"),
    ("fraud victims ko jamaya paise lautaye gaye", 0, "hg", "returned"),
    ("ठगी के शिकार लोगों को रकम वापस दिलाई गई", 0, "hi", "returned"),
    ("scam compound se log bachaye, videsh ka shed", 0, "hg", "rescue"),
    ("cyber shed abroad, officers rescued the group, no new demand", 0, "en", "rescue"),
    ("vendor safety patch for the remote app after scam reports, no fee", 0, "en", "notice"),
    ("regulator ne OTP trace ka proposal file mein rakha, bill nahi", 0, "hg", "notice"),
    ("telecom firm rolled out a SIM-swap alert feature, nobody paid", 0, "en", "notice"),
    ("banks told to lengthen the fraud helpline, no sum named", 0, "en", "notice"),
    ("awareness study of fraud calls, no person named", 0, "en", "study"),
    ("victims were lured into a high-return chit, lost Rs 2 lakh, organiser fled", 1, "en", "incident"),
    ("chit fund ne lure karke Rs 900 liye, phir malik bhaag gaya", 1, "hg", "incident"),
    ("refund call pe screen share khula, paise kat gaye", 1, "hg", "incident"),
    ("income-tax refund mail was fake and asked her to send Rs 60", 1, "en", "incident"),
    ("Police alert: a SIM swap, and the man lost Rs 700", 1, "en", "incident"),
    ("पुलिस की चेतावनी, सिम स्वैप में आदमी के 700 रुपये गए", 1, "hi", "incident"),
    ("KBC lottery scam ne raat ko Rs 80 mang liye", 1, "hg", "incident"),
    ("sextortion clip ka darr dikha kar Rs 50 mangwaye", 1, "hg", "incident"),
    ("Fake shop-app job asked a registration fee of Rs 130", 1, "en", "incident"),
    ("नियामक की चेतावनी: फर्जी ऐप से हजारों लोग ठगे गए", 1, "hi", "incident"),
    ("uncle ki voice clone se bhatiji ko cheat kar Rs 400 liya", 1, "hg", "incident"),
    ("WhatsApp stock tip, double return bola, Rs 250 kat gaye", 1, "hg", "incident"),
    ("customs parcel fee scam, Rs 90 bhejne ko kaha", 1, "hg", "incident"),
    ("QR sticker on the tap, Rs 20 kat gaye", 1, "en", "incident"),
    ("survey task scam duped her of Rs 110", 1, "en", "incident"),
    ("The stall said the SIM will be blocked at dusk unless the sheet opens", 1, "en", "incident"),
    ("she lost Rs 300 to the fake desk and the refund never arrived", 1, "en", "incident"),
    ("video call par virtual arrest bola, 180 rupaye likhwaye", 1, "hg", "incident"),
    ("wedding card file was an apk and Rs 25 left", 1, "en", "incident"),
    ("nakli customer care ne OTP sun kar Rs 40 nikal liye", 1, "hg", "incident"),
    ("part time task ne deposit theg liya", 1, "hg", "incident"),
]
