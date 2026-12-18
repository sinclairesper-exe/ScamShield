// ScamShield — the phone's detector, running in the browser.
//
// A line-by-line port of the app's Kotlin code so the website gives the same
// answer as the phone:
//   ScamModel.kt    -> ScamModel  (TF-IDF + logistic regression, assets/scam_model.json)
//   ScamDetector.kt -> OtpRequest, RULES and analyze()
// The regular expressions below are copied from ScamDetector.kt as they are.
// Nothing here is sent anywhere: the text you type never leaves your browser.

const rx = (src, flags = 'i') => new RegExp(src, flags);

/* ------------------------------------------------------------------ *
 * 1. The AI model (ScamModel.kt)
 * ------------------------------------------------------------------ */

export class ScamModel {
  constructor(json) {
    this.intercept = json.intercept;
    this.nMin = json.ngram_min ?? 2;
    this.nMax = json.ngram_max ?? 4;
    this.vocab = json.vocab; // term -> [idf, weight]
  }

  // scikit-learn's "char_wb" analyzer, over Unicode code points.
  chunks(text) {
    const out = [];
    for (const word of text.toLowerCase().split(/\s+/)) {
      if (!word) continue;
      const cps = [...(' ' + word + ' ')];
      const len = cps.length;
      for (let n = this.nMin; n <= this.nMax; n++) {
        let offset = 0;
        out.push(cps.slice(offset, offset + Math.min(n, len - offset)).join(''));
        while (offset + n < len) {
          offset++;
          out.push(cps.slice(offset, offset + Math.min(n, len - offset)).join(''));
        }
        if (offset === 0) break; // short word: counted once
      }
    }
    return out;
  }

  // Probability (0–1) that the text comes from a scam message.
  predict(text) {
    const counts = new Map();
    for (const c of this.chunks(text)) {
      if (Object.prototype.hasOwnProperty.call(this.vocab, c)) {
        counts.set(c, (counts.get(c) ?? 0) + 1);
      }
    }
    let sumSquares = 0;
    let dot = 0;
    for (const [term, count] of counts) {
      const [idf, weight] = this.vocab[term];
      const value = (1 + Math.log(count)) * idf;
      sumSquares += value * value;
      dot += value * weight;
    }
    const z = this.intercept + (sumSquares > 0 ? dot / Math.sqrt(sumSquares) : 0);
    return 1 / (1 + Math.exp(-z));
  }
}

/* ------------------------------------------------------------------ *
 * 2. A real request to hand over an OTP / PIN / CVV / code (OtpRequest)
 * ------------------------------------------------------------------ */

const SPLIT = /[.!?\n;।]+|,\s+|\s[-–—]\s/;

const SECRET = rx("\\botp\\b|\\bo\\.t\\.p\\b|one.?time.?(password|pin|code)|ओटीपी|\\bcvv\\b|सीवीवी");
const PIN = rx("\\bpin\\b(?!\\s?code)|पिन(?!\\s?कोड)");
const PIN_HINT = rx("\\b(card|atm|debit|credit|upi|bank|your|my|apna|aapka|ka)\\b|अपना|आपका|कार्ड|एटीएम|बैंक|का पिन");
const CODE = rx("\\bcode\\b|कोड");
const CODE_HINT = rx(
  "(\\d|six|four|पाँच|छह)[ -]?digit|\\bsms\\b|messages?\\b|received|\\bgot\\b|came|just|aaya|aayi|aaye|gaya|gayi|" +
  "आया|आई|आये|गया|verification|security|वेरिफिकेशन|मैसेज|screen");

const VERB = rx(
  "\\b(share|tell|send|give|read(?: out)?|forward|provide|say|dictate|reveal|disclose|spell|text|whatsapp|type)\\b|" +
  "\\b(bata ?do|batao|bataiye|bataiyega|bataye|batayein|bata ?dijiye|bata ?de|bata ?dena|batana|" +
  "bhejo|bhejiye|bhejie|bhej ?do|bhej ?dijiye|bhej ?de|bhej ?dena|bhejna|" +
  "de ?do|dedo|dijiye|dijie|dena|dein|den|sunao|suna ?do|sunaiye|padh ?ke|padhkar|padho|likh ?do|likho)\\b|" +
  "बताइए|बताइये|बताईए|बताओ|बता ?दो|बता ?दीजिए|बता ?दें|बता ?देना|बताना|बताएं|बताएँ|" +
  "भेजो|भेजिए|भेजिये|भेज ?दो|भेज ?दीजिए|भेज ?दें|भेजना|" +
  "दीजिए|दीजिये|दे ?दो|दे ?दीजिए|सुनाइए|सुना ?दो|पढ़कर|पढ़िए|पढ़ो|शेयर|साझा|लिख ?दो");

const NEG_BEFORE = rx(
  "\\b(never|don'?t|dont|do not|does not|doesn'?t|should not|shouldn'?t|must not|mustn'?t|cannot|can'?t|not to|no one|" +
  "mat|nahi|nahin|nhi|kabhi)\\b|(?<![\\p{L}\\p{M}])(न|मत|नहीं|कभी)(?![\\p{L}\\p{M}])", 'iu');
const NEG_PHRASE = rx(
  "\\bna\\s+(karein|kare|karo|dein|den|dena|bataiye|bataye|batana|batayein|bhejiye|bhejna|bhejo|do)\\b|" +
  "(?<![\\p{L}\\p{M}])न\\s+(करें|दें|बताएं|बताएँ|बताइए|दीजिए|भेजें|भेजिए)", 'iu');
