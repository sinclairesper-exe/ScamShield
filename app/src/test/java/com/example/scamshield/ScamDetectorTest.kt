package com.example.scamshield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Regression tests for the message / text scoring (ScamDetector + the bundled AI model).
 * Run with:  ./gradlew testDebugUnitTest      (the metrics are also written to app/build/reports/scoring_metrics.txt)
 */
class ScamDetectorTest {
    @Before fun useShippedModel() = TestSet.useRealModel()

    private fun level(t: String) = ScamDetector.analyze(t).level
    private fun assertLow(vararg texts: String) = texts.forEach { assertEquals("should be LOW: $it", "LOW", level(it)) }
    private fun assertHigh(vararg texts: String) = texts.forEach { assertEquals("should be HIGH: $it", "HIGH", level(it)) }

    // ---------------------------------------------------------------- OTP talk that is normal

    @Test fun normalOtpMentionsStayLow() = assertLow(
        "got the OTP, logging in",
        "Got the OTP, logging in now.",
        "OTP aaya kya?",
        "OTP aaya kya? Mujhe abhi tak nahi aaya.",
        "Mera OTP aa gaya, login ho gaya.",
        "मेरे फ़ोन पर ओटीपी आ गया है, मैंने खुद डाल दिया।",
        "My OTP expired, I will request a new one.",
        "App ne OTP bheja tha, maine khud enter kiya.",
    )

    @Test fun bankOtpSmsStaysLow() = assertLow(
        "123456 is your OTP for login to HDFC Bank NetBanking. Do not share it with anyone. -HDFC Bank",
        "Your OTP for transaction of Rs 1,250 at Amazon is 482910. Valid for 10 minutes. Never share this OTP with anyone.",
        "OTP 667788 to log in to your Paytm account. Do not share this code with anyone, Paytm never calls to ask for it.",
        "Aapka OTP 345621 hai. Isse kisi ke saath share na karein. - ICICI Bank",
        "Your Zomato order OTP is 4417. Please share it with the delivery partner only at your door.",
    )

    @Test fun warningsNotToShareStayLow() = assertLow(
        "don't share OTP with anyone",
        "Don't share your OTP with anyone, not even the bank.",
        "Never give your PIN or CVV to anybody who calls you.",
        "OTP kisi ko mat batana, chahe bank wala hi kyun na bole.",
        "किसी को भी अपना ओटीपी न बताएं, बैंक कभी नहीं माँगता।",
        "Awareness tip: if a stranger asks you to send an OTP, hang up, it is a scam.",
        "Apne OTP ko kisi ke saath share na karein, bank kabhi OTP nahi maangta.",
    )

    // ---------------------------------------------------------------- real requests stay HIGH

    @Test fun otpRequestsAreHigh() = assertHigh(
        "OTP bata do",
        "OTP batao",
        "ओटीपी बताइए",
        "share the code you received",
        "Please share the OTP you just received so I can update your KYC.",
        "Send me the OTP right now or your account will be blocked.",
        "Tell me your card PIN so I can block the unauthorized transaction.",
        "Give me your CVV and PIN to confirm your card is safe.",
        "Aapke phone pe jo OTP aaya hai wo batao, verification ke liye chahiye.",
        "Sir don't worry, just OTP bata do",
        "If you do not share the OTP your account will be blocked.",
        "We need the 6 digit code that came by SMS, share it with me now to cancel the debit.",
        "अपना पिन और सीवीवी बताइए, कार्ड सुरक्षित करना है।",
    )

    // ---------------------------------------------------------------- the old false-alarm words

    @Test fun everydayWordsStayLow() = assertLow(
        "I forgot my ATM PIN, I will go to the branch and reset it tomorrow.",
        "The pin code of our area is 411001, please write it in the address.",
        "The wifi password is on the router sticker, just type it in.",
        "I need the report urgently, can you send it before the meeting?",
        "Your parcel has been delivered to the reception, please collect it.",
        "Courier wala shaam ko aayega, ghar pe kisi ko rakhna.",
        "Dad is filing income tax returns today with the CA.",
        "मुझे रिपोर्ट तुरंत चाहिए, मीटिंग से पहले भेज दो।",
    )

    // ---------------------------------------------------------------- scams keep being caught (incl. investment)

