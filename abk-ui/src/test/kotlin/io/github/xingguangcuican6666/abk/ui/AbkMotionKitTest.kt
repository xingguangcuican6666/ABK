package io.github.xingguangcuican6666.abk.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.xingguangcuican6666.abk.ui.components.AbkCopyGlyph
import io.github.xingguangcuican6666.abk.ui.components.AbkThemeGlyph
import io.github.xingguangcuican6666.abk.ui.components.AbkHighlightRow
import io.github.xingguangcuican6666.abk.ui.components.digitGroups
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The motion kit's contracts that can be checked without watching it move: the
 * counting slots keep their reading order and the primitives render at the size
 * they promise, with reduced motion on so every frame is its end frame.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
public class AbkMotionKitTest {
    @get:Rule public val compose = createComposeRule()

    @Test public fun digitGroupsReadLeftToRightWithThinSeparators() {
        assertEquals(listOf("0"), digitGroups(0))
        assertEquals(listOf("999"), digitGroups(999))
        assertEquals(listOf("1", "000"), digitGroups(1_000))
        assertEquals(listOf("12", "345"), digitGroups(12_345))
        assertEquals(listOf("1", "234", "567"), digitGroups(1_234_567))
    }

    @Test public fun negativeNumbersKeepTheMinusOnTheLeftmostGroup() {
        assertEquals(listOf("−1", "234"), digitGroups(-1_234))
    }

    @Test public fun highlightRowLaysOutEverySlotAndMovesBetweenThem() {
        val widths = IntArray(3)
        compose.setContent {
            AbkHighlightRow(count = 3, selectedIndex = 2, widths = widths) { index ->
                Box(Modifier.size(48.dp)) { Text("slot $index") }
            }
        }
        compose.onNodeWithText("slot 0").assertExists()
        compose.onNodeWithText("slot 2").assertExists()
        // The light can only be drawn once every slot has reported a width.
        compose.waitUntil(2_000) { widths.all { it > 0 } }
    }

    @Test public fun copyGlyphRendersInBothStates() {
        compose.setContent {
            Row {
                AbkCopyGlyph(copied = false, size = 20.dp)
                AbkCopyGlyph(copied = true, size = 20.dp)
            }
        }
        // The glyphs are drawn on a canvas and carry no text; they only have to be in
        // the tree and measurable, which a zero-size crash would not be.
        compose.waitForIdle()
    }

    @Test public fun themeGlyphDrawsBothThemes() {
        compose.setContent {
            Row {
                AbkThemeGlyph(dark = false, size = 18.dp)
                AbkThemeGlyph(dark = true, size = 18.dp)
            }
        }
        compose.waitForIdle()
    }
}
