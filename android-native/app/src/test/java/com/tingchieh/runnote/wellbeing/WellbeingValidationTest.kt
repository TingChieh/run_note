package com.tingchieh.runnote.wellbeing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class WellbeingValidationTest {

    private fun valid(form: WellbeingForm): WellbeingPayload =
        (WellbeingValidation.validate(form) as WellbeingValidationResult.Valid).payload

    private fun errors(form: WellbeingForm): Map<WellbeingField, String> =
        (WellbeingValidation.validate(form) as WellbeingValidationResult.Invalid).errors

    @Test
    fun ratingsAndWakeupsAcceptServerBoundsOnly() {
        val payload = valid(
            WellbeingForm()
                .withRating(WellbeingRating.MOOD, 0)
                .withRating(WellbeingRating.SLEEP_QUALITY, 10)
                .copy(sleepWakeups = 10),
        )
        assertEquals(mapOf(WellbeingRating.MOOD to 0, WellbeingRating.SLEEP_QUALITY to 10), payload.ratings)
        assertEquals(10, payload.sleepWakeups)

        assertTrue(WellbeingField.RATINGS in errors(WellbeingForm().withRating(WellbeingRating.FOCUS, 11)))
        assertTrue(WellbeingField.RATINGS in errors(WellbeingForm().withRating(WellbeingRating.FOCUS, -1)))
        assertTrue(WellbeingField.SLEEP_WAKEUPS in errors(WellbeingForm(sleepWakeups = 11)))
    }

    @Test
    fun everyPickedMinuteSurvivesTheDecimalHoursRoundTrip() {
        for (minutes in 0..24 * 60) {
            val text = WellbeingValidation.sleepHoursText(minutes)
            assertEquals(text, minutes, WellbeingValidation.sleepMinutes(text))
        }
        assertEquals("7.5", WellbeingValidation.sleepHoursText(450))
        assertEquals("24", WellbeingValidation.sleepHoursText(1440))
        assertEquals("0", WellbeingValidation.sleepHoursText(0))
        assertEquals(null, WellbeingValidation.sleepMinutes(""))
        assertEquals(null, WellbeingValidation.sleepMinutes("25"))
    }

    @Test
    fun sleepHoursAreZeroToTwentyFourWithAtMostTwoDecimals() {
        assertEquals(0, BigDecimal("7.5").compareTo(valid(WellbeingForm(sleepHours = " 7.50 ")).sleepHours))
        assertEquals(0, BigDecimal("24").compareTo(valid(WellbeingForm(sleepHours = "24")).sleepHours))
        assertEquals(0, BigDecimal.ZERO.compareTo(valid(WellbeingForm(sleepHours = "0")).sleepHours))
        assertEquals(0, BigDecimal("6.25").compareTo(valid(WellbeingForm(sleepHours = "6，25")).sleepHours))
        // A trailing-zero integer must not become scientific notation on the wire.
        assertEquals("10", valid(WellbeingForm(sleepHours = "10.0")).sleepHours!!.toPlainString())

        listOf("24.01", "25", "7.125", "-1", "1e1", "abc", "7..5", "１").forEach { text ->
            assertTrue(text, WellbeingField.SLEEP_HOURS in errors(WellbeingForm(sleepHours = text, note = "x")))
        }
    }

    @Test
    fun noteIsTrimmedCountedInCodePointsAndRejectsControlCharacters() {
        assertEquals("早上跑了 5 公里", valid(WellbeingForm(note = "  早上跑了 5 公里\n")).note)
        assertEquals("第一行\n第二行\t缩进", valid(WellbeingForm(note = "第一行\n第二行\t缩进")).note)

        val emoji = "😀".repeat(WellbeingLimits.NOTE_MAX)
        assertEquals(WellbeingLimits.NOTE_MAX * 2, emoji.length)
        assertEquals(emoji, valid(WellbeingForm(note = emoji)).note)
        assertTrue(WellbeingField.NOTE in errors(WellbeingForm(note = emoji + "a")))
        assertTrue(WellbeingField.NOTE in errors(WellbeingForm(note = "a\u0000b")))
        assertTrue(WellbeingField.NOTE in errors(WellbeingForm(note = "a\u007fb")))
    }

    @Test
    fun anEmptyFormCannotBeSavedAndPointsToDelete() {
        val blank = errors(WellbeingForm(sleepHours = "  ", note = " \n "))
        assertTrue(blank.getValue(WellbeingField.FORM).contains("删除当天记录"))
    }

    @Test
    fun unansweredFieldsStayNull() {
        val payload = valid(WellbeingForm().withRating(WellbeingRating.ENERGY, 6))
        assertNull(payload.sleepHours)
        assertNull(payload.sleepWakeups)
        assertNull(payload.note)
    }

    @Test
    fun entryRoundTripsToTheSameForm() {
        val entry = WellbeingEntry(
            date = java.time.LocalDate.parse("2026-12-03"),
            ratings = mapOf(WellbeingRating.ANXIETY to 3),
            sleepHours = BigDecimal("7.50"),
            sleepWakeups = 0,
            note = "安静的一天",
            updatedAt = "2026-12-03T12:00:00.123456Z",
        )
        val form = entry.toForm()
        assertEquals("7.5", form.sleepHours)
        assertTrue(entry.matches(valid(form)))
        assertTrue(!entry.matches(valid(form.copy(sleepWakeups = 1))))
    }
}