const COERCION = rx(
  "\\b(if|agar|warna|otherwise|unless)\\b.{0,12}(don'?t|do not|dont|nahi|fail)|" +
  "(अगर|वरना).{0,12}(नहीं|न )|don'?t worry|do not worry|no need to worry|chinta mat|tension mat|ghabra(o|iye) mat|डरिए मत|चिंता मत");
const CONDITIONAL_ASK = rx(
  "\\b(if|whenever|when|agar|jab)\\b[^,]{0,60}\\b(ask|asks|asked|asking|demand|demands|maang\\w*|mange|mangta)\\b|" +
  "(अगर|जब)[^,]{0,60}(माँग|मांग)");
const FIRST_PERSON = rx(
  "\\b(i will|i'll|i am|i have|i did|i always|myself|khud|maine|main\\b.{0,25}(dunga|dungi)|dunga|dungi)\\b|" +
  "खुद|मैंने|दूँगा|दूंगा|दूँगी|दूंगी");
const PAST_QUESTION = rx("\\b(did|have|has|had|was|were)\\b.*\\?|\\b(kya|क्या)\\b.*(diya|di\\b|bheja|bataya|दिया|भेजा|बताया)");
const DELIVERY = rx(
  "delivery (partner|agent|executive|person|boy|guy|man|rider)|\\brider\\b|at (your )?door|doorstep|" +
  "डिलीवरी (पार्टनर|एजेंट|वाले)|delivery (wale|wala)");
const PRONOUN = rx("\\b(it|this|that|them|those|wo|woh|ise|usse|use|isse)\\b|वह|उसे|इसे|इसको|उसको");

// The words of the first real request in the text, or null if there is none.
export function findOtpRequest(text) {
  let carried = null; // a secret named in the clause before ("we need the code, share it with me")
  for (const raw of text.split(SPLIT)) {
    const clause = (raw ?? '').trim();
    if (clause.length < 4) continue;
    let own = SECRET.exec(clause);
    if (!own) {
      const pin = PIN.exec(clause);
      own = pin && PIN_HINT.test(clause) ? pin : null;
    }
    if (!own) {
      const code = CODE.exec(clause);
      own = code && CODE_HINT.test(clause) ? code : null;
    }
    const verb = VERB.exec(clause);
    const secret = own ?? (verb && PRONOUN.test(clause) ? carried : null);
    carried = own && !verb ? own : null;
    if (!secret || !verb) continue;
    const coerced = COERCION.test(clause);
    const reasoned = coerced ? clause.replace(new RegExp(COERCION.source, 'gi'), ' ') : clause;
    const v = VERB.exec(reasoned);
    const neg = NEG_BEFORE.exec(reasoned);
    if (NEG_PHRASE.test(reasoned)) continue;
    if (neg && (!v || neg.index < v.index)) continue;
    if (CONDITIONAL_ASK.test(clause)) continue;
    if (FIRST_PERSON.test(clause)) continue;
    if (DELIVERY.test(clause)) continue;
    if (PAST_QUESTION.test(clause)) continue;
    return clause.slice(0, 60);
  }
  return null;
}

/* ------------------------------------------------------------------ *
 * 3. The red-flag rules (ScamDetector.kt)
 *    weak = an everyday word. Weak flags never make a text HIGH on their own.
 * ------------------------------------------------------------------ */

const rule = (redFlag, weight, patterns, weak = false) =>
  ({ redFlag, weight, patterns: patterns.map((p) => rx(p)), weak });

