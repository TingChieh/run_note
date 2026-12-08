package com.tingchieh.runnote.ui.shoes

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.testing.shoe
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class ShoeEditTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun kilometresConvertExactlyToBackendMetreStrings() {
        assertEquals("0", kilometersToMeters("0"))
        assertEquals("12500", kilometersToMeters(" 12.5 "))
        assertEquals("0.001", kilometersToMeters("0.000001"))
        assertEquals("999999999.999", kilometersToMeters("999999.999999"))
        for (bad in listOf("1000000", "-1", "1e3", "1.0000001", "abc", "")) {
            assertNull(bad, kilometersToMeters(bad))
        }
    }

    @Test
    fun editingAnUntouchedShoeRoundTripsItsDistances() {
        val original = shoe(1, replacementM = 123_456.789).copy(initialDistanceM = 100.5, notes = "雨天备用")
        val form = ShoeForm.from(original)
        assertEquals("0.1005", form.initialKm)
        assertEquals("123.456789", form.replacementKm)

        val draft = form.toDraft()
        assertEquals("100.5", draft.initialDistanceM)
        assertEquals("123456.789", draft.replacementDistanceM)
        assertEquals(original.name, draft.name)
        assertEquals("雨天备用", draft.notes)
        assertEquals("2026-03-01", draft.purchasedOn)
    }

    @Test
    fun blankOptionalFieldsAreSentAsUnset() {
        val draft = ShoeForm(name = "鞋", brand = "  ", notes = "").toDraft()
        assertNull(draft.brand)
        assertNull(draft.notes)
        assertNull(draft.purchasedOn)
        assertNull(draft.replacementDistanceM)
        assertEquals("0", draft.initialDistanceM)
    }

    @Test
    fun validationFollowsTheBackendLimits() {
        assertTrue(ShoeForm(name = "𠮷".repeat(80)).validate().isEmpty())
        val errors = ShoeForm(
            name = "a".repeat(81),
            brand = "b".repeat(61),
            model = "m".repeat(61),
            notes = "n".repeat(1001),
            initialKm = "-1",
            replacementKm = "0",
        ).validate()
        assertEquals(ShoeField.entries.toSet(), errors.keys)
        assertEquals(setOf(ShoeField.NAME), ShoeForm(name = "   ").validate().keys)
    }

    @Test
    fun doubleFontOnANarrowScreenKeepsFieldsAndSaveReachable() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RunNoteTheme(reduceMotion = true) {
                    ShoeEditContent(
                        editor = ShoeEditorState(form = ShoeForm.from(shoe(1))),
                        onFormChange = {},
                        onSave = {},
                        onCancel = {},
                    )
                }
            }
        }
        // Save is pinned below the scrolling body.
        compose.onNodeWithTag("shoe_edit_save").assertIsDisplayed()
        for (tag in listOf("name", "brand", "model", "date_pick", "initial", "replacement", "notes")) {
            compose.onNodeWithTag("shoe_edit_$tag").performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithTag("shoe_edit_save").assertIsDisplayed()
    }
}