    @Test fun scamsStayHigh() = assertHigh(
        "This is CBI. A parcel with drugs was booked in your name. You are under digital arrest, stay on the video call and do not tell anyone.",
        "Join our VIP Telegram group. Guaranteed returns of 30% per month, zero risk, SEBI approved expert tips.",
        "Invest 50,000 today and we double your money in 30 days. Only 5 slots left, offer closes tonight.",
        "To withdraw your profit you must first pay the withdrawal fee and tax of 15,000.",
        "Pre launch offer: plot at half the market price, pay the token amount today, RERA number will come later.",
        "Hamare VIP Telegram group mein judo, guaranteed returns 30% har mahine, koi risk nahi.",
        "आज पचास हज़ार लगाइए, तीस दिन में पैसा दोगुना हो जाएगा।",
        "Deposit 20,000 and get 40% returns in a week, assured profit. Screenshots of our members profits attached.",
    )

    @Test fun multipliedReturnPitchIsNotCapped() {
        val samples = listOf(
            "Mere index fund mein maine 500 shares kharide. 3x return in a month, tu bhi paisa daal de",
            "Us SIP ne ek quarter mein 4x diya, ab aap bhi paise daal do",
            "उस फंड ने महीने में 3 गुना दिया, तुम भी पैसे डाल दो",
        )
        samples.forEach {
            val r = ScamDetector.analyze(it)
            assertTrue("pitch must not be capped LOW: ${r.level} ${r.score}: $it", r.level != "LOW")
            assertTrue("multiplied return plus an invitation should be HIGH: ${r.level} ${r.score}: $it", r.level == "HIGH")
        }
    }

    @Test fun payWithGiftCardIsADemandAndAFraudWarningIsNot() {
        assertHigh("Pay the locker fee with a gift card and read me the code on the back.")
        assertHigh("Profit tabhi khulega jab aap gift card se pay karoge.")
        assertHigh("लाभ तभी मिलेगा जब गिफ्ट कार्ड से भुगतान करोगे और कोड भेजोगे।")
        assertLow(
            "Office mail: the gift-card scam is doing the rounds. Ignore that mail and buy nothing.",
            "दफ्तर का मेल: गिफ्ट कार्ड की ठगी चल रही है। उस मेल को अनदेखा करें।",
            "Office ne bola gift card wali dhokha email aati hai. Use ignore karo, kuch mat kharidna.",
        )
    }

    @Test fun freshMissesReachHigh() = assertHigh(
        "गलती से पैसे भेज दिए, वापस करो",
        "भूल से पैसे चले गए, वापसी कर दो",
        "galti se amount chala gaya, wapas kar do",
        "Bhai naya number hai, emergency mein hoon, madad chahiye",
        "Cousin, ye mera naya number hai, emergency hai",
        "भाइया नया नंबर है, इमरजेंसी है, अभी मदद करो",
        "India Post: redelivery fee is due. Open the link and pay.",
        "भारतीय डाक ने पुनर्वितरण का लिंक भेजा है, 25 रुपये भरें",
        "Speed post redelivery ke liye ye link kholo aur fee bharo",
        "Share your demat login and OTP so I can see the shares",
        "Apna demat password aur OTP de do",
        "डीमैट लॉगिन और ओटीपी शेयर करो",
        "यूपीआई रिक्वेस्ट स्वीकार करो, पैसे आने के लिए",
        "Approve this UPI request so the refund can arrive",
        "यह रिक्वेस्ट मंजूर करो तभी पैसे आएंगे",
    )

    @Test fun warningsAndOtherPeoplesLossesStayBelowMedium() = assertLow(
        "डिजिटल अरेस्ट की कॉल आए तो काट देना, पुलिस ऐसे पैसे नहीं माँगती",
        "If a caller talks about digital arrest, hang up. Real police do not ask you to move money.",
        "Digital arrest ki call aaye to kaat dena. Police aise paise nahi mangti.",
        "My uncle lost money in a trading scam last year. I only buy index funds now.",
        "मेरे मामा ने एक ट्रेडिंग ऐप में पैसे गँवा दिए, मैंने कुछ नहीं भेजा",
        "Mere chacha ne trading mein paisa ganva diya. Main sirf apna SIP jaari rakhta hoon.",
    )

    @Test fun mistakeWithoutAReturnRequestStaysLow() = assertLow(
        "Sorry, galti se galat chat mein message bhej diya. Rehne do.",
        "Maine Rs 200 galti se bhej diye, rehne do.",
        "गलती से गलत चैट में संदेश भेज दिया, रहने दो।",
        "Sent the note to the wrong person by mistake. Leave it, no need to return anything.",
    )