export const RULES = [
  // ---- strong flags: scammers say these; normal chat rarely does ----
  rule("Pretends to be police / government agency", 30, [
    "\\bcbi\\b", "narcotics", "enforcement directorate", "\\bED (officer|team)\\b",
    "\\b(i am|i'm|this is|calling from|speaking from|we are from|main)\\s+(?!at\\b)(an?\\s+|the\\s+|from\\s+|with\\s+)?" +
      "((?!at\\b)\\w+\\s+){0,2}(police|inspector|customs|trai|rbi|income tax|cyber ?(cell|crime))\\b(?!\\s+(station|office|verification|portal))",
    "सीबीआई", "साइबर क्राइम", "नारकोटिक्स", "ईडी अधिकारी", "प्रवर्तन निदेशालय",
    "(पुलिस|इंस्पेक्टर|कस्टम्स).{0,15}(से बोल|बोल रहा|बोल रही)",
  ]),
  rule("'Digital arrest' / legal threat", 40, [
    "digital(ly)? arrest", "arrest warrant", "(will|going to) be arrested", "or you will be arrested",
    "case (has been )?(registered|filed) against you", "money laundering", "fir against you",
    "(investigated|investigation) (by|of) (the )?(ed|cbi|enforcement|police|cyber)",
    "डिजिटल अरेस्ट", "गिरफ्तार", "giraftaa?r", "giriftaa?r", "मनी लॉन्ड्रिंग", "वारंट", "एफआईआर", "case darj", "केस दर्ज",
    "जाँच में हैं", "investigation mein",
  ]),
  rule("Asks for money to be sent or moved", 30, [
    "transfer (the )?(money|amount|funds|\\w+ payment)", "transfer (all )?(your )?savings", "safe account",
    "pay (a |the )?(\\w+ )?(fine|fee|penalty)", "(fine|penalty) (bharo|bhejo|jama)", "जुर्माना",
    "(buy|send|kharido).{0,20}gift cards?", "gift cards?.{0,25}(code|kharido|bhejo)",
    "refundable deposit", "security deposit into",
    "(पैसे|पैसा|रकम|राशि).{0,25}(ट्रांसफर|भेज|डाल)", "खाते में (डाल|ट्रांसफर|जमा)", "(paise|paisa) (bhejo|bhej do|daal do|transfer karo)", "transfer karo", "एफडी तोड़", "fd tod", "सेफ़ अकाउंट", "सेफ अकाउंट",
  ]),
  rule("Asks for your UPI PIN / bank details", 35, [
    "(enter|type|put|daal\\w*|dalo)\\w* (your |apna )?(upi )?pin", "upi pin (daal|dalo|enter|bata|bhej)\\w*",
    "(enter|share|send|give) (your )?(bank|card|account|debit|credit) (details|number)",
    "(यूपीआई|upi) ?पिन (डालिए|डालें|डालो|बताइए)", "पिन डालिए",
  ]),
  rule("Asks to install an app / share screen", 35, [
    "anydesk", "teamviewer", "quick ?support", "screen ?shar", "install (this|an|the) app",
    "download (this|the) app", "\\bapk\\b",
    "एनीडेस्क", "स्क्रीन शेयर", "screen share kar", "ऐप डाउनलोड कीजिए", "app download karo",
  ]),
  rule("Rushes you (limited time / last chance)", 15, [
    "within (\\d+|one|two|24) (minutes|hours)", "last chance",
    "only (\\d+|one|two|three|four|five|few|ten) (slots?|plots?|seats?)( are)? left", "slots? (are )?left",
    "offer closes", "closes tonight", "once in a lifetime", "decide (now|in the next)",
    "will never (come back|get this)", "do not (waste time|take time)",
    "(\\d+|दो|तीन|चौबीस) घंटे में", "(\\d+|do|teen) ghante mein", "स्लॉट बचे", "slots? bache", "आज रात तक", "aaj raat tak", "मौका दोबारा नहीं", "mauka dobara nahi", "jaldi decide",
  ]),
  rule("Threatens to block account / SIM", 20, [
    "account (will be )?(blocked|suspended|frozen|closed)",
    "sim (card )?(will be )?(blocked|deactivated)",
    "ब्लॉक हो जाएगा", "बंद (हो जाएगा|कर दिया जाएगा)", "block ho jayega", "band ho jayega", "deactivate ho jayega", "फ्रीज़",
  ]),
  rule("Demands secrecy / stay on call", 25, [
    "don'?t (tell|inform) (anyone|your family)", "do not (disconnect|cut the call)", "do not leave the (video )?call",
    "stay on (the )?(call|video)", "keep (this|it) (secret|confidential)", "keep this case confidential",
    "किसी को (कुछ )?(मत|न) बता", "kisi ko (kuch )?mat bata", "कॉल मत काट", "call mat kaat", "गोपनीय", "ghar walon ko .{0,30}mat batana", "परिवार को .{0,30}मत बता",
    "कॉल पर बने रहिए", "call par bane rahiye", "do not disconnect",
  ]),
  rule("Drugs / illegal-items parcel story", 25, [
    "drugs", "illegal items", "ड्रग्स",
  ]),
  rule("Promises guaranteed / very high returns", 35, [
    "guaranteed? (returns?|profit|income)", "assured (returns?|profit|income)", "fixed returns?",
    "(double|triple) (your|the) money", "money will double", "\\d+ ?(%|percent) (return |profit )?(per|every|a) (day|week|month)",
    "\\d+ ?(%|percent) (daily|weekly|monthly)", "returns? (are |is )?guaranteed",
    "\\d+ ?% (returns?|profit) in (a|one|\\d+) (day|week|month)",
    "(zero|no) risk", "never (lose|loses)", "sure ?shot", "multibagger", "100% accura",
    "डबल हो जाएगा", "दोगुना", "कोई रिस्क नहीं", "koi risk nahi", "double ho jayega", "paisa double", "full guarantee", "फिक्स रिटर्न", "fixed return", "(\\d+|पाँच|सात|तीस|बीस) प्रतिशत (हर|रोज़)",
    "गारंटीड", "guaranteed (returns|profit)", "returns? pao", "(\\d+) ?(%|percent) (returns?|profit) (har|pao)", "मुनाफ़ा मिलेगा", "profit milega", "सौ प्रतिशत सटीक",
  ]),
  rule("Asks for a fee to withdraw / unlock profit", 35, [
    "(pay|deposit).{0,40}(to|before you can) (withdraw|unlock|release)", "withdrawal (fee|charge|tax)",
    "(tax|fee|charge)s? (first )?to withdraw", "upgrade fee", "(verification|compliance|conversion|clearance) (fee|charge)",
    "recharge .{0,20}to complete", "must (first )?pay .{0,30}(fee|tax)",
    "pay (the )?(tax|fees?|charges?|processing fee) (first|to claim|to receive)", "processing fee",
    "निकालने के लिए.{0,40}(फीस|टैक्स|चार्ज)", "nikalne ke liye.{0,40}(fee|tax|charge)", "withdraw karne ke liye.{0,40}(fee|tax|charge)",
    "विड्रॉल फीस", "withdrawal fees", "वेरिफिकेशन फीस", "verification fee", "(fee|tax|charge) (pehle )?bhar", "clearance fee", "registration fee", "रजिस्ट्रेशन फीस", "रजिस्ट्रेशन शुल्क",
  ]),
  rule("Recruit friends / referral income (Ponzi sign)", 25, [
    "(add|bring|invite|refer) .{0,20}(friends|people|relatives|members)", "referral (bonus|income)",
    "commission on", "build your team", "passive income", "multi ?level",
    "दोस्तों को जोड़", "doston ko add", "commission kamao", "team banao", "ज़्यादा लोग लाएँगे",
  ]),
  rule("Moves you to private group or unofficial app", 25, [
    "telegram (vip )?group", "whatsapp vip group", "vip group", "not on the play ?store", "premium members only",
    "personal (upi|account)", "institutional (trading )?account", "premium (whatsapp )?(vip )?group",
    "टेलीग्राम (वीआईपी |प्रीमियम )?ग्रुप", "प्ले स्टोर पर नहीं", "play store pe nahi", "पर्सनल खाते", "personal account mein", "वीआईपी ग्रुप", "vip group",
  ]),
  rule("Fake proof / big claims (screenshots, 'SEBI expert')", 25, [
    "screenshots? of (members|people|profits?)", "profit screenshots?",
    "sebi (certified|approved) (expert|advisor|mentor)", "government approv(ed|al)",
    "success rate", "testimonials", "bank statements? of (our )?members", "appears? on (tv|business)",
    "screenshots dekho", "सेबी सर्टिफाइड", "sebi certified", "सरकार से मंज़ूर", "government approved scheme", "टीवी पर भी आते",
  ]),
  rule("Risky property deal (no papers / no RERA / pay today)", 30, [
    "rera (number |registration )?(is )?(still )?(in process|will come later)",
    "no need to visit", "documents? (will come )?(only )?after (full )?payment",
    "no paperwork", "not registered under rera", "papers? (after|later)", "registry later",
    "(token|booking|advance) amount (today|now|tonight)", "half the market price", "pre ?launch offer",
    "आधे दाम", "aadhe daam", "कागज़ात .{0,30}बाद", "papers .{0,30}baad", "रेरा नंबर अभी प्रोसेस", "rera number abhi process", "साइट देखने की ज़रूरत नहीं", "site dekhne ki zaroorat nahi", "रजिस्ट्री बाद",
    "रेरा नंबर.{0,10}प्रोसेस में",
  ]),
  rule("Too-good-to-be-true offer", 20, [
    "lottery", "you have won", "\\bprize\\b", "part ?time job", "double your money", "earn \\d+ daily", "task job",
    "लॉटरी", "घर बैठे", "ghar baithe", "roz \\d+ kamao", "रोज़ .{0,10}कमाइए",
  ]),
  rule("Fake KYC / SIM block", 25, [
    "\\bkyc\\b.{0,60}(expire|expired|block|update (immediately|now)|link)", "(expire|expired|block|link|update).{0,60}\\bkyc\\b",
    "केवाईसी.{0,40}(एक्सपायर|ब्लॉक|लिंक|अपडेट)", "(एक्सपायर|ब्लॉक|लिंक|अपडेट).{0,40}केवाईसी",
    "sim .{0,30}(deactivat|block)", "सिम .{0,30}बंद", "(call|contact) this number", "is number par call",
  ]),

  // ---- more Indian scam types (Chakshu families). One clear hit is enough for a loud warning. ----
  rule("UPI collect, QR-to-receive, or a personal handle", 45, [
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
    "(click here|tap here|https?://).{0,80}(refund|cashback|रिफंड|receive it|claim it)",
  ]),
  rule("Task job, mule account, or a fee before the work starts", 45, [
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
    "(mobile tower|मोबाइल टावर|छत).{0,50}(rent|token|roof|छत|टोकन|किराया|यूपीआई|upi)",
  ]),
  rule("Utility cut-off, fake subsidy, or a fee on a government scheme", 45, [
    "(bijli|electricity|power|बिजली).{0,50}(disconnect|cut off|kaat|काट)",
    "(lpg|indane|इंडेन).{0,40}(subsidy|bonus|सब्सिडी|बोनस).{0,30}(fee|link|hold|रुका|फीस|लिंक)",
    "(lic|एलआईसी).{0,30}(bonus|maturity).{0,30}(fee|link|processing)",
    "(pm-?kisan|पीएम किसान).{0,40}(fee|link|held|रुकी)",
    "(customer care|कस्टमर केयर).{0,40}(anydesk|screen share|स्क्रीन शेयर)",
    "refund agent", "रिफंड एजेंट",
  ]),
  rule("Fake tax notice, Aadhaar block, or SIM block in hours", 45, [
    "(income tax|gst|इनकम टैक्स|जीएसटी).{0,40}(notice|penalty|raid|जुर्माना|नोटिस)",
    "(aadhaar|aadhar|आधार).{0,40}(misuse|blocked|दुरुपयोग|ब्लॉक)",
    "(sim|सिम).{0,25}(block|बंद).{0,25}(hour|घंटे|2 ghante)",
    "(trai|dot).{0,40}(sim|सिम).{0,30}(block|link|otp)",
  ]),
  rule("Customs parcel held, or India Post fee link", 45, [
    "(customs|fedex|कस्टम्स).{0,40}(duty|clearance|detained|drugs|रोक|ड्यूटी)",
    "(parcel|पार्सल).{0,30}(drugs|ड्रग्स|customs duty|clearance fee)",
    "(india post|भारतीय डाक|speed post).{0,70}(redeliver|पुनर्वितरण|fee|शुल्क|रुपये|rs\\.? ?\\d+|held).{0,40}(link|लिंक|click|क्लिक|pay|भर)",
    "(india post|भारतीय डाक|speed post).{0,60}(link|लिंक).{0,40}(fee|pay|रुपये|भर|bhar|शुल्क)",
  ]),
  rule("Demands payment with a gift card", 45, [
    "(?<!not )(?<!never )pay with (a |the )?gift cards?",
    "payment with gift cards?", "gift cards? se pay",
    "गिफ्ट कार्ड से (pay|भुगतान|भेज)",
  ]),
  rule("Family in trouble, or a boss demanding gift cards", 45, [
    "(new|naya|नया|dusra|दूसरा|another).{0,16}(number|no\\b|नंबर|नम्बर).{0,70}(emergenc|इमरजेंसी|accident|हादसा|hospital|अस्पताल|madad|मदद|urgent|musibat|मुसीबत|trouble|help|फँस|fas|bachao|बचाओ)",
    "(emergenc|इमरजेंसी|हादसा|accident|मुसीबत).{0,50}(new number|naya number|नया नंबर|dusra number|दूसरा नंबर)",
    "(number|नंबर|नम्बर).{0,20}(badal|change|बदल).{0,40}(emergenc|इमरजेंसी|मदद|हादसा|accident)",
    "(police station|पुलिस स्टेशन).{0,60}(do not tell|mat bat|न बता|upi|भेज|यूपीआई)",
    "(boss|बॉस).{0,40}(buy gift card|gift cards?.{0,20}(code|kharido|bhej)|गिफ्ट कार्ड खरीद)",
    "(hacked|hack हो).{0,30}(otp|pay|upi|भेज)",
  ]),
  rule("Card clone, AePS, cheque excess, or expiring reward points", 45, [
    "(card|कार्ड).{0,20}(cloned|clone|क्लोन)",
    "aeps.{0,30}(otp|pin|withdraw)", "एईपीएस",
    "(cheque|चेक).{0,30}(cleared|clear|क्लियर).{0,30}(extra|refund|वापस|wapas)",
    "reward points.{0,45}(link|otp|processing fee|click)",
    "रिवॉर्ड पॉइंट.{0,50}(लिंक|फीस|otp)",
    "(sim swap|e-?sim).{0,20}(otp|qr)",
  ]),
  rule("Trading group, IPO fee, fund recovery, or a fake SEBI expert", 45, [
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
    "(chit fund|चिट फंड).{0,30}(guaranteed|double|installment|किस्त)",
  ]),
  rule("Crypto wallet drain or cloud mining", 45, [
    "(seed phrase|recovery phrase|private key|सीड फ्रेज)",
    "(usdt|crypto|bitcoin).{0,40}(withdrawal fee|guaranteed|seed|pool|doubles)",
    "(airdrop|rug pull|रग पुल|pump and dump).{0,30}(wallet|seed|invest|bonus|बोनस)",
    "cloud mining",
  ]),
  rule("Exam paper, quota seat, scholarship fee, or a fake degree", 45, [
    "(question paper|paper leak|पेपर लीक|प्रश्न पत्र).{0,40}(pay|upi|sell|bech|पैसे|बेच)",
    "(management quota|मैनेजमेंट कोटा).{0,30}(pay|donation|डोनेशन|seat|सीट)",
    "(scholarship|स्कॉलरशिप).{0,40}(processing fee|to claim|paane ke liye|फीस भर|प्रोसेसिंग)",
    "(degree certificate|डिग्री).{0,30}(without exam|बिना परीक्षा|fee|फीस)",
  ]),
  rule("Loan fee, CIBIL repair, or a fake credit card", 45, [
    "(pre-?approved|instant|प्री-?अप्रूव्ड) loan.{0,40}(fee|advance|फीस|एडवांस)",
    "एडवांस फीस",
    "(loan|लोन).{0,50}(insurance fee|insurance fees|premium|बीमा|प्रीमियम)",
    "(insurance premium|बीमा प्रीमियम|premium).{0,40}(loan|लोन|bhar|pay|भर|credit)",
    "(sanction|सैंक्शन).{0,40}(premium|processing|fee|फीस|प्रीमियम).{0,30}(bhar|pay|पहले|pehle|भर)",
    "(cibil|सिबिल).{0,30}(repair|ठीक|improve|fee|फीस)",
    "(loan app|लोन ऐप).{0,30}(processing fee|contacts|फीस)",
    "credit card.{0,30}(processing fee|higher limit|ज्यादा लिमिट)",
  ]),
  rule("OLX advance, fake shop, or ticket resale", 45, [
    "(army|military) officer.{0,40}(olx|advance|courier|ओएलएक्स|एडवांस)",
    "आर्मी अफसर.{0,40}(ओएलएक्स|एडवांस|कूरियर)",
    "(olx|ओएलएक्स).{0,30}(advance|token|एडवांस|टोकन)",
    "cash on delivery brushing", "ब्रशिंग ऑफर",
    "(concert|ticket).{0,20}(resale|half price|आधे दाम)",
    "pay the full amount on this upi", "पूरी रकम.{0,20}(यूपीआई|upi)", "booking fee",
  ]),
  rule("Malicious APK, chalans, or a social-media login phish", 45, [
    "(e-?challan|चालान).{0,50}(apk|एपीके|download|install|डाउनलोड|इंस्टॉल)",
    "(wedding (card|invite)|शादी का कार्ड|शादी.{0,15}कार्ड).{0,40}(apk|install|डाउनलोड|एपीके|इंस्टॉल)",
    "(instagram|इंस्टाग्राम).{0,30}(copyright|blue tick|कॉपीराइट|ब्लू टिक)",
    "antivirus apk", "एंटीवायरस एपीके",
  ]),
  rule("Sextortion, morphed photo, or deepfake nudes", 45, [
    "sextortion", "honey ?trap", "हनी ट्रैप",
    "(nude|morphed|morph|नग्न|मॉर्फ).{0,40}(pay|viral|upi|पैसे|वायरल)",
    "(video call|recording|record|clip|क्लिप|रिकॉर्ड).{0,80}(upi|यूपीआई|pay|paisa|blackmail|bhej|भेज|family|परिवार|office|ऑफिस)",
    "(deepfake|डीपफेक).{0,80}(nude|pay|publish|paise|नग्न|पैसे|प्रकाशित)",
    "webcam video",
  ]),
  rule("Lottery, KBC, or inheritance fee", 45, [
    "(kbc|kaun banega|कौन बनेगा).{0,40}(winner|prize|fee|tax|विनर|इनाम|फीस)",
    "(lottery|लॉटरी|giveaway|गिवअवे|lucky draw|लकी ड्रॉ).{0,50}(claim fee|processing|fee|क्लेम|फीस|इनाम|prize|otp|pay|won|जीत)",
    "(inheritance|विरासत).{0,30}(fee|tax|lawyer|फीस|वकील)",
    "you have won.{0,30}(fee|processing)",
  ]),
  rule("Call forwarding, IVR press-1, or a wangiri callback", 45, [
    "\\*401\\*", "call ?forwarding", "कॉल फॉरवर्ड",
    "(press|dabao|दबा).{0,6}1.{0,40}(account|block|otp|खाता|ब्लॉक)",
    "(wangiri|वांगिरी).{0,20}(prize|lottery|इनाम|लॉटरी)",
  ]),
  rule("Fake rent, darshan, visa, or airline refund", 45, [
    "(देखने से पहले|dekhne se pehle|before you visit|photos only|without visit).{0,40}(upi|यूपीआई|token|टोकन)",
    "(token|टोकन|deposit|डिपॉजिट).{0,30}(upi|यूपीआई).{0,40}(before|visit|photos|देख)",
    "(darshan|दर्शन|helicopter|हेलीकॉप्टर).{0,30}(booking|advance|बुकिंग|एडवांस)",
    "(visa).{0,25}(guaranteed|file|फीस|fee)", "वीजा फाइल",
    "(flight|airline|फ्लाइट).{0,25}(refund|cancelled|रद्द).{0,30}(fee|otp|फीस)",
  ]),
  rule("Fake donation, medicine, health card, betting, or game top-up", 45, [
    "(relief fund|राहत कोष|crowdfunding|क्राउडफंडिंग).{0,40}(upi|fee|donation|चंदा|फीस)",
    "(ayushman|आयुष्मान|health card).{0,30}(expired|fee|renew|एक्सपायर|फीस)",
    "(cancer|कैंसर) medicine.{0,25}(guaranteed|pay|courier|गारंटी)",
    "(betting app|सट्टा|colour prediction|color prediction).{0,30}(guaranteed|recharge|invest|गारंटी)",
    "(free fire|bgmi).{0,25}(uc|diamond|डायमंड)",
    "(dream11|ड्रीम11).{0,25}(sure team|पक्की टीम|guaranteed)",
  ]),
  rule("Voice clone, AI girlfriend, or a doorstep fee demand", 45, [
    "(voice clone|आवाज़ क्लोन).{0,80}(transfer|pay|भेज|पैसे|paise)",
    "(ai girlfriend|एआई गर्लफ्रेंड).{0,30}(pay|subscription|fee|भरो)",
    "(jewellery|गहने).{0,30}(token|polish|टोकन|पॉलिश)",
    "(aadhaar|आधार) camp.{0,30}(fee|otp|फीस)",
    "atm helper",
  ]),

  // ---- weak flags: everyday words. They explain a score but never make a text HIGH by themselves ----
  rule("Mentions an OTP / PIN / password", 10, [
    "\\botp\\b", "one time password", "\\bcvv\\b", "verification code", "security code",
    "\\bpin\\b(?!\\s?code)", "\\bpassword\\b",
    "ओटीपी", "सीवीवी", "पिन(?!\\s?कोड)", "पासवर्ड",
  ], true),
  rule("Uses urgency words", 10, [
    "immediately", "right now", "\\burgent(ly)?\\b", "tonight",
    "तुरंत", "turant", "ज़रूरी", "jaldi",
  ], true),
  rule("Mentions a parcel / courier", 10, [
    "parcel", "courier", "fedex", "पार्सल", "कूरियर",
  ], true),
  rule("Mentions an authority / tax / KYC", 10, [
    "\\bpolice\\b", "\\bcustoms\\b", "\\btrai\\b", "\\brbi\\b", "income tax", "inspector", "\\bkyc\\b", "cyber ?(cell|crime)",
    "पुलिस", "कस्टम्स", "ट्राई", "इंस्पेक्टर", "केवाईसी", "आयकर",
  ], true),
  rule("Mentions UPI / profit / commission / prizes", 10, [
    "\\bupi\\b", "cashback", "मुनाफ", "गारंटी", "कमीशन", "स्क्रीनशॉट", "टेलीग्राम", "इनाम", "ईनाम", "inaam",
  ], true),
];

