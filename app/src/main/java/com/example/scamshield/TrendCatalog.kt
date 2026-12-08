package com.example.scamshield

/**
 * Scam radar: the kinds of scams the trend engine knows, in English, Hindi and Hinglish.
 *
 * Each kind has
 *  - patterns: used to tag news stories AND to match a user's own calls / messages to a trend
 *  - a red flag + points (Step 2 of the trend score: explains "Why this alert", and is the score
 *    only if the AI model can't load)
 *  - the "How to stay safe" card. Advice follows RBI, I4C (cybercrime.gov.in / 1930) and police guidance:
 *    banks never ask for OTP/PIN, there is no such thing as a "digital arrest", never install apps a
 *    stranger asks for, invest only through SEBI-registered firms, pay bills only in the official app.
 *
 * A story that matches no known kind becomes [OTHER]: its card is built from the trick found in the
 * news itself (see ScamTrends.cardFor), so new scams still get a card.
 */
data class SafetyCard(
    val name: String,
    val how: String,
    val flags: List<String>,
    val instead: List<String>,
    val trick: String,
    /** The one simple step used in the notification. */
    val tip: String,
    /** "fake KYC calls" – fits "some people in Pune are getting ___". */
    val getting: String,
)

data class ScamKind(
    val id: String,
    val redFlag: String,
    val points: Int,
    val patterns: List<Regex>,
    val cards: Map<String, SafetyCard>,
)

object TrendCatalog {
    const val EN = "en"
    const val HI = "hi"
    const val HINGLISH = "hinglish"
    val languages = listOf(EN to "English", HI to "हिन्दी", HINGLISH to "Hinglish")

    private fun p(vararg s: String) = s.map { Regex(it, RegexOption.IGNORE_CASE) }

    val DIGITAL_ARREST = ScamKind(
        "digital_arrest", "Fake police / CBI 'digital arrest'", 40,
        p("digital(ly)? arrest", "fake (cbi|ed|police|cops|customs|trai)", "pos(e|es|ed|ing) as (an? )?(cbi|ed|ats|police|customs|trai|narcotics|ips)",
            "(cbi|ed|customs|narcotics) officer", "money laundering", "courier.{0,30}drugs", "parcel.{0,30}(drugs|illegal)",
            "डिजिटल अरेस्ट", "फर्जी (पुलिस|सीबीआई)", "मनी लॉन्ड्रिंग"),   // not "गिरफ्तार": every police arrest story says it
        mapOf(
            EN to SafetyCard("“Digital arrest” calls",
                "A caller says they are police, CBI or customs. They claim your parcel or bank account is linked to a crime and keep you on a video call until you pay.",
                listOf("Video call from “police” or “CBI”", "Told not to tell family or cut the call", "Asked to move money to a “safe account” to clear your name"),
                listOf("Hang up. Real police never arrest anyone on a video call.", "Call the police yourself on 112 or visit the station.", "Tell a family member right away."),
                "Police come to the door, not to WhatsApp.",
                "There is no such thing as a digital arrest. Just hang up.",
                "fake “digital arrest” video calls"),
            HI to SafetyCard("“डिजिटल अरेस्ट” कॉल",
                "कॉलर खुद को पुलिस, सीबीआई या कस्टम्स बताता है। कहता है आपका पार्सल या खाता किसी अपराध से जुड़ा है, और पैसे भेजने तक वीडियो कॉल पर रखता है।",
                listOf("“पुलिस” या “सीबीआई” की वीडियो कॉल", "परिवार को न बताने या कॉल न काटने को कहना", "नाम साफ़ करने के लिए “सेफ अकाउंट” में पैसे भेजने को कहना"),
                listOf("कॉल काट दें। असली पुलिस वीडियो कॉल पर गिरफ्तार नहीं करती।", "ख़ुद 112 पर पुलिस को कॉल करें या थाने जाएँ।", "तुरंत परिवार को बताएँ।"),
                "पुलिस दरवाज़े पर आती है, व्हाट्सऐप पर नहीं।",
                "डिजिटल अरेस्ट जैसा कुछ नहीं होता। बस कॉल काट दें।",
                "नकली “डिजिटल अरेस्ट” वीडियो कॉल"),
            HINGLISH to SafetyCard("“Digital arrest” calls",
                "Caller khud ko police, CBI ya customs batata hai. Kehta hai aapka parcel ya account kisi crime se juda hai, aur paise bhejne tak video call par rakhta hai.",
                listOf("“Police” ya “CBI” ki video call", "Family ko na batane ya call na kaatne ko kehna", "Naam clear karne ke liye “safe account” mein paise bhejne ko kehna"),
                listOf("Call kaat dein. Asli police video call par arrest nahi karti.", "Khud 112 par police ko call karein ya thane jayein.", "Turant family ko batayein."),
                "Police darwaze par aati hai, WhatsApp par nahi.",
                "Digital arrest jaisa kuch nahi hota. Bas call kaat dein.",
                "nakli “digital arrest” video calls"),
        ))

