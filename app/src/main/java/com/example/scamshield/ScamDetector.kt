package com.example.scamshield

import android.content.Context
import kotlin.math.roundToInt

/**
 * Decides how risky a message or typed text is.
 *
 *  1. The AI model (assets/scam_model.json) gives a first score from the wording.
 *  2. The red-flag rules explain the score AND correct it where the model is known to over- or under-react:
 *       - a real REQUEST to hand over an OTP / PIN / CVV / code is always HIGH (see [OtpRequest]);
 *       - several strong red flags together raise the score;
 *       - texts whose only signals are everyday words (OTP, pin, password, urgent, parcel, KYC, police…)
 *         without any request or strong flag are kept LOW / at most MEDIUM, so normal chat about an OTP,
 *         bank OTP SMS and "never share your OTP" warnings do not scream "scam".
 *  (If the AI model file is missing, the rule points alone are the score.)
 */
/**
 * @param weak true = an everyday word that is common in normal chat (OTP, pin, password, urgent, parcel…).
 *             Weak flags never make a text HIGH by themselves.
 */
data class Rule(val redFlag: String, val weight: Int, val patterns: List<Regex>, val weak: Boolean = false)

data class ScamResult(
    val score: Int,
    val level: String,
    val reasons: List<String>,
    val usedAi: Boolean = false,
    /** Points from STRONG red flags (a request for OTP/PIN, digital-arrest talk, guaranteed returns…).
     *  0 = only the AI's feeling or everyday words. Scam radar boosts and counts need this to be > 0. */
    val signals: Int = 0,
    /** true = the sender number is one the user reported or the community / reviewed scam list flags. */
    val flagged: Boolean = false,
)

/**
 * Finds a real request to hand over an OTP / PIN / CVV / code ("OTP bata do", "share the code you received",
 * "ओटीपी बताइए") and ignores the same words used as a warning or in normal chat:
 * "don't share your OTP", "never give your PIN", "if someone asks for your OTP…", "I will tell him at the door".
 * Works clause by clause (split at . , ! ? ; and the Hindi danda) so "Don't worry, share the OTP" still counts.
 */
object OtpRequest {
    private val I = RegexOption.IGNORE_CASE

    private val SPLIT = Regex("[.!?\\n;।]+|,\\s+|\\s[-–—]\\s")

    /** The secret being asked for. A bare "code" only counts with a hint that it is the SMS / verification code. */
    private val SECRET = Regex(
        "\\botp\\b|\\bo\\.t\\.p\\b|one.?time.?(password|pin|code)|ओटीपी|\\bcvv\\b|सीवीवी", I)
    /** A bare "pin" only counts with a hint that it is the card / bank PIN (not a map pin or a pin code). */
    private val PIN = Regex("\\bpin\\b(?!\\s?code)|पिन(?!\\s?कोड)", I)
    private val PIN_HINT = Regex(
        "\\b(card|atm|debit|credit|upi|bank|your|my|apna|aapka|ka)\\b|अपना|आपका|कार्ड|एटीएम|बैंक|का पिन", I)
    private val CODE = Regex("\\bcode\\b|कोड", I)
    private val CODE_HINT = Regex(
        "(\\d|six|four|पाँच|छह)[ -]?digit|\\bsms\\b|messages?\\b|received|\\bgot\\b|came|just|aaya|aayi|aaye|gaya|gayi|" +
            "आया|आई|आये|गया|verification|security|वेरिफिकेशन|मैसेज|screen", I)

    /** Giving the secret away: English, Hindi, Hinglish. Only the "do it now" forms, not "bheja tha" (was sent). */
    private val VERB = Regex(
        "\\b(share|tell|send|give|read(?: out)?|forward|provide|say|dictate|reveal|disclose|spell|text|whatsapp|type)\\b|" +
            "\\b(bata ?do|batao|bataiye|bataiyega|bataye|batayein|bata ?dijiye|bata ?de|bata ?dena|batana|" +
            "bhejo|bhejiye|bhejie|bhej ?do|bhej ?dijiye|bhej ?de|bhej ?dena|bhejna|" +
            "de ?do|dedo|dijiye|dijie|dena|dein|den|sunao|suna ?do|sunaiye|padh ?ke|padhkar|padho|likh ?do|likho)\\b|" +
            "बताइए|बताइये|बताईए|बताओ|बता ?दो|बता ?दीजिए|बता ?दें|बता ?देना|बताना|बताएं|बताएँ|" +
            "भेजो|भेजिए|भेजिये|भेज ?दो|भेज ?दीजिए|भेज ?दें|भेजना|" +
            "दीजिए|दीजिये|दे ?दो|दे ?दीजिए|सुनाइए|सुना ?दो|पढ़कर|पढ़िए|पढ़ो|शेयर|साझा|लिख ?दो", I)

    /** Negation that comes BEFORE the verb: don't / never / mat / nahi / न / मत / नहीं. */
    private val NEG_BEFORE = Regex(
        "\\b(never|don'?t|dont|do not|does not|doesn'?t|should not|shouldn'?t|must not|mustn'?t|cannot|can'?t|not to|no one|" +
            "mat|nahi|nahin|nhi|kabhi)\\b|(?<![\\p{L}\\p{M}])(न|मत|नहीं|कभी)(?![\\p{L}\\p{M}])", I)
    /** "share NA karein", "kisi ko NA dein": Hindi puts the "na" before the helper verb, after the main verb. */
    private val NEG_PHRASE = Regex(
        "\\bna\\s+(karein|kare|karo|dein|den|dena|bataiye|bataye|batana|batayein|bhejiye|bhejna|bhejo|do)\\b|" +
            "(?<![\\p{L}\\p{M}])न\\s+(करें|दें|बताएं|बताएँ|बताइए|दीजिए|भेजें|भेजिए)", I)
    /** Scammer pressure that LOOKS like a negation: "if you do not share the OTP your account is blocked". */
    private val COERCION = Regex("\\b(if|agar|warna|otherwise|unless)\\b.{0,12}(don'?t|do not|dont|nahi|fail)|" +
        "(अगर|वरना).{0,12}(नहीं|न )|don'?t worry|do not worry|no need to worry|chinta mat|tension mat|ghabra(o|iye) mat|डरिए मत|चिंता मत", I)
    /** "If a stranger asks you for your OTP, hang up" – a warning, not a request. */
    private val CONDITIONAL_ASK = Regex(
        "\\b(if|whenever|when|agar|jab)\\b[^,]{0,60}\\b(ask|asks|asked|asking|demand|demands|maang\\w*|mange|mangta)\\b|" +
            "(अगर|जब)[^,]{0,60}(माँग|मांग)", I)
    /** The speaker hands over his own code / reports what happened: "I will tell him at the door", "maine khud enter kiya". */
    private val FIRST_PERSON = Regex(
        "\\b(i will|i'll|i am|i have|i did|i always|myself|khud|maine|main\\b.{0,25}(dunga|dungi)|dunga|dungi)\\b|" +
            "खुद|मैंने|दूँगा|दूंगा|दूँगी|दूंगी", I)
    /** A question about the past: "did you share the OTP?". */
    private val PAST_QUESTION = Regex("\\b(did|have|has|had|was|were)\\b.*\\?|\\b(kya|क्या)\\b.*(diya|di\\b|bheja|bataya|दिया|भेजा|बताया)", I)

