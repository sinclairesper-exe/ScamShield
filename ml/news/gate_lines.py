"""Extra training lines for the widened pre-filter. Not used in the fresh check."""
from __future__ import annotations


def load() -> list[dict]:
    rows = []
    for text, kind, lang in _INC:
        rows.append({"text": text, "label": 1, "scam_type": kind, "language": lang})
    for text, lang in _BG:
        rows.append({"text": text, "label": 0, "scam_type": "none", "language": lang})
    return rows


_INC = [
    ("हलवाई से चार सौ हड़प कर भाग गए", "other", "hi"),
    ("किराया theg liya aur chala gaya", "other", "hg"),
    ("usne fee ganwaye karke phone kaat diya", "other", "hg"),
    ("the agent vanishes with the booking sum", "other", "en"),
    ("telecom desk ne kaha SIM band ho jayega, yeh link kholo", "kyc_otp", "hg"),
    ("विभाग वाले ने सिम बंद करने की धमकी देकर लिंक भेजा", "kyc_otp", "hi"),
    ("bank wale ne OTP sunwaya aur raqam nikal li", "kyc_otp", "hg"),
    ("कर्मचारी ने ओटीपी सुनकर रकम निकाल ली", "kyc_otp", "hi"),
    ("माल डिपो की भर्ती, दस्तूर अलग खाते में मांगा", "job_task", "hi"),
    ("bharti ka packet aaya, shulk alag account mein", "job_task", "hg"),
    ("chat hack hua, har dost ko udhaar ka text chala gaya", "other", "hg"),
    ("चैट हैक होकर हर नाम को उधार का संदेश गया", "other", "hi"),
    ("morphed photo se dhamki di loan app ne", "other", "hg"),
    ("लोन ऐप ने तस्वीर बदलकर धमकाया", "other", "hi"),
    ("satta app ne jama rok li", "other", "hg"),
    ("सट्टे के ऐप ने जमा रोक ली", "other", "hi"),
    ("anydesk kholte hi balance gir gaya", "remote_app", "hg"),
    ("matrimony pe milne ka kiraya mang kar block kar diya", "other", "hg"),
    ("वर्चुअल अरेस्ट कहकर वर्दी वाले ने रकम मांगी", "digital_arrest", "hi"),
    ("virtual arrest karke video par rakh diya", "digital_arrest", "hg"),
    ("deepfake clip se baap se paise mangwaye", "other", "hg"),
    ("part time task ka message, pehle deposit", "job_task", "en"),
    ("mule account kholne ko kaha, 100 de diye", "other", "hg"),
    ("क्यूआर के ऊपर स्टिकर था, चाय के पैसे गलत गए", "other", "hi"),
    ("fleeced the tenant of the holding sum", "other", "en"),
    ("siphoned the wallet after the code", "kyc_otp", "en"),
    ("teerth yatra ke daan mein note de diye, parchi nahi mili", "other", "hg"),
    ("paani doob gaya aur 40 rupaye bhi", "other", "hg"),
    ("account se paise gayab ho gaye raat ko", "other", "hg"),
    ("usne wallet saaf kar diya ek minute mein", "other", "hg"),
    ("delivery wale ne 70 uda liye", "other", "hg"),
    ("nakli customer care ne code padhwa kar raqam nikal li", "kyc_otp", "hg"),
    ("shaadi ke card ki apk se paise kat gaye", "other", "hg"),
    ("SIM swap ke baad OTP uske paas chala gaya", "kyc_otp", "hg"),
    ("helpdesk wale ne code sun liya aur paise nikal liye", "kyc_otp", "hg"),
    ("dusre sim par code aa gaya kyunki purana number badal diya gaya", "kyc_otp", "hg"),
    ("taken-over chat asked every saved name for petrol money", "other", "en"),
    ("Rs 4000 vanished in a gold-loan fraud, she told the consumer forum the next week", "other", "en"),
    ("a gold-loan fraud victim counted nine thousand missing", "other", "en"),
    ("gold-loan fraud victim wrote that the pledged coins were gone", "other", "en"),
    ("चार हजार की गिरवी ठगी हुई, अगले हफ्ते उसने उपभोक्ता फोरम में अर्जी दी", "other", "hi"),
    ("सोने-कर्ज की ठगी में सिक्के गए, उपभोक्ता फोरम में उसने वही लिखा", "other", "hi"),
    ("दुकान ने बोला सिम बंद हो जाएगा, कागज खोल दो", "kyc_otp", "hi"),
]
_BG = [
    ("अध्ययन कहता है साल भर की ठगी का जोड़ बड़ा है", "hi"),
    ("survey finds the yearly fraud total is higher", "en"),
    ("सर्वेक्षण में ठगी के आंकड़े छपे, कोई नया मामला नहीं", "hi"),
    ("उपभोक्ता अदालत ने दुकानदार को मुआवजा देने को कहा", "hi"),
    ("consumer forum ordered a refund of the gadget price", "en"),
    ("कोर्ट ने स्क्रीन कॉल वाले मामले में सजा सुनाई", "hi"),
    ("the judge sentenced the caller in the old file", "en"),
    ("सोने का भाव शाम को नरम पड़ा", "hi"),
    ("gold rate on the bullion board was lower", "en"),
    ("1930 पर बात की और रकम वापस मिल गई", "hi"),
    ("he rang 1930 and the sum was returned", "en"),
    ("मिल ने छंटनी की, दो सौ लोग बाहर", "hi"),
    ("the mill laid off a whole shift", "en"),
    ("company ne naukri se nikal diya, yeh thagi nahi", "hg"),
    ("आधिकारिक भर्ती नोटिस वेबसाइट पर है, कोई शुल्क फोन पर नहीं", "hi"),
    ("satellites tracking a phone is not a payment demand", "en"),
    ("vendor ne security patch ka update bheja, koi shulk nahi", "hg"),
    ("TRAI ne OTP trace karne ka rule note mein likha", "en"),
    ("company ne SIM KYC ki deadline aage badha di", "en"),
]
