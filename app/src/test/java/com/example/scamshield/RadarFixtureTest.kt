package com.example.scamshield

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Scam radar on REAL Google News RSS files saved on 29 Nov 2026 (src/test/resources/rss):
 * reading the feed (incl. Hindi), tagging, throwing away non-scam stories, merging duplicates, scoring.
 */
class RadarFixtureTest {
    private val now = java.time.Instant.parse("2026-11-29T00:00:00Z").toEpochMilli()
    private fun feed(name: String) = RssParser.parse(File("src/test/resources/rss/$name").inputStream())

    @Before fun model() {
        TrendScorer.setModel(ScamModel.fromJson(File("src/main/assets/trend_model.json").readText(Charsets.UTF_8)))
    }

    private fun tag(title: String, source: String = "The Times of India") =
        NewsTagger.tag(title, "", source, "https://example.test/$title", now, "Pune", "Maharashtra")

    // ---------------------------------------------------------------- reading the feed
    @Test fun englishFeedIsReadAndCleaned() {
        val items = feed("pune_cyber_fraud_en.xml")
        assertEquals(42, items.size)
        val first = items[0]
        assertEquals("Pune retired doctor, wife lose Rs 10 lakh in fake pension card app fraud", first.title)   // " - Medical Dialogues" removed
        assertEquals("Medical Dialogues", first.source)
        assertTrue(first.link.startsWith("https://news.google.com/"))
        assertEquals("", first.desc)                                  // Google's description only repeats headline + outlet
        assertEquals(java.time.Instant.parse("2026-11-25T10:59:52Z").toEpochMilli(), first.date)
        assertTrue(items.all { it.title.isNotBlank() && it.source.isNotBlank() && it.date > 0 })
    }

    @Test fun hindiFeedKeepsDevanagari() {
        val items = feed("pune_thagi_hi.xml")
        assertEquals(65, items.size)
        assertTrue(items.any { "डिजिटल अरेस्ट" in it.title })
        assertTrue("no broken characters", items.none { '\uFFFD' in it.title || "à¤" in it.title })
        assertTrue(items.none { it.title.endsWith(" - ${it.source}") })
    }

    @Test fun googleBlockPageIsNotRss() {
        // Google answers HTTP 503 with a "Sorry..." web page: the parser must refuse it so the app can say "couldn't reach the news"
        try { RssParser.parse(File("src/test/resources/rss/google_503_sorry_page.html").inputStream()); fail("should throw") }
        catch (e: org.xml.sax.SAXException) { /* expected */ }
    }

    @Test fun emptyOrBrokenFeedsGiveNoStories() {
        assertEquals(0, RssParser.parse("<?xml version=\"1.0\"?><rss><channel><title>x</title></channel></rss>".byteInputStream()).size)
        val noDate = "<rss><channel><item><title>Man duped of Rs 5 lakh - Mint</title><link>u</link><pubDate>garbage</pubDate></item></channel></rss>"
        val i = RssParser.parse(noDate.byteInputStream()).single()
        assertEquals("Man duped of Rs 5 lakh", i.title); assertEquals(0L, i.date)
    }

    // ---------------------------------------------------------------- tagging
    @Test fun moneyRules() {
        assertEquals(listOf(5_000_000L), NewsTagger.rupees("dupes 11 residents of over Rs 50 lakh"))
        assertEquals(listOf(22_000_000L), NewsTagger.rupees("Boss Scam of ₹2.2 Crore: police recover ₹1.81 Crore"))   // recovered money is not the loss
        assertEquals(listOf(1_000_000L), NewsTagger.rupees("loses Rs 10,00,000"))
        assertEquals(listOf(6_600_000L), NewsTagger.rupees("सात दिन में 66 लाख की साइबर ठगी"))
        assertEquals(listOf(12_500_000L), NewsTagger.rupees("1.25 करोड़ रुपये का गांजा"))
        assertEquals(emptyList<Long>(), NewsTagger.rupees("a 15-20% monthly return"))
    }

