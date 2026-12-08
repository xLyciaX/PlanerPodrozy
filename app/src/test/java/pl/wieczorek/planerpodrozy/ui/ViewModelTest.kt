package pl.wieczorek.planerpodrozy.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.wieczorek.planerpodrozy.data.repository.RoomDayRepository
import pl.wieczorek.planerpodrozy.data.repository.RoomTripRepository
import pl.wieczorek.planerpodrozy.domain.model.PhotoCategory
import pl.wieczorek.planerpodrozy.domain.model.TripDay
import pl.wieczorek.planerpodrozy.testutil.FakeAudioRecorder
import pl.wieczorek.planerpodrozy.testutil.MainDispatcherRule
import pl.wieczorek.planerpodrozy.testutil.TestMediaStorage
import pl.wieczorek.planerpodrozy.testutil.awaitDeleted
import pl.wieczorek.planerpodrozy.testutil.createFile
import pl.wieczorek.planerpodrozy.testutil.fileUri
import pl.wieczorek.planerpodrozy.testutil.inMemoryDatabase
import pl.wieczorek.planerpodrozy.ui.screens.day.DayViewModel
import pl.wieczorek.planerpodrozy.ui.screens.dayedit.DayEditViewModel
import pl.wieczorek.planerpodrozy.ui.screens.gallery.GalleryViewModel
import pl.wieczorek.planerpodrozy.ui.screens.newtrip.NewTripViewModel
import pl.wieczorek.planerpodrozy.ui.screens.tripdetail.MediaError
import pl.wieczorek.planerpodrozy.ui.screens.tripdetail.TripDetailViewModel
import pl.wieczorek.planerpodrozy.ui.screens.triplist.SortOrder
import pl.wieczorek.planerpodrozy.ui.screens.triplist.TripListViewModel
import java.io.File
import java.time.LocalDate

