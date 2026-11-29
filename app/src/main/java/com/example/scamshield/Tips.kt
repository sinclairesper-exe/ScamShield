package com.example.scamshield

/**
 * "Tricks & tips" for a scam on the Scam radar, in English, Hindi and Hinglish.
 *
 *  - the 6 reviewed scam types: 3 short bullets of the scammer's script + 4 safety tips
 *    (3 tips that add to the card's "What to do instead", and the 1930 / cybercrime.gov.in line);
 *  - a new / unknown ("other") scam: bullets and tips made from the words of the news story (a few themes such as
 *    "install an app", "fake boss", "fake helpline"), with a generic fallback. The result is labelled as made from the news,
 *    not as a reviewed card.
 * Pure code (no Android) so it is unit-tested.
 */
data class Tips(val script: List<String>, val safe: List<String>, val generated: Boolean)

object TrendTips {
    private fun t(en: String, hi: String, hg: String) = mapOf(TrendCatalog.EN to en, TrendCatalog.HI to hi, TrendCatalog.HINGLISH to hg)
    private fun Map<String, String>.get2(lang: String) = this[lang] ?: getValue(TrendCatalog.EN)

    // ---- headings and labels ----
    fun heading(lang: String, key: String): String = when (key) {
        "title" -> t("Tricks & tips", "ट्रिक्स और टिप्स", "Tricks aur tips")
        "how" -> t("How the trick works", "ठग यह चाल कैसे चलते हैं", "Thag yeh chaal kaise chalte hain")
        "safe" -> t("How to stay safe", "कैसे बचें", "Kaise bachein")
        "reviewed" -> t("Reviewed advice (RBI, I4C, police).", "जाँची हुई सलाह (आरबीआई, I4C, पुलिस)।", "Reviewed salah (RBI, I4C, police).")
        "generated" -> t("These tips were made from the news story. This is a new kind of scam, not one of our reviewed cards.",
            "ये टिप्स ख़बर से बनाए गए हैं। यह नए तरह की ठगी है, हमारे जाँचे हुए कार्ड में नहीं है।",
            "Yeh tips khabar se banaye gaye hain. Yeh nayi tarah ki thagi hai, hamare reviewed cards mein nahi hai.")
        "new" -> t("NEW", "नया", "NEW")
        else -> t(key, key, key)
    }.get2(lang)

    private val oneThreeZeroZero = t("Lost money? Call 1930 within the first hour and report on cybercrime.gov.in.",
        "पैसे गए? पहले घंटे में 1930 पर कॉल करें और cybercrime.gov.in पर शिकायत करें।",
        "Paise gaye? Pehle ghante mein 1930 par call karein aur cybercrime.gov.in par report karein.")

    // ---- the six reviewed scams: 3 script bullets + 1 extra tip ----
    private class Known(val script: Map<String, List<String>>, val extra: Map<String, String>)
    private fun known(en: List<String>, hi: List<String>, hg: List<String>, extra: Map<String, String>) =
        Known(mapOf(TrendCatalog.EN to en, TrendCatalog.HI to hi, TrendCatalog.HINGLISH to hg), extra)

