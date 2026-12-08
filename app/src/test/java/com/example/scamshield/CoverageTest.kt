package com.example.scamshield

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Per-family detection on coverage_testset.csv.
 * Investment (6) and crypto (7) must reach HIGH. Every other scam row must at least warn (MEDIUM).
 * Benign look-alikes must stay LOW.
 */
class CoverageTest {
    @Before fun useShippedModel() = TestSet.useRealModel()

    data class Row(
        val family: Int,
        val chakshu: String,
        val subtype: String,
        val lang: String,
        val label: Int,
        val text: String,
    )

    private val rows: List<Row> by lazy {
        val stream = CoverageTest::class.java.classLoader!!.getResourceAsStream("coverage_testset.csv")!!
        stream.bufferedReader(Charsets.UTF_8).readLines().drop(1).filter { it.isNotBlank() }.map { line ->
            val p = line.split(",", limit = 6)
            val text = p[5].trim().removeSurrounding("\"").replace("\"\"", "\"")
            Row(p[0].toInt(), p[1], p[2], p[3], p[4].toInt(), text)
        }
    }

    @Test fun everyFamilyIsCoveredInThreeLanguages() {
        val missing = mutableListOf<String>()
        for (f in 1..22) {
            for (lang in listOf("en", "hi", "hg")) {
                if (rows.none { it.family == f && it.lang == lang && it.label == 1 })
                    missing += "family $f $lang"
            }
        }
        assertTrue("missing scam rows: $missing", missing.isEmpty())
        assertTrue(rows.any { it.label == 0 })
    }

    @Test fun perFamilyDetection() {
        data class Bag(var scam: Int = 0, var high: Int = 0, var med: Int = 0, var missed: Int = 0,
                       var benign: Int = 0, var falseAlarm: Int = 0)

        val byFamily = sortedMapOf<Int, Bag>()
        val bySubtype = linkedMapOf<String, Bag>()
        val misses = mutableListOf<String>()
        val alarms = mutableListOf<String>()
        for (row in rows) {
            val s = ScamDetector.analyze(row.text)
            val fam = byFamily.getOrPut(row.family) { Bag() }
            val sub = bySubtype.getOrPut("${row.family}|${row.subtype}") { Bag() }
            if (row.label == 0) {
                fam.benign++; sub.benign++
                if (s.level != "LOW") {
                    fam.falseAlarm++; sub.falseAlarm++
                    alarms += "FP f${row.family}/${row.subtype}/${row.lang} ${s.level} ${s.score}: ${row.text.take(90)}"
                }
            } else {
                fam.scam++; sub.scam++
                when (s.level) {
                    "HIGH" -> { fam.high++; sub.high++ }
                    "MEDIUM" -> { fam.med++; sub.med++ }
                    else -> {
                        fam.missed++; sub.missed++
                        misses += "MISS f${row.family}/${row.subtype}/${row.lang} ${s.level} ${s.score}: ${row.text.take(90)}"
                    }
                }
            }
        }

        val sb = StringBuilder()
        sb.appendLine("family,name,scam,high,medium,missed,high_pct,caught_pct,benign,false_alarms")
        for ((f, b) in byFamily) {
            val highPct = if (b.scam == 0) 0.0 else 100.0 * b.high / b.scam
            val caught = if (b.scam == 0) 0.0 else 100.0 * (b.high + b.med) / b.scam
            sb.appendLine("%d,%s,%d,%d,%d,%d,%.1f,%.1f,%d,%d".format(
                f, FAMILY.getValue(f), b.scam, b.high, b.med, b.missed, highPct, caught, b.benign, b.falseAlarm))
        }
        sb.appendLine()
        sb.appendLine("subtype,scam,high,medium,missed,benign,false_alarms")
        for ((k, b) in bySubtype) {
            sb.appendLine("%s,%d,%d,%d,%d,%d,%d".format(k, b.scam, b.high, b.med, b.missed, b.benign, b.falseAlarm))
        }
        if (misses.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("-- missed scams --")
            misses.forEach { sb.appendLine(it) }
        }
        if (alarms.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("-- false alarms --")
            alarms.forEach { sb.appendLine(it) }
        }
        File("build/reports").mkdirs()
        File("build/reports/coverage_by_family.txt").writeText(sb.toString())
        println(sb.toString())

        if (alarms.isNotEmpty()) fail("benign look-alikes left LOW:\n" + alarms.joinToString("\n"))
        if (misses.isNotEmpty()) fail("scam rows not even MEDIUM:\n" + misses.joinToString("\n"))

        val soft = rows.filter { it.label == 1 && it.family in setOf(6, 7) && ScamDetector.analyze(it.text).level != "HIGH" }
        if (soft.isNotEmpty()) {
            fail("investment and crypto must be HIGH:\n" + soft.joinToString("\n") {
                "f${it.family}/${it.subtype}/${it.lang} ${ScamDetector.analyze(it.text).level} ${ScamDetector.analyze(it.text).score}: ${it.text.take(90)}"
            })
        }
    }

    companion object {
        val FAMILY = mapOf(
            1 to "Authority impersonation",
            2 to "Service and utility impersonation",
            3 to "Family and friend",
            4 to "UPI and payments",
            5 to "Banking and card",
            6 to "Investment and trading",
            7 to "Crypto",
            8 to "Ponzi pyramid MLM",
            9 to "Jobs and earning",
            10 to "Loans",
            11 to "Shopping and marketplace",
            12 to "SMS WhatsApp social",
            13 to "Email and business",
            14 to "Tech support and malware",
            15 to "Romance matrimony sextortion",
            16 to "Lottery and advance fee",
            17 to "AI and deepfake",
            18 to "Telecom tricks",
            19 to "Property rental travel",
            20 to "Charity education health",
            21 to "Gambling and gaming",
            22 to "Offline and identity theft",
        )
    }
}