    @Test fun taggingOfRealHeadlines() {
        tag("Telegram investment scam dupes 11 Visakhapatnam residents of over Rs 50 lakh").let {
            assertEquals("investment", it.kind); assertEquals("Visakhapatnam", it.city); assertEquals("Andhra Pradesh", it.state)
            assertEquals(11, it.victims); assertEquals(5_000_000L, it.totalLoss)
        }
        tag("Coimbatore engineer loses Rs 1.44 lakh to fake traffic challan scam").let {
            assertEquals("bill_challan", it.kind); assertEquals("Coimbatore", it.city); assertEquals(144_000L, it.totalLoss)
        }
        tag("84-Year-Old Loses ₹45.2 Lakh in Digital Arrest Trap", "The420").let {
            assertEquals("digital_arrest", it.kind); assertTrue(it.targetsVulnerable); assertTrue(it.impersonates); assertEquals(4_520_000L, it.maxSingleLoss)
        }
        tag("₹1.61 Crore Vanishes in AI-Based Share Trading Scheme, 28 Investors Duped").let { assertEquals(28, it.victims) }
        tag("सहारनपुर: सेवानिवृत्त बैंक अधिकारी की पत्नी को सात दिन तक रखा डिजिटल अरेस्ट", "Amar Ujala").let {
            assertEquals("digital_arrest", it.kind); assertEquals("Saharanpur", it.city); assertEquals("Uttar Pradesh", it.state); assertTrue(it.targetsVulnerable)
        }
        tag("Mumbai Digital Arrest Fraud: Seven Held in ₹1.69 Crore Mumbai Cyber Scam.").let { assertFalse("an arrest is not an advisory", it.officialAdvisory) }
        tag("RBI warns of fake KYC calls", "Hindustan Times").let { assertTrue(it.officialAdvisory) }
        tag("Fake KYC calls hit Pune", "ABP Majha").let { assertTrue(it.onTv) }
        tag("Fake KYC calls hit Pune", "Hyderabad Mail").let { assertFalse("Hyderabad is not RBI / zee", it.onTv || it.officialAdvisory) }
        tag("Pune man duped by Mumbai caller posing as CBI officer").let { assertEquals("the city named first", "Pune", it.city) }
        tag("Telangana loses ₹50 crore to ‘digital arrest’ scams in 10 months").let { assertEquals("a statistic, not a victim", 0L, it.maxSingleLoss) }
        tag("Fake cops had him trapped for 11 days. Then a real policeman called").let { assertEquals("digital_arrest", it.kind) }
        tag("43-yr-old private firm employee in Pune duped of ₹31 lakh in online share-trading fraud").let { assertEquals("investment", it.kind) }
        tag("Odisha Cyber Police Arrest Three In Delhi For Rs 29.54 Lakh Online Investment Fraud").let {
            assertEquals("state named first wins over a city in another state", "", it.city); assertEquals("Odisha", it.state) }
        tag("Maharashtra: Sangli Medical Student Loses ₹12 Lakh In Online Ludo Gaming Fraud").let { assertEquals("Sangli", it.city) }
        tag("दिल्ली में अंतरराष्ट्रीय साइबर ठगी गिरोह का भंडाफोड़, 164 विदेशी नागरिक मुक्त").let { assertEquals("rescued people are not scam victims", 1, it.victims) }
        tag("21 राज्यों के 150 लोगों से 113 करोड़ रुपए की साइबर ठगी").let { assertEquals(150, it.victims); assertEquals("113 crore is a statistic", 0L, it.maxSingleLoss) }
        tag("Fake pension card app traps elderly couple in ₹10 lakh scam").let { assertFalse("an unknown kind is not automatically a new method", it.newMethod) }
    }

    @Test fun storiesThatAreNotScamReportsAreDropped() {
        for (t in listOf(
            "पुणे पुलिस ने 1.25 करोड़ रुपये का 250 किलोग्राम गांजा जब्त किया, दो गिरफ्तार",     // drugs: "arrest" in Hindi is not a digital arrest
            "बडगाम पुलिस की नशा विरोधी मुहिम तेज, पांच तस्कर गिरफ्तार",
            "रिकॉर्ड विदेशी निवेश और कम तेल कीमतों के बीच रुपये ने छुआ उच्च स्तर",                 // economy news with the word "investment"
            "US House passes bill targeting China-Linked scam centres, citing \$10 billion annual losses",
            "Pune: FDA raids sweet shop, 512 kg destroyed",
        )) assertFalse(t, NewsTagger.isScamStory(t))
        for (t in listOf("Pune Logistics Firm Loses ₹30 Lakh to Fake Boss Message", "Pune Man Loses Lakhs After Calling Fake Hotel Booking Number",
            "13 दिन डिजिटल अरेस्ट, नहाते वक्त भी वीडियो कॉल चालू", "Fake E-Challan Scam: Cyber Crime Warning")) assertTrue(t, NewsTagger.isScamStory(t))
    }