/* ------------------------------------------------------------------ *
 * 4. "Is the sender asking the reader for something?" and the benign tests
 * ------------------------------------------------------------------ */

const CHANNEL = rx(
  "https?://|www\\.|\\bbit\\.ly/|\\bt\\.me/|\\bwa\\.me/|" +
  "\\bclick here\\b|\\btap here\\b|\\blink\\b|लिंक|" +
  "\\.apk\\b|\\bapk\\b|एपीके");
const SECRET_WORD = rx("\\botp\\b|\\bo\\.t\\.p\\b|ओटीपी|\\bcvv\\b|सीवीवी|\\bpin\\b(?!\\s?code)|पिन(?!\\s?कोड)");
const PAYEE = rx(
  "[a-z0-9._-]{2,}@(okaxis|okhdfcbank|okicici|oksbi|paytm|ybl|ibl|axl)\\b|" +
  "\\b[6-9]\\d{9}\\b|\\+91[\\s-]?[6-9]\\d{9}");

const FIXED_ASK_SRC =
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
  "पैसे डाल|paisa daal|paise daal|daal de";

const STEM_ONLY = rx("^(?:bhej|daal|dal|jama|laga|lagaa|bhar|lauta|laut|lota|bata|wapas|vaapas)$");
const IMPERATIVE_WORD = rx(
  "^(?:(bhej|daal|dal|jama|laga|lagaa|bhar|lauta|lota|bata)" +
  "(o|iye|iyega|ijiye|ijiyega|na|do|de|dena|dijiye|dijiyega))$");
