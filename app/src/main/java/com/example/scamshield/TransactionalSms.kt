package com.example.scamshield

/**
 * Recognises normal service SMS: an OTP sent TO you, bank debit / credit alerts,
 * recharge, bill and order updates from business senders (e.g. "AX-HDFCBK", "JIOINF").
 *
 * Why this is needed: the AI model was trained on scam CALL sentences, where words like
 * "OTP", "bank", "account" and "dear customer" are strong scam signs. So on its own it
 * scores ordinary service SMS as risky and ScamShield warned on almost every SMS.
 *
 * A real OTP SMS GIVES you a code and says "do not share it"; a scam ASKS you for one.
 * So these messages are treated as safe, unless they also contain a danger sign
 * (link, KYC / block threat, a mobile number to call, "share the OTP with our executive"...).
 */
object TransactionalSms {

    private val SMS_APPS = setOf(
        "com.google.android.apps.messaging", "com.android.mms", "com.oneplus.mms",
        "com.samsung.android.messaging", "com.android.messaging", "com.truecaller",
    )

    private val IC = setOf(RegexOption.IGNORE_CASE)

    /** A phone number in the sender name means it's a person, not a registered business. */
    private val PHONE = Regex("\\+?\\d[\\d \\-()]{7,}\\d")

    /** DLT sender IDs like "AX-HDFCBK", "VM-AMAZON-S", or a bare header like "JIOINF". */
    private val SENDER_ID = Regex("^([A-Z]{2}-)?[A-Z0-9]{5,9}(-[A-Z])?$")

    private val CODE = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
    private val OTP_WORD = Regex(
        "\\botp\\b|one.?time.?password|verification code|security code|login code|\\bcode\\b|ओटीपी", IC)
    private val OTP_GIVEN = Regex(
        "(do not|don'?t|dont|never) (share|disclose)|\\bis your\\b|is the (otp|code)|\\buse\\b.{0,15}\\b(as|to|for)\\b|" +
            "valid (for|till|upto)|expires? in|साझा न|शेयर न", IC)

    private val ACCOUNT_ALERT = Regex(
        "(debited|credited|withdrawn|spent|deposited)\\b.{0,80}(a/?c|acct|account|card|upi|wallet)|" +
            "(a/?c|acct|account|card)\\s*(no\\.?\\s*)?[x*]{2,}\\d{2,6}", IC)

    private val SERVICE_UPDATE = Regex(
        "recharge\\b.{0,40}\\bsuccessful|(bill|statement)\\b.{0,50}\\b(is )?(due|generated)|" +
            "order\\b.{0,50}\\b(shipped|delivered|out for delivery|confirmed|placed|dispatched)|" +
            "booking\\b.{0,30}\\bconfirmed|\\bpnr\\b|data (balance|usage)|validity\\b.{0,30}\\bdays", IC)

    /** Any of these means "let the AI and red-flag rules judge it as usual". */
    private val DANGER = Regex(
        "https?://|www\\.|bit\\.ly|tinyurl|\\.apk\\b|click|\\bkyc\\b|update (your )?(pan|aadhaar|account|details)|" +
            "block(ed)?\\b|suspend|deactivat|disconnect|(call|contact|whatsapp) (on |this |the |our )?(number|officer|executive)|" +
            "(?<!\\d)[6-9]\\d{9}(?!\\d)|send (the )?(otp|code)|share (the |this )?(otp|code) with (our|the|me)|" +
            "\\bwon\\b|lottery|prize", IC)

    /** True for a normal OTP / bank alert / recharge / bill / order SMS from a business sender. */
    fun isService(pkg: String, sender: String, text: String): Boolean {
        val s = sender.trim()
        if (PHONE.containsMatchIn(s)) return false
        val looksLikeSenderId = SENDER_ID.matches(s) && s.any { it.isLetter() }
        if (pkg !in SMS_APPS && !looksLikeSenderId) return false
        if (DANGER.containsMatchIn(text)) return false
        val otpGiven = OTP_WORD.containsMatchIn(text) && CODE.containsMatchIn(text) && OTP_GIVEN.containsMatchIn(text)
        return otpGiven || ACCOUNT_ALERT.containsMatchIn(text) || SERVICE_UPDATE.containsMatchIn(text)
    }
}