    // ---------------------------------------------------------------- whole pipeline on the saved feeds
    private fun pipeline(): MutableList<Incident> {
        val list = mutableListOf<Incident>()
        for (f in listOf("pune_cyber_fraud_en.xml", "maharashtra_cyber_crime_en.xml", "pune_thagi_hi.xml")) TrendRepo.ingest(list, feed(f), "Pune", "Maharashtra", now)
        return list
    }

    @Test fun freshUnknownScamInRealNewsShowsAsNew() {
        val list = pipeline()
        val other = list.filter { it.kind == TrendCatalog.OTHER.id }
        assertTrue("saved news kept an unknown-kind scam", other.isNotEmpty())
        assertTrue("a fresh unknown scam shows as new even when older ordinary stories share the card",
            isNewScam(other, TrendCatalog.OTHER, now))
        assertTrue("the news did not call these a new method, so they must not all raise the score", other.none { it.newMethod })
        val stale = other.filter { now - it.firstSeen >= NEW_SCAM_WINDOW_MS }
        assertTrue(stale.isNotEmpty())
        assertFalse("old ordinary news alone is not a new scam", isNewScam(stale, TrendCatalog.OTHER, now))
        val known = list.filter { it.kind != TrendCatalog.OTHER.id }.groupBy { it.kind }
        assertTrue(known.isNotEmpty())
        for ((k, g) in known) assertFalse("$k", isNewScam(g, TrendCatalog.byId(k), now))
    }

    @Test fun pipelineKeepsRealScamsAndMergesDuplicates() {
        val list = pipeline()
        val read = listOf("pune_cyber_fraud_en.xml", "maharashtra_cyber_crime_en.xml", "pune_thagi_hi.xml").sumOf { feed(it).size }
        assertEquals(134, read)
        assertTrue("kept ${list.size}", list.size in 20..45)
        // the same ₹66 lakh Saharanpur case, told by 6+ outlets in English and Hindi, is ONE incident
        val sah = list.filter { it.city == "Saharanpur" && it.maxSingleLoss in 6_500_000..6_700_000 }
        assertEquals(sah.map { it.title }.toString(), 1, sah.size)
        assertTrue(sah[0].sources.size >= 4)
        // the Pune ₹30 lakh boss-message fraud, 4 outlets
        val boss = list.single { it.city == "Pune" && it.maxSingleLoss == 3_000_000L }
        assertTrue(boss.sources.size >= 3)
        // nothing but scams: no drug bust, no politics, no foreign story
        assertTrue(list.none { "गांजा" in it.title || "तस्कर" in it.title || "US House" in it.title })
        // bookkeeping
        assertTrue(list.all { it.firstSeen <= now && it.lastUpdate <= now && now - it.lastUpdate < 14 * 86_400_000L })
        assertTrue(list.all { it.headlines.isNotEmpty() && it.sources.isNotEmpty() })
        val again = list.size
        for (f in listOf("pune_cyber_fraud_en.xml", "pune_thagi_hi.xml")) TrendRepo.ingest(list, feed(f), "Pune", "Maharashtra", now)
        assertEquals("a second refresh adds nothing new", again, list.size)
    }

    @Test fun oldAndFutureStoriesAreHandled() {
        val item = { date: Long -> RssItem("Man duped of Rs 5 lakh in digital arrest scam", "", "Mint", "u$date", date) }
        val list = mutableListOf<Incident>()
        TrendRepo.ingest(list, listOf(item(now - 20 * 86_400_000L)), "Pune", "Maharashtra", now)
        assertEquals("20 days old is dropped", 0, list.size)
        TrendRepo.ingest(list, listOf(item(now + 5 * 86_400_000L)), "Pune", "Maharashtra", now)
        assertEquals(1, list.size); assertEquals("a date in the future counts as now", now, list[0].lastUpdate)
        val undated = mutableListOf<Incident>()
        TrendRepo.ingest(undated, listOf(item(0)), "Pune", "Maharashtra", now)
        assertEquals(now, undated.single().lastUpdate)
    }

