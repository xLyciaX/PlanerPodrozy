package pl.wieczorek.planerpodrozy.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.wieczorek.planerpodrozy.domain.model.DayDetail
import pl.wieczorek.planerpodrozy.domain.model.DaySummary
import pl.wieczorek.planerpodrozy.domain.model.DraftPhoto
import pl.wieczorek.planerpodrozy.domain.model.Photo
import pl.wieczorek.planerpodrozy.domain.model.PhotoCategory
import pl.wieczorek.planerpodrozy.domain.model.Trip
import pl.wieczorek.planerpodrozy.domain.model.TripDay
import pl.wieczorek.planerpodrozy.domain.model.TripDetail
import pl.wieczorek.planerpodrozy.domain.model.TripSummary
import pl.wieczorek.planerpodrozy.testutil.createFile
import pl.wieczorek.planerpodrozy.ui.screens.day.DayScreen
import pl.wieczorek.planerpodrozy.ui.screens.day.DayUiState
import pl.wieczorek.planerpodrozy.ui.screens.dayedit.DayEditScreen
import pl.wieczorek.planerpodrozy.ui.screens.dayedit.DayEditUiState
import pl.wieczorek.planerpodrozy.ui.screens.gallery.GalleryScreen
import pl.wieczorek.planerpodrozy.ui.screens.gallery.GalleryUiState
import pl.wieczorek.planerpodrozy.ui.screens.newtrip.NewTripScreen
import pl.wieczorek.planerpodrozy.ui.screens.newtrip.NewTripUiState
import pl.wieczorek.planerpodrozy.ui.screens.tripdetail.MediaError
import pl.wieczorek.planerpodrozy.ui.screens.tripdetail.TripDetailScreen
import pl.wieczorek.planerpodrozy.ui.screens.tripdetail.TripDetailUiState
import pl.wieczorek.planerpodrozy.ui.screens.triplist.TripListScreen
import pl.wieczorek.planerpodrozy.ui.screens.triplist.TripListUiState
import pl.wieczorek.planerpodrozy.ui.theme.PlanerPodrozyTheme
import java.time.Instant
import java.time.LocalDate

/**
 * Bezstanowe ekrany rysowane z gotowym stanem. Pokrywają widoki, do których trudno dojść klikaniem:
 * zdjęcia, multimedia, dialogi, komunikaty o błędach.
 */