const PAST_WORD = new Set(["diya", "diye", "dia", "di", "chuka", "chuki", "chuke", "gaya", "gayi", "gaye", "tha", "thi", "the"]);
const HELPER = new Set(["kar", "do", "de"]);
const POLITE_WORD = new Set(["do", "de", "dena", "dijiye", "dijiyega", "deejiye", "karo", "kijiye", "kijiyega", "karna", "na", "iye", "iyega"]);
const NEGATED_ASK = rx("(don't|do not|never|mat|nahi|nahin)\\s*$|(नहीं|मत|न)\\s*$");

function negatedBefore(text, at) {
  const from = Math.max(at - 16, 0);
  return NEGATED_ASK.test(text.slice(from, at));
}

function hinglishStemAsk(text) {
  const words = [...text.matchAll(/[A-Za-z]+/g)];
  for (let i = 0; i < words.length; i++) {
    const word = words[i][0];
    const at = words[i].index;
    if (IMPERATIVE_WORD.test(word)) {
      if (!negatedBefore(text, at)) return true;
      continue;
    }
    if (!STEM_ONLY.test(word)) continue;
    const next = words[i + 1]?.[0]?.toLowerCase();
    if (next === undefined) continue;
    const next2 = words[i + 2]?.[0]?.toLowerCase();
    if (PAST_WORD.has(next) || (HELPER.has(next) && next2 !== undefined && PAST_WORD.has(next2))) continue;
    const polite = POLITE_WORD.has(next) || (next === 'kar' && next2 !== undefined && POLITE_WORD.has(next2));
    if (polite && !negatedBefore(text, at)) return true;
  }
  return false;
}

