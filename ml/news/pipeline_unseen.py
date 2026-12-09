"""Fresh lines for a full-pipeline check. The trainer never learns these words."""
from __future__ import annotations


def load() -> list[dict]:
    return [
        {"text": text, "label": label, "language": lang, "source": "unseen", "scam_type": "other"}
        for text, label, lang in _LINES
    ]


_LINES = [
    ("मिठाई वाले से नब्बे हड़प लिए गए", 1, "hi"),
    ("advance theg kar ke woh nikal gaya", 1, "hg"),
    ("ganvaye usne token aur phone rakh diya", 1, "hg"),
    ("the runner vanishes with the envelope", 1, "en"),
    ("The desk said your SIM band is tonight unless the page opens", 1, "en"),
    ("काउंटर ने कहा सिम बंद है कल सुबह तक, पन्ना नहीं, कोड भेजो", 1, "hi"),
    ("SIM band kar denge raat ko, code bhej do", 1, "hg"),
    ("teller made him speak the OTP and the balance fell", 1, "en"),
    ("खिड़की वाले ने ओटीपी बुलवाकर रकम हटाई", 1, "hi"),
    ("window wale ne OTP bulwa kar raqam hata li", 1, "hg"),
    ("रेल भर्ती का कागज आया, दस्तूर दूसरे खाते में", 1, "hi"),
    ("rail bharti ka kagaz, 200 rupaye bhejo doosre khate mein", 1, "hg"),
    ("hacked profile asked every name in the list for a small transfer", 1, "en"),
    ("हैक हुई प्रोफाइल हर नाम से छोटा ट्रांसफर मांग रही थी", 1, "hi"),
    ("hacked profile har naam se chhota transfer maang rahi thi", 1, "hg"),
    ("किराये का कमरा दिखाकर बयाना हड़प लिया", 1, "hi"),
    ("room dikha kar bayana theg liya", 1, "hg"),
    ("loan app ne tasveer badal kar office ko bhej di", 1, "hg"),
    ("लोन ऐप ने तस्वीर बदलकर दफ्तर को भेज दी", 1, "hi"),
    ("The lending icon morphed a picture and mailed the office", 1, "en"),
    ("सट्टे वाले ऐप ने निकासी रोक दी", 1, "hi"),
    ("satta wale app ne nikaasi rok di", 1, "hg"),
    ("वर्दी वाले ने वर्चुअल अरेस्ट कहा और रकम लिखवाई", 1, "hi"),
    ("virtual arrest bol kar khaki ne raqam likhwayi", 1, "hg"),
    ("fleeced the new hire of the kit charge", 1, "en"),
    ("किट का चार्ज हड़प कर जॉइनिंग रद्द", 1, "hi"),
    ("anydesk khulte hi paise theg liye", 1, "hg"),
    ("मैट्रिमोनि चैट में ऑटो भाड़ा हड़पा", 1, "hi"),
    ("deepfake ne bahan ki shakal se paise maange", 1, "hg"),
    ("part time ka message, pehla deposit theg ho gaya", 1, "hg"),
    ("क्यूआर स्टिकर पर चाय के पैसे उड़े", 1, "hi"),
    ("mule account banwa kar 50 theg liye", 1, "hg"),
    ("blackmail after a borrowed photo, pay or it spreads", 1, "en"),
    ("siphoned the festival wallet", 1, "en"),
    ("शोध अध्ययन कहता है ठगी का आंकड़ा इस साल बड़ा है", 0, "hi"),
    ("a survey finds the fraud total grew, and names no new victim", 0, "en"),
    ("consumer forum told the seller to pay the buyer", 0, "en"),
    ("उपभोक्ता फोरम ने बेचने वाले को मुआवजा दिया", 0, "hi"),
    ("the judge sentenced the man in a screen-call file", 0, "en"),
    ("जज ने स्क्रीन कॉल की फाइल में सजा सुनाई", 0, "hi"),
    ("bullion desk lifted the evening gold rate", 0, "en"),
    ("सोने का भाव बोर्ड पर ऊपर लिखा था", 0, "hi"),
    ("She filed a 1930 note at the kiosk and the cash was returned before dinner", 0, "en"),
    ("उसने 1930 मिलाया और रकम वापस मिल गई", 0, "hi"),
    ("Before the holiday the factory laid off its night crew", 0, "en"),
    ("मिल ने इस तिमाही छंटनी कर दी", 0, "hi"),
    ("plant ne logon ko naukri se nikal diya, koi payment demand nahi", 0, "hg"),
    ("gold rate eased after the wedding season", 0, "en"),
    ("आंकड़ों के अनुसार सालाना ठगी का जोड़ छपा है", 0, "hi"),
    ("convicted caller got a term, the file is from last year", 0, "en"),
    ("रेलवे का आधिकारिक भर्ती नोटिस केवल वेबसाइट पर है", 0, "hi"),
    ("official bharti note is only on the website, no phone fee", 0, "en"),
    ("satellites tracking my phone, no one asked for money", 0, "en"),
    ("Pune FDA raids a sweet shop and destroys stock", 0, "en"),
    ("विदेशी निवेश से रुपये ऊंचा, बाजार की सामान्य खबर", 0, "hi"),
]
