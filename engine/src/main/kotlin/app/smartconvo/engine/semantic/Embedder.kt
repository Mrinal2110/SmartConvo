package app.smartconvo.engine.semantic

import kotlin.math.sqrt

/** Turns text into unit-length vectors whose dot product is cosine similarity. */
interface TextEmbedder : AutoCloseable {
    /** Identifies the model and its preprocessing; stored vectors from another id are discarded. */
    val modelId: String
    val dimension: Int
    fun embed(texts: List<String>): List<FloatArray>
    override fun close() = Unit
}

object Vectors {
    fun dot(a: FloatArray, b: FloatArray): Double {
        var s = 0.0
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    fun normalize(v: FloatArray): FloatArray {
        var n = 0.0
        for (x in v) n += x * x
        val inv = if (n > 0) (1.0 / sqrt(n)).toFloat() else 0f
        for (i in v.indices) v[i] *= inv
        return v
    }
}