    @Test fun realNewsAloneDoesNotShoutCritical() {
        // 29 Nov 2026 Pune: a handful of single-victim stories must read Low / Medium / High, never an instant Critical alert
        val list = pipeline()
        for (sc in Scope.values()) {
            val inc = list.filter { when (sc) { Scope.CITY -> it.city == "Pune"; Scope.STATE -> it.state == "Maharashtra"; else -> true } }
            for ((k, g) in inc.groupBy { it.kind }) {
                val s = TrendScorer.score(Trend(TrendCatalog.byId(k), sc, "x", g, emptyList()))
                assertTrue("$sc $k ${s.score} ${s.steps}", s.level != TrendLevel.CRITICAL)
                assertTrue(s.score in 0..99)
            }
        }
    }

    // ---------------------------------------------------------------- duplicates
    private fun inc(title: String, kind: String, city: String, loss: Long = 0, victims: Int = 1, src: String = "A", tv: Boolean = false,
                    vuln: Boolean = false, imp: Boolean = false, new: Boolean = false, adv: Boolean = false, famous: Boolean = false) =
        Incident("i" + title.hashCode(), kind, title, city, "", now, now, victims, 0, loss, loss, vuln, imp, famous, new, adv, title,
            mutableListOf(NewsSource(src, "u$title", tv, false)), mutableListOf(title))

    @Test fun duplicateRules() {
        val en = inc("Retired Bank Officer's Wife Duped of ₹66 Lakh in Seven-Day Digital Arrest in Saharanpur", "digital_arrest", "Saharanpur", 6_600_000)
        val hi = inc("सहारनपुर: सेवानिवृत्त बैंक अधिकारी की पत्नी को सात दिन तक डिजिटल अरेस्ट, 66 लाख की ठगी", "digital_arrest", "Saharanpur", 6_600_000)
        assertTrue("same amount, Hindi vs English", NewsTagger.sameIncident(en, hi))
        assertTrue("65 vs 66 lakh is the same case", NewsTagger.sameIncident(en, inc("रिटायर्ड बैंक अधिकारी की पत्नी से 65 लाख की ठगी", "digital_arrest", "", 6_500_000)))
        assertFalse("different city", NewsTagger.sameIncident(en, inc("Retired officer duped of ₹66 Lakh in Digital Arrest in Nagpur", "digital_arrest", "Nagpur", 6_600_000)))
        assertFalse("different kind", NewsTagger.sameIncident(en, inc("Man duped of ₹66 lakh in share trading", "investment", "Saharanpur", 6_600_000)))
        assertFalse("same wording, different victims and money", NewsTagger.sameIncident(
            inc("Pune man loses ₹5 lakh in digital arrest scam", "digital_arrest", "Pune", 500_000),
            inc("Pune woman loses ₹40 lakh in digital arrest scam", "digital_arrest", "Pune", 4_000_000)))
    }

    // ---------------------------------------------------------------- the 0–99 score
    private fun score(vararg i: Incident, sc: Scope = Scope.CITY, sig: List<UserSignal> = emptyList(), kind: String = "digital_arrest") =
        TrendScorer.score(Trend(TrendCatalog.byId(kind), sc, "Pune", i.toList(), sig))

    @Test fun levelThresholds() {
        assertEquals(TrendLevel.LOW, TrendLevel.of(39)); assertEquals(TrendLevel.MEDIUM, TrendLevel.of(40))
        assertEquals(TrendLevel.MEDIUM, TrendLevel.of(69)); assertEquals(TrendLevel.HIGH, TrendLevel.of(70))
        assertEquals(TrendLevel.HIGH, TrendLevel.of(84)); assertEquals(TrendLevel.CRITICAL, TrendLevel.of(85))
    }

