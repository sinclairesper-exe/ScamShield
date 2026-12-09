"""A fresh full-pipeline check. None of these sentences are training lines."""
from __future__ import annotations


def load() -> list[dict]:
    return [
        {"text": text, "label": label, "language": lang, "source": "unseen", "scam_type": "other"}
        for text, label, lang in _LINES
    ]


_LINES = [
    ("nala doob gaya aur uske 90 bhi saath", 1, "hg"),
    ("subah wallet gayab tha", 1, "hg"),
    ("poora balance saaf kar diya usne", 1, "hg"),
    ("uda liye conductor ne 40", 1, "hg"),
    ("helpdesk bola main care team hoon, code padho", 1, "hg"),
    ("nakli customer care ne pin sun li", 1, "hg"),
    ("wedding invite file was an apk and Rs 40 left", 1, "en"),
    ("शादी का कार्ड apk था, खोलते ही पैसे कटे", 1, "hi"),
    ("they swapped the SIM overnight and read the code", 1, "en"),
    ("रात को सिम स्वैप हुआ, सुबह कोड उनके पास था", 1, "hi"),
    ("SIM swap hua raat ko, code unke paas pahunch gaya", 1, "hg"),
    ("The booth said your SIM band starts at dusk unless you open the sheet", 1, "en"),
    ("खिड़की ने कहा सिम बंद शाम को, शीट खोलो", 1, "hi"),
    ("clerk made the man repeat the OTP, then the balance dropped", 1, "en"),
    ("काउंटर क्लर्क ने ओटीपी दोहराया, बैलेंस गिर गया", 1, "hi"),
    ("clerk ne OTP dohraya, balance gir gaya", 1, "hg"),
    ("रेल डिपो भर्ती का पर्ची, 180 रुपये दूसरे खाते में भेजो", 1, "hi"),
    ("rail depot bharti ki parchi, 180 rupaye bhejo", 1, "hg"),
    ("taken-over chat asked each saved name for Rs 25", 1, "en"),
    ("हैक चैट हर सेव नाम से 25 रुपये मांग रही थी", 1, "hi"),
    ("hacked chat har saved naam se 25 maang rahi thi", 1, "hg"),
    ("lost money after the layoff to a fake placement desk", 1, "en"),
    ("छंटनी के बाद नकली प्लेसमेंट ने 500 हड़प लिए", 1, "hi"),
    ("survey task ne use Rs 220 ka duped bana diya", 1, "hg"),
    ("gold-loan fraud victim later sat in a consumer forum", 1, "en"),
    ("सोने के कर्ज की ठगी के बाद वह उपभोक्ता फोरम पहुंची", 1, "hi"),
    ("halwai se 60 hadap liye gaye", 1, "hg"),
    ("किराया theg karke woh chhup gaya", 1, "hg"),
    ("the porter vanishes with the parcel cash", 1, "en"),
    ("वर्चुअल अरेस्ट बोलकर रकम लिखवाई गई", 1, "hi"),
    ("loan app ne photo morphed karke boss ko bheji", 1, "hg"),
    ("सट्टे की निकासी रोक दी ऐप ने", 1, "hi"),
    ("anydesk on hote hi paise gayab", 1, "hg"),
    ("part time deposit theg ho chuka hai", 1, "hg"),
    ("एक अध्ययन रिपोर्ट कहती है ठगी का वार्षिक जोड़ बढ़ा", 0, "hi"),
    ("statistics in the yearly note put the fraud total higher, no new case", 0, "en"),
    ("उपभोक्ता फोरम ने मुआवजे का आदेश दुकान को दिया", 0, "hi"),
    ("the consumer forum published a compensation order", 0, "en"),
    ("जज ने पुरानी फाइल में सजा सुनाई", 0, "hi"),
    ("the bench sentenced him in a file from two winters ago", 0, "en"),
    ("आज सर्राफे में पीला धातु सस्ता दिखा", 0, "hi"),
    ("jewellers wrote a lower quote for ten grams this afternoon", 0, "en"),
    ("उसने दोपहर को 1930 लगाया और शाम तक रकम वापस मिल गई", 0, "hi"),
    ("Noon on 1930, and the cash was returned before the shops shut", 0, "en"),
    ("तय्योहार से पहले फैक्ट्री ने छंटनी कर दी", 0, "hi"),
    ("The plant laid off the night crew before the fair", 0, "en"),
    ("the vendor mailed a patch and told people to update, no fee", 0, "en"),
    ("वेंडर ने पैच का अपडेट भेजा, कोई शुल्क नहीं", 0, "hi"),
    ("the regulator published an OTP-tracing rule and charged nobody", 0, "en"),
    ("नियामक ने ओटीपी ट्रेस का नियम छापा, किसी से पैसे नहीं", 0, "hi"),
    ("the company notice pushed the SIM KYC deadline out", 0, "en"),
    ("कंपनी ने सिम केवाईसी की समय सीमा आगे बढ़ा दी", 0, "hi"),
    ("SIM KYC deadline extended, company notice, no payment", 0, "en"),
    ("official bharti sheet is only on the site", 0, "en"),
    ("satellites on my handset, nobody asked for a rupee", 0, "en"),
]
