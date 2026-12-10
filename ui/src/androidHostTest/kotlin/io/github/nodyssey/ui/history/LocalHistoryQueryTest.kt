package io.github.nodyssey.ui.history

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalHistoryQueryTest {
    @Test
    fun individualFieldsAreIndependentAndCaseInsensitive() {
        assertTrue(LocalHistoryQuery("绿云").matches("出售绿云 HK", null, null))
        assertTrue(LocalHistoryQuery("vPs").matches(null, "VPS_42", null))
        assertTrue(LocalHistoryQuery("交易").matches(null, null, "交易"))
        assertFalse(LocalHistoryQuery("缺失").matches(null, null, null))
    }

    @Test
    fun tokensMaySpanFieldsAndAreNotRegularExpressions() {
        assertTrue(LocalHistoryQuery("  hk   交易\tVPS_42  ").matches("HK [NY]", "Vps_42", "交易"))
        assertTrue(LocalHistoryQuery("[NY]").matches("HK [NY]", null, null))
        assertFalse(LocalHistoryQuery("[NY]").matches("NY", null, null))
        assertFalse(LocalHistoryQuery("HK 美国").matches("HK", null, "交易"))
    }

    @Test
    fun clearingAQueryMatchesEvenLegacyRowsWithNoSnapshot() {
        val empty = LocalHistoryQuery(" \t\n")
        assertTrue(empty.isEmpty)
        assertTrue(empty.matches(null, null, null))
    }
}
