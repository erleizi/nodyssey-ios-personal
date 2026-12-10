package io.github.nodyssey.data.score

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

/** Darwin's time parsing + the shared model across a synthetic 23-hour spring-forward day. */
class NsReferenceAppleTest {
    @Test
    fun `two local midnights around DST are not a complete registration day`() {
        val now = Instant.parse("2026-03-09T00:00:00-04:00").toEpochMilliseconds()
        val input = NsScoreInput(NsScalar.Text("2026-03-08T00:00:00-05:00"), NsField.entries.associateWith { NsScalar.Numeric(0.0) } + (NsField.DAYS to NsScalar.Numeric(600.0)))
        val score = assertIs<NsReferenceScore.Calculated>(NsScoreModel.evaluate(input, now))
        assertEquals(NsAgeSource.CREATED_AT, score.readings.ageSource)
        assertEquals(0.0, score.readings.values[NsField.DAYS])
        assertEquals(23, score.s)
    }
}