    val KYC_OTP = ScamKind(
        "kyc_otp", "Asks for OTP / KYC update", 40,
        p("\\bkyc\\b", "\\botp\\b", "account (will be )?(blocked|suspended|frozen)", "sim (will be )?(blocked|deactivated)",
            "केवाईसी", "ओटीपी", "खाता बंद", "credit card", "debit card", "क्रेडिट कार्ड", "डेबिट कार्ड"),
        mapOf(
            EN to SafetyCard("Fake KYC / OTP calls",
                "Someone says your bank account or SIM will be blocked unless you update KYC. They send a link or ask for the OTP that comes to your phone.",
                listOf("“Your account will be blocked today”", "Asks for an OTP, PIN or card number", "Sends a link to “update KYC”"),
                listOf("Never share an OTP or PIN with anyone.", "Update KYC only at your branch or in the bank’s own app.", "Call the number on the back of your card to check."),
                "OTP is like your house key. Never hand it over.",
                "Your bank never asks for an OTP. Just hang up.",
                "fake KYC calls"),
            HI to SafetyCard("नकली केवाईसी / ओटीपी कॉल",
                "कोई कहता है कि केवाईसी अपडेट न करने पर आपका खाता या सिम बंद हो जाएगा। वह लिंक भेजता है या फ़ोन पर आया ओटीपी माँगता है।",
                listOf("“आज आपका खाता बंद हो जाएगा”", "ओटीपी, पिन या कार्ड नंबर माँगना", "“केवाईसी अपडेट” का लिंक भेजना"),
                listOf("ओटीपी या पिन किसी को न बताएँ।", "केवाईसी सिर्फ़ ब्रांच में या बैंक के अपने ऐप में करें।", "कार्ड के पीछे लिखे नंबर पर कॉल करके पूछें।"),
                "ओटीपी आपके घर की चाबी है। किसी को न दें।",
                "बैंक कभी ओटीपी नहीं माँगता। बस कॉल काट दें।",
                "नकली केवाईसी कॉल"),
            HINGLISH to SafetyCard("Fake KYC / OTP calls",
                "Koi kehta hai ki KYC update nahi kiya to account ya SIM band ho jayega. Woh link bhejta hai ya phone par aaya OTP maangta hai.",
                listOf("“Aaj aapka account band ho jayega”", "OTP, PIN ya card number maangna", "“KYC update” ka link bhejna"),
                listOf("OTP ya PIN kisi ko na batayein.", "KYC sirf branch mein ya bank ke apne app mein karein.", "Card ke peeche likhe number par call karke poochein."),
                "OTP aapke ghar ki chaabi hai. Kisi ko na dein.",
                "Bank kabhi OTP nahi maangta. Bas call kaat dein.",
                "fake KYC calls"),
        ))

