package com.tingchieh.runnote.ui.daily

import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WellbeingVisualsTest {

    @Test
    fun feelingLabelsCoverFullRangeWithoutRawDigits() {
        WellbeingRating.entries.forEach { rating ->
            for (score in WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX) {
                val label = rating.feelingLabel(score)
                assertTrue("${rating.wire}@$score label should be non-blank", label.isNotBlank())
                assertFalse(
                    "${rating.wire}@$score label '$label' should not contain digits",
                    label.any { it.isDigit() },
                )
            }
            assertEquals(rating.feelingLabel(0), rating.feelingLabel(-5))
            assertEquals(rating.feelingLabel(10), rating.feelingLabel(25))
        }
    }

    @Test
    fun wakeupsLabelsDistinguishZeroFewAndFrequent() {
        assertEquals("整晚没醒", wakeupsFeelingLabel(0))
        assertEquals("醒来 1 次", wakeupsFeelingLabel(1))
        assertEquals("醒来 2 次", wakeupsFeelingLabel(2))
        assertEquals("醒来 3 次", wakeupsFeelingLabel(3))
        assertEquals("频繁夜醒（4 次）", wakeupsFeelingLabel(4))
        assertEquals("频繁夜醒（10 次）", wakeupsFeelingLabel(15))
        assertEquals("整晚没醒", wakeupsSummaryLabel(0))
        assertEquals("2 次", wakeupsSummaryLabel(2))
    }
}
