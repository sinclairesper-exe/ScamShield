package com.example.scamshield

import android.content.Context
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * The AI model, running fully on the phone (no internet). Works for English, Hindi and Hinglish.
 *
 * It was trained in Python (ml/train_model.py) with TF-IDF + Logistic Regression.
 * The trained numbers live in assets/scam_model.json; this class repeats the same maths:
 *
 *   1. Lower-case the text and cut each word into letter chunks of 2–4 characters,
 *      with a space marking the start/end of the word:  "otp" → " o","ot","tp","p "," ot","otp","tp "," otp","otp ".
 *   2. TF-IDF value of each known chunk: (1 + ln(count)) × idf   → rare, telling chunks count more.
 *   3. Scale the vector to length 1 (so long and short calls are comparable).
 *   4. z = intercept + Σ value × weight   (weight > 0 = scam-like, < 0 = normal-like)
 *   5. probability of scam = sigmoid(z) = 1 / (1 + e^(−z))
 */
class ScamModel private constructor(
    private val intercept: Double,
    private val nMin: Int,
    private val nMax: Int,
    private val idf: Map<String, Double>,
    private val weight: Map<String, Double>,
) {
    companion object {
        /** [asset]: scam_model.json (calls / messages) or trend_model.json (Scam radar news). */
        fun load(context: Context, asset: String = "scam_model.json"): ScamModel {
            val text = context.assets.open(asset).bufferedReader(Charsets.UTF_8).use { it.readText() }
            return fromJson(text)
        }

        /** Builds the model from the JSON text (also used by the JVM unit tests, which have no Context). */
        fun fromJson(text: String): ScamModel {
            val root = JSONObject(text)
            val vocab = root.getJSONObject("vocab")
            val idf = HashMap<String, Double>(vocab.length() * 2)
            val weight = HashMap<String, Double>(vocab.length() * 2)
            val keys = vocab.keys()
            while (keys.hasNext()) {
                val term = keys.next()
                val pair = vocab.getJSONArray(term)
                idf[term] = pair.getDouble(0)
                weight[term] = pair.getDouble(1)
            }
            return ScamModel(
                root.getDouble("intercept"),
                root.optInt("ngram_min", 2),
                root.optInt("ngram_max", 4),
                idf, weight,
            )
        }
    }

    /** Same as scikit-learn's "char_wb" analyzer. Works on Unicode code points. */
    private fun chunks(text: String): List<String> {
        val out = ArrayList<String>()
        val words = text.lowercase().split { it.isWhitespace() }
        for (word in words) {
            if (word.isEmpty()) continue
            val cps = (" $word ").codePoints().toArray()
            val len = cps.size
            for (n in nMin..nMax) {
                var offset = 0
                out += String(cps, offset, minOf(n, len - offset))
                while (offset + n < len) {
                    offset++
                    out += String(cps, offset, minOf(n, len - offset))
                }
                if (offset == 0) break // short word: counted once
            }
        }
        return out
    }

    /** Returns probability (0.0 – 1.0) that the text is from a scam call or message. */
    fun predict(text: String): Double {
        val counts = HashMap<String, Int>()
        for (c in chunks(text)) if (idf.containsKey(c)) counts[c] = (counts[c] ?: 0) + 1

        var sumSquares = 0.0
        var dot = 0.0
        for ((term, count) in counts) {
            val value = (1 + ln(count.toDouble())) * idf.getValue(term)
            sumSquares += value * value
            dot += value * weight.getValue(term)
        }
        val z = intercept + if (sumSquares > 0) dot / sqrt(sumSquares) else 0.0
        return 1.0 / (1.0 + exp(-z))
    }
}

/** Kotlin's split() takes strings or regex; this splits on any character matching [isSep]. */
private inline fun String.split(isSep: (Char) -> Boolean): List<String> {
    val parts = ArrayList<String>()
    val sb = StringBuilder()
    for (ch in this) {
        if (isSep(ch)) {
            if (sb.isNotEmpty()) { parts += sb.toString(); sb.setLength(0) }
        } else sb.append(ch)
    }
    if (sb.isNotEmpty()) parts += sb.toString()
    return parts
}
