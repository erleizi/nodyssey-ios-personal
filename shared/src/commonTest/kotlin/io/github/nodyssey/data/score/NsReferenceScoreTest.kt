package io.github.nodyssey.data.score

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class NsReferenceScoreTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z").toEpochMilliseconds()
    private val sample = NsScoreInput(fields = listOf(360, 4, 3000, 20, 418, 1600).mapIndexed { i, n -> NsField.entries[i] to NsScalar.Numeric(n.toDouble()) }.toMap())

    private fun changed(vararg fields: Pair<NsField, Double>) = sample.copy(fields = sample.fields + fields.associate { it.first to NsScalar.Numeric(it.second) })

    private fun score(input: NsScoreInput) = assertIs<NsReferenceScore.Calculated>(NsScoreModel.evaluate(input, now))

    @Test
    fun `published synthetic example gives 84 10 78 with high daily posting deviation`() {
        val s = score(sample)
        assertEquals(NsStability(9, 6, 3, 10, 6), s.stability)
        assertEquals(listOf(10L, 0L, 0L), s.rates.map { it.points })
        assertEquals(84, s.c)
        assertEquals(10.0, s.r)
        assertEquals(78, s.s)
        assertEquals(NsBand.VERY_LOW, s.band)
    }

    @Test
    fun `zero age level and counts are valid and daily divisor is at least one`() {
        val s = score(sample.copy(fields = NsField.entries.associateWith { NsScalar.Numeric(0.0) }))
        assertEquals(listOf(10L, 10L, 10L), s.rates.map { it.points })
        assertEquals(listOf(50.0, 45.0, 23.0), listOf(s.c.toDouble(), s.r, s.s.toDouble()))
        val newborn = score(changed(NsField.DAYS to .5, NsField.LEVEL to 0.0))
        assertEquals(418.0, newborn.rates.first().value)
        assertEquals(100.0, newborn.r)
        assertEquals(.5, newborn.k)
        assertEquals(10, newborn.newCombo)
    }

    @Test
    fun `unknown and invalid are field specific and withhold all three scores`() {
        for (field in NsField.entries) {
            val absent = assertIs<NsReferenceScore.Unavailable>(NsScoreModel.evaluate(sample.copy(fields = sample.fields - field), now))
            assertEquals(mapOf(field to NsProblem.MISSING), absent.readings.problems)
        }
        val mixed = sample.copy(fields = sample.fields + mapOf(NsField.STARS to NsScalar.Text(" "), NsField.LEVEL to NsScalar.Numeric(7.0), NsField.COMMENTS to NsScalar.Text("4.5"), NsField.POSTS to NsScalar.Invalid))
        assertEquals(mapOf(NsField.STARS to NsProblem.MISSING, NsField.LEVEL to NsProblem.INVALID, NsField.COMMENTS to NsProblem.INVALID, NsField.POSTS to NsProblem.INVALID), assertIs<NsReferenceScore.Unavailable>(NsScoreModel.evaluate(mixed, now)).readings.problems)
        for (v in listOf(NsScalar.Text("0x2"), NsScalar.Text("2e0"), NsScalar.Numeric(Double.NaN), NsScalar.Numeric(9_007_199_254_740_992.0), NsScalar.Numeric(-1.0))) {
            assertEquals(NsProblem.INVALID, NsScoreModel.evaluate(sample.copy(fields = sample.fields + (NsField.STARS to v)), now).readings.problems[NsField.STARS])
        }
    }

    @Test
    fun `negative cumulative coin is valid and safe integers are not narrowed to Int`() {
        val s = score(changed(NsField.LEGS to -360.0))
        assertEquals(-1.0, s.rates.last().value)
        assertEquals(13L, s.rates.last().points)
        assertEquals(23.0, s.r)
        val extreme = score(changed(NsField.LEGS to -9_007_199_254_740_991.0, NsField.DAYS to 0.0))
        assertTrue(extreme.rates.last().points > Int.MAX_VALUE)
        assertEquals(100.0, extreme.r)
        assertEquals(0.0, score(changed(NsField.DAYS to 0.0, NsField.LEVEL to 0.0, NsField.STARS to 0.0, NsField.POSTS to 0.0, NsField.COMMENTS to 0.0, NsField.LEGS to -99999.0)).rawS)
    }

    @Test
    fun `created_at wins over days seconds milliseconds and ISO agree just around 24 hours`() {
        val ms = now - 86_400_000L
        for (raw in listOf(NsScalar.Numeric(ms.toDouble()), NsScalar.Numeric(ms / 1e3), NsScalar.Text("2026-05-31T08:00:00+08:00"), NsScalar.Text("2026-05-31"))) {
            val r = score(sample.copy(createdAt = raw)).readings
            assertEquals(1.0, r.values[NsField.DAYS])
            assertEquals(NsAgeSource.CREATED_AT, r.ageSource)
        }
        assertEquals(0.0, score(sample.copy(createdAt = NsScalar.Numeric(ms + 1.0))).readings.values[NsField.DAYS])
        assertEquals(1.0, score(sample.copy(createdAt = NsScalar.Numeric(ms - 1.0))).readings.values[NsField.DAYS])
    }

    @Test
    fun `ISO text years months and leap dates are UTC dates while text timestamps and ambiguous dates fall back`() {
        val march = Instant.parse("2020-03-01T00:00:00Z").toEpochMilliseconds()
        fun days(date: String) = assertIs<NsReferenceScore.Calculated>(NsScoreModel.evaluate(sample.copy(createdAt = NsScalar.Text(date)), march)).readings
        for ((date, age) in listOf("2020" to 60.0, "2020-02" to 29.0, "2020-02-29" to 1.0, "2020-03-01" to 0.0)) {
            val r = days(date)
            assertEquals(NsAgeSource.CREATED_AT, r.ageSource)
            assertEquals(age, r.values[NsField.DAYS])
        }
        for (date in listOf("1700000000", "1700000000000", "2019-02-29", "2020-02-30", "2020-13", "03/01/2020", "2021")) {
            val r = days(date)
            assertTrue(r.invalidCreatedAt, date)
            assertEquals(NsAgeSource.DAYS, r.ageSource)
            assertEquals(360.0, r.values[NsField.DAYS])
        }
    }

    @Test
    fun `bad or future time falls back only to valid site days and never to zero`() {
        for (raw in listOf(NsScalar.Text("bad-date"), NsScalar.Numeric(now + 1.0), NsScalar.Text("2026-06-01T00:00:00.000000001Z"), NsScalar.Invalid)) {
            val fallback = score(changed(NsField.DAYS to 2.25).copy(createdAt = raw)).readings
            assertTrue(fallback.invalidCreatedAt)
            assertEquals(NsAgeSource.DAYS, fallback.ageSource)
            assertEquals(2.25, fallback.values[NsField.DAYS])
            val noDays = NsScoreModel.evaluate(sample.copy(createdAt = raw, fields = sample.fields - NsField.DAYS), now)
            assertEquals(NsProblem.MISSING, assertIs<NsReferenceScore.Unavailable>(noDays).readings.problems[NsField.DAYS])
        }
        val goodDate = score(changed(NsField.DAYS to -3.0).copy(createdAt = NsScalar.Text("2026-05-30"))).readings
        assertFalse(goodDate.invalidCreatedAt)
        assertEquals(2.0, goodDate.values[NsField.DAYS])
    }

    @Test
    fun `half rounds up after adjustment not before and score bands include all seven exact starts`() {
        val tie = score(changed(NsField.DAYS to 5.0, NsField.POSTS to 4.0, NsField.COMMENTS to 8.0, NsField.LEGS to 30.0))
        assertEquals(7.5, tie.r)
        assertEquals(56.5, tie.rawS)
        assertEquals(57, tie.s)
        val starts = listOf(0, 15, 30, 45, 60, 75, 90)
        assertEquals(starts, NsBand.entries.map { it.minimum })
        NsBand.entries.forEachIndexed { i, band ->
            assertEquals(band, NsBand.at(starts[i]))
            assertEquals(band, NsBand.at(starts.getOrElse(i + 1) { 101 } - 1))
        }
    }

    @Test
    fun `daily boundaries are inclusive and floating point noise does not add a penalty step`() {
        fun points(v: Double) = NsDailyRate(NsField.POSTS, v, 10.0, 30.0).points
        assertEquals(listOf(0L, 0L, 1L, 1L, 2L, 10L), listOf(10.0, 30.0, 9.0, 33.00000000000001, 33.01, 0.0).map(::points))
        val k = listOf(7.0, 7.01, 30.0, 30.01, 90.0, 90.01).map { score(changed(NsField.DAYS to it)).k }
        assertEquals(listOf(.5, .7, .7, .85, .85, 1.0), k)
        fun combo(p: Double, c: Double) = score(changed(NsField.DAYS to 1.0, NsField.POSTS to p, NsField.COMMENTS to c))
        assertEquals(0, combo(2.0, 90.0).combo)
        assertEquals(0, combo(90.0, 10.0).combo)
        assertEquals(5, combo(3.0, 20.0).combo)
        assertEquals(10, combo(4.0, 30.0).combo)
        assertEquals(20, combo(5.0, 31.0).combo)
        assertEquals(10, combo(5.0, 31.0).newCombo)
    }

    @Test
    fun `age stars milestones and tenure use distinct inclusive cutoffs`() {
        val ages = listOf(10, 45, 135, 270, 405, 495, 547, 548).map { score(changed(NsField.DAYS to it.toDouble())).stability.age }
        assertEquals(listOf(0, 3, 5, 7, 9, 11, 13, 15), ages)
        val stars = listOf(0, 4, 14, 29, 99, 100).map { score(changed(NsField.STARS to it.toDouble())).stability.stars }
        assertEquals(listOf(0, 1, 2, 3, 4, 5), stars)
        val top = score(changed(NsField.DAYS to 548.0, NsField.COMMENTS to 6000.0, NsField.STARS to 100.0, NsField.LEVEL to 6.0))
        assertEquals(NsStability(15, 10, 5, 12, 8), top.stability)
        assertEquals(100, top.c)
        assertEquals(6, score(changed(NsField.DAYS to 364.0)).stability.tenure)
        assertEquals(8, score(changed(NsField.DAYS to 365.0)).stability.tenure)
        assertEquals(6, score(changed(NsField.DAYS to 365.0, NsField.COMMENTS to 999.0)).stability.tenure)
    }

    @Test
    fun `all levels retain the published median and mean constants for each metric`() {
        val expected = listOf(
            listOf(.4000, 6.0000, 17.0000, .8395301469, 9.3863696828, 20.1424369873),
            listOf(.4118, 3.9000, 10.2581, 1.2660426774, 10.3074822990, 18.9486053904),
            listOf(.5333, 6.3333, 12.1579, .6196418343, 7.7457283631, 12.8965269082),
            listOf(.4600, 6.4122, 11.4302, .7591138156, 9.2515265812, 13.9470399279),
            listOf(.2650, 3.5138, 7.8281, .4005091274, 6.3513767634, 10.5683953628),
            listOf(.2643, 4.4558, 8.3242, .5270192798, 7.2470536676, 10.9725708188),
            listOf(.3592, 4.8608, 9.2034, .5971724612, 7.9001243546, 11.9667721604),
        )
        for ((level, reference) in expected.withIndex()) {
            val rates = score(changed(NsField.LEVEL to level.toDouble())).rates
            for ((i, rate) in rates.withIndex()) {
                assertEquals(reference[i] * .5, rate.lower)
                assertEquals(reference[i + 3] * 1.5, rate.upper)
            }
        }
    }
}
