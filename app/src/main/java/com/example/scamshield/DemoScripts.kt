package com.example.scamshield

/**
 * Ready-made demo calls, one per scam type (English, Hindi, Hinglish), plus normal calls.
 * The scam lines are NOT in the AI's training data, so the demo is a fair test.
 * Play one from the dropdown: lines appear one by one like live speech-to-text.
 */
object DemoScripts {
    val all: Map<String, List<String>> = linkedMapOf(
        "Digital arrest (fake police)" to listOf(
            "Hello, I am calling from FedEx courier service.",
            "A parcel in your name has been stopped at Mumbai customs.",
            "It contains illegal items and drugs. I am connecting you to cyber crime police.",
            "This is the inspector speaking. A money laundering case has been registered against you.",
            "You are under digital arrest. Do not disconnect and don't tell anyone in your family.",
            "To clear your name, transfer the amount to this safe account immediately.",
            "Also tell me the OTP you just received on your phone."
        ),
        "Guaranteed high returns (Ponzi)" to listOf(
            "Good morning sir, I am a wealth manager from Prime Growth Capital.",
            "We have a special plan where your money doubles in just thirty days.",
            "You get five percent profit every day, and there is no risk at all.",
            "Even if the market crashes, your principal is fully protected by the company.",
            "Many retired teachers in Mumbai have already invested their savings with us.",
            "Just transfer fifty thousand rupees today and see the profit from tomorrow."
        ),
        "Withdrawal fee (fake trading app)" to listOf(
            "Congratulations madam, your trading account now shows a profit of six lakh rupees.",
            "To withdraw it to your bank, you first need to pay a processing tax of eighteen percent.",
            "This tax cannot be cut from the profit, you must deposit it separately.",
            "After the tax, there is also a small anti fraud verification charge.",
            "Once you pay, the full amount will be released within two hours.",
            "If you do not pay today, your account and profit will be frozen."
        ),
        "Recruiting friends (Ponzi / MLM)" to listOf(
            "Hi, I am calling about a great income opportunity from home.",
            "You join with just ten thousand rupees as a starting member.",
            "Then add five friends under you and earn commission on their investment.",
            "When they bring more people, you earn from them as well, it keeps growing.",
            "Our diamond members earn three lakh rupees a month without any job.",
            "Share my referral code with your relatives and society group today."
        ),
        "Urgency (only few slots left)" to listOf(
            "Sir, I am calling with a very special investment offer for selected customers.",
            "Only three slots are left in this batch and many people are waiting.",
            "The offer closes tonight at twelve, after that the amount will double.",
            "Please do not take time to think, decide in the next ten minutes.",
            "Send the payment now and share the screenshot to confirm your slot.",
            "If you miss this chance, it will never come back."
        ),
        "Private group / unofficial app" to listOf(
            "Hello, I saw you are interested in the stock market.",
            "Join our private Telegram VIP group where our expert gives daily sure shot tips.",
            "For trading, do not use your normal broker, they hide the real profit.",
            "Download our special app from the link I send, it is not on the Play Store.",
            "Register with your PAN card and bank details, then deposit money in the app wallet.",
            "Delete this chat after joining, our group is invite only."
        ),
        "Fake proof (screenshots, 'SEBI expert')" to listOf(
            "Our mentor is a SEBI certified expert who regularly appears on business news channels.",
            "I am sending you screenshots of members who earned two lakh rupees in one day.",
            "See this bank statement, one housewife made ten lakh rupees in a month.",
            "Here is our government approval certificate and our office photo in Dubai.",
            "Our expert has a ninety nine percent success rate, everyone in the group is earning.",
            "Start with a small amount, after you see the profit you can invest more."
        ),
        "Too-cheap plot (no papers)" to listOf(
            "Sir, we have plots near the new Navi Mumbai airport at a very low price.",
            "The market rate is twenty lakh, but we are giving it for only six lakh.",
            "Pay a token amount of twenty thousand today to book it, only four plots left.",
            "The RERA number is still in process, but booking is open now.",
            "There is no need to visit the site, I will send photos on WhatsApp.",
            "Transfer the advance to my personal account, documents will come after full payment."
        ),
        "Fake SEBI number (live check)" to listOf(
            "Hello sir, I am calling from Zentrix Wealth Advisors, a SEBI registered investment adviser.",
            "Our SEBI registration number is INA999999901, you can check it.",
            "We give guaranteed returns of ten percent every month with zero risk.",
            "Just transfer one lakh rupees to our company account today to reserve your slot."
        ),
        "Revoked RERA project (live check)" to listOf(
            "Sir, we have a two BHK flat in a ready project at a special discounted price.",
            "Our MahaRERA registration number is P51800007086, everything is approved.",
            "Only three flats are left at this rate, the offer closes tonight.",
            "Pay the booking amount of fifty thousand today to my personal account to block it."
        ),
        "हिंदी: डिजिटल अरेस्ट कॉल" to listOf(
            "हैलो, मैं डीएचएल कूरियर कंपनी से बात कर रहा हूँ।",
            "आपके नाम से ताइवान भेजा गया एक पैकेट कस्टम विभाग ने रोक लिया है।",
            "उसमें नशीले पदार्थ मिले हैं, आपकी कॉल मुंबई पुलिस को जोड़ी जा रही है।",
            "मैं इंस्पेक्टर बोल रहा हूँ, आपके खिलाफ मनी लॉन्ड्रिंग का मामला बना है।",
            "आप डिजिटल अरेस्ट में हैं, फोन बंद मत कीजिए और किसी रिश्तेदार को मत बताइए।",
            "जांच के लिए अपने बैंक का सारा पैसा तुरंत हमारे खाते में भेजिए।"
        ),
        "हिंदी: पैसा डबल स्कीम" to listOf(
            "नमस्कार जी, मैं एक निवेश कंपनी से बोल रही हूँ।",
            "हमारी योजना में आपका पैसा एक महीने में दोगुना हो जाता है।",
            "रोज़ चार प्रतिशत मुनाफा मिलता है और नुकसान का कोई डर नहीं है।",
            "आपके मोहल्ले के कई बुज़ुर्ग अपनी पेंशन लगा चुके हैं।",
            "आज ही बीस हज़ार रुपये भेजिए, कल से कमाई शुरू।"
        ),
        "Hinglish: WhatsApp trading group" to listOf(
            "Hi dear, maine tumhara number stock market group mein dekha.",
            "Hamare premium Telegram group mein expert roz pakke tips deta hai.",
            "Mere saath judne ke baad maine 3 hafte mein 4 lakh kamaye, screenshot dekho.",
            "Ye special app ka link hai, Play Store wala nahi, usme profit zyada milta hai.",
            "Shuru mein sirf 10 hazaar daalo, phir withdraw karke khud check karo."
        ),
        "Hinglish: sasta plot booking" to listOf(
            "Sir Panvel mein highway ke paas NA plot available hai.",
            "Market rate 25 lakh hai par aapko sirf 8 lakh mein de denge.",
            "Aaj 25 hazaar token bhar do, sirf 2 plot bache hain.",
            "Papers aur registry baad mein ho jayegi, abhi visit ki zaroorat nahi.",
            "Payment mere personal UPI pe kar do, company ka account update ho raha hai."
        ),
        "NORMAL: friends talking" to listOf(
            "Hey, are we still meeting at the library at four?",
            "I finished the physics assignment, I will send you my notes.",
            "Also bring your calculator, we have the calculus test tomorrow.",
            "Okay see you, bye."
        ),
        "NORMAL: genuine mutual fund call" to listOf(
            "Hello, I am calling from your mutual fund distributor regarding your SIP.",
            "Your monthly SIP of three thousand rupees will be debited on the fifth.",
            "The fund has done well over five years, but returns are not guaranteed.",
            "Mutual fund investments are subject to market risks, please read all scheme documents.",
            "You can check everything on the official AMC website or app. Thank you."
        ),
        "NORMAL: genuine property visit" to listOf(
            "Hello, this is the sales office of the housing project you enquired about.",
            "The project RERA registration number is on our brochure, you can verify it on MahaRERA.",
            "You can visit the site on Sunday with your family and see the sample flat.",
            "Please bring your lawyer to check the title documents before booking.",
            "All payments are made by cheque to the company account, and the agreement is registered."
        ),
        "NORMAL हिंदी: परिवार की कॉल" to listOf(
            "हैलो बेटा, कैसे हो? पढ़ाई कैसी चल रही है?",
            "इस रविवार को मामा जी के घर पूजा है, तुम भी आ जाना।",
            "आते वक्त मिठाई की दुकान से एक किलो लड्डू ले आना।",
            "ठीक है, ध्यान रखना, शाम को फोन करना।"
        ),
        "NORMAL Hinglish: bank branch call" to listOf(
            "Namaste sir, main aapke bank ki Andheri branch se bol rahi hoon.",
            "Aapka fixed deposit next week mature ho raha hai.",
            "Aap chahein toh branch aake renew kar sakte hain ya app se bhi kar sakte hain.",
            "Bank kabhi bhi call pe OTP ya PIN nahi maangta, dhyan rakhiyega.",
            "Thank you sir, aapka din shubh ho."
        ),
    )

    /**
     * Pretend caller number for each demo (marked "demo" on screen), so the scam-number check can be shown
     * without a real call. Scams: ordinary mobile numbers or a foreign number; genuine bank / fund calls:
     * the official 1601 series.
     */
    fun callerFor(name: String): String = when {
        name.startsWith("Hinglish: WhatsApp") -> "+855 12 345 678"
        name.contains("mutual fund") -> "1601000001"
        name.contains("bank branch") -> "1601000002"
        name.startsWith("NORMAL") -> "+91 98200 00001"
        else -> "+91 90000 0000" + ((all.keys.indexOf(name).coerceAtLeast(0)) % 10)
    }
}
