"""Warning-style incidents mixed with announcements. Not used in training."""
from __future__ import annotations


def load() -> list[dict]:
    return [
        {"text": text, "label": label, "language": lang, "source": "unseen", "scam_type": "other"}
        for text, label, lang in _LINES
    ]


_LINES = [
    ("Bank alert: a fake app scam duped dozens and the savings were lost", 1, "en"),
    ("Branch ne alert diya, nakli app scam se 18 logon ke Rs 900 gaye", 1, "hg"),
    ("बैंक की चेतावनी, नकली ऐप ठगी में 14 लोगों के पैसे गए", 1, "hi"),
    ("Police warning: fake bank staff cheated 9 people of Rs 2 lakh", 1, "en"),
    ("पुलिस चेतावनी, फर्जी बैंक कर्मी ने 7 लोगों के लाख ठगे", 1, "hi"),
    ("kotwali ne warning chapwayi, nakli babu ne char ghar se lakh theg liya", 1, "hg"),
    ("Regulator advisory: a fake trading desk sank investors' crores", 1, "en"),
    ("नियामक की सलाह के बाद नकली प्लेटफॉर्म से करोड़ डूबे", 1, "hi"),
    ("salah chhapne ke baad pata chala, nakli daftar se crore doobe", 1, "hg"),
    ("बैंक की चेतावनी, फर्जी कर्ज ऑफर में एक व्यक्ति के लाख गंवाए", 1, "hi"),
    ("bank warning, fake loan offer mein uske lakh ganwaye", 1, "hg"),
    ("The refund lure asked her to send Rs 220 before noon", 1, "en"),
    ("रिफंड का झांसा देकर 220 रुपये भेजवाए", 1, "hi"),
    ("refund ka jhansa, 180 rupaye bhej diye", 1, "hg"),
    ("मुआवजे का झांसा देकर और ठगे गए", 1, "hi"),
    ("compensation lure, he was duped of Rs 310", 1, "en"),
    ("paise gaye uske, bank ne baad mein alert diya", 1, "hg"),
    ("note gayab hue, phir branch ne warning chapwayi", 1, "hg"),
    ("The stall said the SIM will be blocked at dusk unless the sheet opens", 1, "en"),
    ("nakli customer care ne pin padh kar Rs 70 nikal liye", 1, "hg"),
    ("wedding slip file was an apk and Rs 45 left the wallet", 1, "en"),
    ("lost the money after the layoff to a placement desk", 1, "en"),
    ("survey task scam duped her of Rs 260", 1, "en"),
    ("she lost Rs 540 to the firm and the refund never arrived", 1, "en"),
    ("duped of Rs 410, he waited outside the court at dawn", 1, "en"),
    ("they swapped the SIM before dawn and read the pin", 1, "en"),
    ("हैक चैट हर चचेरे से 40 मांग रही थी", 1, "hi"),
    ("cashier read the OTP twice and the balance fell by Rs 90", 1, "en"),
    ("rail yard ki bharti parchi, 160 rupaye maang liye", 1, "hg"),
    ("the porter vanishes with the parcel cash", 1, "en"),
    ("halwai ne 55 hadap liye", 1, "hg"),
    ("screen share khulte hi note gayab ho gaye", 1, "hg"),
    ("वर्चुअल अरेस्ट कहकर रकम लिखवाई गई", 1, "hi"),
    ("part time deposit theg ho chuka tha", 1, "hg"),
    ("costs Rs 150 if you want the fake hall key back", 1, "en"),
    ("The remote-tool vendor posted a warning that trick calls are up, and asked for no payment", 0, "en"),
    ("Banks were told to open a fraud-complaint helpline, and no sum was named", 0, "en"),
    ("RBI left an OTP-tracing proposal in a folder and billed nobody", 0, "en"),
    ("Police returned the fraud sum and closed the old slip", 0, "en"),
    ("The bench entered a verdict on the fraud file and shut it", 0, "en"),
    ("A khulasa sheet printed the yearly fraud total and named no person", 0, "en"),
    ("एक अध्ययन पत्र कहता है ठगी का वार्षिक जोड़ बढ़ा", 0, "hi"),
    ("telecom company ne SIM swap ka alert jod diya, koi shulk nahi", 0, "hg"),
    ("company notice stretched the KYC deadline and asked for no payment", 0, "en"),
    ("Officers rescued 11 from a scam shed and asked for nothing", 0, "en"),
    ("14 लोग ठगी वाले शेड से बचाए गए, कोई शुल्क नहीं", 0, "hi"),
    ("पीठ ने ठगी की पुरानी फाइल पर फैसला दर्ज किया", 0, "hi"),
    ("दोपहर की पट्टी पर सोने का भाव नरम दिखा", 0, "hi"),
    ("the lane board wrote a lower gold rate after lunch", 0, "en"),
    ("statistics page says the yearly fraud sum is higher and cites nobody", 0, "en"),
    ("नियामक ने ओटीपी पहचान का नियम चिपकाया, किसी से पैसे नहीं", 0, "hi"),
    ("थाने ने ठगी का जब्त नोट वापस मिल गया लिख दिया", 0, "hi"),
    ("consumer forum ne मुआवजे ki fraud parchi chap di, naya mamla nahi", 0, "hg"),
    ("software vendor warning about remote-tool scams, nobody was billed", 0, "en"),
]