    /** Handing a delivery OTP to the delivery person at the door is how real deliveries work. */
    private val DELIVERY = Regex(
        "delivery (partner|agent|executive|person|boy|guy|man|rider)|\\brider\\b|at (your )?door|doorstep|" +
            "डिलीवरी (पार्टनर|एजेंट|वाले|वाला)|delivery (wale|wala)", I)

    private val PRONOUN = Regex("\\b(it|this|that|them|those|wo|woh|ise|usse|use|isse)\\b|वह|उसे|इसे|इसको|उसको", I)

    /** The matched words of the first real request in [text], or null if there is none. */
    fun find(text: String): String? {
        var carried: MatchResult? = null      // a secret named in the previous clause ("we need the code, share it with me")
        for (raw in SPLIT.split(text)) {
            val clause = raw.trim()
            if (clause.length < 4) continue
            val own = SECRET.find(clause)
                ?: PIN.find(clause)?.takeIf { PIN_HINT.containsMatchIn(clause) }
                ?: CODE.find(clause)?.takeIf { CODE_HINT.containsMatchIn(clause) }
            val verb = VERB.find(clause)
            val secret = own ?: (if (verb != null && PRONOUN.containsMatchIn(clause)) carried else null)
            carried = if (own != null && verb == null) own else null
            if (secret == null || verb == null) continue
            val coerced = COERCION.containsMatchIn(clause)
            val reasoned = if (coerced) COERCION.replace(clause, " ") else clause
            val v = VERB.find(reasoned)
            val neg = NEG_BEFORE.find(reasoned)
            if (NEG_PHRASE.containsMatchIn(reasoned)) continue
            if (neg != null && (v == null || neg.range.first < v.range.first)) continue
            if (CONDITIONAL_ASK.containsMatchIn(clause)) continue
            if (FIRST_PERSON.containsMatchIn(clause)) continue
            if (DELIVERY.containsMatchIn(clause)) continue
            if (PAST_QUESTION.containsMatchIn(clause)) continue
            return clause.take(60)
        }
        return null
    }
}

object ScamDetector {

    private var model: ScamModel? = null

    /** Load the AI model once (called from the screen and the background service). */
    fun init(context: Context) {
        if (model != null) return
        model = try {
            ScamModel.load(context.applicationContext)
        } catch (e: Exception) {
            null // falls back to rules-only mode
        }
    }

    /** For JVM unit tests: use this model (or null = rules only) instead of loading one from the assets. */
    fun setModel(m: ScamModel?) { model = m }

    private fun p(vararg patterns: String) =
        patterns.map { Regex(it, RegexOption.IGNORE_CASE) }