    private val KNOWN: Map<String, Known> = mapOf(
        "digital_arrest" to known(
            listOf("“Your parcel has drugs in it / your number is in a money-laundering case.”", "“You are under digital arrest – stay on video and tell no one.”", "“Pay into the ‘safe account’ and we will clear your name.”"),
            listOf("“आपके पार्सल में ड्रग्स मिले हैं / आपका नंबर मनी लॉन्ड्रिंग केस में है।”", "“आप डिजिटल अरेस्ट में हैं – वीडियो कॉल पर रहें, किसी को न बताएँ।”", "“‘सेफ अकाउंट’ में पैसे भेजें, तभी आपका नाम साफ़ होगा।”"),
            listOf("“Aapke parcel mein drugs mile hain / aapka number money-laundering case mein hai.”", "“Aap digital arrest mein hain – video call par rahein, kisi ko na batayein.”", "“‘Safe account’ mein paise bhejein, tabhi naam clear hoga.”"),
            t("A photo of a ‘warrant’ or ID proves nothing – real police never send those on WhatsApp.",
                "नकली वारंट या आईडी की फ़ोटो का कोई मतलब नहीं – असली पुलिस ये व्हाट्सऐप पर नहीं भेजती।",
                "Fake warrant ya ID ki photo ka koi matlab nahi – asli police yeh WhatsApp par nahi bhejti.")),
        "kyc_otp" to known(
            listOf("“Your account / SIM will be blocked today unless you update KYC.”", "“Tell us the OTP we just sent so we can ‘verify’ you.”", "A link or app that looks like your bank’s asks for your card details."),
            listOf("“आज आपका खाता / सिम बंद हो जाएगा, केवाईसी अपडेट करें।”", "“अभी जो ओटीपी आया है वह बताइए, हम आपको ‘वेरिफ़ाई’ करेंगे।”", "बैंक जैसा दिखने वाला लिंक या ऐप कार्ड की जानकारी माँगता है।"),
            listOf("“Aaj aapka account / SIM band ho jayega, KYC update karein.”", "“Abhi jo OTP aaya hai woh bataiye, hum ‘verify’ karenge.”", "Bank jaisa dikhne wala link ya app card ki details maangta hai."),
            t("An OTP is only for your own transaction – never read one out, not even to ‘the bank’.",
                "ओटीपी सिर्फ़ आपके अपने लेन-देन के लिए आता है – उसे किसी को न पढ़ें, ‘बैंक’ को भी नहीं।",
                "OTP sirf aapke apne transaction ke liye aata hai – use kisi ko na padhein, ‘bank’ ko bhi nahi.")),
        "job_task" to known(
            listOf("A message offers ₹500–₹5,000 a day for liking videos or rating hotels.", "You are paid a small amount at first, so you trust them.", "Then a ‘premium task’ needs a deposit, and withdrawing needs more money."),
            listOf("मैसेज में वीडियो लाइक करने या होटल रेट करने पर रोज़ ₹500–₹5,000 का ऑफ़र।", "शुरू में थोड़ा पैसा मिलता है ताकि आपको भरोसा हो।", "फिर ‘प्रीमियम टास्क’ के लिए डिपॉज़िट माँगते हैं, और निकालने के लिए और पैसे।"),
            listOf("Message mein video like karne ya hotel rate karne par roz ₹500–₹5,000 ka offer.", "Shuru mein thoda paisa milta hai taaki bharosa ho.", "Phir ‘premium task’ ke liye deposit maangte hain, aur nikalne ke liye aur paise."),
            t("Stop at the first request for money: the small payments you got were bait.",
                "पैसे माँगते ही रुक जाएँ: शुरू में मिले पैसे सिर्फ़ चारा थे।",
                "Paise maangte hi ruk jayein: shuru ke paise sirf chara the.")),
        "investment" to known(
            listOf("A ‘stock expert’ adds you to a WhatsApp / Telegram group full of profit screenshots.", "They push a trading app or a plot with ‘guaranteed’ 15–20% returns.", "The app shows big profits, but withdrawing needs ‘tax’ or ‘fees’ first."),
            listOf("‘स्टॉक एक्सपर्ट’ आपको व्हाट्सऐप / टेलीग्राम ग्रुप में जोड़ता है जहाँ मुनाफ़े के स्क्रीनशॉट भरे होते हैं।", "वह ट्रेडिंग ऐप या प्लॉट में ‘पक्के’ 15–20% रिटर्न का लालच देता है।", "ऐप में बड़ा मुनाफ़ा दिखता है, पर पैसे निकालने के लिए ‘टैक्स’ या ‘फ़ीस’ माँगी जाती है।"),
            listOf("‘Stock expert’ aapko WhatsApp / Telegram group mein jodta hai jahan profit ke screenshot bhare hote hain.", "Woh trading app ya plot mein ‘pakke’ 15–20% return ka lalach deta hai.", "App mein bada profit dikhta hai, par paise nikalne ke liye ‘tax’ ya ‘fees’ maangi jaati hai."),
            t("Never invest through a link or app a stranger sent – real returns are never guaranteed.",
                "अनजान व्यक्ति के भेजे लिंक या ऐप से निवेश न करें; असली रिटर्न कभी पक्के नहीं होते।",
                "Anjaan ke bheje link ya app se invest na karein; asli returns kabhi pakke nahi hote.")),
        "bill_challan" to known(
            listOf("“Your electricity will be cut tonight unless you pay now or call this number.”", "It carries a link or an APK file to ‘pay’ or ‘fix’ it.", "The APK reads your SMS and OTPs and empties your account."),
            listOf("“आज रात बिजली कट जाएगी – अभी पेमेंट करें या इस नंबर पर कॉल करें।”", "उसमें ‘भुगतान’ या ‘ठीक’ करने के लिए लिंक या एपीके फ़ाइल होती है।", "एपीके आपके एसएमएस और ओटीपी पढ़कर खाता खाली कर देती है।"),
            listOf("“Aaj raat bijli kat jayegi – abhi payment karein ya is number par call karein.”", "Usmein ‘pay’ ya ‘fix’ karne ke liye link ya APK file hoti hai.", "APK aapke SMS aur OTP padhkar account khaali kar deti hai."),
            t("Never tap the link in a bill or challan SMS – open the app or website yourself.",
                "बिल या चालान वाले एसएमएस का लिंक न दबाएँ – ऐप या वेबसाइट खुद खोलें।",
                "Bill ya challan wale SMS ka link na dabayein – app ya website khud kholein.")),
        "remote_app" to known(
            listOf("A ‘bank / customer care’ caller says a refund or a problem needs fixing.", "They ask you to install AnyDesk, TeamViewer or QuickSupport ‘to help’.", "Once connected they watch your screen, your OTPs and your bank app."),
            listOf("‘बैंक / कस्टमर केयर’ वाला कहता है रिफ़ंड या समस्या ठीक करनी है।", "वह ‘मदद’ के लिए एनीडेस्क, टीमव्यूअर या क्विकसपोर्ट इंस्टॉल करवाता है।", "जुड़ते ही वह आपकी स्क्रीन, ओटीपी और बैंक ऐप देखने लगता है।"),
            listOf("‘Bank / customer care’ wala kehta hai refund ya problem theek karni hai.", "Woh ‘help’ ke liye AnyDesk, TeamViewer ya QuickSupport install karwata hai.", "Jude hi woh aapki screen, OTP aur bank app dekhne lagta hai."),
            t("If you already installed one: uninstall it, switch off the internet and call your bank from another phone.",
                "अगर इंस्टॉल कर लिया हो तो हटा दें, इंटरनेट बंद करें और दूसरे फ़ोन से बैंक को कॉल करें।",
                "Install kar liya ho to hata dein, internet band karein aur doosre phone se bank ko call karein.")),
    )