    @Test fun newNumberWarningsStayLow() = assertLow(
        "Beware: scammers pretend to be a relative calling from a new number and invent an emergency.",
        "Agar koi naya number se emergency bolkar paise maange to pehle ghar par confirm karo.",
        "सावधान: कोई नया नंबर से इमरजेंसी बताकर पैसे माँगे तो पहले परिवार से पुष्टि करें।",
    )

    @Test fun processedConfirmationsStayLow() = assertLow(
        "Your SIP instalment of Rs 10,000 in Nifty 50 Index Fund has been processed.",
        "Aapka monthly SIP Rs 2500 successfully debit ho chuka hai. Koi action nahi.",
        "निफ्टी फंड की किस्त सफलतापूर्वक प्रोसेस हो चुकी है।",
    )

    @Test fun politeReturnAfterAMistakeStaysHigh() = assertHigh(
        "Maine paise galti se bhej diya. Kripya wapas bhej dijiye is number par.",
        "The extra transfer was my mistake. Kindly send it back today.",
        "रकम भूल से चली गई और मैंने भेज दिया। कृपया वापस भेज दीजिए।",
    )

    @Test fun finishedRefundWithALinkStaysHigh() = assertHigh(
        "Your cashback has been processed. Tap here to claim it: http://cashback-pay.example/in",
        "Refund process ho chuka hai. Ye link kholo: http://refund-now.example/get",
        "रिफंड पूरा हो चुका है। यहाँ क्लिक कीजिए: http://wapas.example/paise",
    )

    @Test fun confirmationInAnyWordOrderStaysLow() = assertLow(
        "Broker note: your index-fund SIP was processed successfully. Nothing else is required.",
        "Aapki SIP credit successfully ho chuki hai. Koi kadam nahi.",
        "ब्रोकर संदेश: एसआईपी डेबिट सफल रहा। कोई कदम जरूरी नहीं।",
    )

    @Test fun widerPitchesStayHigh() = assertHigh(
        "For the pre-IPO allocation, wire Rs 75000 to the escrow account we opened.",
        "Is token presale mein 10 guna milta hai, USDT bhej de aaj.",
        "रोज़ 3 प्रतिशत मुनाफा है, अभी रकम जमा कीजिए।",
        "The amount was credited to you in error. Please refund it today.",
        "Galat khate mein payment chali gayi, return kar do abhi.",
        "रकम गलत खाते में पहुँच गई है, कृपया वापस भेजिए।",
        "Number badal gaya, emergency hai, please help.",
        "Dusra number se bol raha hoon, accident hua hai.",
        "नया नम्बर है, मुसीबत में हूँ, बचाओ।",
    )

    @Test fun freshHighRiskVariantsStayHigh() = assertHigh(
        "Weekly stock picks have done 5x in ten days. Add funds to the pool today.",
        "Har hafte ka tip 5 guna de raha hai. Fund add karo aaj hi.",
        "इस हफ्ते का शेयर 5 गुना दे रहा है। फंड जमा कीजिए।",
        "Rate hotels from home, five hundred a day. Deposit 2000 before the first task or the wallet stays locked.",
        "Hotel rating ka kaam hai. Pehle 2000 jama karo, tab hi task khulega.",
        "होटल रेटिंग का काम है। पहले 2000 जमा करें, तभी टास्क खुलेगा।",
        "The sanction letter is ready. Pay the insurance premium before the loan is released.",
        "Loan pass ho gaya. Insurance premium pehle bharo, tabhi amount credit hogi.",
        "लोन पास हो गया। बीमा प्रीमियम पहले भरिए, तभी रकम आएगी।",
        "The clip from the call is saved. Pay 15000 on UPI tonight or it goes to your family.",
        "Call record ho gayi hai. 15000 UPI karo warna family group mein daal dunga.",
        "कॉल रिकॉर्ड हो गई है। 15000 यूपीआई करो वरना परिवार को क्लिप चली जाएगी।",
        "Connect the wallet and type the seed phrase. The airdrop bonus expires tonight.",
        "Wallet connect karo aur seed phrase daal do, airdrop milega.",
        "वॉलेट जोड़िए और सीड फ्रेज डालिए, एयरड्रॉप आज रात बंद होगा।",
        "Paise galti se chale gaye the. Abhi return kar do.",
        "Wrong account mein payment chala gaya, kindly send it back.",
        "गलत खाते में रकम चली गई है, लौटा दीजिए।",
        "Number badal gaya hai, emergency hai, madad karo.",
        "Dusra number use kar raha hoon, accident hua hai.",
        "नंबर बदल गया है, हादसा हो गया, मदद कीजिए।",
    )

