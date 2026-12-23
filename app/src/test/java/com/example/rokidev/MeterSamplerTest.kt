package com.example.rokidev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeterSamplerTest {
    @Test fun medianIgnoresAnOutlierFrame() {
        val sampler = MeterSampler()
        sampler.start(0)
        // First settled frame primes, then five spaced samples, one of them wild.
        assertEquals(MeterSampler.Outcome.WAITING, sampler.offer(100, 10.0))
        assertEquals(MeterSampler.Outcome.SAMPLED, sampler.offer(300, 10.0))
        assertEquals(MeterSampler.Outcome.SAMPLED, sampler.offer(500, 10.1))
        assertEquals(MeterSampler.Outcome.SAMPLED, sampler.offer(700, 14.0))
        assertEquals(MeterSampler.Outcome.SAMPLED, sampler.offer(900, 9.9))
        assertEquals(MeterSampler.Outcome.COMPLETE, sampler.offer(1100, 10.0))
        assertTrue(sampler.complete)
        assertEquals(10.0, sampler.result(), 0.000001)
        assertEquals(MeterSampler.Outcome.COMPLETE, sampler.offer(1300, 2.0))
        assertEquals(10.0, sampler.result(), 0.000001)
    }

    @Test fun unsettledFramesNeverCountAndGapIsEnforced() {
        val sampler = MeterSampler()
        sampler.start(0)
        assertEquals(MeterSampler.Outcome.WAITING, sampler.offer(100, null, missingMetadata = true))
        assertEquals(MeterSampler.Outcome.WAITING, sampler.offer(200, 10.0))
        assertEquals(MeterSampler.Outcome.WAITING, sampler.offer(210, 10.0))
        assertEquals(MeterSampler.Outcome.WAITING, sampler.offer(250, null))
        assertEquals(MeterSampler.Outcome.SAMPLED, sampler.offer(330, 10.0))
        assertEquals(1, sampler.collected)
    }

    @Test fun timeoutReportsWhyNoReadingArrived() {
        val missing = MeterSampler(timeoutMs = 500)
        missing.start(0)
        missing.offer(100, null, missingMetadata = true)
        missing.offer(600, null, missingMetadata = true)
        assertTrue(missing.expired(600))
        assertEquals(R.string.metadata_missing, missing.failure)

        val searching = MeterSampler(timeoutMs = 500)
        searching.start(0)
        searching.offer(100, null)
        assertFalse(searching.expired(400))
        assertTrue(searching.expired(600))
        assertEquals(R.string.ae_searching, searching.failure)

        val finished = MeterSampler()
        finished.start(0)
        finished.offer(100, 9.0)
        var now = 200L
        while (!finished.complete) {
            finished.offer(now, 9.0)
            now += 200
        }
        assertFalse(finished.expired(100_000))
    }

    @Test fun fpsRangePrefersAFixedRateAndBufferStaysSmall() {
        assertEquals(30 to 30, chooseFpsRange(listOf(15 to 30, 30 to 30, 5 to 20)))
        assertEquals(15 to 15, chooseFpsRange(listOf(15 to 30, 15 to 15)))
        assertEquals(15 to 20, chooseFpsRange(listOf(10 to 30, 15 to 20)))
        assertEquals(null, chooseFpsRange(emptyList()))
    }
}