    /** Two more tips per reviewed scam, so the tips box adds advice instead of repeating the card's "What to do instead". */
    private val MORE: Map<String, List<Map<String, String>>> = mapOf(
        "digital_arrest" to listOf(
            t("Real police and courts never question or arrest anyone over a video call.", "असली पुलिस या अदालत वीडियो कॉल पर कभी पूछताछ या गिरफ़्तारी नहीं करती।", "Asli police ya court video call par kabhi poochtaach ya giraftari nahi karti."),
            t("If you are scared, call the police on 112 yourself – from another phone if you can.", "डर लगे तो खुद 112 पर पुलिस को कॉल करें, हो सके तो दूसरे फ़ोन से।", "Dar lage to khud 112 par police ko call karein, ho sake to doosre phone se.")),
        "kyc_otp" to listOf(
            t("KYC is done at the bank branch or in the bank’s own app, never on a call.", "केवाईसी बैंक शाखा या बैंक के अपने ऐप में होती है, कॉल पर नहीं।", "KYC bank branch ya bank ke apne app mein hoti hai, call par nahi."),
            t("Don’t tap links in an SMS about a blocked account – open the bank’s app yourself.", "खाता बंद होने वाले एसएमएस के लिंक पर टैप न करें – बैंक का ऐप खुद खोलें।", "Account band hone wale SMS ke link par tap na karein – bank ka app khud kholein.")),
        "job_task" to listOf(
            t("Real jobs never charge a deposit to start work or to withdraw your pay.", "असली नौकरी में काम शुरू करने या सैलरी निकालने के लिए डिपॉज़िट नहीं लगता।", "Asli job mein kaam shuru karne ya salary nikalne ke liye deposit nahi lagta."),
            t("Check the company on its official website before sharing documents or bank details.", "दस्तावेज़ या बैंक जानकारी देने से पहले कंपनी की आधिकारिक वेबसाइट पर जाँच करें।", "Documents ya bank details dene se pehle company ki official website par check karein.")),
        "investment" to listOf(
            t("Check the firm on the SEBI website (sebi.gov.in) before you invest.", "निवेश से पहले फ़र्म को सेबी की वेबसाइट (sebi.gov.in) पर जाँचें।", "Invest karne se pehle firm ko SEBI ki website (sebi.gov.in) par check karein."),
            t("Don’t trust profit screenshots or cheering group members – they are often the scammer’s own accounts.", "मुनाफ़े के स्क्रीनशॉट और ग्रुप में तारीफ़ करने वालों पर भरोसा न करें – अक्सर वे ठग के ही अकाउंट होते हैं।", "Profit ke screenshot aur group mein taareef karne walon par bharosa na karein – aksar woh thag ke hi account hote hain.")),
        "bill_challan" to listOf(
            t("A real electricity office does not cut power the same night over an SMS.", "असली बिजली दफ़्तर एक एसएमएस पर उसी रात बिजली नहीं काटता।", "Asli bijli daftar ek SMS par usi raat bijli nahi katta."),
            t("A real bill or challan stays in the official app – there is no need to rush.", "असली बिल या चालान आधिकारिक ऐप में ही रहता है – जल्दी की ज़रूरत नहीं।", "Asli bill ya challan official app mein hi rehta hai – jaldi ki zaroorat nahi.")),
        "remote_app" to listOf(
            t("A bank or support team never needs to see your screen to fix a refund.", "रिफ़ंड ठीक करने के लिए बैंक या सपोर्ट को आपकी स्क्रीन देखने की ज़रूरत नहीं होती।", "Refund theek karne ke liye bank ya support ko aapki screen dekhne ki zaroorat nahi hoti."),
            t("Look in Settings > Apps now and remove any remote-control app you don’t remember.", "अभी सेटिंग्स > ऐप्स में देखें और जो रिमोट-कंट्रोल ऐप याद न हो उसे हटा दें।", "Abhi Settings > Apps mein dekhein aur jo remote-control app yaad na ho use hata dein.")),
    )

