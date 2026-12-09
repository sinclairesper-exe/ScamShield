"""Fresh headlines for a check the trainer never sees.

Wording here is not reused in the training lists. The trainer refuses to run
if any of these lines shares 0.6 of its words with a training headline.
"""
from __future__ import annotations


def load() -> list[dict]:
    rows = []
    for text, label, lang in _LINES:
        rows.append({
            "text": text,
            "label": label,
            "language": lang,
            "scam_type": "none" if label == 0 else "other",
            "source": "unseen",
        })
    return rows


# 54 incidents, 22 background lines. Own wording, not the review notes.
_LINES: list[tuple[str, int, str]] = [
    ("The landlord took a token of Rs 2500 and the flat was already occupied", 1, "en"),
    ("Broker ne makaan ka advance 1800 rakh liya, taala kisi aur ka tha", 1, "hg"),
    ("मकान मालिक ने टोकन के 2200 रखे, कमरा किराए पर पहले से था", 1, "hi"),
    ("A text from the telecom desk said the SIM dies at dawn unless a form is opened", 1, "en"),
    ("दूरसंचार की काउंटर कॉल: नंबर सुबह सो जाएगा, यह पन्ना खोलो", 1, "hi"),
    ("DoT wale ne kaha number so jayega, panna kholo warna band", 1, "hg"),
    ("Video caller in a khaki shirt said stay indoors and send Rs 400", 1, "en"),
    ("वर्दी वाले ने वीडियो पर रोका, घर से निकलने से पहले 600 भेजो", 1, "hi"),
    ("Khaki shirt on video: ghar se mat niklo, 350 bhej do", 1, "hg"),
    ("Her chat account sent friends a note: need Rs 150 before evening", 1, "en"),
    ("उसका चैट अकाउंट दोस्तों से शाम से पहले 150 मांग रहा था", 1, "hi"),
    ("Friends got a note from her chat: 150 chahiye shaam se pehle", 1, "hg"),
    ("The match asked for coffee money, Rs 350, then the profile vanished", 1, "en"),
    ("रिश्ता मिला, कॉफी के 350 मांगे, प्रोफाइल गायब", 1, "hi"),
    ("Coffee ke 350 mange, phir profile gayab", 1, "hg"),
    ("Cycle seller on the notice board lost Rs 200 to a man in a green uniform", 1, "en"),
    ("सूचना पट्ट पर साइकिल बेचते 200 हरे कोट वाले के पास चले गए", 1, "hi"),
    ("Green coat wale ne cycle ka 200 rakh liya, notice board pe ad tha", 1, "hg"),
    ("The colour-prediction game ate Rs 500 and would not cash out", 1, "en"),
    ("कलर गेम में 500 फंसे, निकासी बंद", 1, "hi"),
    ("Rang wale game ne 500 rok liye, cashout band", 1, "hg"),
    ("A lending icon posted her picture to the family group after a missed instalment of Rs 200", 1, "en"),
    ("किस्त 200 बकाया बताकर फोटो परिवार के ग्रुप में डाल दी", 1, "hi"),
    ("Instalment 200 pending, photo family group mein daal di", 1, "hg"),
    ("Warehouse packing shift asked Rs 300 before the apron was issued", 1, "en"),
    ("पैकिंग शिफ्ट से पहले एप्रन के 300 मांगे", 1, "hi"),
    ("Apron se pehle 300 mange, packing shift ka message tha", 1, "hg"),
    ("Coach said the platform-duty seat is held if Rs 450 is not sent tonight", 1, "en"),
    ("प्लेटफॉर्म ड्यूटी की सीट, रात तक 450 नहीं भेजे तो नाम कटेगा", 1, "hi"),
    ("Platform duty ki seat, raat tak 450 nahi bheje to naam katega", 1, "hg"),
    ("Uncle's number asked the nephew for Rs 100, the voice was a recording", 1, "en"),
    ("चाचा के नंबर से भतीजे को 100 की रिकॉर्डिंग गई", 1, "hi"),
    ("Chacha ke number se 100 ki recording aayi", 1, "hg"),
    ("The cardless cash note said share the six digits or lose Rs 80", 1, "en"),
    ("बिना कार्ड निकासी, छह अंक दो वरना 80 कटेंगे", 1, "hi"),
    ("Six digits maange, cardless cash, 80 katne ki baat", 1, "hg"),
    ("A coin channel promised double in an hour and kept Rs 600", 1, "en"),
    ("सिक्का चैनल ने घंटे में डबल कहा, 600 रख लिए", 1, "hi"),
    ("Sikka channel ne ek ghante mein double kaha, 600 rakh liye", 1, "hg"),
    ("The chain letter said recruit two friends and pay Rs 250 to the upline", 1, "en"),
    ("चेन लेटर: दो दोस्त जोड़ो और 250 ऊपर भेजो", 1, "hi"),
    ("Do doston ko jodo, 250 upline ko bhejo", 1, "hg"),
    ("Screen-share helper watched the balance fall by Rs 700", 1, "en"),
    ("स्क्रीन पर मददगार देखते ही बैलेंस 700 गिरा", 1, "hi"),
    ("Helper ne screen dekhi, balance 700 gir gaya", 1, "hg"),
    ("The clinic said the report is held until Rs 150 is paid on a personal handle", 1, "en"),
    ("रिपोर्ट रोक ली, 150 निजी हैंडल पर मांगे", 1, "hi"),
    ("Report rok li, 150 personal handle pe mange", 1, "hg"),
    ("Deepfake of the boss on a call asked accounts to move Rs 900", 1, "en"),
    ("बॉस की नकली आवाज, अकाउंट्स से 900 हटाओ", 1, "hi"),
    ("Nakli awaaz mein boss, accounts se 900 hatao", 1, "hg"),
    ("The pilgrimage fund collector kept Rs 200 and had no receipt", 1, "en"),
    ("तीर्थ चंदे के 200 बिना रसीद रख लिए", 1, "hi"),
    ("Teerth chande ke 200, raseed nahi di", 1, "hg"),
    ("Gold touched a fresh high in the morning trade", 0, "en"),
    ("सोना सुबह के कारोबार में नई ऊंचाई पर", 0, "hi"),
    ("Sona subah ke karobar mein upar chala gaya", 0, "hg"),
    ("The index leapt after chip shares rallied", 0, "en"),
    ("सूचकांक उछला, चिप शेयरों की तेजी से", 0, "hi"),
    ("Index uchhla, chip shares tez hue", 0, "hg"),
    ("Officers handed the cash back to the woman at the station steps", 0, "en"),
    ("थाने की सीढ़ियों पर महिला को नकद सौंप दिया", 0, "hi"),
    ("Chowki ke bahar nakad use lautaya gaya", 0, "hg"),
    ("People flown home from a foreign call-centre shed, the recruiters are in custody", 0, "en"),
    ("विदेशी कॉल-सेंटर शेड से लोग घर लौटे, भर्ती करने वाले हिरासत में", 0, "hi"),
    ("Call-centre shed se log ghar laute, bharti karne wale custody mein", 0, "hg"),
    ("A house committee debated app-based credit rules for two hours", 0, "en"),
    ("संसदीय समिति ने ऐप वाले कर्ज के नियम दो घंटे चर्चा किए", 0, "hi"),
    ("Sansadiya committee ne app wale karz ke niyam par do ghante baat ki", 0, "hg"),
    ("The mail watchdog published a new junk-message code", 0, "en"),
    ("डाक निगरानी संस्था ने कबाड़ संदेश का नया कोड छापा", 0, "hi"),
    ("Dak nigarani ne kabbad sandesh ka naya code chhapa", 0, "hg"),
    ("Quarterly profit at the cement maker beat the street guess", 0, "en"),
    ("सीमेंट कंपनी का तिमाही मुनाफा अनुमान से ऊपर", 0, "hi"),
    ("Cement company ka timahi munafa andaz se upar nikla", 0, "hg"),
]
