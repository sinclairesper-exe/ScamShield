package com.example.scamshield

import android.content.Context
import kotlin.math.roundToInt

/**
 * Decides how risky a call is.
 *
 *  Calls  -> analyzeCall():  "story + ask". The AI model and the red-flag rules must AGREE:
 *            - fewer than MIN_WORDS words and no red flag      -> waiting (no score yet)
 *            - no red flag                                     -> AI only, capped at 35 % (LOW)
 *                                                                 (55 % = MEDIUM if the AI is very sure on a long call)
 *            - red flags heard                                 -> ½ AI + ½ red-flag points;
 *                                                                 AI ≥ 70 % plus a flag = AI's score;
 *                                                                 an ask (OTP / money / app / fee) with AI ≥ 30 % = at least MEDIUM
 *  Messages / typed text -> analyze(): the AI model gives the score, the rules explain it.
 *  (If the AI model file is missing, the rules' points are used as the score instead.)
 */
data class Rule(val redFlag: String, val weight: Int, val patterns: List<Regex>)

data class ScamResult(
    val score: Int,
    val level: String,
    val reasons: List<String>,
    val usedAi: Boolean = false,
    /** true = too little speech heard yet to judge a call (no score shown). */
    val waiting: Boolean = false,
)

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

    private fun p(vararg patterns: String) =
        patterns.map { Regex(it, RegexOption.IGNORE_CASE) }

    private val rules = listOf(
        Rule("Pretends to be police / government agency", 30, p(
            "\\bcbi\\b", "\\bpolice\\b", "cyber ?(cell|crime)", "\\bcustoms\\b", "\\btrai\\b",
            "\\brbi\\b", "narcotics", "enforcement directorate", "income tax", "inspector",
            // Hindi / Hinglish
            "पुलिस", "सीबीआई", "कस्टम्स", "ट्राई", "इंस्पेक्टर", "साइबर क्राइम", "नारकोटिक्स", "ईडी अधिकारी"
        )),
        Rule("'Digital arrest' / legal threat", 40, p(
            "digital(ly)? arrest", "arrest warrant", "(will|going to) be arrested",
            "case (has been )?(registered|filed) against you", "money laundering", "fir against you",
            // Hindi / Hinglish
            "डिजिटल अरेस्ट", "गिरफ्तार", "giraftaa?r", "giriftaa?r", "मनी लॉन्ड्रिंग", "वारंट", "एफआईआर", "case darj", "केस दर्ज"
        )),
        Rule("Asks for OTP / PIN / password", 40, p(
            "\\botp\\b", "one time password", "\\bpin\\b", "\\bcvv\\b", "password", "verification code",
            // Hindi / Hinglish
            "ओटीपी", "सीवीवी", "यूपीआई पिन", "पिन (डाल|बता)", "otp (batao|bata do|bataiye|bhejo)", "pin daalo", "pin dalo",
            // "share the code" – the code that came by SMS
            "(share|tell|read|send)( me)?( out)?( the)? (\\w+ )?(digit )?code", "code (jo )?aaya", "(code|otp) (batao|bata do|bataiye)", "कोड .{0,20}बताइए"
        )),
        Rule("Asks you to send or move money", 30, p(
            "transfer (the )?(money|amount|funds)", "transfer (all )?(your )?savings", "safe account", "\\bupi\\b",
            "pay (a |the )?(fine|fee|penalty)", "gift card", "refundable deposit", "security deposit",
            // Hindi / Hinglish
            "(पैसे|पैसा|रकम|राशि).{0,25}(ट्रांसफर|भेज|डाल)", "खाते में (डाल|ट्रांसफर|जमा)", "(paise|paisa) (bhejo|bhej do|daal do|transfer karo)", "transfer karo", "एफडी तोड़", "fd tod", "सेफ़ अकाउंट"
        )),
        Rule("Asks to install an app / share screen", 35, p(
            "anydesk", "teamviewer", "quick ?support", "screen ?shar", "install (this|an|the) app",
            "download (this|the) app", "\\bapk\\b",
            // Hindi / Hinglish
            "एनीडेस्क", "स्क्रीन शेयर", "screen share kar", "ऐप डाउनलोड कीजिए", "app download karo"
        )),
        Rule("Creates panic / urgency", 15, p(
            "immediately", "right now", "within (\\d+|one|two|24) (minutes|hours)", "last chance", "urgent",
            "only (\\d+|one|two|three|four|five|few|ten) (slots?|plots?|seats?)( are)? left", "slots? (are )?left",
            "offer closes", "closes tonight", "once in a lifetime", "decide (now|in the next)",
            "will never (come back|get this)", "do not (waste time|take time)",
            // Hindi / Hinglish
            "तुरंत", "turant", "(\\d+|दो|तीन|चौबीस) घंटे में", "(\\d+|do|teen) ghante mein", "स्लॉट बचे", "slots? bache", "आज रात तक", "aaj raat tak", "मौका दोबारा नहीं", "mauka dobara nahi", "jaldi decide"
        )),
        Rule("Threatens to block account / SIM", 20, p(
            "account (will be )?(blocked|suspended|frozen|closed)",
            "sim (card )?(will be )?(blocked|deactivated)", "\\bkyc\\b",
            // Hindi / Hinglish
            "ब्लॉक हो जाएगा", "बंद (हो जाएगा|कर दिया जाएगा)", "केवाईसी", "block ho jayega", "band ho jayega", "deactivate ho jayega", "फ्रीज़"
        )),
        Rule("Demands secrecy / stay on call", 25, p(
            "don'?t (tell|inform) (anyone|your family)", "do not (disconnect|cut the call)",
            "stay on (the )?(call|video)", "keep (this|it) (secret|confidential)",
            // Hindi / Hinglish
            "किसी को (कुछ )?(मत|न) बता", "kisi ko (kuch )?mat bata", "कॉल मत काट", "call mat kaat", "गोपनीय", "ghar walon ko .{0,30}mat batana", "परिवार को .{0,30}मत बता"
        )),
        Rule("Suspicious parcel / courier story", 25, p(
            "parcel", "courier", "fedex", "drugs", "illegal items",
            // Hindi / Hinglish
            "पार्सल", "कूरियर", "ड्रग्स"
        )),
        Rule("Promises guaranteed / very high returns", 35, p(
            "guaranteed? (returns?|profit|income)", "assured (returns?|profit|income)", "fixed returns?",
            "(double|triple) (your|the) money", "money will double", "\\d+ ?(%|percent) (return |profit )?(per|every|a) (day|week|month)",
            "\\d+ ?(%|percent) (daily|weekly|monthly)", "returns? (are |is )?guaranteed",
            "(zero|no) risk", "never (lose|loses)", "sure ?shot", "multibagger",
            // Hindi / Hinglish
            "गारंटी", "डबल हो जाएगा", "दोगुना", "मुनाफा", "कोई रिस्क नहीं", "koi risk nahi", "double ho jayega", "paisa double", "full guarantee", "फिक्स रिटर्न", "fixed return", "(\\d+|पाँच|सात|तीस) प्रतिशत (हर|रोज़)"
        )),
        Rule("Asks for a fee to withdraw / unlock profit", 35, p(
            "(pay|deposit).{0,40}(to|before you can) (withdraw|unlock|release)", "withdrawal (fee|charge|tax)",
            "(tax|fee|charge)s? (first )?to withdraw", "upgrade fee", "(verification|compliance|conversion) (fee|charge)",
            "recharge .{0,20}to complete",
            "pay (the )?(tax|fees?|charges?|processing fee) (first|to claim|to receive)", "processing fee",
            // Hindi / Hinglish
            "निकालने के लिए", "nikalne ke liye", "withdraw karne ke liye", "विड्रॉल फीस", "withdrawal fees"
        )),
        Rule("Recruit friends / referral income (Ponzi sign)", 25, p(
            "(add|bring|invite|refer) .{0,20}(friends|people|relatives|members)", "referral (bonus|income)",
            "commission on", "build your team", "passive income", "multi ?level",
            // Hindi / Hinglish
            "दोस्तों को जोड़", "doston ko add", "कमीशन", "commission kamao", "team banao", "ज़्यादा लोग लाएँगे"
        )),
        Rule("Moves you to private group or unofficial app", 25, p(
            "telegram (vip )?group", "whatsapp vip group", "vip group", "not on the play ?store", "premium members only",
            "personal (upi|account)", "institutional (trading )?account",
            // Hindi / Hinglish
            "टेलीग्राम", "प्ले स्टोर पर नहीं", "play store pe nahi", "पर्सनल खाते", "personal account mein", "वीआईपी ग्रुप"
        )),
        Rule("Fake proof / big claims (screenshots, 'SEBI expert')", 25, p(
            "screenshots? of (members|people|profits?)", "profit screenshots?",
            "sebi (certified|approved) (expert|advisor|mentor)", "government approv(ed|al)",
            "success rate", "testimonials", "bank statements? of (our )?members", "appears? on (tv|business)",
            // Hindi / Hinglish
            "स्क्रीनशॉट", "screenshots dekho", "सेबी सर्टिफाइड", "सरकार से मंज़ूर", "government approved scheme", "टीवी पर भी आते"
        )),
        Rule("Risky property deal (no papers / no RERA / pay today)", 30, p(
            "rera (number |registration )?(is )?(still )?(in process|will come later)",
            "no need to visit", "documents? (will come )?(only )?after (full )?payment",
            "no paperwork", "not registered under rera", "papers? (after|later)", "registry later",
            "(token|booking|advance) amount (today|now|tonight)", "half the market price", "pre ?launch offer",
            // Hindi / Hinglish
            "आधे दाम", "aadhe daam", "कागज़ात .{0,30}बाद", "papers .{0,30}baad", "रेरा नंबर अभी प्रोसेस", "rera number abhi process", "साइट देखने की ज़रूरत नहीं", "site dekhne ki zaroorat nahi", "रजिस्ट्री बाद"
        )),
        Rule("Too-good-to-be-true offer", 20, p(
            "lottery", "you have won", "\\bprize\\b", "cashback", "part ?time job", "double your money",
            // Hindi / Hinglish
            "लॉटरी", "इनाम", "ईनाम", "inaam", "घर बैठे", "ghar baithe"
        )),
    )

    // ---------------- Calls: AI + red flags must agree ----------------
    private const val MIN_WORDS = 12        // below this, with no red flag, we wait instead of guessing
    private const val FULL_WORDS = 25       // the AI gets full weight from this many words on
    private val ASKS = setOf(
        "Asks for OTP / PIN / password", "Asks you to send or move money",
        "Asks to install an app / share screen", "Asks for a fee to withdraw / unlock profit",
    )

    private fun levelOf(score: Int) = when {
        score >= 70 -> "HIGH"
        score >= 40 -> "MEDIUM"
        else -> "LOW"
    }

    /** Red flags heard in [text]: total points, their names and the explanation lines. */
    private fun redFlags(text: String): Triple<Int, List<String>, List<String>> {
        var points = 0
        val names = mutableListOf<String>()
        val reasons = mutableListOf<String>()
        for (rule in rules) {
            val match = rule.patterns.firstNotNullOfOrNull { it.find(text) } ?: continue
            points += rule.weight
            names += rule.redFlag
            reasons += "${rule.redFlag}  (heard: \"${match.value}\")"
        }
        return Triple(points, names, reasons)
    }

    /** Risk of a phone call from its transcript so far (live listening and demo calls). */
    fun analyzeCall(text: String): ScamResult {
        if (text.isBlank()) return ScamResult(0, "LOW", emptyList(), model != null, waiting = true)
        val words = text.trim().split(Regex("\\s+")).size
        val (points, names, reasons) = redFlags(text)
        if (names.isEmpty() && words < MIN_WORDS) return ScamResult(0, "LOW", emptyList(), model != null, waiting = true)

        val ai = model ?: return analyze(text)   // no AI model: rules-only score
        val raw = ai.predict(text) * 100                       // AI's opinion, 0–100
        val value: Double = if (names.isEmpty()) {
            // No scam trick heard: the AI alone may not raise an alarm, and short talk counts less
            val weighted = raw * minOf(1.0, words.toDouble() / FULL_WORDS)
            val cap = if (weighted >= 85 && words >= FULL_WORDS) 55.0 else 35.0
            minOf(weighted, cap)
        } else {
            var s = 0.5 * raw + 0.5 * minOf(points, 100)       // AI and red flags together
            if (raw >= 70) s = maxOf(s, raw)                   // both agree it is a scam
            if (names.any { it in ASKS } && raw >= 30) s = maxOf(s, 40.0)  // an ask in a suspicious call
            s
        }
        val score = value.roundToInt().coerceIn(0, 99)
        return ScamResult(score, levelOf(score), reasons, usedAi = true)
    }

    // ---------------- Messages / typed text ----------------
    fun analyze(text: String): ScamResult {
        if (text.isBlank()) return ScamResult(0, "LOW", emptyList(), model != null)

        // 1) Red flags (explanation)
        var ruleScore = 0
        val reasons = mutableListOf<String>()
        for (rule in rules) {
            val match = rule.patterns.firstNotNullOfOrNull { it.find(text) } ?: continue
            ruleScore += rule.weight
            reasons += "${rule.redFlag}  (heard: \"${match.value}\")"
        }

        // 2) Score: AI model if available, otherwise rule points
        val ai = model
        if (ai != null) {
            val score = (ai.predict(text) * 100).roundToInt()
            val level = when {
                score >= 70 -> "HIGH"
                score >= 40 -> "MEDIUM"
                else -> "LOW"
            }
            return ScamResult(score, level, reasons, usedAi = true)
        }
        val score = ruleScore.coerceAtMost(100)
        val level = when {
            score >= 60 -> "HIGH"
            score >= 30 -> "MEDIUM"
            else -> "LOW"
        }
        return ScamResult(score, level, reasons, usedAi = false)
    }
}