@RunWith(AndroidJUnit4::class)
class ScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(content: @Composable () -> Unit) =
        composeRule.setContent { PlanerPodrozyTheme { content() } }

    private val start = LocalDate.of(2026, 7, 12)
    private val trip = Trip(1, "Włochy", start, start.plusDays(1), null, null, Instant.EPOCH)
    private val day = TripDay(10, 1, 1, start, "Plaża i lody", listOf("Positano", "Amalfi"))

    private fun photo(category: PhotoCategory, id: Long = category.ordinal.toLong()) =
        Photo(id, day.id, category, createFile("$category.jpg"), Instant.EPOCH.plusSeconds(id))

    private val allPhotos get() = PhotoCategory.entries.associateWith { photo(it) }

    @Test
    fun tripListShowsEmptyStateAndDeleteDialog() {
        var confirmed = false
        val summary = TripSummary(trip, coverPath = createFile("cover.jpg"))
        show {
            TripListScreen(
                state = TripListUiState(trips = listOf(summary), isLoading = false, tripToDelete = summary),
                onAddTrip = {}, onOpenTrip = {}, onSortChange = {}, onRequestDelete = {},
                onConfirmDelete = { confirmed = true }, onDismissDelete = {},
            )
        }
        composeRule.onNodeWithText("Usunąć podróż?").assertIsDisplayed()
        composeRule.onNodeWithText("Usuń").performClick()
        assertEquals(true, confirmed)
    }

    @Test
    fun tripListEmpty() {
        show {
            TripListScreen(
                state = TripListUiState(isLoading = false),
                onAddTrip = {}, onOpenTrip = {}, onSortChange = {}, onRequestDelete = {},
                onConfirmDelete = {}, onDismissDelete = {},
            )
        }
        composeRule.onNodeWithText("Nie masz jeszcze żadnej podróży").assertIsDisplayed()
    }

    private fun showTripDetail(state: TripDetailUiState) = show {
        TripDetailScreen(
            state = state,
            onBack = {}, onOpenGallery = {}, onOpenDay = {}, onOpenMediaSheet = {}, onDismissMediaSheet = {},
            onAddVideo = {}, onRecordVoice = {}, onStopRecording = {}, onCancelRecording = {}, onErrorShown = {},
        )
    }

    private val tripDetail = TripDetail(
        trip = trip.copy(voiceNotePath = createFile("note.m4a")),
        coverPath = createFile("cover.jpg"),
        days = listOf(
            DaySummary(day, coverPath = createFile("day.jpg"), photoCount = 3),
            DaySummary(day.copy(id = 11, dayNumber = 2, date = start.plusDays(1)), coverPath = null, photoCount = 0),
        ),
    )

    @Test
    fun tripDetailWithVoiceNoteAndMediaSheet() {
        showTripDetail(TripDetailUiState(detail = tripDetail, isLoading = false, isMediaSheetOpen = true))
        composeRule.onNodeWithText("Dzień 2").assertIsDisplayed()
        composeRule.onNodeWithText("Nagraj notatkę głosową").assertIsDisplayed()
    }

    @Test
    fun tripDetailWithVideo() {
        val withVideo = tripDetail.copy(trip = tripDetail.trip.copy(videoPath = createFile("film.mp4")))
        showTripDetail(TripDetailUiState(detail = withVideo, isLoading = false))
        composeRule.onNodeWithText("Film z podróży").assertExists()
    }

    @Test
    fun tripDetailRecordingDialogAndError() {
        showTripDetail(
            TripDetailUiState(
                detail = tripDetail.copy(trip = trip),
                isLoading = false,
                isImportingVideo = true,
                recordingElapsedMs = 65_000,
                error = MediaError.MicrophoneDenied,
            ),
        )
        composeRule.onNodeWithText("Nagrywanie notatki").assertIsDisplayed()
        composeRule.onNodeWithText("Zatrzymaj i zapisz").assertIsDisplayed()
    }

    @Test
    fun tripDetailLoading() {
        showTripDetail(TripDetailUiState())
        composeRule.waitForIdle()
    }

    @Test
    fun dayWithPhotosAndPhotoSourceSheet() {
        show {
            DayScreen(
                state = DayUiState(
                    detail = DayDetail(day, photos = allPhotos - PhotoCategory.SELFIE),
                    isLoading = false,
                    photoSourceCategory = PhotoCategory.SELFIE,
                    showPhotoError = true,
                ),
                onBack = {}, onEdit = {}, onAddPhoto = {}, onDismissPhotoSource = {},
                onTakePhoto = {}, onPickFromGallery = {}, onPhotoErrorShown = {},
            )
        }
        composeRule.onNodeWithText("Plaża i lody").assertExists()
        composeRule.onNodeWithText("Wybierz z galerii").assertIsDisplayed()
    }

    @Test
    fun dayWithoutDescription() {
        show {
            DayScreen(
                state = DayUiState(detail = DayDetail(day.copy(description = "", locations = emptyList()), emptyMap()), isLoading = false),
                onBack = {}, onEdit = {}, onAddPhoto = {}, onDismissPhotoSource = {},
                onTakePhoto = {}, onPickFromGallery = {}, onPhotoErrorShown = {},
            )
        }
        composeRule.onNodeWithText("Brak opisu. Dodaj go w edycji dnia.").assertIsDisplayed()
    }

    @Test
    fun dayEditWithPhotosAndDialogs() {
        show {
            DayEditScreen(
                state = DayEditUiState(
                    isLoading = false,
                    dayNumber = 1,
                    date = start,
                    locations = day.locations,
                    description = day.description,
                    photos = allPhotos.mapValues { (_, p) -> DraftPhoto(p.filePath, p.addedAt) } - PhotoCategory.FOOD,
                    isAddLocationOpen = true,
                    showPhotoError = true,
                ),
                onCancel = {}, onSave = {}, onOpenAddLocation = {}, onDismissAddLocation = {}, onAddLocation = {},
                onRemoveLocation = {}, onDescriptionChange = {}, onChoosePhoto = {},
                onDeletePhoto = {}, onDismissPhotoSource = {}, onTakePhoto = {},
                onPickFromGallery = {}, onPhotoErrorShown = {},
            )
        }
        composeRule.onNodeWithText("Nowa lokalizacja").assertIsDisplayed()
    }

    @Test
    fun dayEditPhotoSourceSheet() {
        show {
            DayEditScreen(
                state = DayEditUiState(isLoading = false, dayNumber = 2, date = start, photoSourceCategory = PhotoCategory.FOOD),
                onCancel = {}, onSave = {}, onOpenAddLocation = {}, onDismissAddLocation = {}, onAddLocation = {},
                onRemoveLocation = {}, onDescriptionChange = {}, onChoosePhoto = {}, onDeletePhoto = {},
                onDismissPhotoSource = {}, onTakePhoto = {}, onPickFromGallery = {}, onPhotoErrorShown = {},
            )
        }
        composeRule.onNodeWithText("Zrób zdjęcie").assertIsDisplayed()
    }

    @Test
    fun galleryWithPhotosAndEmptyFilter() {
        var selected: PhotoCategory? = PhotoCategory.SELFIE
        show {
            GalleryScreen(
                state = GalleryUiState(tripName = "Włochy", photos = allPhotos.values.toList(), isLoading = false),
                onBack = {}, onSelectCategory = { selected = it },
            )
        }
        composeRule.onNodeWithText("Galeria – Włochy").assertIsDisplayed()
        composeRule.onNodeWithText("Krajobrazy").performClick()
        assertEquals(PhotoCategory.LANDSCAPE, selected)
    }

    @Test
    fun galleryEmptyCategory() {
        show {
            GalleryScreen(
                state = GalleryUiState(tripName = "Włochy", selectedCategory = PhotoCategory.FOOD, isLoading = false),
                onBack = {}, onSelectCategory = {},
            )
        }
        composeRule.onNodeWithText("Brak zdjęć w tej kategorii.").assertIsDisplayed()
    }

    @Test
    fun newTripWithDatesAndOpenPicker() {
        show {
            NewTripScreen(
                state = NewTripUiState(name = "Rzym", startDate = start, endDate = start.plusDays(3), isDatePickerOpen = true),
                onNameChange = {}, onOpenDatePicker = {}, onDismissDatePicker = {}, onDatesSelected = { _, _ -> },
                onSave = {}, onCancel = {},
            )
        }
        composeRule.onNodeWithText("Wybierz daty podróży").assertIsDisplayed()
    }
}