function anyAsk(text) {
  const fixed = new RegExp(FIXED_ASK_SRC, 'gi');
  for (const m of text.matchAll(fixed)) {
    if (!negatedBefore(text, m.index)) return true;
  }
  return hinglishStemAsk(text);
}

function demandsFromReader(text) {
  if (!anyAsk(text)) return false;
  const official = rx("official (app|website|site|portal)|authorised centre|authorized center|आधिकारिक ऐप|आधिकारिक वेबसाइट|अधिकृत केंद्र").test(text);
  const privateChannel = rx("\\bupi\\b|यूपीआई|gift card|गिफ्ट कार्ड|\\botp\\b|ओटीपी|whatsapp|telegram|\\bapk\\b|paisa daal|पैसे डाल").test(text);
  return !official || privateChannel;
}

function capWouldHideAScam(text, modelScore, ask) {
  if (modelScore >= 85) return true;
  if (ask) return true;
  if (CHANNEL.test(text)) return true;
  if (SECRET_WORD.test(text)) return true;
  if (PAYEE.test(text)) return true;
  return false;
}

const PAST_REPORT = rx(
  "\\b(bought|purchased|kharida|kharide|kharidi|deducted|kaat li|already (sent|paid)|bhej diya|bhej diye|no action)\\b|" +
  "काट ली|जमा हो गई|आ गई है|आ गया है|मैंने भेज दिया|भेज दिए|maine bhej diya");