    // ---- a new scam: themes found in the story ----
    private class Theme(val pattern: Regex, val script: Map<String, String>, val tip: Map<String, String>)
    private fun theme(re: String, script: Map<String, String>, tip: Map<String, String>) = Theme(Regex(re, RegexOption.IGNORE_CASE), script, tip)

    private val THEMES = listOf(
        theme("apk|malicious|install|fake app|pension (card )?app|\\bapp\\b|ऐप|एपीके",
            t("They get you to install an app or APK sent by link or message.", "वे लिंक या मैसेज से ऐप / एपीके इंस्टॉल करवाते हैं।", "Woh link ya message se app / APK install karwate hain."),
            t("Never install an app from a link or message. Use only the Play Store.", "लिंक या मैसेज से आए ऐप कभी इंस्टॉल न करें। सिर्फ़ प्ले स्टोर से लें।", "Link ya message se aaye app kabhi install na karein. Sirf Play Store se lein.")),
        theme("boss|\\bceo\\b|director|company owner|employer|कंपनी मालिक|बॉस|मालिक बन",
            t("A message or call pretends to be your boss or company head and wants an urgent payment.", "मैसेज या कॉल में खुद को बॉस या कंपनी मालिक बताकर तुरंत पेमेंट माँगा जाता है।", "Message ya call mein khud ko boss ya company owner bata kar turant payment maanga jata hai."),
            t("Before paying, call your boss on the number you already have. Urgent means suspicious.", "पेमेंट से पहले बॉस को उनके पुराने नंबर पर कॉल करें। ‘तुरंत’ का मतलब शक।", "Payment se pehle boss ko unke purane number par call karein. ‘Turant’ matlab shak.")),
        theme("olx|used car|second[- ]hand|marketplace|buyer|seller|\\bqr\\b|क्यूआर|पुरानी",
            t("A ‘buyer’ or ‘seller’ asks for an advance or tells you to scan a QR code.", "‘खरीदार’ या ‘विक्रेता’ एडवांस माँगता है या क्यूआर कोड स्कैन करने को कहता है।", "‘Buyer’ ya ‘seller’ advance maangta hai ya QR code scan karne ko kehta hai."),
            t("You never scan a QR code or enter a PIN to RECEIVE money. Pay on delivery.", "पैसे पाने के लिए क्यूआर स्कैन या पिन डालने की ज़रूरत नहीं होती। डिलीवरी पर पेमेंट करें।", "Paise lene ke liye QR scan ya PIN daalne ki zaroorat nahi hoti. Delivery par payment karein.")),
        theme("\\bupi\\b|by mistake|wrong (transfer|number)|payment link|collect request|यूपीआई|गलती से",
            t("Money lands in your account ‘by mistake’ and you are asked to return it through a link or request.", "पैसे ‘गलती से’ आपके खाते में आते हैं और लिंक या रिक्वेस्ट से लौटाने को कहा जाता है।", "Paise ‘galti se’ aapke account mein aate hain aur link ya request se lautane ko kaha jata hai."),
            t("Never tap a payment link or approve a collect request to ‘return’ money. Tell your bank about the odd credit.", "पैसे ‘लौटाने’ के लिए पेमेंट लिंक न दबाएँ, कलेक्ट रिक्वेस्ट मंज़ूर न करें। अनजान जमा की जानकारी बैंक को दें।", "Paise ‘lautane’ ke liye payment link na dabayein, collect request approve na karein. Anjaan jama ki jaankari bank ko dein.")),
        theme("customer care|helpline|hotel|booking|support number|refund|कस्टमर केयर|बुकिंग",
            t("A number found online turns out to be a fake helpline or booking line.", "ऑनलाइन मिला नंबर नकली हेल्पलाइन या बुकिंग लाइन निकलता है।", "Online mila number nakli helpline ya booking line nikalta hai."),
            t("Take phone numbers only from the company’s official app or website, not from search results.", "फ़ोन नंबर सिर्फ़ कंपनी के आधिकारिक ऐप या वेबसाइट से लें, सर्च रिज़ल्ट से नहीं।", "Phone number sirf company ke official app ya website se lein, search result se nahi.")),
        theme("\\botp\\b|kyc|\\bpin\\b|ओटीपी|केवाईसी",
            t("They ask for an OTP, PIN or KYC details to ‘verify’ you.", "वे ‘वेरिफ़ाई’ करने के नाम पर ओटीपी, पिन या केवाईसी जानकारी माँगते हैं।", "Woh ‘verify’ ke naam par OTP, PIN ya KYC details maangte hain."),
            t("Never share an OTP or PIN with anyone. A real bank never asks.", "ओटीपी या पिन किसी को न बताएँ। असली बैंक कभी नहीं माँगता।", "OTP ya PIN kisi ko na batayein. Asli bank kabhi nahi maangta.")),
        theme("pension|life certificate|senior|elderly|retired|वृद्ध|बुजुर्ग|बुज़ुर्ग|पेंशन|सेवानिवृत्त|रिटायर्ड",
            t("Older people are targeted with talk of pension, life certificate or government schemes.", "बुज़ुर्गों को पेंशन, लाइफ़ सर्टिफ़िकेट या सरकारी योजना के नाम पर निशाना बनाया जाता है।", "Buzurgon ko pension, life certificate ya sarkari yojana ke naam par nishana banaya jata hai."),
            t("Tell older family members: offices never ask for money or an OTP on a call. Check with family first.", "बड़ों को बताएँ: दफ़्तर कॉल पर पैसे या ओटीपी नहीं माँगते। पहले परिवार से पूछें।", "Badon ko batayein: daftar call par paise ya OTP nahi maangte. Pehle family se poochein.")),
        theme("loan|credit card|\\bemi\\b|लोन",
            t("A quick loan or card limit is offered, but a fee must be paid first.", "जल्दी लोन या कार्ड लिमिट का ऑफ़र मिलता है, पर पहले फ़ीस माँगी जाती है।", "Jaldi loan ya card limit ka offer milta hai, par pehle fees maangi jaati hai."),
            t("A real lender never asks for a fee before paying out. Use only RBI-registered lenders.", "असली ऋणदाता पैसे देने से पहले फ़ीस नहीं माँगता। सिर्फ़ आरबीआई-पंजीकृत ऋणदाता चुनें।", "Asli lender paise dene se pehle fees nahi maangta. Sirf RBI-registered lender chunein.")),
        theme("threat|threaten|\\bkill\\b|warrant|धमकी|धमकाया",
            t("They scare you with threats and rush you so that you cannot think.", "वे धमकी देकर जल्दबाज़ी कराते हैं ताकि आप सोच न सकें।", "Woh dhamki dekar jaldbaazi karwate hain taaki aap soch na sakein."),
            t("Stop. No real authority threatens or rushes you on a call. Hang up and ask family.", "रुकें। कोई असली अधिकारी कॉल पर धमकाता या जल्दी नहीं मचाता। कॉल काटें और परिवार से पूछें।", "Rukein. Koi asli adhikari call par dhamkata ya jaldi nahi machata. Call kaatein aur family se poochein.")),
    )