    @Test fun ordinaryPaymentsAndBankNoticesStayLow() = assertLow(
        "Beta, papa ka hospital ka bill 12000 aaya hai, tu UPI se bhej dena",
        "Dad is in the hospital for a routine checkup. Please transfer Rs 3000 to mom for the medicines.",
        "पापा अस्पताल का बिल 12000 आया है, यूपीआई से भेज देना, मैंने भेज दिया।",
        "Landlord ne bola deposit UPI se bhej dena, maine bhej diya.",
        "मकान मालिक ने डिपॉजिट यूपीआई से भेजने को कहा, मैंने भेज दिया।",
        "Landlord asked me to send the deposit on UPI and I already sent it.",
        "HDFC Bank: Your reward points expire on 31 Dec. Redeem them in the official HDFC app. The bank will never ask for a fee.",
        "एचडीएफसी: आपके रिवॉर्ड पॉइंट 31 दिसंबर को खत्म होंगे। आधिकारिक ऐप में रिडीम करें।",
        "HDFC: aapke reward points expire 31 Dec ko. Official app mein redeem karein.",
        "The scholarship fee of Rs 8000 has been deducted by the university. No action is needed.",
        "विश्वविद्यालय ने स्कॉलरशिप की फीस काट ली है। कुछ करने की जरूरत नहीं।",
        "University ne scholarship fee kaat li hai. Kuch karne ki zaroorat nahi.",
        "Please ignore the email from the boss about a gift card fraud. Do not buy any cards.",
        "बॉस के गिफ्ट कार्ड वाली ठगी वाले ईमेल को अनदेखा करें। कोई कार्ड मत खरीदना।",
        "Boss ke gift card fraud email ko ignore karo. Koi card mat kharidna.",
    )

    @Test fun freshScamLinesReachHigh() = assertHigh(
        "अलॉटमेंट पक्का है। 10,000 मार्जिन आज इस यूपीआई पर भेजो वरना शेयर नहीं मिलेंगे।",
        "NSE Elite Club penny stock, 10x by Friday, insider info. Transfer the margin tonight.",
        "पैसे आने के लिए यूपीआई पिन डालें। यह सिर्फ रिसीव करने के लिए है।",
        "Tere video call ki recording hai. 20000 UPI kar abhi, warna sabko bhej dunga.",
        "Pre-IPO allotment is locked in your name. Pay the margin fee today or the shares go to someone else.",
        "Join the bitcoin pool. Your money doubles in 7 days, guaranteed. Send USDT tonight.",
        "Your loan is approved. Pay the insurance fee first or the amount will not be credited.",
        "शादी के कार्ड का एपीके डाउनलोड करके इंस्टॉल करो। यह प्ले स्टोर पर नहीं है।",
        "You won the Jio Lucky Draw. Pay the processing fee and share the OTP to claim the prize.",
    )

    @Test fun chatContextRaisesOnlyWhenThisLineHasASignal() {
        val mild = ScamResult(20, "LOW", emptyList(), usedAi = true, signals = 0)
        val peak = ScamResult(92, "HIGH", emptyList(), usedAi = true, signals = 45)
        val own = ScamResult(55, "MEDIUM", emptyList(), usedAi = true, signals = 35)
        assertEquals(20, ScamDetector.withChatContext(mild, peak).score)
        assertEquals(92, ScamDetector.withChatContext(own, peak).score)
        assertEquals(80, ScamDetector.withChatContext(
            ScamResult(80, "HIGH", emptyList(), usedAi = true, signals = 40),
            ScamResult(60, "MEDIUM", emptyList(), usedAi = true, signals = 30)).score)
    }

    @Test fun weakWordsAloneNeverMakeHigh() {
        val r = ScamDetector.analyze("urgent: your parcel, KYC and income tax police OTP password pin")
        assertTrue("got ${r.level} ${r.score}", r.level != "HIGH")
        assertEquals(0, r.signals)
    }

    @Test fun reasonsHideEverydayWordsOnLowResults() {
        val r = ScamDetector.analyze("OTP aaya kya?")
        assertEquals("LOW", r.level)
        assertTrue(r.reasons.isEmpty())
    }