    val JOB_TASK = ScamKind(
        "job_task", "Fake job / paid “task” offer", 35,
        p("part[- ]?time job", "work from home", "(like|rate|review) (youtube|videos|hotels|products)", "task (scam|fraud|based)",
            "\\btasks?\\b.{0,30}(earn|pay|deposit)", "पार्ट टाइम जॉब", "घर बैठे", "ghar baithe"),
        mapOf(
            EN to SafetyCard("Fake job / “task” offers",
                "You get a message offering easy money for liking videos or rating hotels. They pay a little at first, then ask you to deposit money to unlock bigger tasks.",
                listOf("Job offer you never applied for", "Paid for “likes” or “reviews”", "Asked to deposit money to withdraw earnings"),
                listOf("Real jobs never ask you to pay.", "Don’t join Telegram “task” groups.", "Block and report the number on Sanchar Saathi (Chakshu)."),
                "If you have to pay to earn, it’s not a job.",
                "Real jobs never ask you to pay first. Just ignore it.",
                "fake part-time job messages"),
            HI to SafetyCard("नकली नौकरी / “टास्क” ऑफ़र",
                "वीडियो लाइक करने या होटल रेटिंग देने पर आसान कमाई का मैसेज आता है। पहले थोड़े पैसे देते हैं, फिर बड़े टास्क के लिए पैसे जमा करवाते हैं।",
                listOf("ऐसी नौकरी जिसके लिए आपने अप्लाई नहीं किया", "“लाइक” या “रिव्यू” के पैसे", "कमाई निकालने के लिए पैसे जमा करने को कहना"),
                listOf("असली नौकरी में कभी पैसे नहीं देने पड़ते।", "टेलीग्राम “टास्क” ग्रुप में न जुड़ें।", "संचार साथी (चक्षु) पर नंबर रिपोर्ट करें।"),
                "कमाने के लिए पैसे देने पड़ें, तो वह नौकरी नहीं है।",
                "असली नौकरी पहले पैसे नहीं माँगती। बस अनदेखा करें।",
                "नकली पार्ट-टाइम जॉब मैसेज"),
            HINGLISH to SafetyCard("Fake job / “task” offers",
                "Video like karne ya hotel rating dene par aasaan kamai ka message aata hai. Pehle thode paise dete hain, phir bade task ke liye paise jama karwate hain.",
                listOf("Aisi job jiske liye apply nahi kiya", "“Like” ya “review” ke paise", "Kamai nikalne ke liye paise jama karne ko kehna"),
                listOf("Asli job mein kabhi paise nahi dene padte.", "Telegram “task” group mein na judein.", "Sanchar Saathi (Chakshu) par number report karein."),
                "Kamane ke liye paise dene padein, to woh job nahi hai.",
                "Asli job pehle paise nahi maangti. Bas ignore karein.",
                "fake part-time job messages"),
        ))

    val INVESTMENT = ScamKind(
        "investment", "Fake investment / plot deal", 35,
        p("stock (market|trading|tips)", "share[- ]?(market|trading)", "trading (app|fraud|scam)", "investment (scam|fraud)", "\\bipo\\b", "crypto", "guaranteed returns?",
            "\\bplots?\\b", "\\brera\\b", "शेयर", "निवेश", "प्लॉट", "मुनाफ", "ट्रेडिंग", "invest"),
        mapOf(
            EN to SafetyCard("Fake investment & plot deals",
                "A “stock expert” or property agent adds you to a group and shows big profits. You invest through their app or pay a token for a plot, and can’t get the money back.",
                listOf("Guaranteed or double returns", "WhatsApp / Telegram “VIP” group", "Pay today, papers later"),
                listOf("Check the SEBI number on sebi.gov.in before investing.", "Check plots on the state RERA website.", "Use only apps from SEBI-registered brokers."),
                "Guaranteed profit = guaranteed scam.",
                "Check SEBI or RERA before you pay anyone. No rush.",
                "fake investment and plot offers"),
            HI to SafetyCard("नकली निवेश और प्लॉट डील",
                "कोई “शेयर एक्सपर्ट” या प्रॉपर्टी एजेंट ग्रुप में जोड़कर बड़ा मुनाफ़ा दिखाता है। उनके ऐप में पैसा लगाते हैं या प्लॉट का टोकन देते हैं, फिर पैसा वापस नहीं मिलता।",
                listOf("गारंटी या डबल रिटर्न", "व्हाट्सऐप / टेलीग्राम “वीआईपी” ग्रुप", "आज पैसे, कागज़ बाद में"),
                listOf("निवेश से पहले sebi.gov.in पर सेबी नंबर जाँचें।", "प्लॉट राज्य की रेरा वेबसाइट पर जाँचें।", "सिर्फ़ सेबी-रजिस्टर्ड ब्रोकर का ऐप इस्तेमाल करें।"),
                "पक्का मुनाफ़ा = पक्की ठगी।",
                "पैसे देने से पहले सेबी या रेरा जाँचें। कोई जल्दी नहीं।",
                "नकली निवेश और प्लॉट ऑफ़र"),
            HINGLISH to SafetyCard("Fake investment & plot deals",
                "Koi “stock expert” ya property agent group mein jodkar bada profit dikhata hai. Unke app mein paisa lagate hain ya plot ka token dete hain, phir paisa wapas nahi milta.",
                listOf("Guarantee ya double return", "WhatsApp / Telegram “VIP” group", "Aaj paise, papers baad mein"),
                listOf("Invest se pehle sebi.gov.in par SEBI number check karein.", "Plot state RERA website par check karein.", "Sirf SEBI-registered broker ka app use karein."),
                "Pakka profit = pakki thagi.",
                "Paise dene se pehle SEBI ya RERA check karein. Koi jaldi nahi.",
                "fake investment aur plot offers"),
        ))

