package com.example.scamshield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Varied phrasings run through TrendRepo.ingest with the real news-model score.
 * A second pass at 92% checks that a high score does not keep background news.
 */
class ParaphraseIngestTest {
    private val now = java.time.Instant.parse("2026-11-29T00:00:00Z").toEpochMilli()

    @Before fun model() {
        TrendScorer.setModel(ScamModel.fromJson(File("src/main/assets/trend_model.json").readText(Charsets.UTF_8)))
    }

    private data class Line(val category: String, val keep: Boolean, val title: String, val desc: String = "")

    private fun kept(line: Line, pinned: Double?): Boolean {
        val list = mutableListOf<Incident>()
        val item = RssItem(line.title, line.desc, "Wire", "http://ex/${line.title.hashCode()}-${line.desc.hashCode()}-${pinned}", now)
        if (pinned == null) TrendRepo.ingest(list, listOf(item), "Pune", "Maharashtra", now)
        else TrendRepo.ingest(list, listOf(item), "Pune", "Maharashtra", now) { _ -> pinned }
        return list.isNotEmpty()
    }

    @Test fun paraphrasesGoThroughTheRealIngest() {
        val failures = mutableListOf<String>()
        for (line in LINES) {
            val text = "${line.title}. ${line.desc}"
            val story = NewsTagger.isScamStory(text)
            val p = TrendScorer.threat(text)
            val real = kept(line, null)
            val high = kept(line, 0.92)
            if (line.keep && !story) failures += "PRE-FILTER p=$p ${line.category}: ${line.title}"
            else if (line.keep && !real) failures += "DROPPED real p=$p ${line.category}: ${line.title}"
            else if (!line.keep && (real || high)) failures += "KEPT real=$real high=$high p=$p ${line.category}: ${line.title}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        for (cat in LINES.map { it.category }.distinct()) {
            val rows = LINES.filter { it.category == cat }
            assertTrue("$cat needs 6 phrasings", rows.size >= 6)
        }
    }

