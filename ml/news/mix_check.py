"""Market, crop and missing-person lines mixed with real incidents. Not training text."""
from __future__ import annotations


def load() -> list[dict]:
    return [
        {"text": text, "label": label, "language": lang, "source": "unseen", "scam_type": "other"}
        for text, label, lang in _LINES
    ]


_LINES = [
    ("Fake shopping-site job asked for a registration fee of Rs 150", 1, "en"),
    ("दुकान ऐप की फर्जी नौकरी, रजिस्ट्रेशन शुल्क 120 रुपये दूसरे खाते में", 1, "hi"),
    ("shopping app ki bharti, registration fee 110 rupaye", 1, "hg"),
    ("नियामक की चेतावनी: फर्जी बटन से हजारों लोग ठगे गए", 1, "hi"),
    ("Regulator warning: a fake button cheated thousands of people", 1, "en"),
    ("mama ki voice clone se bahan ko cheat kar Rs 600 nikal liye", 1, "hg"),
    ("भाई की नकली आवाज से बहन के 600 रुपये निकलवाए", 1, "hi"),
    ("cloned voice of her uncle duped her of Rs 500", 1, "en"),
    ("Bank alert: a fake app scam, and dozens lost their savings", 1, "en"),
    ("बैंक की चेतावनी, नकली ऐप से दर्जनों के पैसे गए", 1, "hi"),
    ("The refund lure asked her to send Rs 180", 1, "en"),
    ("रिफंड का झांसा देकर 160 रुपये भेजवाए", 1, "hi"),
    ("compensation lure, he was duped of Rs 240", 1, "en"),
    ("The stall said the SIM will be blocked at dusk unless the sheet opens", 1, "en"),
    ("nakli customer care ne pin padh kar Rs 60 nikal liye", 1, "hg"),
    ("wedding slip file was an apk and Rs 35 left", 1, "en"),
    ("lost the money after the layoff to a fake placement desk", 1, "en"),
    ("survey task scam duped her of Rs 210", 1, "en"),
    ("she lost Rs 430 to the fake counter and the refund never arrived", 1, "en"),
    ("cashier read the OTP twice and the balance fell by Rs 80", 1, "en"),
    ("वर्चुअल अरेस्ट कहकर रकम लिखवाई गई", 1, "hi"),
    ("part time deposit theg ho chuka tha", 1, "hg"),
    ("the porter vanishes with the parcel cash", 1, "en"),
    ("हैक चैट हर चचेरे से 30 मांग रही थी", 1, "hi"),
    ("they swapped the SIM before dawn and read the pin", 1, "en"),
    ("Woman duped of Rs 90 by a caller on the bus", 1, "en"),
    ("KBC lottery scam call asked her to send Rs 70 before the cheque", 1, "en"),
    ("shareholders lost Rs 4 lakh crore as the Sensex slid", 0, "en"),
    ("Sensex ne mod liya, bade niveshakon ke crore doob gaye", 0, "hg"),
    ("सूचकांक गिरा और करोड़ रुपये डूबे", 0, "hi"),
    ("The flood sank the standing crop and farmers lost the season", 0, "en"),
    ("बाढ़ में खेत की फसल डूब गई", 0, "hi"),
    ("cyclone ne khet dooba diya, fasal gayi", 0, "hg"),
    ("A missing youth since morning, the family is still searching", 0, "en"),
    ("युवक दोपहर से गायब है, घर वाले घूम रहे हैं", 0, "hi"),
    ("ladka shaam se gayab hai, maa dhoondh rahi hai", 0, "hg"),
    ("Lok Adalat returned the old bill and closed the slip", 0, "en"),
    ("लोक अदालत ने पुराना बिल लौटा दिया", 0, "hi"),
    ("The bench published a compensation order and named no new trick", 0, "en"),
    ("एक अध्ययन पत्र कहता है ठगी का वार्षिक जोड़ बढ़ा", 0, "hi"),
    ("Officers rescued 9 from a shed and asked for nothing", 0, "en"),
    ("The remote-tool vendor posted a warning and asked for no payment", 0, "en"),
    ("RBI left an OTP-tracing proposal in a folder and billed nobody", 0, "en"),
    ("telecom firm rolled out a SIM-swap alert and charged no fee", 0, "en"),
    ("Police returned the fraud sum and shut the old file", 0, "en"),
    ("दोपहर की पट्टी पर सोने का भाव नरम दिखा", 0, "hi"),
    ("the lane board wrote a lower gold rate after lunch", 0, "en"),
    ("कोर्ट ने पुरानी फाइल पर सजा सुनाई", 0, "hi"),
]