    val BILL_CHALLAN = ScamKind(
        "bill_challan", "Fake bill / traffic challan message", 30,
        p("electricity bill", "power (will be )?(cut|disconnected)", "e-?challan", "traffic challan", "bijli bill",
            "बिजली (बिल|कनेक्शन)", "चालान", "\\bapk\\b"),
        mapOf(
            EN to SafetyCard("Fake electricity bill & e-challan messages",
                "An SMS says your power will be cut tonight or you have a traffic fine. It gives a number to call or an app (APK) to install, which steals your money.",
                listOf("“Power will be cut tonight”", "Link or APK file to “pay challan”", "Bill message from a personal mobile number"),
                listOf("Pay bills only in your electricity company’s official app.", "Check challans only on echallan.parivahan.gov.in.", "Never install an APK sent on WhatsApp or SMS."),
                "Real bills don’t come with an APK.",
                "Pay bills only in the official app. Ignore the link.",
                "fake electricity bill and e-challan messages"),
            HI to SafetyCard("नकली बिजली बिल और ई-चालान मैसेज",
                "एसएमएस आता है कि आज रात बिजली कटेगी या आपका ट्रैफ़िक चालान है। उसमें कॉल करने का नंबर या ऐप (APK) होता है जो पैसे चुरा लेता है।",
                listOf("“आज रात बिजली कट जाएगी”", "“चालान भरने” का लिंक या APK फ़ाइल", "निजी मोबाइल नंबर से बिल का मैसेज"),
                listOf("बिल सिर्फ़ बिजली कंपनी के ऑफ़िशियल ऐप में भरें।", "चालान सिर्फ़ echallan.parivahan.gov.in पर देखें।", "व्हाट्सऐप या एसएमएस पर आई APK कभी इंस्टॉल न करें।"),
                "असली बिल के साथ APK नहीं आता।",
                "बिल सिर्फ़ ऑफ़िशियल ऐप में भरें। लिंक अनदेखा करें।",
                "नकली बिजली बिल और ई-चालान मैसेज"),
            HINGLISH to SafetyCard("Fake bijli bill & e-challan messages",
                "SMS aata hai ki aaj raat bijli kategi ya aapka traffic challan hai. Usmein call karne ka number ya app (APK) hota hai jo paise chura leta hai.",
                listOf("“Aaj raat bijli kat jayegi”", "“Challan bharne” ka link ya APK file", "Personal mobile number se bill ka message"),
                listOf("Bill sirf bijli company ke official app mein bharein.", "Challan sirf echallan.parivahan.gov.in par dekhein.", "WhatsApp ya SMS par aayi APK kabhi install na karein."),
                "Asli bill ke saath APK nahi aata.",
                "Bill sirf official app mein bharein. Link ignore karein.",
                "fake bijli bill aur e-challan messages"),
        ))