    @Test fun scoreBoostsAndFloors() {
        val one = score(inc("Man duped of ₹50,000 in digital arrest scam", "digital_arrest", "Pune", 50_000))
        assertTrue("one small story is low / medium: ${one.steps}", one.score < 55)
        // 200 victims in a city → at least 85; 50 → at least 70; 10 → at least 50
        assertTrue(score(inc("a", "digital_arrest", "Pune", victims = 200)).score >= 85)
        assertTrue(score(inc("a", "digital_arrest", "Pune", victims = 50)).score >= 70)
        assertTrue(score(inc("a", "digital_arrest", "Pune", victims = 10)).score >= 50)
        // …but the same 50 people are only 'a few' across India (limits × 10)
        assertTrue(score(inc("a", "digital_arrest", "Pune", victims = 50), sc = Scope.INDIA).score < 70)
        // on a TV channel's news with 3+ victims → Critical
        assertEquals(TrendLevel.CRITICAL, score(inc("b", "digital_arrest", "Pune", victims = 3, src = "ABP Majha", tv = true)).level)
        assertTrue("one victim on TV is not Critical", score(inc("b", "digital_arrest", "Pune", victims = 1, src = "ABP Majha", tv = true)).level != TrendLevel.CRITICAL)
        // 3 of 5 TV signals in ONE story (money + CBI + advisory) → Critical; spread over many stories does not count
        assertEquals(TrendLevel.CRITICAL, score(inc("c", "digital_arrest", "Pune", 20_000_000, imp = true, adv = true)).level)
        val spread = score(inc("m", "digital_arrest", "Pune", 20_000_000), inc("n", "digital_arrest", "Pune", imp = true), inc("o", "digital_arrest", "Pune", adv = true))
        assertTrue("signals in different stories: ${spread.steps}", spread.steps.none { it.contains("TV-worthy") && !it.contains("already") && it.startsWith("→") })
        // phones nearby
        val sig = listOf(UserSignal("digital_arrest", "Pune", "Maharashtra", 12, 90, 11, now))
        assertEquals(TrendLevel.CRITICAL, score(inc("d", "digital_arrest", "Pune"), sig = sig).level)
        assertTrue(score(inc("d", "digital_arrest", "Pune"), sig = listOf(UserSignal("digital_arrest", "Pune", "Maharashtra", 3, 90, 3, now))).level != TrendLevel.CRITICAL)
        // never above 99
        assertEquals(99, score(inc("e", "digital_arrest", "Pune", 90_000_000, victims = 500, vuln = true, new = true, imp = true), sig = sig).score)
    }

    @Test fun newsModelSeparatesIncidentsFromBackground() {
        val trading = TrendScorer.threat("Pune man loses Rs 18 lakh in fake stock trading scam")
        val arrest = TrendScorer.threat("Pune police arrest three in cyber fraud case")
        val market = TrendScorer.threat("Sensex rises as foreign investment picks up")
        val hi = TrendScorer.threat("पुणे में बुजुर्ग से शेयर ट्रेडिंग में 18 लाख की ठगी")
        val hiArrest = TrendScorer.threat("पुणे में साइबर ठगी के चार आरोपी गिरफ्तार")
        assertTrue("trading $trading", trading >= 0.75)
        assertTrue("arrest $arrest", arrest <= 0.40)
        assertTrue("market $market", market <= 0.40)
        assertTrue("hindi incident $hi", hi >= 0.75)
        assertTrue("hindi arrest $hiArrest", hiArrest <= 0.40)
        assertTrue(trading > arrest + 0.4 && hi > hiArrest + 0.4)
    }

    @Test fun investmentWeighsMoreThanASimilarSmallStory() {
        val trading = score(inc("Man loses ₹50,000 in fake stock trading scam", "investment", "Pune", 50_000), kind = "investment")
        val arrest = score(inc("Man loses ₹50,000 in digital arrest scam", "digital_arrest", "Pune", 50_000))
        assertTrue("${trading.score} vs ${arrest.score}", trading.score > arrest.score)
        assertTrue("one trading story stays under High: ${trading.steps}", trading.score < 70 && trading.level != TrendLevel.CRITICAL)
        assertTrue("one small digital-arrest story stays under 55: ${arrest.steps}", arrest.score < 55)
        assertTrue(trading.why.any { "Investment or trading" in it })
    }