const QUIET_CONFIRMATION = rx(
  "\\b(processed|credited|debited|successful|successfully|completed)\\b|" +
  "\\b(process|credit|debit|complete)\\b.{0,24}\\bho\\s+(chuk\\w*|gaya|gayi|gaye)\\b|" +
  "सफलतापूर्वक|सफल रहा|सफल हुई|सफल हुआ|" +
  "प्रोसेस हो चुकी|प्रोसेस हो चुका|प्रोसेस हो गया|प्रोसेस हो गई|" +
  "क्रेडिट हो चुका|क्रेडिट हो गया|डेबिट हो चुका|डेबिट हो गया|" +
  "पूरा हो चुका|पूरी हो चुकी|पूर्ण हो चुका");
const KNOWN_BUSINESS = rx(
  "official (app|website|site|portal)|authorised centre|authorized center|" +
  "आधिकारिक ऐप|आधिकारिक वेबसाइट|अधिकृत केंद्र|bank will never|never asks for (an )?(otp|pin|fee)");
const READER_WARNING = rx(
  "मत देना|मत भेज|नहीं माँग|nahi mang|mat dena|mat bhej|don't (pay|believe|fall)|do not (pay|believe)|" +
  "never pay|काट देना|hang up|ignore the (email|call|message)|अनदेखा|यह ठगी|ye scam|ye thagi|धोखा है|" +
  "beware|savdh?aan|सावधान|scammers?|अगर कोई|agar koi|if (someone|a stranger|koi )");