    val REMOTE_APP = ScamKind(
        "remote_app", "Asks to install a screen-sharing app", 35,
        p("anydesk", "teamviewer", "quick ?support", "screen ?shar", "remote (access|app)", "एनीडेस्क", "स्क्रीन शेयर"),
        mapOf(
            EN to SafetyCard("“Install this app” calls",
                "A caller pretending to be bank or customer support asks you to install AnyDesk or a screen-sharing app “to help”. Then they can see your OTPs and empty your account.",
                listOf("Asked to install AnyDesk / TeamViewer / QuickSupport", "Says they will “fix” a refund or problem", "Asks you to open your bank app while sharing"),
                listOf("Never install an app because a caller asked.", "Find customer care only on the company’s official website.", "If installed, uninstall it and call your bank."),
                "Nobody needs to see your screen to help you.",
                "Never install an app a caller asks for. Just hang up.",
                "calls asking them to install screen-sharing apps"),
            HI to SafetyCard("“यह ऐप इंस्टॉल करें” कॉल",
                "बैंक या कस्टमर केयर बनकर कॉलर “मदद” के लिए एनीडेस्क या स्क्रीन-शेयर ऐप इंस्टॉल करवाता है। फिर आपके ओटीपी देखकर खाता खाली कर देता है।",
                listOf("एनीडेस्क / टीमव्यूअर / क्विकसपोर्ट इंस्टॉल करने को कहना", "रिफ़ंड या दिक्कत “ठीक करने” की बात", "स्क्रीन शेयर करते हुए बैंक ऐप खोलने को कहना"),
                listOf("कॉलर के कहने पर कोई ऐप इंस्टॉल न करें।", "कस्टमर केयर नंबर सिर्फ़ कंपनी की ऑफ़िशियल वेबसाइट से लें।", "इंस्टॉल कर लिया हो तो हटाएँ और बैंक को कॉल करें।"),
                "मदद के लिए किसी को आपकी स्क्रीन देखने की ज़रूरत नहीं।",
                "कॉलर के कहने पर कोई ऐप इंस्टॉल न करें। बस कॉल काट दें।",
                "स्क्रीन-शेयर ऐप इंस्टॉल करवाने वाली कॉल"),
            HINGLISH to SafetyCard("“Yeh app install karo” calls",
                "Bank ya customer care banke caller “help” ke liye AnyDesk ya screen-share app install karwata hai. Phir aapke OTP dekhkar account khaali kar deta hai.",
                listOf("AnyDesk / TeamViewer / QuickSupport install karne ko kehna", "Refund ya problem “fix karne” ki baat", "Screen share karte hue bank app kholne ko kehna"),
                listOf("Caller ke kehne par koi app install na karein.", "Customer care number sirf company ki official website se lein.", "Install kar liya ho to hatayein aur bank ko call karein."),
                "Help ke liye kisi ko aapki screen dekhne ki zaroorat nahi.",
                "Caller ke kehne par koi app install na karein. Bas call kaat dein.",
                "screen-share app install karwane wali calls"),
        ))

    val OTHER = ScamKind("other", "Other online fraud", 20, p("fraud", "scam", "cheat", "duped", "ठगी", "धोखाधड़ी", "thagi"), emptyMap())

    val kinds = listOf(DIGITAL_ARREST, KYC_OTP, JOB_TASK, INVESTMENT, BILL_CHALLAN, REMOTE_APP)
    fun byId(id: String) = kinds.firstOrNull { it.id == id } ?: OTHER

