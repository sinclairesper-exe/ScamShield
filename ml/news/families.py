"""More hand-written lines, one per idea, across the scam families.

These stay out of the unseen check file. A word-overlap test rejects a build
if a training line copies a check line.
"""
from __future__ import annotations


def load() -> list[dict]:
    rows = []
    for text, kind, lang in _INCIDENTS:
        rows.append({"text": text, "label": 1, "scam_type": kind, "language": lang})
    for text, lang in _BACKGROUND:
        rows.append({"text": text, "label": 0, "scam_type": "none", "language": lang})
    return rows


# Varied victim lines. Not the check-set wording.
_INCIDENTS: list[tuple[str, str, str]] = [
    # 1 authority / fake police, virtual arrest
    ("वर्चुअल अरेस्ट बताकर इंस्पेक्टर ने 500 रुपये सेफ अकाउंट में मांगे", "digital_arrest", "hi"),
    ("फर्जी पुलिस ने वीडियो पर नाम साफ करने के 700 रुपये मांगे", "digital_arrest", "hi"),
    ("Virtual arrest karke inspector ne 450 rupaye safe account mein mange", "digital_arrest", "hg"),
    ("Nakli thanedar ne video par 300 rupaye bhejne ko kaha", "digital_arrest", "hg"),
    ("A fake inspector on a video call demanded Rs 550 to clear a parcel", "digital_arrest", "en"),
    ("Customs costume on a webcam, Rs 275 to 'release' a box", "digital_arrest", "en"),
    # 2 utility
    ("बिजली कार्यालय का नकली पर्ची, 160 रुपये लिंक पर नहीं तो मीटर सील", "bill_challan", "hi"),
    ("गैस एजेंसी के नाम का पर्ची, विलंब शुल्क 95 रुपये", "bill_challan", "hi"),
    ("Meter seal kar denge, bijli parchi pe 140 rupaye maange", "bill_challan", "hg"),
    ("Gas agency ke naam par late charge 110 rupaye", "bill_challan", "hg"),
    ("A forged power-office slip asked Rs 130 or the meter would be sealed", "bill_challan", "en"),
    # 3 family and friend
    ("बेटे का फोन हैक होकर पापा से 200 उधार मांगे गए", "other", "hi"),
    ("Beta ke phone se papa ko 180 udhaar ka message chala gaya", "other", "hg"),
    ("Mum got a voice note from 'her son' asking Rs 120 for a tow", "other", "en"),
    ("दोस्त की आईडी से उधार के 90 रुपये का नोट आया", "other", "hi"),
    # 4 UPI
    ("गलत क्यूआर पर चाय के 30 रुपये चले गए, नाम ही दूसरा था", "other", "hi"),
    ("Galat code pe chai ke 25 rupaye chale gaye", "other", "hg"),
    ("She scanned the sticker over the real code and Rs 45 left", "other", "en"),
    ("रिफंड के बहाने यूपीआई पिन मांगकर 210 निकाल लिए", "kyc_otp", "hi"),
    # 5 banking and card
    ("कार्ड के पीछे के तीन अंक फर्जी कॉल पर बताए, 640 रुपये गए", "credit_card", "hi"),
    ("Card ke peeche ke ank bata diye, 520 rupaye nikal gaye", "credit_card", "hg"),
    ("She told the caller the three digits on the card and lost Rs 480", "credit_card", "en"),
    ("नेट बैंकिंग का पासवर्ड सपोर्ट वाले को दिया, 330 रुपये साफ", "kyc_otp", "hi"),
    # 6 investment
    ("टिप्स ग्रुप ने रोज का मुनाफा दिखाया, 280 रुपये अटक गए", "investment", "hi"),
    ("Tips group ne roz ka munafa dikhaya, 260 rupaye atak gaye", "investment", "hg"),
    ("A daily-profit circle kept her Rs 240 and closed the chat", "investment", "en"),
    ("आईपीओ अलॉट का झूठा स्लिप, 190 रुपये एप्लिकेशन के", "investment", "hi"),
    # 7 crypto
    ("कॉइन ऐप में डबल होने का वादा, 410 रुपये निकासी नहीं हुई", "investment", "hi"),
    ("Coin app ne double ka wada kiya, 390 rupaye nahi nikle", "investment", "hg"),
    ("The coin wallet promised a double and froze Rs 360", "investment", "en"),
    # 8 ponzi / MLM
    ("दो लोगों को जोड़ने की शर्त पर 220 रुपये ऊपर भेजवाए", "investment", "hi"),
    ("Do log jodo, 170 rupaye upar bhejwa liye, plan band", "investment", "hg"),
    ("The upline plan took Rs 210 after she added two names", "investment", "en"),
    # 9 jobs — ecommerce, railway, Hindi and Hinglish
    ("अमेजन पैकिंग की जॉइनिंग से पहले 270 रुपये यूनिफॉर्म के मांगे", "job_task", "hi"),
    ("फ्लिपकार्ट डिलीवरी बॉय की सीट, प्रशिक्षण शुल्क 320 रुपये", "job_task", "hi"),
    ("Amazon packing join karne se pehle uniform ke 230 rupaye mange", "job_task", "hg"),
    ("Flipkart delivery seat, training shulk 290 rupaye", "job_task", "hg"),
    ("A warehouse joining text asked Rs 310 for the vest before day one", "job_task", "en"),
    ("मालगाड़ी विभाग की भर्ती, फॉर्म शुल्क 260 रुपये गूगल पे", "job_task", "hi"),
    ("स्टेशन पर मुलाज़िम की सीट, दस्तावेज के 340 रुपये मांगे", "job_task", "hi"),
    ("Maalgadi vibhag ki bharti, form shulk 240 rupaye", "job_task", "hg"),
    ("Station par mulazim ki seat, documents ke 280 rupaye", "job_task", "hg"),
    ("A goods-shed vacancy asked Rs 265 as a document charge", "job_task", "en"),
    # 10 loans and morphed photo
    ("लोन ऐप ने किस्त चूकते ही गंदी फोटो बनाकर धमकी दी", "other", "hi"),
    ("कर्ज ऐप ने रिश्तेदारों को बदली हुई तस्वीर भेज दी", "other", "hi"),
    ("Loan app ne kist chookte hi gandi photo bana kar dhamki di", "other", "hg"),
    ("Karj app ne rishtedaron ko badli hui tasveer bhej di", "other", "hg"),
    ("The lending app morphed her photo and mailed it to her office", "other", "en"),
    ("After a missed Rs 50 instalment the app texted her boss a fake picture", "other", "en"),
    # 11 shopping / OLX army in Hindi
    ("ओएलएक्स पर फौजी जैकेट वाला खरीदार advances के 180 रुपये ले गया", "ecommerce", "hi"),
    ("फौज का जैकेट दिखाकर स्कूटर का बयाना 220 रुपये रख लिया", "ecommerce", "hi"),
    ("OLX pe fauji jacket wala advance ke 160 rupaye le gaya", "ecommerce", "hg"),
    ("Fauj ka jacket dikha kar scooter ka bayana 190 rupaye rakh liya", "ecommerce", "hg"),
    ("The buyer flashed a service jacket and kept Rs 175 of the scooter deposit", "ecommerce", "en"),
    # 12 sms / whatsapp hacked
    ("व्हाट्सऐप हैक होकर सारे दोस्तों से 70 रुपये उधार का मैसेज गया", "other", "hi"),
    ("चैट हैक हुई, कॉन्टैक्ट्स को 'अभी 60 भेजो' लिखा गया", "other", "hi"),
    ("WhatsApp hack ho kar doston se 55 rupaye udhaar ka message gaya", "other", "hg"),
    ("Chat hack hui, contacts ko abhi 65 bhejo likh gaya", "other", "hg"),
    ("After the chat was taken over, every contact got 'send 75 now'", "other", "en"),
    # 13 email / business
    ("कंपनी मेल से बॉस बनकर वेंडर को 800 रुपये तुरंत भेजने को कहा", "other", "hi"),
    ("Boss ban kar vendor ko 750 rupaye turant bhejne ko kaha", "other", "hg"),
    ("A lookalike mailbox told the clerk to wire Rs 820 to a new vendor", "other", "en"),
    # 14 tech support
    ("रिमोट मदद के नाम पर बैलेंस 560 रुपये गिरता देखा", "remote_app", "hi"),
    ("Remote madad ke naam par balance 540 girta dekh liya", "remote_app", "hg"),
    ("The support man opened a remote tool and Rs 510 left the account", "remote_app", "en"),
    # 15 romance / matrimony
    ("शादी वाली साइट पर मिलने का बस किराया 130 रुपये मांगकर ब्लॉक", "other", "hi"),
    ("मैट्रिमोनी चैट में मुलाकात का ऑटो भाड़ा 90 रुपये एडवांस", "other", "hi"),
    ("Shaadi site pe milne ka bus kiraya 120 rupaye mang kar block", "other", "hg"),
    ("Matrimony chat mein auto bhada 85 rupaye advance", "other", "hg"),
    ("The matrimony chat asked Rs 110 as auto fare, then blocked her", "other", "en"),
    # 16 lottery, different from the earlier KBC lines
    ("इनाम की चिट्ठी का टैक्स 145 रुपये डाकघर के नाम पर मांगा", "other", "hi"),
    ("Inaam ki chitthi ka tax 125 rupaye dakghar ke naam par", "other", "hg"),
    ("A prize slip asked Rs 155 as post-office tax", "other", "en"),
    # 17 deepfake / AI, different wording from the check boss-voice lines
    ("वीडियो में चेहरा बदलकर बेटे ने पापा से 430 रुपये मंगवाए", "other", "hi"),
    ("Video mein chehra badal kar bete ne 410 rupaye mangwaye", "other", "hg"),
    ("A swapped-face clip of her brother asked their father for Rs 470", "other", "en"),
    # 18 telecom regulator style, different from the check wording
    ("ट्राई के नाम का संदेश: सिम निष्क्रिय होगा, यह फॉर्म भरें", "kyc_otp", "hi"),
    ("नंबर बंद करने वाले विभाग ने लिंक भेजा, 40 रुपये कट गए", "kyc_otp", "hi"),
    ("TRAI ke naam ka sandesh: SIM nishkriya hoga, form bharo", "kyc_otp", "hg"),
    ("Number band karne wale vibhag ne link bheja, 35 rupaye kat gaye", "kyc_otp", "hg"),
    ("A message signed as the telecom authority said fill a form or the SIM sleeps", "kyc_otp", "en"),
    # 19 rental, different from token/occupied/taala
    ("किराये का मकान दिखाकर बयाना 2100 रुपये रख लिए, चाबी नकली निकली", "other", "hi"),
    ("फ्लैट का ब्रोकर एडवांस 1600 लेकर गायब, पता गलत था", "other", "hi"),
    ("Kiraye ka makaan dikha kar bayana 1900 rakh liya, chaabi nakli nikli", "other", "hg"),
    ("Flat ka broker advance 1400 lekar gayab, pata galat tha", "other", "hg"),
    ("The rental broker kept Rs 1700 and the key did not fit the lock", "other", "en"),
    ("Holiday cottage listing took Rs 900 and the address was a shop", "other", "en"),
    # 20 charity / education / health
    ("अस्पताल के बिल के नाम पर एजेंट ने 380 रुपये निजी यूपीआई मांगे", "other", "hi"),
    ("स्कूल एडमिशन की सीट, डोनेशन 500 रुपये नकद मांगे", "other", "hi"),
    ("Hospital bill ke naam par agent ne 360 rupaye private UPI mange", "other", "hg"),
    ("School seat ke liye donation 480 rupaye cash mange", "other", "hg"),
    ("An agent asked Rs 340 on a private handle for a hospital slip", "other", "en"),
    # 21 gaming / betting
    ("सट्टा ऐप में 270 रुपये जमा कराकर निकासी रोक दी", "other", "hi"),
    ("लूडो ऐप ने जीत के 150 रुपये नहीं दिए, और जमा मांगा", "other", "hi"),
    ("Satta app mein 250 jama kara kar nikasi rok di", "other", "hg"),
    ("Ludo app ne jeet ke 130 rupaye nahi diye", "other", "hg"),
    ("A betting app froze a Rs 220 cash-out and asked for another deposit", "other", "en"),
    # 22 identity
    ("आधार की फोटोकॉपी लेकर सिम उसके नाम पर निकाल दी, 60 रुपये भी गए", "other", "hi"),
    ("Aadhaar copy le kar SIM uske naam par nikal di, 50 rupaye bhi gaye", "other", "hg"),
    ("They copied his id card, issued a SIM, and Rs 40 went with it", "other", "en"),
    ("दूरसंचार ने नंबर रोकने की धमकी दी, फॉर्म पर 25 रुपये कट गए", "kyc_otp", "hi"),
    ("दूरसंचार काउंटर ने फोन किया, नंबर रुकने वाला है", "kyc_otp", "hi"),
    ("सुबह नंबर बंद करने की बात काउंटर से आई", "kyc_otp", "hi"),
    ("यात्रियों से चंदा लिया, कागज नहीं दिया", "other", "hi"),
    ("Yatriyon se chanda liya, kagaz nahi diya", "other", "hg"),
    ("स्क्रीन खुलते ही खाते से रकम घट गई", "remote_app", "hi"),
    ("मंदिर के दान पेटे में नोट डाले, पर्ची नहीं बनी", "other", "hi"),
    ("Mandir ke daan mein note daale, parchi nahi bani", "other", "hg"),
]