    private val rules = listOf(
        // ---- strong flags: scammers say these; normal chat rarely does ----
        Rule("Pretends to be police / government agency", 30, p(
            "\\bcbi\\b", "narcotics", "enforcement directorate", "\\bED (officer|team)\\b",
            // "I am / this is / calling from <agency>" (but not "I am at the police station")
            "\\b(i am|i'm|this is|calling from|speaking from|we are from|main)\\s+(?!at\\b)(an?\\s+|the\\s+|from\\s+|with\\s+)?" +
                "((?!at\\b)\\w+\\s+){0,2}(police|inspector|customs|trai|rbi|income tax|cyber ?(cell|crime))\\b(?!\\s+(station|office|verification|portal))",
            // Hindi / Hinglish
            "सीबीआई", "साइबर क्राइम", "नारकोटिक्स", "ईडी अधिकारी", "प्रवर्तन निदेशालय",
            "(पुलिस|इंस्पेक्टर|कस्टम्स).{0,15}(से बोल|बोल रहा|बोल रही)"
        )),
        Rule("'Digital arrest' / legal threat", 40, p(
            "digital(ly)? arrest", "arrest warrant", "(will|going to) be arrested", "or you will be arrested",
            "case (has been )?(registered|filed) against you", "money laundering", "fir against you",
            "(investigated|investigation) (by|of) (the )?(ed|cbi|enforcement|police|cyber)",
            // Hindi / Hinglish
            "डिजिटल अरेस्ट", "गिरफ्तार", "giraftaa?r", "giriftaa?r", "मनी लॉन्ड्रिंग", "वारंट", "एफआईआर", "case darj", "केस दर्ज",
            "जाँच में हैं", "investigation mein"
        )),
        Rule("Asks for money to be sent or moved", 30, p(
            "transfer (the )?(money|amount|funds|\\w+ payment)", "transfer (all )?(your )?savings", "safe account",
            "pay (a |the )?(\\w+ )?(fine|fee|penalty)", "(fine|penalty) (bharo|bhejo|jama)", "जुर्माना",
            "(buy|send|kharido).{0,20}gift cards?", "gift cards?.{0,25}(code|kharido|bhejo)",
            "refundable deposit", "security deposit into",
            // Hindi / Hinglish
            "(पैसे|पैसा|रकम|राशि).{0,25}(ट्रांसफर|भेज|डाल)", "खाते में (डाल|ट्रांसफर|जमा)", "(paise|paisa) (bhejo|bhej do|daal do|transfer karo)", "transfer karo", "एफडी तोड़", "fd tod", "सेफ़ अकाउंट", "सेफ अकाउंट"
        )),
        Rule("Asks for your UPI PIN / bank details", 35, p(
            "(enter|type|put|daal\\w*|dalo)\\w* (your |apna )?(upi )?pin", "upi pin (daal|dalo|enter|bata|bhej)\\w*",
            "(enter|share|send|give) (your )?(bank|card|account|debit|credit) (details|number)",
            "(यूपीआई|upi) ?पिन (डालिए|डालें|डालो|बताइए)", "पिन डालिए"
        )),
        Rule("Asks to install an app / share screen", 35, p(
            "anydesk", "teamviewer", "quick ?support", "screen ?shar", "install (this|an|the) app",
            "download (this|the) app", "\\bapk\\b",
            // Hindi / Hinglish
            "एनीडेस्क", "स्क्रीन शेयर", "screen share kar", "ऐप डाउनलोड कीजिए", "app download karo"
        )),
        Rule("Rushes you (limited time / last chance)", 15, p(
            "within (\\d+|one|two|24) (minutes|hours)", "last chance",
            "only (\\d+|one|two|three|four|five|few|ten) (slots?|plots?|seats?)( are)? left", "slots? (are )?left",
            "offer closes", "closes tonight", "once in a lifetime", "decide (now|in the next)",
            "will never (come back|get this)", "do not (waste time|take time)",
            // Hindi / Hinglish
            "(\\d+|दो|तीन|चौबीस) घंटे में", "(\\d+|do|teen) ghante mein", "स्लॉट बचे", "slots? bache", "आज रात तक", "aaj raat tak", "मौका दोबारा नहीं", "mauka dobara nahi", "jaldi decide"
        )),
        Rule("Threatens to block account / SIM", 20, p(
            "account (will be )?(blocked|suspended|frozen|closed)",
            "sim (card )?(will be )?(blocked|deactivated)",
            // Hindi / Hinglish
            "ब्लॉक हो जाएगा", "बंद (हो जाएगा|कर दिया जाएगा)", "block ho jayega", "band ho jayega", "deactivate ho jayega", "फ्रीज़"
        )),
        Rule("Demands secrecy / stay on call", 25, p(
            "don'?t (tell|inform) (anyone|your family)", "do not (disconnect|cut the call)", "do not leave the (video )?call",
            "stay on (the )?(call|video)", "keep (this|it) (secret|confidential)", "keep this case confidential",
            // Hindi / Hinglish
            "किसी को (कुछ )?(मत|न) बता", "kisi ko (kuch )?mat bata", "कॉल मत काट", "call mat kaat", "गोपनीय", "ghar walon ko .{0,30}mat batana", "परिवार को .{0,30}मत बता",
            "कॉल पर बने रहिए", "call par bane rahiye", "do not disconnect"
        )),
        Rule("Drugs / illegal-items parcel story", 25, p(
            "drugs", "illegal items", "ड्रग्स"
        )),
        Rule("Promises guaranteed / very high returns", 35, p(
            "guaranteed? (returns?|profit|income)", "assured (returns?|profit|income)", "fixed returns?",
            "(double|triple) (your|the) money", "money will double", "\\d+ ?(%|percent) (return |profit )?(per|every|a) (day|week|month)",
            "\\d+ ?(%|percent) (daily|weekly|monthly)", "returns? (are |is )?guaranteed",
            "\\d+ ?% (returns?|profit) in (a|one|\\d+) (day|week|month)",
            "(zero|no) risk", "never (lose|loses)", "sure ?shot", "multibagger", "100% accura",
            // Hindi / Hinglish
            "डबल हो जाएगा", "दोगुना", "कोई रिस्क नहीं", "koi risk nahi", "double ho jayega", "paisa double", "full guarantee", "फिक्स रिटर्न", "fixed return", "(\\d+|पाँच|सात|तीस|बीस) प्रतिशत (हर|रोज़)",
            "गारंटीड", "guaranteed (returns|profit)", "returns? pao", "(\\d+) ?(%|percent) (returns?|profit) (har|pao)", "मुनाफ़ा मिलेगा", "profit milega", "सौ प्रतिशत सटीक"
        )),
        Rule("Asks for a fee to withdraw / unlock profit", 35, p(
            "(pay|deposit).{0,40}(to|before you can) (withdraw|unlock|release)", "withdrawal (fee|charge|tax)",
            "(tax|fee|charge)s? (first )?to withdraw", "upgrade fee", "(verification|compliance|conversion|clearance) (fee|charge)",
            "recharge .{0,20}to complete", "must (first )?pay .{0,30}(fee|tax)",
            "pay (the )?(tax|fees?|charges?|processing fee) (first|to claim|to receive)", "processing fee",
            // Hindi / Hinglish
            "निकालने के लिए.{0,40}(फीस|टैक्स|चार्ज)", "nikalne ke liye.{0,40}(fee|tax|charge)", "withdraw karne ke liye.{0,40}(fee|tax|charge)",
            "विड्रॉल फीस", "withdrawal fees", "वेरिफिकेशन फीस", "verification fee", "(fee|tax|charge) (pehle )?bhar", "clearance fee", "registration fee", "रजिस्ट्रेशन फीस", "रजिस्ट्रेशन शुल्क"
        )),
        Rule("Recruit friends / referral income (Ponzi sign)", 25, p(
            "(add|bring|invite|refer) .{0,20}(friends|people|relatives|members)", "referral (bonus|income)",
            "commission on", "build your team", "passive income", "multi ?level",
            // Hindi / Hinglish
            "दोस्तों को जोड़", "doston ko add", "commission kamao", "team banao", "ज़्यादा लोग लाएँगे"
        )),
        Rule("Moves you to private group or unofficial app", 25, p(
            "telegram (vip )?group", "whatsapp vip group", "vip group", "not on the play ?store", "premium members only",
            "personal (upi|account)", "institutional (trading )?account", "premium (whatsapp )?(vip )?group",
            // Hindi / Hinglish
            "टेलीग्राम (वीआईपी |प्रीमियम )?ग्रुप", "प्ले स्टोर पर नहीं", "play store pe nahi", "पर्सनल खाते", "personal account mein", "वीआईपी ग्रुप", "vip group"
        )),
        Rule("Fake proof / big claims (screenshots, 'SEBI expert')", 25, p(
            "screenshots? of (members|people|profits?)", "profit screenshots?",
            "sebi (certified|approved) (expert|advisor|mentor)", "government approv(ed|al)",
            "success rate", "testimonials", "bank statements? of (our )?members", "appears? on (tv|business)",
            // Hindi / Hinglish
            "screenshots dekho", "सेबी सर्टिफाइड", "sebi certified", "सरकार से मंज़ूर", "government approved scheme", "टीवी पर भी आते"
        )),
        Rule("Risky property deal (no papers / no RERA / pay today)", 30, p(
            "rera (number |registration )?(is )?(still )?(in process|will come later)",
            "no need to visit", "documents? (will come )?(only )?after (full )?payment",
            "no paperwork", "not registered under rera", "papers? (after|later)", "registry later",
            "(token|booking|advance) amount (today|now|tonight)", "half the market price", "pre ?launch offer",
            // Hindi / Hinglish
            "आधे दाम", "aadhe daam", "कागज़ात .{0,30}बाद", "papers .{0,30}baad", "रेरा नंबर अभी प्रोसेस", "rera number abhi process", "साइट देखने की ज़रूरत नहीं", "site dekhne ki zaroorat nahi", "रजिस्ट्री बाद",
            "रेरा नंबर.{0,10}प्रोसेस में"
        )),
        Rule("Too-good-to-be-true offer", 20, p(
            "lottery", "you have won", "\\bprize\\b", "part ?time job", "double your money", "earn \\d+ daily", "task job",
            // Hindi / Hinglish
            "लॉटरी", "घर बैठे", "ghar baithe", "roz \\d+ kamao", "रोज़ .{0,10}कमाइए"
        )),
        Rule("Fake KYC / SIM block", 25, p(
            "\\bkyc\\b.{0,60}(expire|expired|block|update (immediately|now)|link)", "(expire|expired|block|link|update).{0,60}\\bkyc\\b",
            "केवाईसी.{0,40}(एक्सपायर|ब्लॉक|लिंक|अपडेट)", "(एक्सपायर|ब्लॉक|लिंक|अपडेट).{0,40}केवाईसी",
            "sim .{0,30}(deactivat|block)", "सिम .{0,30}बंद", "(call|contact) this number", "is number par call"
        )),

        // ---- more Indian scam types (Chakshu families). One clear hit is enough for a loud warning. ----
        Rule("UPI collect, QR-to-receive, or a personal handle", 45, p(
            "upi collect", "collect request", "कलेक्ट रिक्वेस्ट",
            "(यूपीआई|upi).{0,12}रिक्वेस्ट.{0,40}(स्वीकार|मंजूर|accept|approve|पैसे)",
            "(approve|accept).{0,25}(this |the )?(upi )?request",
            "रिक्वेस्ट.{0,20}(स्वीकार करो|स्वीकार करें|मंजूर करो|accept karo)",
            "(scan|स्कैन).{0,25}(qr|क्यूआर).{0,40}(receive|credit|refund|paise aa|पैसे आ)",
            "(enter|type|daal|डाल).{0,16}(upi |यूपीआई )?(pin|पिन).{0,40}(receive|credit|aayega|milega|aa jay|पाने|मिल)",
            "(pin|पिन).{0,12}(daal|enter|डाल).{0,30}(receive|aa jay|milega|पैसे आ)",
            "(पैसे आने|paise aane).{0,25}(यूपीआई पिन|upi pin)",
            "(galti|bhool|galat|mistake|mistaken|error|wrong(ly)?|गलत|गलती|भूल|त्रुटि).{0,80}(wapas\\s*(kar|bhej)|वापस\\s*(कर|भेज)|वापसी\\s*कर|लौटा\\s*(दीज|दो|कर)|please refund|kindly refund|refund it|return kar|send (it )?back|bhej\\s*dijiy\\w*|भेज\\s*दीज)",
            "(please refund|kindly refund|wapas kar|return kar|वापस भेज|वापस कर|लौटा दीज).{0,40}(galti|bhool|mistake|error|wrong|गलत|गलती|भूल)",
            "(wrong|गलत).{0,25}(account|खाते|खाता).{0,50}(return kar|refund|wapas kar|वापस भेज|वापस कर|लौटा|send (it )?back)",
            "scratch ?card.{0,40}(pin|prize|इनाम)",
            "payment screenshot", "पेमेंट स्क्रीनशॉट",
            "[a-z0-9._-]{3,}@(okaxis|okhdfcbank|okicici|oksbi|paytm|ybl|ibl|axl)\\b",
            "(refund|cashback|रिफंड|कैशबैक).{0,80}(processed|completed|process ho|credited|सफल|पूरा हो|पूरी हो).{0,80}(click|tap|https?://|\\blink\\b|लिंक|क्लिक|receive|claim)",
            "(refund|cashback|रिफंड|कैशबैक).{0,60}(click|tap|https?://|लिंक|क्लिक|receive|claim)",
            "(click here|tap here|https?://).{0,80}(refund|cashback|रिफंड|receive it|claim it)"
        )),
        Rule("Task job, mule account, or a fee before the work starts", 45, p(
            "prepaid task", "प्रीपेड टास्क",
            "(registration|joining|portfolio) fee", "रजिस्ट्रेशन फीस", "प्रोसेसिंग फीस",
            "(task|rating|reel|like|रेटिंग).{0,50}(fee|deposit|jama|जमा).{0,40}(unlock|start|lock|पहले|pehle|task|टास्क)",
            "(deposit|jama|जमा).{0,40}(task|unlock|lock|टास्क)",
            "rent (your |my |apna )?(bank )?account", "खाता.{0,24}किराए", "account .{0,12}rent",
            "(data entry|work from home).{0,40}(penalty|deposit)",
            "(overseas|foreign) job.{0,30}(visa fee|agent)",
            "(विदेशी नौकरी|visa file).{0,40}(फीस|fee|एजेंट|agent)",
            "(internship|इंटर्नशिप).{0,40}(deposit|fee|स्टाइपेंड खाता)",
            "(modelling|modeling|audition).{0,30}(registration fee|portfolio)",
            "franchise.{0,30}(registration fee|guaranteed income)", "फ्रैंचाइज़",
            "(mobile tower|मोबाइल टावर|छत).{0,50}(rent|token|roof|छत|टोकन|किराया|यूपीआई|upi)"
        )),
        Rule("Utility cut-off, fake subsidy, or a fee on a government scheme", 45, p(
            "(bijli|electricity|power|बिजली).{0,50}(disconnect|cut off|kaat|काट)",
            "(lpg|indane|इंडेन).{0,40}(subsidy|bonus|सब्सिडी|बोनस).{0,30}(fee|link|hold|रुका|फीस|लिंक)",
            "(lic|एलआईसी).{0,30}(bonus|maturity).{0,30}(fee|link|processing)",
            "(pm-?kisan|पीएम किसान).{0,40}(fee|link|held|रुकी)",
            "(customer care|कस्टमर केयर).{0,40}(anydesk|screen share|स्क्रीन शेयर)",
            "refund agent", "रिफंड एजेंट"
        )),
        Rule("Fake tax notice, Aadhaar block, or SIM block in hours", 45, p(
            "(income tax|gst|इनकम टैक्स|जीएसटी).{0,40}(notice|penalty|raid|जुर्माना|नोटिस)",
            "(aadhaar|aadhar|आधार).{0,40}(misuse|blocked|दुरुपयोग|ब्लॉक)",
            "(sim|सिम).{0,25}(block|बंद).{0,25}(hour|घंटे|2 ghante)",
            "(trai|dot).{0,40}(sim|सिम).{0,30}(block|link|otp)"
        )),
        Rule("Customs parcel held, or India Post fee link", 45, p(
            "(customs|fedex|कस्टम्स).{0,40}(duty|clearance|detained|drugs|रोक|ड्यूटी)",
            "(parcel|पार्सल).{0,30}(drugs|ड्रग्स|customs duty|clearance fee)",
            "(india post|भारतीय डाक|speed post).{0,70}(redeliver|पुनर्वितरण|fee|शुल्क|रुपये|rs\\.? ?\\d+|held).{0,40}(link|लिंक|click|क्लिक|pay|भर)",
            "(india post|भारतीय डाक|speed post).{0,60}(link|लिंक).{0,40}(fee|pay|रुपये|भर|bhar|शुल्क)"
        )),
        Rule("Demands payment with a gift card", 45, p(
            "(?<!not )(?<!never )pay with (a |the )?gift cards?",
            "payment with gift cards?", "gift cards? se pay",
            "गिफ्ट कार्ड से (pay|भुगतान|भेज)"
        )),
        Rule("Family in trouble, or a boss demanding gift cards", 45, p(
            "(new|naya|नया|dusra|दूसरा|another).{0,16}(number|no\\b|नंबर|नम्बर).{0,70}(emergenc|इमरजेंसी|accident|हादसा|hospital|अस्पताल|madad|मदद|urgent|musibat|मुसीबत|trouble|help|फँस|fas|bachao|बचाओ)",
            "(emergenc|इमरजेंसी|हादसा|accident|मुसीबत).{0,50}(new number|naya number|नया नंबर|dusra number|दूसरा नंबर)",
            "(number|नंबर|नम्बर).{0,20}(badal|change|बदल).{0,40}(emergenc|इमरजेंसी|मदद|हादसा|accident)",
            "(police station|पुलिस स्टेशन).{0,60}(do not tell|mat bat|न बता|upi|भेज|यूपीआई)",
            "(boss|बॉस).{0,40}(buy gift card|gift cards?.{0,20}(code|kharido|bhej)|गिफ्ट कार्ड खरीद)",
            "(hacked|hack हो).{0,30}(otp|pay|upi|भेज)"
        )),
        Rule("Card clone, AePS, cheque excess, or expiring reward points", 45, p(
            "(card|कार्ड).{0,20}(cloned|clone|क्लोन)",
            "aeps.{0,30}(otp|pin|withdraw)", "एईपीएस",
            "(cheque|चेक).{0,30}(cleared|clear|क्लियर).{0,30}(extra|refund|वापस|wapas)",
            "reward points.{0,45}(link|otp|processing fee|click)",
            "रिवॉर्ड पॉइंट.{0,50}(लिंक|फीस|otp)",
            "(sim swap|e-?sim).{0,20}(otp|qr)"
        )),
        Rule("Trading group, IPO fee, fund recovery, or a fake SEBI expert", 45, p(
            "institutional (trading )?account", "इंस्टिट्यूशनल ट्रेडिंग",
            "(ipo allotment|आईपीओ अलॉटमेंट|pre-?ipo|अलॉटमेंट).{0,40}(fee|tax|margin|फीस|टैक्स|मार्जिन|पक्का|pakka)",
            "(\\d+x|\\d+ ?times|गुना|guna).{0,80}(paisa daal|paise daal|पैसे डाल|daal de|bhi daal|invest kar|lagao|लगाओ|add funds|fund add|जमा|bhej|भेज|usdt)",
            "(रोज|रोज़|daily|har din|हर दिन).{0,40}(\\d+\\s?%|प्रतिशत).{0,60}(जमा|लगाइए|लगाओ|invest|daal|bhej|भेज)",
            "(wire|pre-?ipo).{0,50}(escrow|rs\\.? ?\\d+)",
            "demat.{0,30}(login|password|otp|ओटीपी|लॉगिन).{0,30}(share|bhej|bata|de do|शेयर|भेज|दे दो|बता)",
            "(penny stock|elite club|nse elite).{0,50}(10x|insider|friday)",
            "(recover|वापस दिल|wapas dil).{0,60}(fee|फीस|upi|यूपीआई|lost|money)",
            "legal fee", "लीगल फीस",
            "(forex|binary option).{0,30}(guaranteed|signal|sure)",
            "(sebi registered expert|सेबी रजिस्टर्ड|finfluencer|फिनफ्लुएंसर)",
            "(refer|invite).{0,20}(friends|members).{0,40}(commission|passive)",
            "passive income for life",
            "(chit fund|चिट फंड).{0,30}(guaranteed|double|installment|किस्त)"
        )),
        Rule("Crypto wallet drain or cloud mining", 45, p(
            "(seed phrase|recovery phrase|private key|सीड फ्रेज)",
            "(usdt|crypto|bitcoin).{0,40}(withdrawal fee|guaranteed|seed|pool|doubles)",
            "(airdrop|rug pull|रग पुल|pump and dump).{0,30}(wallet|seed|invest|bonus|बोनस)",
            "cloud mining"
        )),
        Rule("Exam paper, quota seat, scholarship fee, or a fake degree", 45, p(
            "(question paper|paper leak|पेपर लीक|प्रश्न पत्र).{0,40}(pay|upi|sell|bech|पैसे|बेच)",
            "(management quota|मैनेजमेंट कोटा).{0,30}(pay|donation|डोनेशन|seat|सीट)",
            "(scholarship|स्कॉलरशिप).{0,40}(processing fee|to claim|paane ke liye|फीस भर|प्रोसेसिंग)",
            "(degree certificate|डिग्री).{0,30}(without exam|बिना परीक्षा|fee|फीस)"
        )),
        Rule("Loan fee, CIBIL repair, or a fake credit card", 45, p(
            "(pre-?approved|instant|प्री-?अप्रूव्ड) loan.{0,40}(fee|advance|फीस|एडवांस)",
            "एडवांस फीस",
            "(loan|लोन).{0,50}(insurance fee|insurance fees|premium|बीमा|प्रीमियम)",
            "(insurance premium|बीमा प्रीमियम|premium).{0,40}(loan|लोन|bhar|pay|भर|credit)",
            "(sanction|सैंक्शन).{0,40}(premium|processing|fee|फीस|प्रीमियम).{0,30}(bhar|pay|पहले|pehle|भर)",
            "(cibil|सिबिल).{0,30}(repair|ठीक|improve|fee|फीस)",
            "(loan app|लोन ऐप).{0,30}(processing fee|contacts|फीस)",
            "credit card.{0,30}(processing fee|higher limit|ज्यादा लिमिट)"
        )),
        Rule("OLX advance, fake shop, or ticket resale", 45, p(
            "(army|military) officer.{0,40}(olx|advance|courier|ओएलएक्स|एडवांस)",
            "आर्मी अफसर.{0,40}(ओएलएक्स|एडवांस|कूरियर)",
            "(olx|ओएलएक्स).{0,30}(advance|token|एडवांस|टोकन)",
            "cash on delivery brushing", "ब्रशिंग ऑफर",
            "(concert|ticket).{0,20}(resale|half price|आधे दाम)",
            "pay the full amount on this upi", "पूरी रकम.{0,20}(यूपीआई|upi)", "booking fee"
        )),
        Rule("Malicious APK, chalans, or a social-media login phish", 45, p(
            "(e-?challan|चालान).{0,50}(apk|एपीके|download|install|डाउनलोड|इंस्टॉल)",
            "(wedding (card|invite)|शादी का कार्ड|शादी.{0,15}कार्ड).{0,40}(apk|install|डाउनलोड|एपीके|इंस्टॉल)",
            "(instagram|इंस्टाग्राम).{0,30}(copyright|blue tick|कॉपीराइट|ब्लू टिक)",
            "antivirus apk", "एंटीवायरस एपीके"
        )),
        Rule("Sextortion, morphed photo, or deepfake nudes", 45, p(
            "sextortion", "honey ?trap", "हनी ट्रैप",
            "(nude|morphed|morph|नग्न|मॉर्फ).{0,40}(pay|viral|upi|पैसे|वायरल)",
            "(video call|recording|record|clip|क्लिप|रिकॉर्ड).{0,80}(upi|यूपीआई|pay|paisa|blackmail|bhej|भेज|family|परिवार|office|ऑफिस)",
            "(deepfake|डीपफेक).{0,80}(nude|pay|publish|paise|नग्न|पैसे|प्रकाशित)",
            "webcam video"
        )),
        Rule("Lottery, KBC, or inheritance fee", 45, p(
            "(kbc|kaun banega|कौन बनेगा).{0,40}(winner|prize|fee|tax|विनर|इनाम|फीस)",
            "(lottery|लॉटरी|giveaway|गिवअवे|lucky draw|लकी ड्रॉ).{0,50}(claim fee|processing|fee|क्लेम|फीस|इनाम|prize|otp|pay|won|जीत)",
            "(inheritance|विरासत).{0,30}(fee|tax|lawyer|फीस|वकील)",
            "you have won.{0,30}(fee|processing)"
        )),
        Rule("Call forwarding, IVR press-1, or a wangiri callback", 45, p(
            "\\*401\\*", "call ?forwarding", "कॉल फॉरवर्ड",
            "(press|dabao|दबा).{0,6}1.{0,40}(account|block|otp|खाता|ब्लॉक)",
            "(wangiri|वांगिरी).{0,20}(prize|lottery|इनाम|लॉटरी)"
        )),
        Rule("Fake rent, darshan, visa, or airline refund", 45, p(
            "(देखने से पहले|dekhne se pehle|before you visit|photos only|without visit).{0,40}(upi|यूपीआई|token|टोकन)",
            "(token|टोकन|deposit|डिपॉजिट).{0,30}(upi|यूपीआई).{0,40}(before|visit|photos|देख)",
            "(darshan|दर्शन|helicopter|हेलीकॉप्टर).{0,30}(booking|advance|बुकिंग|एडवांस)",
            "(visa).{0,25}(guaranteed|file|फीस|fee)", "वीजा फाइल",
            "(flight|airline|फ्लाइट).{0,25}(refund|cancelled|रद्द).{0,30}(fee|otp|फीस)"
        )),
        Rule("Fake donation, medicine, health card, betting, or game top-up", 45, p(
            "(relief fund|राहत कोष|crowdfunding|क्राउडफंडिंग).{0,40}(upi|fee|donation|चंदा|फीस)",
            "(ayushman|आयुष्मान|health card).{0,30}(expired|fee|renew|एक्सपायर|फीस)",
            "(cancer|कैंसर) medicine.{0,25}(guaranteed|pay|courier|गारंटी)",
            "(betting app|सट्टा|colour prediction|color prediction).{0,30}(guaranteed|recharge|invest|गारंटी)",
            "(free fire|bgmi).{0,25}(uc|diamond|डायमंड)",
            "(dream11|ड्रीम11).{0,25}(sure team|पक्की टीम|guaranteed)"
        )),
        Rule("Voice clone, AI girlfriend, or a doorstep fee demand", 45, p(
            "(voice clone|आवाज़ क्लोन).{0,80}(transfer|pay|भेज|पैसे|paise)",
            "(ai girlfriend|एआई गर्लफ्रेंड).{0,30}(pay|subscription|fee|भरो)",
            "(jewellery|गहने).{0,30}(token|polish|टोकन|पॉलिश)",
            "(aadhaar|आधार) camp.{0,30}(fee|otp|फीस)",
            "atm helper"
        )),

        // ---- weak flags: everyday words. They explain a score but never make a text HIGH by themselves ----
        Rule("Mentions an OTP / PIN / password", 10, p(
            "\\botp\\b", "one time password", "\\bcvv\\b", "verification code", "security code",
            "\\bpin\\b(?!\\s?code)", "\\bpassword\\b",
            "ओटीपी", "सीवीवी", "पिन(?!\\s?कोड)", "पासवर्ड"
        ), weak = true),
        Rule("Uses urgency words", 10, p(
            "immediately", "right now", "\\burgent(ly)?\\b", "tonight",
            "तुरंत", "turant", "ज़रूरी", "jaldi"
        ), weak = true),
        Rule("Mentions a parcel / courier", 10, p(
            "parcel", "courier", "fedex", "पार्सल", "कूरियर"
        ), weak = true),
        Rule("Mentions an authority / tax / KYC", 10, p(
            "\\bpolice\\b", "\\bcustoms\\b", "\\btrai\\b", "\\brbi\\b", "income tax", "inspector", "\\bkyc\\b", "cyber ?(cell|crime)",
            "पुलिस", "कस्टम्स", "ट्राई", "इंस्पेक्टर", "केवाईसी", "आयकर"
        ), weak = true),
        Rule("Mentions UPI / profit / commission / prizes", 10, p(
            "\\bupi\\b", "cashback", "मुनाफ", "गारंटी", "कमीशन", "स्क्रीनशॉट", "टेलीग्राम", "इनाम", "ईनाम", "inaam"
        ), weak = true),
    )

