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
            "बताइए|बताइये|बताईए|बताओ|बता ?दो|बता ?दीजिए|बता ?दें|बताना|बताएं|बताएँ|" +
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
            "डिलीवरी (पार्टनर|एजेंट|वाले)|delivery (wale|wala)", I)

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
            "transfer (the )?(money|amount|funds)", "transfer (all )?(your )?savings", "safe account",
            "pay (a |the )?(\\w+ )?(fine|fee|penalty)", "(fine|penalty) (bharo|bhejo|jama)", "जुर्माना", "gift card", "refundable deposit", "security deposit into",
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
        if (ai != null) {
            score = (ai.predict(text) * 100).roundToInt()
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
        val level = when {
            score >= 70 && usedAi || score >= 60 && !usedAi -> "HIGH"
            score >= 40 && usedAi || score >= 30 && !usedAi -> "MEDIUM"
            else -> "LOW"
        }
        // weak flags are only worth showing next to a strong one, or when they still lead to a warning
        val reasons = strongReasons + if (strongReasons.isNotEmpty() || level != "LOW") weakReasons else emptyList()
        return ScamResult(score, level, reasons, usedAi = usedAi, signals = strongPts)
    }

    private const val REQUEST_WEIGHT = 60
}