const SOMEONE_ELSE_LOST = rx("(uncle|चाचा|chacha|mama|मामा|mere dost|my friend|neighbour).{0,50}(lost|gava|ganva|गँवा|गवा दिए)");

function knownBusiness(text) {
  if (!KNOWN_BUSINESS.test(text)) return false;
  return !rx("\\bupi\\b|यूपीआई|whatsapp|telegram|\\bapk\\b|एपीके").test(text);
}

const clearBenignContext = (text) =>
  READER_WARNING.test(text) || SOMEONE_ELSE_LOST.test(text) || PAST_REPORT.test(text) ||
  knownBusiness(text) || QUIET_CONFIRMATION.test(text);

/* ------------------------------------------------------------------ *
 * 5. The score (ScamDetector.analyze)
 * ------------------------------------------------------------------ */

const REQUEST_WEIGHT = 60;

export function levelFor(score, usedAi) {
  if ((score >= 70 && usedAi) || (score >= 60 && !usedAi)) return 'HIGH';
  if ((score >= 40 && usedAi) || (score >= 30 && !usedAi)) return 'MEDIUM';
  return 'LOW';
}

export function analyze(text, model) {
  if (!text || !text.trim()) {
    return { score: 0, level: 'LOW', reasons: [], usedAi: !!model, signals: 0, modelScore: 0, heard: [] };
  }

  // 1) Red flags: they explain the score and correct it
  let strongPts = 0;
  let weakPts = 0;
  let otpOnly = false;
  const strongReasons = [];
  const weakReasons = [];
  const heard = [];

  const request = findOtpRequest(text);
  if (request) {
    strongPts += REQUEST_WEIGHT;
    strongReasons.push({
      flag: 'Asks you to hand over an OTP / PIN / CVV / code',
      heard: request,
      weight: REQUEST_WEIGHT,
      weak: false,
    });
    heard.push(request);
  }
  for (const r of RULES) {
    let match = null;
    for (const p of r.patterns) {
      match = p.exec(text);
      if (match) break;
    }
    if (!match) continue;
    const line = { flag: r.redFlag, heard: match[0], weight: r.weight, weak: r.weak };
    heard.push(match[0]);
    if (r.weak) {
      weakPts += r.weight;
      weakReasons.push(line);
      if (r.redFlag.startsWith('Mentions an OTP')) otpOnly = true;
    } else {
      strongPts += r.weight;
      strongReasons.push(line);
    }
  }
  const weakOnly = strongPts === 0 && weakReasons.length > 0;
  const points = strongPts + (strongPts > 0 ? Math.min(weakPts, 20) : 0);

  // 2) Score: the AI model, corrected by the rules
  const usedAi = !!model;
  const modelScore = model ? Math.round(model.predict(text) * 100) : 0;
  let score;
  if (model) {
    score = modelScore;
    if (request) score = Math.max(score, 85);                        // a real request is HIGH
    else if (points >= 45) score = Math.max(score, 72);              // several flags together: HIGH
    else if (strongPts >= 30) score = Math.max(score, 55);           // one big flag: at least a warning
    else if (weakOnly && otpOnly) score = Math.min(score, 30);       // OTP only mentioned: normal
    else if (weakOnly) score = score >= 70 ? 60 : Math.min(score, 39); // everyday words only: at most MEDIUM
  } else {
    score = Math.min(strongPts + Math.min(weakPts, 20), 100);
  }

  const ask = !!request || demandsFromReader(text);
  const benign = clearBenignContext(text);
  if (benign && !capWouldHideAScam(text, modelScore, ask)) score = Math.min(score, 30);
  else if (usedAi && modelScore >= 40 && !weakOnly) score = Math.max(score, modelScore);

  const level = levelFor(score, usedAi);
  const reasons = strongReasons.concat(
    strongReasons.length > 0 || level !== 'LOW' ? weakReasons : []);
  return { score, level, reasons, usedAi, signals: strongPts, modelScore, heard };
}