    // ---------------- Messages / typed text ----------------
    fun analyze(text: String): ScamResult {
        if (text.isBlank()) return ScamResult(0, "LOW", emptyList(), model != null)

        // 1) Red flags (explanation + correction)
        var strongPts = 0
        var weakPts = 0
        var otpOnly = false
        val strongReasons = mutableListOf<String>()
        val weakReasons = mutableListOf<String>()
        val request = OtpRequest.find(text)
        if (request != null) {
            strongPts += REQUEST_WEIGHT
            strongReasons += "Asks you to hand over an OTP / PIN / CVV / code  (heard: \"$request\")"
        }
        for (rule in rules) {
            val match = rule.patterns.firstNotNullOfOrNull { it.find(text) } ?: continue
            val line = "${rule.redFlag}  (heard: \"${match.value}\")"
            if (rule.weak) {
                weakPts += rule.weight; weakReasons += line
                if (rule.redFlag.startsWith("Mentions an OTP")) otpOnly = true
            } else {
                strongPts += rule.weight; strongReasons += line
            }
        }
        val weakOnly = strongPts == 0 && weakReasons.isNotEmpty()
        val points = strongPts + if (strongPts > 0) minOf(weakPts, 20) else 0

        // 2) Score: AI model if available, otherwise rule points
        val ai = model
        var score: Int
        val usedAi = ai != null
        val modelScore = if (ai != null) (ai.predict(text) * 100).roundToInt() else 0
        if (ai != null) {
            score = modelScore
            when {
                request != null -> score = maxOf(score, 85)                  // a real request is HIGH
                points >= 45 -> score = maxOf(score, 72)                     // several flags together: HIGH
                strongPts >= 30 -> score = maxOf(score, 55)                  // one big flag: at least a warning
                weakOnly && otpOnly -> score = minOf(score, 30)             // OTP only mentioned: normal
                weakOnly -> score = if (score >= 70) 60 else minOf(score, 39) // everyday words only: at most MEDIUM
            }
        } else {
            score = (strongPts + minOf(weakPts, 20)).coerceAtMost(100)
        }
        val ask = request != null || demandsFromReader(text)
        // A past report or a finished confirmation may pull a score down to LOW, but only when
        // the message asks nothing, carries no link or payee, and the model itself is not already sure.
        val benign = clearBenignContext(text)
        if (benign && !capWouldHideAScam(text, modelScore, ask)) score = minOf(score, 30)
        else if (usedAi && modelScore >= 40 && !weakOnly) score = maxOf(score, modelScore)
        val level = levelFor(score, usedAi)
        // weak flags are only worth showing next to a strong one, or when they still lead to a warning
        val reasons = strongReasons + if (strongReasons.isNotEmpty() || level != "LOW") weakReasons else emptyList()
        return ScamResult(score, level, reasons, usedAi = usedAi, signals = strongPts)
    }