    private val GENERIC_SCRIPT = t("The story reports someone losing money to a trick that is not one of the usual types.",
        "ख़बर में किसी के ऐसे तरीके से पैसे गँवाने की बात है जो आम तरीकों में नहीं आता।",
        "Khabar mein kisi ke aise tareeke se paise ganwane ki baat hai jo aam tareekon mein nahi aata.")
    private val GENERIC_TIPS = listOf(
        t("Pause. Scammers rush you; a few minutes of thinking stops most of them.", "रुकें। ठग जल्दी मचाते हैं; कुछ मिनट सोचने से ज़्यादातर चालें नाकाम हो जाती हैं।", "Rukein. Thag jaldi machate hain; kuch minute sochne se zyadatar chaalein fail ho jaati hain."),
        t("Never share an OTP or PIN, and never install an app because someone asked.", "ओटीपी या पिन न बताएँ, और किसी के कहने पर कोई ऐप इंस्टॉल न करें।", "OTP ya PIN na batayein, aur kisi ke kehne par koi app install na karein."),
        t("Check with the bank or company on its official number, then tell a family member.", "बैंक या कंपनी से उसके आधिकारिक नंबर पर पूछें, फिर परिवार में किसी को बताएँ।", "Bank ya company se uske official number par poochein, phir family mein kisi ko batayein."),
        t("Never send money to someone you only know online, however kind they seem.", "जिसे आप सिर्फ़ ऑनलाइन जानते हैं, उसे पैसे न भेजें – वह चाहे कितना भी भला लगे।", "Jise aap sirf online jaante hain, use paise na bhejein – woh kitna bhi bhala lage."),
    )