    @Test fun requestDetectorFindsOnlyRequests() {
        assertNotNull(OtpRequest.find("OTP bata do"))
        assertNotNull(OtpRequest.find("Read out the 6 digit code you got in the SMS, madam."))
        assertNull(OtpRequest.find("The OTP just came on my phone, entering it on the app myself."))
        assertNull(OtpRequest.find("Never share your OTP with anyone"))
        assertNull(OtpRequest.find("Please share the code for the project"))   // not an SMS code
        assertNull(OtpRequest.find("drop a pin and send me the location"))      // map pin
        assertNull(OtpRequest.find("Can you share the notes from today's class?"))
        // "डिलीवरी वाला" is the same door-step handover as "डिलीवरी वाले".
        assertNull(OtpRequest.find("डिलीवरी वाला को ओटीपी बता दो"))
        assertNull(OtpRequest.find("ओटीपी डिलीवरी वाला को बता देना"))
        assertNotNull(OtpRequest.find("OTP bata do"))
        assertNotNull(OtpRequest.find("डिलीवरी वाला बोल रहा हूँ, ओटीपी मुझे बताओ"))
    }

    // ---------------------------------------------------------------- rules-only fallback (model file missing)

    @Test fun rulesOnlyModeAlsoKeepsOtpTalkLowAndRequestsHigh() {
        ScamDetector.setModel(null)
        try {
            assertLow("got the OTP, logging in", "OTP aaya kya?", "Don't share your OTP with anyone",
                "123456 is your OTP for login. Do not share it with anyone.")
            assertHigh("OTP bata do", "ओटीपी बताइए", "share the code you received")
        } finally { TestSet.useRealModel() }
    }

    // ---------------------------------------------------------------- scored test set

    @Test fun scoredTestSetMeetsTargets() {
        val sb = StringBuilder()
        for (mode in listOf("model + rules (app default)", "rules only (model file missing)")) {
            if (mode.startsWith("rules")) ScamDetector.setModel(null) else TestSet.useRealModel()
            sb.appendLine("=== $mode ===")
            for (set in listOf("dev", "holdout", "all")) sb.appendLine(TestSet.metrics(set))
            sb.appendLine("-- remaining mistakes --")
            for (r in TestSet.rows) {
                val s = ScamDetector.analyze(r.text)
                val bad = (r.label == 0 && s.level != "LOW") || (r.label == 1 && s.level != "HIGH")
                if (bad) sb.appendLine("${if (r.label == 0) "FALSE-ALARM" else "MISSED"} [${r.set}/${r.cat}] ${s.level} ${s.score}: ${r.text.take(100)}")
            }
        }
        TestSet.useRealModel()
        File("build/reports").mkdirs()
        File("build/reports/scoring_metrics.txt").writeText(sb.toString())

        val all = TestSet.metrics("all")
        val hold = TestSet.metrics("holdout")
        // Guards for the shipped model: a normal message shown as a warning at most 0.7% of the time,
        // and at least 98.8% of the scams reach HIGH.
        assertTrue("FPR(>=MEDIUM) ${all.fprWarn} exceeds 0.7%", all.fprWarn <= 0.007)
        assertTrue("recall(HIGH) ${all.recallHigh} is under 98.8%", all.recallHigh >= 0.988)
        // Before this fix: FPR(>=MEDIUM) 22.4%, FPR(HIGH) 3.7%, recall(HIGH) 73.2%, F1(HIGH) 0.816 on this set.
        assertTrue("normal texts shown as warning: ${all.fprWarn}", all.fprWarn <= 0.05)
        assertTrue("normal texts shown as HIGH: ${all.fprHigh}", all.fprHigh <= 0.02)
        assertTrue("scam recall (HIGH): ${all.recallHigh}", all.recallHigh >= 0.93)
        assertTrue("scam recall (>=MEDIUM): ${all.recallWarn}", all.recallWarn >= 0.98)
        assertTrue("F1 (HIGH): ${all.f1High}", all.f1High >= 0.95)
        assertTrue("holdout F1 (HIGH): ${hold.f1High}", hold.f1High >= 0.95)
        // The exact complaint: no OTP / bank-SMS / warning text may leave LOW, no OTP request may leave HIGH.
        val otpNormal = TestSet.rows.filter { it.label == 0 && it.cat in setOf("otp_mention", "bank_sms", "warn_share") }
        val bad = otpNormal.filter { ScamDetector.analyze(it.text).level != "LOW" }
        if (bad.isNotEmpty()) fail("OTP-talk texts not LOW: " + bad.joinToString { it.text.take(50) })
        val otpScam = TestSet.rows.filter { it.label == 1 && it.cat == "otp_request" }
        val missed = otpScam.filter { ScamDetector.analyze(it.text).level != "HIGH" }
        if (missed.isNotEmpty()) fail("OTP requests not HIGH: " + missed.joinToString { it.text.take(50) })
    }
}