    private const val REQUEST_WEIGHT = 60

    /**
     * The sender is asking the reader to pay, send money, invest, or open their link.
     * Verb stems count with polite endings (bhej dijiye, भेजिए, bhejo), not with a past
     * "bhej diya". A negated "don't pay" is not a demand.
     */
    private fun demandsFromReader(text: String): Boolean {
        if (!anyAsk(text)) return false
        // "Pay in the official app / authorised centre" is the company's own counter, not a stranger.
        val official = Regex(
            "official (app|website|site|portal)|authorised centre|authorized center|आधिकारिक ऐप|आधिकारिक वेबसाइट|अधिकृत केंद्र",
            RegexOption.IGNORE_CASE).containsMatchIn(text)
        val privateChannel = Regex(
            "\\bupi\\b|यूपीआई|gift card|गिफ्ट कार्ड|\\botp\\b|ओटीपी|whatsapp|telegram|\\bapk\\b|paisa daal|पैसे डाल",
            RegexOption.IGNORE_CASE).containsMatchIn(text)
        return !official || privateChannel
    }

    /** True when lowering the score would hide a link, a payee, an ask, or a model that is already sure. */
    private fun capWouldHideAScam(text: String, modelScore: Int, ask: Boolean): Boolean {
        if (modelScore >= 85) return true
        if (ask) return true
        if (CHANNEL.containsMatchIn(text)) return true
        if (SECRET_WORD.containsMatchIn(text)) return true
        if (PAYEE.containsMatchIn(text)) return true
        return false
    }

