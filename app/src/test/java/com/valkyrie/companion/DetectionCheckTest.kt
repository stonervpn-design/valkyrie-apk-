package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure purple-team detection-coverage logic (no Android deps). */
class DetectionCheckTest {
    @Test fun matrixPairsEveryRedActionWithABlueDetector() {
        val m = DetectionCheck.matrix
        assertTrue(m.size >= 3)
        assertEquals(m.size, m.map { it.id }.distinct().size) // ids unique
        assertTrue(m.all { it.redAction.isNotBlank() && it.blueDetector.isNotBlank() && it.blueSignature.isNotBlank() })
    }

    @Test fun verdictIsPassWhenDetected() {
        assertEquals(DetectionCheck.Result.PASS, DetectionCheck.verdict(true))
        assertEquals(DetectionCheck.Result.FAIL, DetectionCheck.verdict(false))
    }

    @Test fun coverageCountsPassesOverRuns() {
        val outcomes = listOf(
            DetectionCheck.Outcome("evil_twin", DetectionCheck.Result.PASS, "TWIN seen"),
            DetectionCheck.Outcome("open_clone", DetectionCheck.Result.FAIL, "nothing"),
            DetectionCheck.Outcome("ble_tracker", DetectionCheck.Result.NOT_RUN, ""),
        )
        val (passed, run) = DetectionCheck.coverage(outcomes)
        assertEquals(1, passed)
        assertEquals(2, run) // NOT_RUN excluded
    }

    @Test fun findById() {
        assertEquals("Evil-Twin Watch", DetectionCheck.byId("evil_twin")?.blueDetector)
    }
}
