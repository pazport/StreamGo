package app.flixgoplxy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.flixgoplxy.data.HomeUser
import app.flixgoplxy.ui.screens.UserPicker
import app.flixgoplxy.ui.theme.FlixTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserPickerTest {
    @get:Rule val rule = createComposeRule()

    private val users = listOf(
        HomeUser("1", "u-admin", "FLIXGO", null, protected = true, admin = true),
        HomeUser("2", "u-alfie", "Alfie", null, protected = false, admin = false),
        HomeUser("3", "u-yasmin", "yasmin", null, protected = true, admin = false),
    )
    private val switches = mutableListOf<Pair<String, String?>>()

    private fun show() = rule.setContent {
        FlixTheme {
            UserPicker(users, currentUuid = "u-admin", switchingUuid = null, error = null,
                onSwitch = { u, pin -> switches += u.title to pin })
        }
    }

    @Test fun pinProfile_asksForPin_thenSwitchesWithIt() {
        show()
        rule.onNodeWithText("yasmin").performClick()
        rule.onNodeWithText("Enter PIN for yasmin").assertIsDisplayed()
        assertEquals(emptyList<Pair<String, String?>>(), switches) // nothing happens before the PIN
        listOf("1", "9", "0", "7").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        assertEquals(listOf("yasmin" to "1907"), switches)
        rule.onNodeWithText("Enter PIN for yasmin").assertDoesNotExist()
    }

    @Test fun deleteKey_removesDigit() {
        show()
        rule.onNodeWithText("yasmin").performClick()
        listOf("1", "2").forEach { rule.onNodeWithText(it).performClick() }
        rule.onNodeWithText("⌫").performClick()
        listOf("3", "4", "5").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        assertEquals(listOf("yasmin" to "1345"), switches)
    }

    @Test fun cancel_closesPadWithoutSwitching() {
        show()
        rule.onNodeWithText("yasmin").performClick()
        rule.onNodeWithText("✕").performClick()
        rule.onNodeWithText("Enter PIN for yasmin").assertDoesNotExist()
        assertEquals(emptyList<Pair<String, String?>>(), switches)
    }

    @Test fun profileWithoutPin_switchesStraightAway() {
        show()
        rule.onNodeWithText("Alfie").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Alfie" to null), switches)
    }

    @Test fun currentProfile_explainsInsteadOfDoingNothing() {
        show()
        rule.onNodeWithText("FLIXGO").performClick()
        rule.onNodeWithText("You're already watching as FLIXGO.").assertIsDisplayed()
        assertEquals(emptyList<Pair<String, String?>>(), switches)
    }
}