    private val CHANNEL = Regex(
        "https?://|www\\.|\\bbit\\.ly/|\\bt\\.me/|\\bwa\\.me/|" +
            "\\bclick here\\b|\\btap here\\b|\\blink\\b|लिंक|" +
            "\\.apk\\b|\\bapk\\b|एपीके",
        RegexOption.IGNORE_CASE)

    private val SECRET_WORD = Regex(
        "\\botp\\b|\\bo\\.t\\.p\\b|ओटीपी|\\bcvv\\b|सीवीवी|\\bpin\\b(?!\\s?code)|पिन(?!\\s?कोड)",
        RegexOption.IGNORE_CASE)

    private val PAYEE = Regex(
        "[a-z0-9._-]{2,}@(okaxis|okhdfcbank|okicici|oksbi|paytm|ybl|ibl|axl)\\b|" +
            "\\b[6-9]\\d{9}\\b|\\+91[\\s-]?[6-9]\\d{9}",
        RegexOption.IGNORE_CASE)

    private fun anyAsk(text: String): Boolean {
        if (FIXED_ASK.findAll(text).any { !negatedBefore(text, it.range.first) }) return true
        return hinglishStemAsk(text)
    }

    private fun negatedBefore(text: String, at: Int): Boolean {
        val from = (at - 16).coerceAtLeast(0)
        return NEGATED_ASK.containsMatchIn(text.substring(from, at))
    }

