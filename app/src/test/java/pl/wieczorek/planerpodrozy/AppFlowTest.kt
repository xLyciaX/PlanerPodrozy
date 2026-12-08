package pl.wieczorek.planerpodrozy

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Test „od początku do końca”: prawdziwa aplikacja (MainActivity, nawigacja, ViewModele, Room)
 * uruchomiona w Robolectric. Klikamy jak użytkownik: dodanie podróży, dzień, edycja, galeria, usunięcie.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
// Ekran wielkości telefonu (domyślny ekran Robolectric jest bardzo mały i kalendarz się nie mieści).
@Config(qualifiers = "w411dp-h891dp-xhdpi")
// Prawdziwe rysowanie tekstu; tryb domyślny („legacy”) przy długim teście wyczerpuje pamięć.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFlowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    /** Room odpowiada w tle, więc czekamy, aż tekst pojawi się na ekranie. */
    private fun waitForText(text: String) =
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }

    private fun click(text: String) = composeRule.onAllNodesWithText(text).onFirst().performClick()

    /** Dzień w kalendarzu M3 ma opis typu „czwartek, 10 grudnia 2026”. */
    private fun clickDay(day: Int) =
        composeRule.onAllNodes(hasClickAction() and hasText(" $day ", substring = true)).onFirst().performClick()

    private fun back() = composeRule.onNodeWithContentDescription("Wstecz").performClick()

    @Test
    fun addTripEditDayBrowseGalleryAndDeleteTrip() {
        // 01 Lista: pusta, sortowanie, przejście do nowej podróży.
        waitForText("Nie masz jeszcze żadnej podróży")
        composeRule.onNodeWithContentDescription("Sortuj rosnąco").performClick()
        composeRule.onNodeWithContentDescription("Sortuj malejąco").performClick()
        composeRule.onNodeWithContentDescription("Dodaj podróż").performClick()

        // 02/03 Nowa podróż: nazwa i zakres dat w kalendarzu.
        waitForText("Dokąd tym razem?")
        composeRule.onNode(hasSetTextAction() and hasText("Cel podróży")).performTextInput("Rzym")
        click("Od")
        waitForText("Wybierz daty podróży")
        clickDay(10)
        clickDay(12)
        click("OK")
        click("Zapisz")

        // Wracamy na listę z nową kartą (10–12 grudnia = 3 dni) i otwieramy podróż.
        waitForText("3 dni")
        click("Rzym")

        // 04 Widok podróży → arkusz multimediów → 05 dzień.
        waitForText("Dzień 1")
        composeRule.onNodeWithContentDescription("Dodaj film lub notatkę").performClick()
        waitForText("Dodaj film")
        composeRule.onNodeWithContentDescription("Dodaj film lub notatkę").performClick()
        click("Dzień 1")

        // 05 Dzień → 05b edycja: opis i zapis (dialog lokalizacji sprawdza ScreensTest).
        waitForText("Trzy kadry dnia")
        click("Edytuj")
        waitForText("Edycja dnia")
        composeRule.onNode(hasSetTextAction()).performTextInput("Spacer po Forum")
        click("Zapisz")
        waitForText("Spacer po Forum")

        // Druga edycja kończy się „Anuluj”, więc nic się nie zmienia.
        click("Edytuj")
        waitForText("Edycja dnia")
        click("Anuluj")
        waitForText("Trzy kadry dnia")
        back()

        // 07 Galeria: filtry i powrót.
        waitForText("Zobacz galerię")
        click("Zobacz galerię")
        waitForText("Galeria – Rzym")
        click("Jedzenie")
        click("Wszystkie")
        back()
        waitForText("Zobacz galerię")
        back()

        // 01 Lista: przesunięcie karty, najpierw rezygnacja, potem usunięcie.
        waitForText("Moje podróże")
        swipeTrip("Rzym")
        click("Anuluj")
        swipeTrip("Rzym")
        click("Usuń")
        waitForText("Nie masz jeszcze żadnej podróży")
    }

    private fun swipeTrip(name: String) {
        composeRule.onAllNodesWithText(name).onFirst().performTouchInput { swipeLeft() }
        try {
            waitForText("Usunąć podróż?")
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Przesunięcie karty nie otworzyło dialogu usuwania", e)
        }
    }
}
