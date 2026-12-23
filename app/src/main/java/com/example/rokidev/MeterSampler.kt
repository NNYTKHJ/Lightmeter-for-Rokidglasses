package com.example.rokidev

/**
 * One metering run: wait for AE to settle, throw away the first settled frame, then
 * take [sampleCount] exposure samples spaced by at least [minGapMs] and report the
 * median EV. A single bright or dark frame therefore cannot move the reading.
 */
internal class MeterSampler(
    private val sampleCount: Int = SAMPLE_COUNT,
    private val minGapMs: Long = MIN_GAP_MS,
    private val timeoutMs: Long = TIMEOUT_MS
) {
    enum class Outcome { WAITING, SAMPLED, COMPLETE }

    private val samples = mutableListOf<Double>()
    private var startedAt = 0L
    private var lastSampleAt = Long.MIN_VALUE / 4
    private var primed = false
    private var sawSettledFrame = false
    private var sawMissingMetadata = false

    fun start(nowMs: Long) {
        samples.clear()
        startedAt = nowMs
        lastSampleAt = Long.MIN_VALUE / 4
        primed = false
        sawSettledFrame = false
        sawMissingMetadata = false
    }

    /**
     * Feed one frame. [ev100] is null when the frame was not AE-converged or had no
     * usable exposure; [missingMetadata] says whether frames are arriving without ISO
     * or exposure time, which no amount of waiting will fix.
     */
    fun offer(nowMs: Long, ev100: Double?, missingMetadata: Boolean = false): Outcome {
        if (complete) return Outcome.COMPLETE
        if (ev100 == null || !ev100.isFinite()) {
            sawMissingMetadata = sawMissingMetadata || missingMetadata
            return Outcome.WAITING
        }
        sawSettledFrame = true
        // The first converged frame often still carries the tail of the AE ramp.
        if (!primed) {
            primed = true
            lastSampleAt = nowMs
            return Outcome.WAITING
        }
        if (nowMs - lastSampleAt < minGapMs) return Outcome.WAITING
        lastSampleAt = nowMs
        samples += ev100
        return if (complete) Outcome.COMPLETE else Outcome.SAMPLED
    }

    val complete: Boolean get() = samples.size >= sampleCount

    val collected: Int get() = samples.size

    fun expired(nowMs: Long): Boolean = !complete && nowMs - startedAt > timeoutMs

    /** Why the run ended without a reading. */
    val failure: Int
        get() = if (!sawSettledFrame && sawMissingMetadata) R.string.metadata_missing else R.string.ae_searching

    /** Median of the collected samples; only meaningful once [complete]. */
    fun result(): Double {
        require(complete)
        val sorted = samples.sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2]
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }

    companion object {
        const val SAMPLE_COUNT = 5
        const val MIN_GAP_MS = 120L
        const val TIMEOUT_MS = 4000L
    }
}