    private val FIXED_ASK = Regex(
        "\\b(please|kindly|kripya)\\s+\\w{0,16}\\s*(send|pay|transfer|refund|return|deposit|share|click|open|tap|download|install|invest|wire|call|receive|claim|forward|bhej)\\w*|" +
            "\\b(click|tap)\\s+(here|this|the|on)\\b|" +
            "\\bopen\\s+(this|the|here|link)\\b|" +
            "\\b(claim|receive)\\s+(it|your|the|this)\\b|" +
            "\\bto receive\\b|" +
            "\\bsend\\s+(it\\s+|the money\\s+|them\\s+)?back\\b|" +
            "\\b(pay|send|deposit|join|invest|transfer|wire)\\b.{0,40}(\\d|rs\\.?\\b|rupee|account|upi|fee|fund|money|gift|escrow)|" +
            "\\badd funds\\b|\\bfund add\\b|" +
            "\\b(return|refund)\\s+kar\\w*|" +
            "\\b(receive|claim|open|tap|click)\\s+kar\\w*|" +
            "upi karo|daal ke dekh|" +
            "pay with (a |the )?gift cards?|payment with gift cards?|" +
            "share (your |the )?(otp|pin|login|password|demat)|" +
            "\\b(download|install)\\b|डाउनलोड|इंस्टॉल|" +
            "भेज(िए|िये|ो|ें|ना|\\s*दो|\\s*देना|\\s*दीजिए|\\s*दीजिये)|" +
            "जमा\\s*(करें|करो|कीजिए|कीजिये)|निवेश\\s*(कीजिए|करें|करो)|" +
            "लौटा(इए|इये|\\s*दीजिए|\\s*दो)|वापस\\s*(भेज|कर)|वापसी\\s*कर|" +
            "डाल(िए|िये|ो|ें)|लगा(इए|इये|ओ)|भर(िए|िये|ें|ो)|" +
            "यहाँ\\s*क्लिक|यहां\\s*क्लिक|क्लिक\\s*(करें|करो|कीजिए)|खोलिए|खोलो|" +
            "पैसे डाल|paisa daal|paise daal|daal de",
        RegexOption.IGNORE_CASE)

