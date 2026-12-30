package dev.homecentre

import kotlin.math.sqrt

/** SFace produces 128 floats. Unit vectors make the dot product a cosine similarity. */
internal class FaceVector(raw: FloatArray) {
    private val values: FloatArray
    init {
        require(raw.size == SIZE)
        val norm = sqrt(raw.sumOf { it.toDouble() * it })
        require(norm.isFinite() && norm > 0)
        values = FloatArray(SIZE) { (raw[it] / norm).toFloat() }
    }

    fun similarity(other: FaceVector) = values.indices.sumOf { values[it].toDouble() * other.values[it] }
    fun encode() = values.joinToString(",")

    companion object {
        const val SIZE = 128
        fun decode(text: String) = FaceVector(text.split(',').map(String::toFloat).toFloatArray())
        fun average(samples: List<FaceVector>) =
            FaceVector(FloatArray(SIZE) { i -> samples.sumOf { it.values[i].toDouble() }.toFloat() })
    }
}

internal sealed interface FaceResult {
    data class Guide(val message: String) : FaceResult
    data class Enrol(val vector: FaceVector) : FaceResult
    data class Found(val member: Member) : FaceResult
    data class Stop(val message: String) : FaceResult
}

// Conservative starting values for profile suggestions. Require a clear lead
// over the runner-up and a consistent identity across three separate frames.
private const val MIN_SIMILARITY = 0.50
private const val MIN_LEAD = 0.10
private const val SAMPLE_COUNT = 3

internal class FaceScan(private val enrolled: Map<Member, FaceVector>, private val enrolling: Member?,
                        val automatic: Boolean = false) {
    private val samples = mutableListOf<FaceVector>()
    val inProgress get() = samples.isNotEmpty()
    private var lastMatch: Member? = null

    fun reset(message: String): FaceResult.Guide {
        samples.clear()
        lastMatch = null
        return FaceResult.Guide(message)
    }

    fun accept(vector: FaceVector): FaceResult {
        val scores = enrolled.mapValues { vector.similarity(it.value) }
        val best = scores.maxByOrNull { it.value }
        if (enrolling == null) {
            if (best == null || best.value < (if (automatic) 0.58 else MIN_SIMILARITY))
                return reset(if (automatic) "No match" else "No match yet. Look straight at the camera in good light.")
            if (scores.any { it.key != best.key && best.value - it.value < (if (automatic) 0.15 else MIN_LEAD) })
                return reset(if (automatic) "Uncertain" else "Two profiles look similar. Choose a profile manually.")
            if (lastMatch != best.key) samples.clear()
            lastMatch = best.key
        }
        if (samples.size == SAMPLE_COUNT) samples.removeAt(0)
        if (samples.any { it.similarity(vector) < MIN_SIMILARITY }) samples.clear()
        samples.add(vector)
        if (samples.size < SAMPLE_COUNT) return FaceResult.Guide(if (automatic) "Checking…" else "Hold still · ${samples.size} of $SAMPLE_COUNT")
        if (enrolling == null) return FaceResult.Found(requireNotNull(lastMatch))
        val template = FaceVector.average(samples)
        if (enrolled.any { (m, face) -> m != enrolling && template.similarity(face) >= MIN_SIMILARITY })
            return FaceResult.Stop("This face already matches another profile.")
        return FaceResult.Enrol(template)
    }
}