    /**
     * Tips for [kind] in [lang]. [story] = the headlines of the trend (used only for a new / "other" scam).
     * Reviewed scams: 3 script bullets and 4 tips. New scams: 2–4 bullets and 5 tips, [Tips.generated] = true.
     */
    fun build(kind: ScamKind, lang: String, story: String): Tips {
        val k = KNOWN[kind.id]
        if (k != null) return Tips(k.script[lang] ?: k.script.getValue(TrendCatalog.EN),
            (listOf(k.extra.get2(lang)) + MORE.getValue(kind.id).map { it.get2(lang) } + oneThreeZeroZero.get2(lang)), generated = false)
        val hits = THEMES.filter { it.pattern.containsMatchIn(story) }.take(3)
        val head = story.substringBefore(". ").trim().take(110)
        val script = listOfNotNull(head.takeIf { it.isNotBlank() }?.let { "📰 “$it”" }) +
            if (hits.isEmpty()) listOf(GENERIC_SCRIPT.get2(lang)) else hits.map { it.script.get2(lang) }
        val tips = (hits.map { it.tip.get2(lang) } + GENERIC_TIPS.map { it.get2(lang) }).distinct().take(4) + oneThreeZeroZero.get2(lang)
        return Tips(script, tips, generated = true)
    }