    /** Hinglish money verbs plus a polite ending. "bhej diya" is past and is not an ask. */
    private fun hinglishStemAsk(text: String): Boolean {
        val words = Regex("[A-Za-z]+").findAll(text).toList()
        for (i in words.indices) {
            val word = words[i].value
            val at = words[i].range.first
            if (IMPERATIVE_WORD.matches(word)) {
                if (!negatedBefore(text, at)) return true
                continue
            }
            if (!STEM_ONLY.matches(word)) continue
            val next = words.getOrNull(i + 1)?.value?.lowercase() ?: continue
            val next2 = words.getOrNull(i + 2)?.value?.lowercase()
            if (next in PAST_WORD || (next in HELPER && next2 in PAST_WORD)) continue
            val polite = next in POLITE_WORD || (next == "kar" && next2 in POLITE_WORD)
            if (polite && !negatedBefore(text, at)) return true
        }
        return false
    }

    private val STEM_ONLY = Regex(
        "bhej|daal|dal|jama|laga|lagaa|bhar|lauta|laut|lota|bata|wapas|vaapas",
        RegexOption.IGNORE_CASE)
    private val IMPERATIVE_WORD = Regex(
        "(bhej|daal|dal|jama|laga|lagaa|bhar|lauta|lota|bata)" +
            "(o|iye|iyega|ijiye|ijiyega|na|do|de|dena|dijiye|dijiyega)",
        RegexOption.IGNORE_CASE)
    private val PAST_WORD = setOf(
        "diya", "diye", "dia", "di", "chuka", "chuki", "chuke", "gaya", "gayi", "gaye", "tha", "thi", "the")
    private val HELPER = setOf("kar", "do", "de")
    private val POLITE_WORD = setOf(
        "do", "de", "dena", "dijiye", "dijiyega", "deejiye", "karo", "kijiye", "kijiyega", "karna", "na", "iye", "iyega")

    private val NEGATED_ASK = Regex(
        "(don't|do not|never|mat|nahi|nahin)\\s*$|(नहीं|मत|न)\\s*$",
        RegexOption.IGNORE_CASE)

    /**
     * Positive evidence the text is harmless: a warning, someone else's finished loss,
     * the reader's own past action, or a known business talking about its own app.
     * A missing "please pay" is not this evidence.
     */
    private fun clearBenignContext(text: String) =
        warnsTheReader(text) || someoneElseLost(text) || pastReport(text) ||
            knownBusiness(text) || quietConfirmation(text)

    private fun pastReport(text: String) = PAST_REPORT.containsMatchIn(text)

    private val PAST_REPORT = Regex(
        "\\b(bought|purchased|kharida|kharide|kharidi|deducted|kaat li|already (sent|paid)|bhej diya|bhej diye|no action)\\b|" +
            "काट ली|जमा हो गई|आ गई है|आ गया है|मैंने भेज दिया|भेज दिए|maine bhej diya",
        RegexOption.IGNORE_CASE)

    /**
     * A finished payment, in any word order: "processed successfully" and "successfully processed"
     * are the same fact. Bare "process" (still in progress) is not.
     */
    private fun quietConfirmation(text: String) = QUIET_CONFIRMATION.containsMatchIn(text)

    private val QUIET_CONFIRMATION = Regex(
        "\\b(processed|credited|debited|successful|successfully|completed)\\b|" +
            "\\b(process|credit|debit|complete)\\b.{0,24}\\bho\\s+(chuk\\w*|gaya|gayi|gaye)\\b|" +
            "सफलतापूर्वक|सफल रहा|सफल हुई|सफल हुआ|" +
            "प्रोसेस हो चुकी|प्रोसेस हो चुका|प्रोसेस हो गया|प्रोसेस हो गई|" +
            "क्रेडिट हो चुका|क्रेडिट हो गया|डेबिट हो चुका|डेबिट हो गया|" +
            "पूरा हो चुका|पूरी हो चुकी|पूर्ण हो चुका",
        RegexOption.IGNORE_CASE)

    private fun knownBusiness(text: String): Boolean {
        if (!KNOWN_BUSINESS.containsMatchIn(text)) return false
        // A personal UPI, app file, or chat app means this is not the company's own notice.
        return !Regex("\\bupi\\b|यूपीआई|whatsapp|telegram|\\bapk\\b|एपीके", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    private val KNOWN_BUSINESS = Regex(
        "official (app|website|site|portal)|authorised centre|authorized center|" +
            "आधिकारिक ऐप|आधिकारिक वेबसाइट|अधिकृत केंद्र|bank will never|never asks for (an )?(otp|pin|fee)",
        RegexOption.IGNORE_CASE)

    /** Tells the reader to refuse the trick, rather than asking them to pay. */
    private fun warnsTheReader(text: String) = READER_WARNING.containsMatchIn(text)

    private val READER_WARNING = Regex(
        "मत देना|मत भेज|नहीं माँग|nahi mang|mat dena|mat bhej|don't (pay|believe|fall)|do not (pay|believe)|" +
            "never pay|काट देना|hang up|ignore the (email|call|message)|अनदेखा|यह ठगी|ye scam|ye thagi|धोखा है|" +
            "beware|savdh?aan|सावधान|scammers?|अगर कोई|agar koi|if (someone|a stranger|koi )",
        RegexOption.IGNORE_CASE)

    /** The loss already happened to somebody else. There is no invitation to invest. */
    private fun someoneElseLost(text: String) = SOMEONE_ELSE_LOST.containsMatchIn(text)

    private val SOMEONE_ELSE_LOST = Regex(
        "(uncle|चाचा|chacha|mama|मामा|mere dost|my friend|neighbour).{0,50}(lost|gava|ganva|गँवा|गवा दिए)",
        RegexOption.IGNORE_CASE)

    /**
     * The same cut-offs the meter, the alerts and the rules use.
     * With the AI model: LOW under 40, MEDIUM from 40, HIGH from 70.
     * Rules only (model file missing): LOW under 30, MEDIUM from 30, HIGH from 60.
     */
    /**
     * The last few lines of a chat may raise this message's score only when this message
     * already has a strong red flag. A line with no scam signal keeps its own score,
     * so a milder follow-up does not stay stuck on the earlier peak.
     */
    fun withChatContext(current: ScamResult, chat: ScamResult): ScamResult {
        val addsSignal = current.signals > 0
        return if (addsSignal && chat.score > current.score) chat else current
    }

    fun levelFor(score: Int, usedAi: Boolean): String = when {
        (score >= 70 && usedAi) || (score >= 60 && !usedAi) -> "HIGH"
        (score >= 40 && usedAi) || (score >= 30 && !usedAi) -> "MEDIUM"
        else -> "LOW"
    }
}
