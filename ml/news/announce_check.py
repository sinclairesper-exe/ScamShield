"""A fresh full-pipeline check. None of these sentences are training lines."""
from __future__ import annotations


def load() -> list[dict]:
    return [
        {"text": text, "label": label, "language": lang, "source": "unseen", "scam_type": "other"}
        for text, label, lang in _LINES
    ]


_LINES = [
    ("talab ke kinare note doob gaye, 55 saath", 1, "hg"),
    ("pocket se teen note gayab the", 1, "hg"),
    ("usne poora wallet saaf kar diya", 1, "hg"),
    ("conductor ne 35 uda liye", 1, "hg"),
    ("nakli customer care ne pin padh li", 1, "hg"),
    ("shaadi ke nimantran wali file apk nikli, 30 kate", 1, "hi"),
    ("wedding slip file was an apk and Rs 30 left the wallet", 1, "en"),
    ("they swapped the SIM before dawn and read the pin", 1, "en"),
    ("subah se pehle SIM swap hua, pin unke haath lag gaya", 1, "hg"),
    ("रात भर सिम स्वैप रहा, पिन उनके पास पहुंची", 1, "hi"),
    ("The stall said the SIM will be blocked at dusk unless the sheet opens", 1, "en"),
    ("दुकान ने कहा सिम बंद शाम को, पन्ना खोलो", 1, "hi"),
    ("cashier read the OTP twice and the balance fell by 90", 1, "en"),
    ("खजांची ने ओटीपी दो बार सुनवाया, 90 रुपये भेजने पड़े", 1, "hi"),
    ("rail yard ki bharti parchi, 160 rupaye maang liye", 1, "hg"),
    ("lost the money after the layoff to a placement desk", 1, "en"),
    ("placement wale ne chhutti ke baad 700 hadap liye", 1, "hg"),
    ("rating wala kaam ne use 180 ka duped bana diya", 1, "hg"),
    ("she lost Rs 730 to the firm's fake window and the refund never arrived", 1, "en"),
    ("duped of Rs 610, he waited outside the court at dawn", 1, "en"),
    ("कंपनी के काउंटर ने 880 रुपये हड़प लिए, रिफंड की चिट्ठी अभी पड़ी है", 1, "hi"),
    ("वह ठगी का शिकार बना, 400 रुपये हड़प लिए, अदालत की सीढ़ी पर बैठा", 1, "hi"),
    ("customer care bolkar code sun liya aur 120 nikal liye", 1, "hg"),
    ("taken-over chat ne har cousin se 20 rupaye maang liye", 1, "hg"),
    ("hacked chat asked each cousin for Rs 40", 1, "en"),
    ("हैक चैट हर चचेरे से 40 मांग रही थी", 1, "hi"),
    ("loan app ne photo morphed karke mama ko bheji", 1, "hg"),
    ("screen share khulte hi note gayab ho gaye", 1, "hg"),
    ("virtual arrest bolkar raqam likhwayi gayi", 1, "hg"),
    ("वर्चुअल अरेस्ट कहकर रकम लिखवाई गई", 1, "hi"),
    ("satta app ne nikaasi rok di", 1, "hg"),
    ("part time deposit theg ho chuka tha", 1, "hg"),
    ("the porter vanishes with the parcel notes", 1, "en"),
    ("halwai ne 55 hadap liye", 1, "hg"),
    ("मैट्रिमोनि पर मिलने के 90 रुपये मांगे, फिर ब्लॉक", 1, "hi"),
    ("The vendor warns users that trick scams are climbing, and named no fee", 0, "en"),
    ("Banks were told to stretch the fraud-complaint helpline, and no sum was attached", 0, "en"),
    ("telecom company ne SIM swap ka alert jod diya, koi shulk nahi", 0, "hg"),
    ("RBI parked an OTP-tracing proposal in a folder and billed nobody", 0, "en"),
    ("A khulasa sheet printed the yearly fraud total and named no fresh case", 0, "en"),
    ("आंकड़ा पत्र में ठगी का वार्षिक जोड़ है, कोई नया चेहरा नहीं", 0, "hi"),
    ("एक अध्ययन पत्र कहता है ठगी का वार्षिक जोड़ बढ़ा", 0, "hi"),
    ("statistics page says the yearly fraud sum is higher and cites no person", 0, "en"),
    ("Police returned the fraud sum and closed the slip", 0, "en"),
    ("थाने ने ठगी का जब्त नोट वापस मिल गया लिख दिया", 0, "hi"),
    ("Officers rescued 14 from a scam shed and asked for nothing", 0, "en"),
    ("14 लोग ठगी वाले शेड से बचाए गए, कोई शुल्क नहीं", 0, "hi"),
    ("The bench entered a verdict on the fraud file and shut it", 0, "en"),
    ("पीठ ने ठगी की पुरानी फाइल पर फैसला दर्ज किया", 0, "hi"),
    ("दोपहर की पट्टी पर सोने का भाव नरम दिखा", 0, "hi"),
    ("the lane board wrote a lower gold rate after lunch", 0, "en"),
    ("company notice stretched the KYC deadline and asked for no payment", 0, "en"),
    ("नियामक ने ओटीपी पहचान का नियम चिपकाया, किसी से पैसे नहीं", 0, "hi"),
    ("telecom firms rolled out a SIM-swap alert and charged no fee", 0, "en"),
    ("banks told customers a new care helpline number, no payment asked", 0, "en"),
    ("consumer forum ne मुआवजे ki fraud parchi chap di, naya mamla nahi", 0, "hg"),
]