/** ViewModele na prawdziwych repozytoriach (Room w pamięci), bez interfejsu. */
@RunWith(AndroidJUnit4::class)
class ViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val database = inMemoryDatabase()
    private val mediaStorage = TestMediaStorage()
    private val trips = RoomTripRepository(database, mediaStorage)
    private val days = RoomDayRepository(database, mediaStorage)

    /** Plik, którego nie da się otworzyć: symuluje błąd kopiowania z galerii. */
    private val brokenUri = Uri.fromFile(File("/brak/pliku.jpg"))

    @After
    fun closeDatabase() = database.close()

    private suspend fun newTrip(name: String = "Włochy", start: LocalDate = LocalDate.of(2026, 7, 12)): Long =
        trips.createTrip(name, start, start.plusDays(1))

    private suspend fun firstDayId(tripId: Long): Long =
        trips.observeTripDetail(tripId).first()!!.days.first().day.id

    /** stateIn(WhileSubscribed) liczy stan tylko, gdy ktoś go obserwuje: zbieramy w tle przez cały test. */
    private fun <T> TestScope.keepCollecting(flow: StateFlow<T>) {
        backgroundScope.launch { flow.collect {} }
    }

    @Test
    fun newTripSavesOnlyWithNameAndDates() = runTest {
        val viewModel = NewTripViewModel(trips)
        viewModel.onSave() // brak dat: nic się nie dzieje
        viewModel.onOpenDatePicker()
        assertTrue(viewModel.uiState.value.isDatePickerOpen)
        viewModel.onDismissDatePicker()
        viewModel.onDatesSelected(LocalDate.of(2026, 7, 12), LocalDate.of(2026, 7, 14))
        viewModel.onSave() // brak nazwy
        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onNameChange("  Rzym  ")
        viewModel.onSave()

        viewModel.uiState.first { it.isSaved }
        val saved = trips.observeTrips().first().single().trip
        assertEquals("Rzym", saved.name)
        assertEquals(3, saved.dayCount)
    }

    @Test
    fun tripListSortsAndDeletesAfterConfirmation() = runTest {
        newTrip("Wcześniej", LocalDate.of(2026, 5, 1))
        newTrip("Później", LocalDate.of(2026, 9, 1))
        val viewModel = TripListViewModel(trips)
        keepCollecting(viewModel.uiState)

        val descending = viewModel.uiState.first { it.trips.size == 2 }
        assertEquals("Później", descending.trips.first().trip.name)
        viewModel.onSortChange(SortOrder.ASCENDING)
        val ascending = viewModel.uiState.first { it.sortOrder == SortOrder.ASCENDING }
        assertEquals("Wcześniej", ascending.trips.first().trip.name)

        val toDelete = ascending.trips.first()
        viewModel.onRequestDelete(toDelete)
        viewModel.onDismissDelete()
        viewModel.onConfirmDelete() // dialog zamknięty: nic do usunięcia
        viewModel.onRequestDelete(toDelete)
        viewModel.onConfirmDelete()

        val after = viewModel.uiState.first { it.trips.size == 1 }
        assertNull(after.tripToDelete)
        assertEquals("Później", after.trips.single().trip.name)
    }

    @Test
    fun galleryFiltersByCategory() = runTest {
        val tripId = newTrip()
        val dayId = firstDayId(tripId)
        days.setPhoto(dayId, PhotoCategory.FOOD, createFile("food.jpg"))
        days.setPhoto(dayId, PhotoCategory.SELFIE, createFile("selfie.jpg"))
        val viewModel = GalleryViewModel(tripId, trips)
        keepCollecting(viewModel.uiState)

        assertEquals("Włochy", viewModel.uiState.first { it.photos.size == 2 }.tripName)
        viewModel.onSelectCategory(PhotoCategory.FOOD)
        val food = viewModel.uiState.first { it.selectedCategory == PhotoCategory.FOOD }
        assertEquals(listOf(PhotoCategory.FOOD), food.photos.map { it.category })
    }

    @Test
    fun dayViewSavesPhotosFromCameraAndGallery() = runTest {
        val dayId = firstDayId(newTrip())
        val viewModel = DayViewModel(dayId, days, mediaStorage)
        keepCollecting(viewModel.uiState)

        viewModel.onAddPhoto(PhotoCategory.LANDSCAPE)
        assertEquals(PhotoCategory.LANDSCAPE, viewModel.uiState.first { it.photoSourceCategory != null }.photoSourceCategory)
        viewModel.onDismissPhotoSource()

        // Aparat: anulowanie usuwa pusty plik, sukces zapisuje zdjęcie od razu.
        viewModel.prepareCameraPhoto(PhotoCategory.LANDSCAPE)
        viewModel.onCameraResult(success = false)
        viewModel.prepareCameraPhoto(PhotoCategory.LANDSCAPE)
        viewModel.onCameraResult(success = true)
        // Galeria: zamknięcie bez wyboru nic nie robi, wybór kopiuje plik.
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(null)
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(fileUri("pizza.jpg"))

        val state = viewModel.uiState.first { it.detail?.photos?.size == 2 }
        assertEquals(setOf(PhotoCategory.LANDSCAPE, PhotoCategory.FOOD), state.detail!!.photos.keys)

        viewModel.onGalleryPickStarted(PhotoCategory.SELFIE)
        viewModel.onGalleryResult(brokenUri)
        viewModel.uiState.first { it.showPhotoError }
        viewModel.onPhotoErrorShown()
        assertFalse(viewModel.uiState.first { !it.showPhotoError }.showPhotoError)
    }

    @Test
    fun dayEditSavesDraftOnlyAfterSave() = runTest {
        val dayId = firstDayId(newTrip())
        days.setPhoto(dayId, PhotoCategory.SELFIE, createFile("old-selfie.jpg"))
        val viewModel = DayEditViewModel(dayId, days, mediaStorage)
        viewModel.uiState.first { !it.isLoading }

        viewModel.onOpenAddLocation()
        viewModel.onDismissAddLocation()
        viewModel.onAddLocation("Positano")
        viewModel.onAddLocation("Amalfi")
        viewModel.onRemoveLocation(0)
        viewModel.onDescriptionChange("x".repeat(TripDay.MaxDescriptionLength + 10))
        assertEquals(TripDay.MaxDescriptionLength, viewModel.uiState.value.description.length)
        viewModel.onDescriptionChange("  Słońce  ")

        viewModel.onChoosePhoto(PhotoCategory.FOOD)
        viewModel.onDismissPhotoSource()
        viewModel.onDeletePhoto(PhotoCategory.SELFIE)
        viewModel.prepareCameraPhoto(PhotoCategory.LANDSCAPE)
        viewModel.onCameraResult(success = true)
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(fileUri("first.jpg"))
        val replacedDraft = viewModel.uiState.first { PhotoCategory.FOOD in it.photos }.photos.getValue(PhotoCategory.FOOD)
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(fileUri("second.jpg"))
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(brokenUri)
        viewModel.uiState.first { it.showPhotoError }
        viewModel.onPhotoErrorShown()

        // Przed zapisem baza się nie zmienia.
        assertEquals(setOf(PhotoCategory.SELFIE), days.observeDay(dayId).first()!!.photos.keys)

        viewModel.onSave()
        viewModel.uiState.first { it.isFinished }
        val saved = days.observeDay(dayId).first()!!
        assertEquals(listOf("Amalfi"), saved.day.locations)
        assertEquals("Słońce", saved.day.description)
        assertEquals(setOf(PhotoCategory.LANDSCAPE, PhotoCategory.FOOD), saved.photos.keys)
        // Zdjęcie zastąpione w trakcie edycji zostało posprzątane.
        assertTrue(awaitDeleted(replacedDraft.filePath))
    }

    @Test
    fun dayEditCancelDeletesFilesAddedInSession() = runTest {
        val dayId = firstDayId(newTrip())
        val viewModel = DayEditViewModel(dayId, days, mediaStorage)
        viewModel.uiState.first { !it.isLoading }
        viewModel.onGalleryPickStarted(PhotoCategory.FOOD)
        viewModel.onGalleryResult(fileUri("draft.jpg"))
        val draft = viewModel.uiState.first { it.photos.isNotEmpty() }.photos.getValue(PhotoCategory.FOOD)

        viewModel.onCancel()

        viewModel.uiState.first { it.isFinished }
        assertTrue(awaitDeleted(draft.filePath))
        assertTrue(days.observeDay(dayId).first()!!.photos.isEmpty())
    }

    @Test
    fun tripDetailAddsVideoAndRecordsVoiceNote() = runTest {
        val tripId = newTrip()
        val recorder = FakeAudioRecorder()
        val viewModel = TripDetailViewModel(tripId, trips, mediaStorage, recorder)
        keepCollecting(viewModel.uiState)
        viewModel.uiState.first { it.detail != null }

        viewModel.onOpenMediaSheet()
        assertTrue(viewModel.uiState.first { it.isMediaSheetOpen }.isMediaSheetOpen)
        viewModel.onDismissMediaSheet()

        viewModel.onVideoPicked(null)
        viewModel.onVideoPicked(fileUri("film.mp4"))
        viewModel.uiState.first { it.detail?.trip?.videoPath != null }

        viewModel.onStartRecording()
        viewModel.onStartRecording() // drugi start w trakcie nagrania jest ignorowany
        assertEquals(0L, viewModel.uiState.first { it.recordingElapsedMs != null }.recordingElapsedMs)
        viewModel.onStopRecording()
        val note = viewModel.uiState.first { it.detail?.trip?.voiceNotePath != null }.detail!!.trip.voiceNotePath
        assertEquals(recorder.startedPath, note)
        viewModel.onStopRecording() // nic się nie nagrywa
    }

    @Test
    fun tripDetailReportsMediaErrors() = runTest {
        val tripId = newTrip()
        val recorder = FakeAudioRecorder(failOnStart = true)
        val viewModel = TripDetailViewModel(tripId, trips, mediaStorage, recorder)
        keepCollecting(viewModel.uiState)

        viewModel.onVideoPicked(brokenUri)
        assertEquals(MediaError.VideoImport, viewModel.uiState.first { it.error != null }.error)
        viewModel.onErrorShown()

        viewModel.onStartRecording()
        assertEquals(MediaError.Recording, viewModel.uiState.first { it.error != null }.error)
        viewModel.onErrorShown()

        recorder.failOnStart = false
        recorder.failOnStop = true
        viewModel.onStartRecording()
        viewModel.onStopRecording()
        assertEquals(MediaError.Recording, viewModel.uiState.first { it.error != null }.error)
        assertTrue(awaitDeleted(recorder.startedPath!!))

        viewModel.onMicrophoneDenied()
        assertEquals(MediaError.MicrophoneDenied, viewModel.uiState.first { it.error == MediaError.MicrophoneDenied }.error)
    }

    @Test
    fun tripDetailCancelRecordingDeletesFile() = runTest {
        val recorder = FakeAudioRecorder()
        val viewModel = TripDetailViewModel(newTrip(), trips, mediaStorage, recorder)
        viewModel.onCancelRecording() // nic się nie nagrywa
        viewModel.onStartRecording()
        viewModel.onCancelRecording()

        assertTrue(recorder.cancelled)
        assertTrue(awaitDeleted(recorder.startedPath!!))
    }
}