    @Test fun victimVerbsAndFamilyStemsReachTheModel() {
        for (t in listOf(
            "हलवाई से नब्बे हड़प लिए",
            "usne kiraya theg liya",
            "she ganwaye the fee",
            "the courier vanishes with the cash",
            "the desk said the SIM will be blocked tonight",
            "staff asked her to read the OTP",
            "रेलवे भर्ती का शुल्क भेजो",
            "WhatsApp hack ho gaya, doston se paise maang raha",
        )) assertTrue(t, NewsTagger.isScamStory(t))
    }

    @Test fun sureScoreIsKeptEvenWithAForumASurveyOrALayoff() {
        assertTrue(TrendRepo.countsAsThreat("lost money after layoff to a fake placement scam", 0.85))
        assertTrue(TrendRepo.countsAsThreat("survey task scam duped of Rs 500", 0.85))
        assertTrue(TrendRepo.countsAsThreat("gold-loan fraud victim went to a consumer forum", 0.85))
        assertTrue(TrendRepo.countsAsThreat("she lost Rs 750 to the fake firm and the refund never came", 0.80))
        assertTrue(TrendRepo.countsAsThreat("duped of Rs 640, he sat in court the next morning", 0.80))
        assertFalse(TrendRepo.countsAsThreat("अध्ययन के मुताबिक साइबर ठगी 50 करोड़", 0.85))
    }

    @Test fun uncertainBandDropsStudiesCourtsPricesAndRefunds() {
        assertFalse(TrendRepo.countsAsThreat("अध्ययन के मुताबिक साइबर ठगी 50 करोड़", 0.42))
        assertFalse(TrendRepo.countsAsThreat("उपभोक्ता अदालत ने मुआवजे का जिक्र किया", 0.42))
        assertFalse(TrendRepo.countsAsThreat("कोर्ट ने डिजिटल अरेस्ट मामले में सजा सुनाई", 0.42))
        assertFalse(TrendRepo.countsAsThreat("सोने का भाव आज बढ़ा", 0.42))
        assertFalse(TrendRepo.countsAsThreat("1930 पर शिकायत की और पैसे वापस मिल गए", 0.42))
        assertTrue(TrendRepo.countsAsThreat("lost money after layoff to a fake placement scam", 0.42))
        assertTrue(TrendRepo.countsAsThreat("survey task scam duped of Rs 400", 0.42))
    }