    /**
     * The text the tips of a new scam are made from: the one incident the scam is about (the one the news calls a new method,
     * else the one with most victims) – not every story of the trend, which can be about different tricks.
     */
    fun storyOf(incidents: List<Incident>): String {
        val src = incidents.filter { it.newMethod }.ifEmpty { incidents }.maxByOrNull { it.victims } ?: return ""
        return (listOf(src.title) + src.headlines + src.trick).filter { it.isNotBlank() }.distinct().joinToString(". ")
    }

    // ---- tip of the day (home screen) ----
    private val EXTRA_DAILY = listOf(
        t("Scammed? Call 1930 within the first hour – the money can often be frozen.", "ठगी हो जाए तो पहले घंटे में 1930 पर कॉल करें – पैसा अक्सर रोका जा सकता है।", "Thagi ho jaye to pehle ghante mein 1930 par call karein – paisa aksar roka ja sakta hai."),
        t("Before you forward a scary message, check it in ScamShield first.", "डरावना मैसेज आगे भेजने से पहले ScamShield में जाँच लें।", "Daravna message aage bhejne se pehle ScamShield mein check kar lein."),
        t("Tell one family member about a scam today – elders are targeted the most.", "आज परिवार में किसी एक को ठगी के बारे में बताएँ – बुज़ुर्ग सबसे ज़्यादा निशाने पर होते हैं।", "Aaj family mein kisi ek ko thagi ke baare mein batayein – buzurg sabse zyada nishane par hote hain."),
        t("Pause before you pay: a real offer is still there after five minutes.", "पैसे देने से पहले रुकें: असली ऑफ़र पाँच मिनट बाद भी वहीं रहता है।", "Paise dene se pehle rukein: asli offer paanch minute baad bhi wahin rehta hai."),
    )

    /** One short tip per day, rotating through the reviewed one-line tips of the six scams and four general ones. */
    fun tipOfDay(lang: String, dayNumber: Int): String {
        val all = TrendCatalog.kinds.map { (it.cards[lang] ?: it.cards.getValue(TrendCatalog.EN)).tip } + EXTRA_DAILY.map { it.get2(lang) }
        return all[Math.floorMod(dayNumber, all.size)]
    }
}