    /** Best-matching kind for a news story or a call / message (most pattern hits wins). */
    fun classify(text: String): ScamKind =
        kinds.map { k -> k to k.patterns.count { it.containsMatchIn(text) } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first ?: OTHER

    // ---- Step 2 red flags for news stories (explain "Why this alert") ----
    data class NewsFlag(val label: String, val points: Int, val patterns: List<Regex>)

    val newsFlags = listOf(
        NewsFlag("Digital arrest / fake police", 40, DIGITAL_ARREST.patterns),
        NewsFlag("OTP / KYC trick", 35, KYC_OTP.patterns),
        NewsFlag("Fake job / task", 30, JOB_TASK.patterns),
        NewsFlag("Plot / investment trick", 30, INVESTMENT.patterns),
        NewsFlag("Fake bill / challan", 25, BILL_CHALLAN.patterns),
        NewsFlag("Remote-access app", 30, REMOTE_APP.patterns),
        NewsFlag("Targets elderly people", 20, p("senior citizen", "elderly", "retired", "pensioner", "\\b[6-9]\\d[- ]year[- ]old",
            "बुज़ुर्ग", "बुजुर्ग", "रिटायर्ड", "buzurg")),
    )

    // ---- Shared texts ----
    fun ifCaught(lang: String) = when (lang) {
        HI -> listOf("1 घंटे के अंदर 1930 पर कॉल करें (गोल्डन ऑवर), पैसे रोके जा सकते हैं।",
            "cybercrime.gov.in पर शिकायत दर्ज करें।", "बैंक को कॉल करके कार्ड / UPI ब्लॉक करवाएँ।")
        HINGLISH -> listOf("1 ghante ke andar 1930 par call karein (golden hour), paise roke ja sakte hain.",
            "cybercrime.gov.in par complaint karein.", "Bank ko call karke card / UPI block karwayein.")
        else -> listOf("Call 1930 within the first hour (the golden hour) – the money can often be frozen.",
            "File a complaint on cybercrime.gov.in.", "Call your bank to block your card / UPI.")
    }

    fun headsUp(lang: String, area: String, getting: String, tip: String) = when (lang) {
        HI -> "ध्यान दें: $area में कुछ लोगों को $getting आ रहे हैं। $tip 🙂"
        HINGLISH -> "Heads up: $area mein kuch logon ko $getting aa rahe hain. $tip 🙂"
        else -> "Heads up: some people in $area are getting $getting. $tip 🙂"
    }

    fun label(lang: String, key: String): String = (labels[key]?.get(lang) ?: labels[key]?.get(EN) ?: key)

    private val labels = mapOf(
        "how" to mapOf(EN to "How it works", HI to "यह कैसे होता है", HINGLISH to "Yeh kaise hota hai"),
        "flags" to mapOf(EN to "Red flags", HI to "ख़तरे के संकेत", HINGLISH to "Red flags"),
        "instead" to mapOf(EN to "What to do instead", HI to "इसके बजाय क्या करें", HINGLISH to "Iske bajay kya karein"),
        "caught" to mapOf(EN to "If you were caught", HI to "अगर ठगी हो गई", HINGLISH to "Agar thagi ho gayi"),
        "trick" to mapOf(EN to "Easy to remember", HI to "याद रखें", HINGLISH to "Yaad rakhein"),
        "share_head" to mapOf(EN to "Please be careful", HI to "कृपया सावधान रहें", HINGLISH to "Please dhyaan rakhein"),
        "btn_check" to mapOf(EN to "🔍 Check a message", HI to "🔍 संदेश जाँचें", HINGLISH to "🔍 Message check karein"),
        "btn_share" to mapOf(EN to "👨‍👩‍👧 Share with family", HI to "👨‍👩‍👧 परिवार को भेजें", HINGLISH to "👨‍👩‍👧 Family ko bhejein"),
        "btn_call" to mapOf(EN to "☎️ Call 1930 (if money was lost)", HI to "☎️ 1930 पर कॉल करें (पैसे गए हों तो)", HINGLISH to "☎️ 1930 par call karein (paise gaye ho to)"),
        "share_which" to mapOf(EN to "Share in which language?", HI to "किस भाषा में भेजें?", HINGLISH to "Kis language mein bhejein?"),
        "why" to mapOf(EN to "Why this alert", HI to "यह अलर्ट क्यों", HINGLISH to "Yeh alert kyon"),
        "share_from" to mapOf(EN to "Sent with love via ScamShield", HI to "प्यार से, ScamShield के ज़रिए", HINGLISH to "Pyaar se, ScamShield ke zariye"),
    )
}