    @Test fun announcementsDropAtAnyScoreUnlessSomeoneLostMoney() {
        val rule = "TRAI published an OTP traceability rule for companies"
        assertFalse(TrendRepo.countsAsThreat(rule, 0.42))
        assertFalse(TrendRepo.countsAsThreat(rule, 0.72))
        assertFalse(TrendRepo.countsAsThreat("the vendor warns users that trick calls are rising", 0.80))
        assertFalse(TrendRepo.countsAsThreat("banks told to add a helpline for complaints", 0.70))
        assertFalse(TrendRepo.countsAsThreat("Police returned Rs 400 to the victim", 0.75))
        assertFalse(TrendRepo.countsAsThreat("the company notice pushed the SIM KYC deadline out", 0.68))
        assertFalse(TrendRepo.countsAsThreat(rule, 0.95))
        assertFalse(TrendRepo.countsAsThreat("the vendor warns users that trick calls are rising", 0.93))
        assertTrue(TrendRepo.countsAsThreat("बैंक ने चेतावनी दी, नकली ऐप से दर्जनों के पैसे गए", 0.80))
        assertTrue(TrendRepo.countsAsThreat("पुलिस की चेतावनी: फर्जी बैंक कर्मियों ने 12 लोगों के लाख ठगे", 0.99))
        assertTrue(TrendRepo.countsAsThreat("regulator ki advisory, nakli platform se investors ke crore doobe", 0.80))
        assertTrue(TrendRepo.countsAsThreat("बैंक की चेतावनी, फर्जी लोन में एक आदमी ने लाख गंवाए", 0.80))
        assertTrue(TrendRepo.countsAsThreat("रिफंड का झांसा देकर पैसे मांगे", 0.80))
        assertTrue(TrendRepo.countsAsThreat("मुआवजे का झांसा देकर ठगे", 0.80))
        assertFalse(TrendRepo.countsAsThreat("investors lost Rs 5 lakh crore as Sensex fell", 0.95))
        assertFalse(TrendRepo.countsAsThreat("Sensex gira aur crore rupaye doobe", 0.92))
        assertFalse(TrendRepo.countsAsThreat("बाढ़ में फसल डूबी, किसानों के लाख गए", 0.88))
        assertFalse(TrendRepo.countsAsThreat("युवक घर से गायब, परिवार परेशान है", 0.80))
        assertFalse(TrendRepo.countsAsThreat("Lok Adalat ne paise ka refund dilaya", 0.85))
        assertTrue(TrendRepo.countsAsThreat("Fake e-commerce job offer asked for a registration fee of Rs 200", 0.70))
        assertTrue(TrendRepo.countsAsThreat("नियामक की चेतावनी: फर्जी ऐप से हजारों लोग ठगे गए", 0.70))
        assertTrue(TrendRepo.countsAsThreat("bhai ki AI voice clone se usne behen ko cheat kar Rs 800 nikal liye", 0.70))
        assertFalse(TrendRepo.countsAsThreat("investors lost Rs 2 lakh crore as the market cap fell", 0.92))
        assertFalse(TrendRepo.countsAsThreat("शेयर बाजार गिरा, निवेशक डूबे", 0.92))
        assertFalse(TrendRepo.countsAsThreat("survey of fraud losses put the yearly total higher", 0.90))
        assertFalse(TrendRepo.countsAsThreat("Supreme Court remarks on digital arrest cases", 0.80))
        assertFalse(TrendRepo.countsAsThreat("call centre gang giraftar ho gayi", 0.80))
        assertFalse(TrendRepo.countsAsThreat("fraud victims ko paise lautaye gaye", 0.85))
        assertFalse(TrendRepo.countsAsThreat("compound se log bachaye, cyber shed abroad", 0.80))
        assertFalse(TrendRepo.countsAsThreat("vendor ne remote app ka safety patch bheja", 0.80))
        assertTrue(TrendRepo.countsAsThreat("victims were lured into a high-return chit fund, lost Rs 3 lakh, and the organiser fled", 0.70))
        assertTrue(TrendRepo.countsAsThreat("refund call, screen share kholte hi paise kat gaye", 0.70))
        assertTrue(TrendRepo.countsAsThreat("Police alert: SIM swap, the man lost Rs 900", 0.70))
        assertTrue(TrendRepo.countsAsThreat("fake income-tax refund mail asked her to send Rs 40", 0.70))
        assertTrue(TrendRepo.countsAsThreat("KBC lottery ne use Rs 50 bhejne ko kaha", 0.70))
        assertTrue(TrendRepo.countsAsThreat("fill this survey link and pay Rs 150", 0.55))
        assertTrue(TrendRepo.countsAsThreat("threatened with arrest, send Rs 500 or the line is cut", 0.70))
        assertTrue(TrendRepo.countsAsThreat("fake trading app showed the gold price, and he lost Rs 80000", 0.80))
        assertTrue(TrendRepo.countsAsThreat("he lost Rs 2 lakh to a fake app and only 40k was recovered", 0.80))
        assertTrue(TrendRepo.countsAsThreat("a fake bonus call cost the farmer his savings", 0.70))
        assertFalse(TrendRepo.countsAsThreat("Nifty slipped and midcap wealth wiped, investors doobe", 0.92))
        assertFalse(TrendRepo.countsAsThreat("निफ्टी गिरा, निवेशक डूबे", 0.90))
        for (t in listOf(
            "paani doob gaye uske",
            "balance gayab ho gaya",
            "usne paise saaf kar diye",
            "uda liye usne 80 rupaye",
            "fake customer care ne OTP manga",
            "wedding card apk install mat karo",
            "SIM swap karke code le liya",
            "helpdesk bola main care team hoon, code padho",
            "they swapped the SIM overnight and read the code",
            "taken-over chat asked each saved name for Rs 25",
        )) assertTrue(t, NewsTagger.isScamStory(t))
        assertTrue(TrendRepo.countsAsThreat("The booth said your SIM band starts at dusk unless you open the sheet", 0.42))
        assertTrue(TrendRepo.countsAsThreat("रात को सिम स्वैप हुआ, सुबह कोड उनके पास था", 0.42))
        assertFalse(TrendRepo.countsAsThreat("the company notice pushed the SIM KYC deadline out", 0.42))
    }

