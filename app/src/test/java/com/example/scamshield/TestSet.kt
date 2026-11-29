package com.example.scamshield

import java.io.File

/** The hand-written scored test set (src/test/resources/scoring_testset.csv) and its metrics. */
object TestSet {
    data class Row(val set: String, val label: Int, val lang: String, val cat: String, val text: String)

    val rows: List<Row> by lazy {
        val stream = TestSet::class.java.classLoader!!.getResourceAsStream("scoring_testset.csv")!!
        stream.bufferedReader(Charsets.UTF_8).readLines().drop(1).filter { it.isNotBlank() }.map { line ->
            // set,label,lang,category,text  (text may contain commas)
            val p = line.split(",", limit = 5)
            val text = p[4].trim().removeSurrounding("\"").replace("\"\"", "\"")
            Row(p[0], p[1].toInt(), p[2], p[3], text)
        }
    }

    fun useRealModel() {
        ScamDetector.setModel(ScamModel.fromJson(File("src/main/assets/scam_model.json").readText(Charsets.UTF_8)))
    }

    fun select(set: String) = if (set == "all") rows else rows.filter { it.set == set }

    class M(val name: String, val n0: Int, val n1: Int, val fpMed: Int, val fpHigh: Int, val tpHigh: Int, val tpMed: Int) {
        val fprWarn = fpMed.toDouble() / n0       // normal texts shown as MEDIUM or HIGH
        val fprHigh = fpHigh.toDouble() / n0      // normal texts shown as HIGH ("likely scam")
        val recallHigh = tpHigh.toDouble() / n1
        val recallWarn = tpMed.toDouble() / n1
        private fun f1(tp: Int, fp: Int): Double {
            val prec = if (tp + fp == 0) 0.0 else tp.toDouble() / (tp + fp)
            val rec = tp.toDouble() / n1
            return if (prec + rec == 0.0) 0.0 else 2 * prec * rec / (prec + rec)
        }
        val f1High = f1(tpHigh, fpHigh)
        val f1Warn = f1(tpMed, fpMed)
        override fun toString() = "%-8s normal=%d scam=%d | FPR(>=MED)=%.1f%% FPR(HIGH)=%.1f%% | recall(HIGH)=%.1f%% recall(>=MED)=%.1f%% | F1(HIGH)=%.3f F1(>=MED)=%.3f"
            .format(name, n0, n1, fprWarn * 100, fprHigh * 100, recallHigh * 100, recallWarn * 100, f1High, f1Warn)
    }

    fun metrics(set: String): M {
        val r = select(set)
        var fpMed = 0; var fpHigh = 0; var tpHigh = 0; var tpMed = 0
        for (x in r) {
            val lvl = ScamDetector.analyze(x.text).level
            if (x.label == 0) { if (lvl != "LOW") fpMed++; if (lvl == "HIGH") fpHigh++ }
            else { if (lvl == "HIGH") tpHigh++; if (lvl != "LOW") tpMed++ }
        }
        return M(set, r.count { it.label == 0 }, r.count { it.label == 1 }, fpMed, fpHigh, tpHigh, tpMed)
    }
}