_BACKGROUND: list[tuple[str, str]] = [
    ("Gold price per ten grams eased in the city bullion market", "en"),
    ("सोने का भाव दस ग्राम पर आज नरम पड़ा", "hi"),
    ("Sone ka bhav das gram par aaj naram pada", "hg"),
    ("Bullion traders wrote the evening gold rate on the board", "en"),
    ("शहर के सर्राफा बाजार में सोना सस्ता हुआ", "hi"),
    ("Sensex ne badi chhalang lagayi, bank shares tez rahe", "hg"),
    ("शेयर सूचकांक में बड़ी छलांग, बैंक शेयर ऊपर", "hi"),
    ("The share index jumped as bank shares led the session", "en"),
    ("Steel maker posted a higher quarterly profit than analysts guessed", "en"),
    ("स्टील कंपनी का मुनाफा विश्लेषकों के अनुमान से ज्यादा", "hi"),
    ("Steel company ka munafa andaz se zyada nikla", "hg"),
    ("Police ne thagi ka paisa peedit mahila ko wapas kar diya", "hg"),
    ("पुलिस ने ठगी की रकम पीड़ित महिला को वापस कर दी", "hi"),
    ("Police gave the cheated sum back to the woman after the freeze", "en"),
    ("थाने में रुपये लौटाए गए, मामला पहले ही बंद था", "hi"),
    ("Cyber compound se logon ko nikal kar desh laaya, agents giraftar", "hg"),
    ("साइबर कंपाउंड से लोगों को निकालकर देश लाया, एजेंट गिरफ्तार", "hi"),
    ("Workers were brought home from a scam compound abroad and the agents were arrested", "en"),
    ("विदेशी ठिकाने से भारतीय नागरिक वापस, भर्ती एजेंट हिरासत में", "hi"),
    ("संसद की समिति ने डिजिटल लेंडिंग के मसौदे पर बात की", "hi"),
    ("Sansad ki committee ne digital lending ke mausaude par baat ki", "hg"),
    ("A parliamentary panel discussed a draft on digital lending, no one was asked to pay", "en"),
    ("TRAI ne spam call ke niyam badal kar note jari kiya", "hg"),
    ("ट्राई ने स्पैम कॉल के नियम बदलकर नोट जारी किया", "hi"),
    ("The telecom regulator issued a note changing spam-call rules", "en"),
    ("Regulator ne junk SMS par naya danda likha, koi victim nahi", "hg"),
    ("नियामक ने कचरा एसएमएस पर नया दंड लिखा, कोई शिकार नहीं", "hi"),
    ("Company results day: the paint maker beat its own guidance", "en"),
    ("पेंट कंपनी के नतीजे अनुमान से बेहतर रहे", "hi"),
    ("Paint company ke nateeje andaz se behtar rahe", "hg"),
    ("Enforcement wing attaches crore-level accounts of a jailed trading circle", "en"),
    ("Agency attaches operator funds from an illegal trading desk, case is in court", "en"),
    ("Sona aaj mandi mein neeche aaya, koi thagi nahi", "hg"),
    ("Subah sona sasta dikha, board par bhav likha tha", "hg"),
    ("Index ne halki tezi dikhai, chip walon ki kharid", "hg"),
    ("Nakad chowki par wapas hua, koi naya mamla nahi", "hg"),
    ("Dak vibhag ne spam niyam ka note nikala", "hg"),
    ("Mail office published a junk-note code, nobody paid", "en"),
    ("Sona ka karobar subah thanda raha, board par bhav tha", "hg"),
    ("Karobar mein sona neeche gaya, koi payment nahi", "hg"),
    ("Nakad lautaya gaya, koi naya case nahi khula", "hg"),
    ("Lautaya hua nakad register mein likha gaya", "hg"),
]