    @Test fun uncertainScoreKeepsAVictimAndDropsARaid() {
        assertTrue(TrendRepo.countsAsThreat("Woman duped of Rs 400 by a caller", 0.42))
        assertTrue(TrendRepo.countsAsThreat("डिजिटल अरेस्ट की कॉल पर 300 रुपये भेजने पड़े", 0.36))
        assertFalse(TrendRepo.countsAsThreat("Police arrested five in a Rs 400 scam", 0.42))
        assertFalse(TrendRepo.countsAsThreat("Police returned Rs 400 to the victim", 0.42))
        assertFalse(TrendRepo.countsAsThreat("Gold price moved by Rs 400", 0.42))
        assertTrue(TrendRepo.countsAsThreat("Woman duped of Rs 400 by a caller", 0.22))
        assertFalse(TrendRepo.countsAsThreat("Any quiet headline", 0.22))
        assertTrue(TrendRepo.countsAsThreat("Any headline the model is sure about", 0.62))
    }

    @Test fun arrestAndSeizureNewsIsNotALiveThreat() {
        val ed = "ED attaches Rs 90 crore of operators of illegal trading app"
        val ias = "Fake IAS officer arrested for cheating job aspirants"
        assertTrue(TrendScorer.threat(ed) < 0.50)
        assertTrue(TrendScorer.threat(ias) < 0.50)
        assertFalse(TrendRepo.countsAsThreat(ed, TrendScorer.threat(ed)))
        assertFalse(TrendRepo.countsAsThreat(ias, TrendScorer.threat(ias)))
    }

    @Test fun everydayVictimScamsStayAboveTheCut() {
        assertTrue(TrendScorer.threat("KBC lottery call asked her to send Rs 320 before the prize cheque") >= 0.55)
        assertTrue(TrendScorer.threat("A fake QR code pasted at the tea stall took Rs 65") >= 0.55)
        assertTrue(TrendScorer.threat("फर्जी रेलवे नौकरी: मेडिकल टेस्ट के 480 रुपये गूगल पे पर मांगे") >= 0.55)
        assertTrue(TrendScorer.threat("Railway naukri ka message, form ke 280 rupaye abhi bhejo warna cancel") >= 0.55)
    }

    @Test fun creditAndDebitCardNewsUsesTheKycCard() {
        assertEquals("kyc_otp", tag("Chennai man loses Rs 90,000 in a credit card scam").kind)
        assertEquals("kyc_otp", tag("मुंबई में क्रेडिट कार्ड से 40 हजार की ठगी").kind)
    }

    @Test fun scoreWithoutAiModelUsesRedFlagRules() {
        TrendScorer.setModel(null)
        val s = score(inc("Man duped in digital arrest scam by fake CBI", "digital_arrest", "Pune", 50_000))
        assertFalse(s.usedAi)
        assertTrue(s.score in 30..60)
    }

    // ---------------------------------------------------------------- places
    @Test fun places() {
        assertEquals("Pune", Places.nearest(18.52, 73.86).name)
        assertEquals("Delhi", Places.nearest(28.61, 77.21).name)
        assertEquals("Mumbai", Places.nearest(19.07, 72.88).name)
        assertEquals("Pune", Places.findCity("पुणे में साइबर ठगों का बड़ा खेल")?.name)
        assertEquals("Maharashtra", Places.stateOf("Pune"))
        assertEquals("Karnataka", Places.findState("Karnataka cyber police warn"))
        assertEquals("Rajasthan", Places.findState("राजस्थान: ऑनलाइन ट्रेडिंग में मुनाफे का झांसा, महाराष्ट्र से आरोपी गिरफ्तार"))
        assertNull(Places.findCity("Gandhi was in the Panjab"))
    }
}