    companion object {
        private val LINES = listOf(
            // 1. Fake trading app around a price, and survey-link / rating-task scams.
            Line("keep-trading-survey", true, "Fake trading app quoted the gold price, and he lost Rs 80000"),
            Line("keep-trading-survey", true, "Commodity board on a fake app", "She paid Rs 50000 after the screen showed a live gold rate."),
            Line("keep-trading-survey", true, "नकली ट्रेडिंग ऐप पर सोने का भाव", "आदमी के 2 लाख रुपये उस ऐप में चले गए।"),
            Line("keep-trading-survey", true, "Gold rate dikha ke fake trading app ne Rs 30000 le liye"),
            Line("keep-trading-survey", true, "Fake survey link asked her to pay Rs 200"),
            Line("keep-trading-survey", true, "Rating task", "Fill the survey on this link and send Rs 250 to unlock the payout."),
            Line("keep-trading-survey", true, "सर्वेक्षण का लिंक", "फर्जी सर्वेक्षण खोलते ही 500 रुपये मांगे गए।"),
            Line("keep-trading-survey", true, "Hinglish survey link", "Fake survey link bheja, rating task ke liye Rs 400 maang liye."),
            Line("keep-survey-link", true, "सर्वेक्षण लिंक", "लिंक खोलते ही 400 रुपये मांगे गए।"),
            Line("keep-survey-link", true, "फर्जी सर्वेक्षण", "रेटिंग के नाम पर 350 रुपये भेजने पड़े।"),
            Line("keep-survey-link", true, "Survey link in Hindi", "सर्वेक्षण भरने को कहा और Rs 275 काट लिए।"),
            Line("keep-survey-link", true, "Online सर्वेक्षण", "Task complete karne ke liye Rs 320 bhejne pade."),
            Line("keep-survey-link", true, "Rating survey link", "The सर्वेक्षण page asked her to pay Rs 180 first."),
            Line("keep-survey-link", true, "नया सर्वेक्षण", "एक महिला से लिंक पर 600 रुपये ले लिए गए।"),

            // 2. Alert frames that name a victim who lost money.
            Line("keep-alert-victim", true, "Police alert: SIM swap, the man lost Rs 9000"),
            Line("keep-alert-victim", true, "SEBI warns", "A woman lost Rs 4 lakh after installing the fake app named in the alert."),
            Line("keep-alert-victim", true, "Bank alert: fake loan offer, and he paid Rs 15000"),
            Line("keep-alert-victim", true, "पुलिस की चेतावनी", "सिम स्वैप में एक आदमी के 12000 रुपये चले गए।"),
            Line("keep-alert-victim", true, "SEBI ne warn kiya", "Fake app se usne Rs 60000 ganwaye, alert mein naam hai."),
            Line("keep-alert-victim", true, "बैंक अलर्ट: फर्जी लोन", "महिला ने 20000 रुपये भेज दिए, चेतावनी बाद में आई।"),
            Line("keep-alert-victim", true, "Police alert", "The shopkeeper lost Rs 2 lakh after the fake app withdrawal."),
            Line("keep-alert-victim", true, "पुलिस अलर्ट", "दुकानदार के 3 लाख रुपये फर्जी ऐप में चले गए।"),
            Line("keep-alert-victim", true, "Police alert", "A shopkeeper lost lakhs after the call."),
            Line("keep-alert-victim", true, "Bank alert", "The woman lost lakhs on the loan offer they named."),

            // 3. Customs or parcel caller threatening arrest.
            Line("keep-customs-arrest", true, "Customs caller threatened arrest unless he paid the parcel fee of Rs 2000"),
            Line("keep-customs-arrest", true, "Parcel agent ne arrest ki dhamki di", "Rs 1500 maang liye, warna warrant bole."),
            Line("keep-customs-arrest", true, "गिफ्ट पार्सल", "कस्टम्स वाले ने गिरफ्तारी की धमकी दी और 3000 रुपये मांगे।"),
            Line("keep-customs-arrest", true, "Fake customs call", "He was shown an arrest warrant and sent Rs 2500 as the fee."),
            Line("keep-customs-arrest", true, "Courier parcel fee", "Caller ne jail ki dhamki dekar Rs 1800 le liya."),
            Line("keep-customs-arrest", true, "Marriage proposal gift", "Pay the customs fee of Rs 2200 or the caller said he would face arrest."),

            // 4. A study or rise-in-fraud lead that then names a victim.
            Line("keep-study-victim", true, "A study says fraud is up, and Meera lost Rs 2 lakh to a fake app"),
            Line("keep-study-victim", true, "Survey finds losses rose", "One farmer then paid Rs 30000 to the bonus caller named in the note."),
            Line("keep-study-victim", true, "अध्ययन में ठगी बढ़ी", "फिर एक आदमी के 1 लाख रुपये फर्जी ऐप में चले गए।"),
            Line("keep-study-victim", true, "Report says scam calls rose, and she lost Rs 45000"),
            Line("keep-study-victim", true, "सर्वे में खुलासा", "सीमा ने 25000 रुपये एक फर्जी कॉल पर दे दिए।"),
            Line("keep-study-victim", true, "Fraud is rising, the report says", "Ravi lost Rs 15000 to the same fake helpline the next day."),

            // 5. Rescued after paying, or one arrest while the victim is still out lakhs.
            Line("keep-rescue-or-one-arrest", true, "She paid an agent Rs 40000 for a fake job and was later rescued"),
            Line("keep-rescue-or-one-arrest", true, "Police arrested one man", "The woman had lost Rs 3 lakh in the fraud and is still waiting."),
            Line("keep-rescue-or-one-arrest", true, "फर्जी नौकरी", "उसने एजेंट को 50000 रुपये दिए, बाद में उसे बचाया गया।"),
            Line("keep-rescue-or-one-arrest", true, "One suspect giraftar", "Victim ne fraud mein Rs 2 lakh diye the, paise ab bhi bahar hain."),
            Line("keep-rescue-or-one-arrest", true, "Rescued from the shed", "He had paid Rs 60000 to a fake job agent before the raid."),
            Line("keep-rescue-or-one-arrest", true, "पुलिस ने एक को गिरफ्तार किया", "ठगी में महिला के 4 लाख रुपये अब भी बाहर हैं।"),
            Line("keep-rescue-or-one-arrest", true, "Money returned to a few", "The couple is still out Rs 5 lakh from the fake loan."),
            Line("keep-rescue-or-one-arrest", true, "कुछ को पैसे वापस मिले", "दंपति के 6 लाख रुपये फर्जी लोन में अब भी बाहर हैं।"),
            Line("keep-still-out", true, "Police arrest one suspect", "The victim is still out lakhs."),
            Line("keep-still-out", true, "Police alert", "A shopkeeper lost lakhs, officers said."),
            Line("keep-still-out", true, "Money returned to a few", "The couple is still out lakhs."),
            Line("keep-still-out", true, "एक आरोपी गिरफ्तार", "पीड़ित के लाख अब भी बाहर हैं।"),
            Line("keep-still-out", true, "पुलिस अलर्ट", "दुकानदार ने लाख गंवाए।"),
            Line("keep-still-out", true, "Kuch ko paise wapas mile", "Couple ab bhi bahar hai, lakhs gaye."),

            // 6. Plain scam headlines.
            Line("keep-plain", true, "Marriage proposal, gift parcel, customs fee of Rs 2100"),
            Line("keep-plain", true, "Fake customer care number took Rs 1800"),
            Line("keep-plain", true, "Fake insurance bonus call", "The farmer lost Rs 7000 after the caller promised a payout."),
            Line("keep-plain", true, "शादी का प्रस्ताव", "गिफ्ट पार्सल पर कस्टम्स फीस 2500 रुपये मांगी गई।"),
            Line("keep-plain", true, "Nakli customer care number se Rs 1600 kat gaye"),
            Line("keep-plain", true, "Bima bonus call", "Kisan ne Rs 9000 de diye, policy kabhi aayi nahi."),

            // 7. Index falls. A market frame beats a loss cue unless a lure or fake app is named.
            Line("drop-index", false, "Investors lost Rs 5 lakh crore as the Sensex fell"),
            Line("drop-index", false, "Nifty slipped and midcap wealth wiped", "Holders lost Rs 3 lakh crore before noon, brokers said."),
            Line("drop-index", false, "निफ्टी गिरा, निवेशकों के लाख करोड़ डूबे"),
            Line("drop-index", false, "Market cap fell", "Investors lost Rs 2 lakh crore overnight as the index slid."),
            Line("drop-index", false, "शेयर बाजार गिरा, निवेशक डूबे, लाख करोड़ स्वाहा"),
            Line("drop-index", false, "Index fell hard", "Investors lost Rs 4 lakh crore in a single session, wealth wiped."),
            Line("drop-index", false, "Investors lose Rs 4 lakh crore", "The Nifty slide wiped wealth before lunch, brokers said."),
            Line("drop-index", false, "nifty gir gaya", "investors ke 5 lakh crore doob gaye, midcap bhi gir gaya."),

            // 8. Ordinary business losses, and robberies. A loss needs a scam word.
            Line("drop-ordinary", false, "The textile mill lost Rs 40 lakh after the export order was cancelled"),
            Line("drop-ordinary", false, "Cash van robbery", "The guards lost Rs 12 lakh when the van was stopped outside the city."),
            Line("drop-ordinary", false, "दुकान लूटी गई, 2 लाख की नकदी चली गई"),
            Line("drop-ordinary", false, "Shop owner robbed", "Cash of Rs 80000 was taken from the counter overnight."),
            Line("drop-ordinary", false, "The factory lost Rs 15 lakh when the shed caught fire"),
            Line("drop-ordinary", false, "कैश वैन डकैती", "गार्ड से 5 लाख रुपये की नकदी लूट ली गई।"),

            // 9. Generic warnings with no specific victim.
            Line("drop-generic-warning", false, "Police warn citizens about lottery and OTP fraud"),
            Line("drop-generic-warning", false, "Bank alert", "Do not share an OTP. Fraud calls are rising across the state this week."),
            Line("drop-generic-warning", false, "पुलिस की चेतावनी, लॉटरी और ओटीपी ठगी से बचें"),
            Line("drop-generic-warning", false, "SEBI warns investors about scam apps in general"),
            Line("drop-generic-warning", false, "Bank ne warn kiya", "OTP mat batana, fraud badh raha hai, koi naam nahi."),
            Line("drop-generic-warning", false, "Advisory", "Lottery fraud and OTP theft are up this month, police said, with no single case."),

            // 10. Gang-arrest follow-ups with an aggregate count, not a fresh named victim.
            Line("drop-gang-arrest", false, "Gang that duped 200 people busted in a raid"),
            Line("drop-gang-arrest", false, "Police arrested the gang", "They had duped 150 people over two years, officers told reporters."),
            Line("drop-gang-arrest", false, "200 लोगों को ठगने वाला गिरोह गिरफ्तार"),
            Line("drop-gang-arrest", false, "Call-centre gang busted", "The crew had duped dozens before the raid, police said."),
            Line("drop-gang-arrest", false, "गिरोह गिरफ्तार", "सैकड़ों लोग पहले ही ठगे जा चुके थे, नया शिकार नहीं।"),
            Line("drop-gang-arrest", false, "Five arrested", "The gang duped 80 people over two years, the note said."),

            // 11. Leftover follow-ups with no new victim.
            Line("drop-leftover", false, "Consumer court ordered compensation, and no new victim was named"),
            Line("drop-leftover", false, "Survey of fraud losses", "The yearly total is higher, the study says, and no person is named."),
            Line("drop-leftover", false, "Scam compound se log bachaye", "Videsh ka shed khaali mila, aaj kisi ne pay nahi kiya."),
            Line("drop-leftover", false, "Vendor safety patch for the remote app, no fee"),
            Line("drop-leftover", false, "The regulator filed an OTP traceability proposal and billed nobody"),
            Line("drop-leftover", false, "Telecom rolled out a SIM-swap alert feature, and nobody paid"),
            Line("drop-leftover", false, "Fake officer arrested", "The impersonator case is closed and no fresh loss was reported."),
            Line("drop-study", false, "UPI fraud cases rose 40 percent, the report says, and no person is named"),
            Line("drop-study", false, "Study of UPI fraud counts", "Cases jumped, the report says, and nobody is named."),
            Line("drop-study", false, "म्यूचुअल फंड में निवेशकों के पैसे डूबे, रिपोर्ट में आंकड़ा है"),
            Line("drop-study", false, "Mutual fund fraud losses", "A report on the industry figure, with no person named."),
            Line("drop-study", false, "यूपीआई ठगी के मामले बढ़े", "अध्ययन में आंकड़ा है, कोई पीड़ित नहीं।"),
            Line("drop-study", false, "UPI fraud cases jump", "Report mein sirf count hai, koi naam nahi."),
            Line("drop-gang-arrest", false, "Gang arrested for duping people with fake loan offers", "No fresh named loss was given, only the old total."),
            Line("drop-gang-arrest", false, "Gang held over fake loan offers", "Officers named no one person still out a sum."),
            Line("drop-gang-arrest", false, "गिरोह पकड़ा गया", "फर्जी लोन ऑफर का पुराना मामला, नया नुकसान नहीं।"),
            Line("drop-gang-arrest", false, "Call-centre gang caught", "Fake loan pitches, and no fresh named loss."),
            Line("drop-gang-arrest", false, "Police arrested a loan-offer gang", "They had duped people, the old total only."),
            Line("drop-gang-arrest", false, "Loan app gang busted", "The note gives only the old total, with no new named loss."),
            Line("drop-leftover", false, "Supreme Court report on digital arrest", "The hearing noted the trend and named no new victim."),
            Line("drop-leftover", false, "Remote-app safety tips", "The vendor listed steps and nobody paid a fee."),
        )
    }
}
