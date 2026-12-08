package pl.wieczorek.planerpodrozy.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.wieczorek.planerpodrozy.data.media.FileMediaStorage
import pl.wieczorek.planerpodrozy.data.repository.RoomDayRepository
import pl.wieczorek.planerpodrozy.data.repository.RoomTripRepository
import pl.wieczorek.planerpodrozy.domain.model.DraftPhoto
import pl.wieczorek.planerpodrozy.domain.model.PhotoCategory
import pl.wieczorek.planerpodrozy.testutil.createFile
import pl.wieczorek.planerpodrozy.testutil.fileUri
import pl.wieczorek.planerpodrozy.testutil.inMemoryDatabase
import pl.wieczorek.planerpodrozy.testutil.testContext
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Repozytoria na prawdziwej bazie Room (w pamięci) i prawdziwym zapisie plików. */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {

    private val database = inMemoryDatabase()
    private val mediaStorage = FileMediaStorage(testContext)
    private val trips = RoomTripRepository(database, mediaStorage)
    private val days = RoomDayRepository(database, mediaStorage)

    @After
    fun closeDatabase() = database.close()

    private suspend fun newTrip(days: Long = 2): Long {
        val start = LocalDate.of(2026, 7, 12)
        return trips.createTrip("Włochy", start, start.plusDays(days - 1))
    }

    private suspend fun firstDayId(tripId: Long): Long =
        trips.observeTripDetail(tripId).first()!!.days.first().day.id

    @Test
    fun createTripCreatesOneDayPerDate() = runTest {
        val tripId = newTrip(days = 3)

        val detail = trips.observeTripDetail(tripId).first()!!
        assertEquals("Włochy", detail.trip.name)
        assertEquals(listOf(1, 2, 3), detail.days.map { it.day.dayNumber })
        assertEquals(1, trips.observeTrips().first().size)
    }

    @Test
    fun setPhotoReplacesPhotoInSameCategoryAndDeletesOldFile() = runTest {
        val dayId = firstDayId(newTrip())
        val first = createFile("first.jpg")
        val second = createFile("second.jpg")

        days.setPhoto(dayId, PhotoCategory.FOOD, first)
        days.setPhoto(dayId, PhotoCategory.FOOD, second)

        val photos = days.observeDay(dayId).first()!!.photos
        assertEquals(second, photos.getValue(PhotoCategory.FOOD).filePath)
        assertFalse(File(first).exists())
    }

    @Test
    fun coversComeFromEarliestPhoto() = runTest {
        val tripId = newTrip()
        val dayId = firstDayId(tripId)
        val landscape = createFile("landscape.jpg")
        days.setPhoto(dayId, PhotoCategory.LANDSCAPE, landscape)
        days.setPhoto(dayId, PhotoCategory.SELFIE, createFile("selfie.jpg"))

        val detail = trips.observeTripDetail(tripId).first()!!
        assertEquals(landscape, detail.coverPath)
        assertEquals(2, detail.days.first().photoCount)
        assertEquals(landscape, trips.observeTrips().first().single().coverPath)
        assertEquals(2, trips.observeGallery(tripId).first()!!.photos.size)
    }

    @Test
    fun saveDayStoresDetailsAndRemovesDroppedPhotos() = runTest {
        val dayId = firstDayId(newTrip())
        val dropped = createFile("dropped.jpg")
        days.setPhoto(dayId, PhotoCategory.LANDSCAPE, dropped)
        val kept = createFile("kept.jpg")

        days.saveDay(
            dayId = dayId,
            locations = listOf("Positano"),
            description = "Plaża",
            photos = mapOf(PhotoCategory.FOOD to DraftPhoto(kept, Instant.now())),
        )

        val detail = days.observeDay(dayId).first()!!
        assertEquals(listOf("Positano"), detail.day.locations)
        assertEquals("Plaża", detail.day.description)
        assertEquals(setOf(PhotoCategory.FOOD), detail.photos.keys)
        assertFalse(File(dropped).exists())
    }

    @Test
    fun newVideoAndVoiceNoteReplaceOldFiles() = runTest {
        val tripId = newTrip()
        val oldVideo = mediaStorage.importVideo(fileUri("a.mp4"))
        val newVideo = mediaStorage.importVideo(fileUri("b.mp4"))
        val oldNote = createFile("a.m4a")
        val newNote = mediaStorage.createVoiceNoteFile()

        trips.setVideo(tripId, oldVideo)
        trips.setVideo(tripId, newVideo)
        trips.setVoiceNote(tripId, oldNote)
        trips.setVoiceNote(tripId, newNote)

        val trip = trips.observeTripDetail(tripId).first()!!.trip
        assertEquals(newVideo, trip.videoPath)
        assertEquals(newNote, trip.voiceNotePath)
        assertFalse(File(oldVideo).exists())
        assertFalse(File(oldNote).exists())
    }

    @Test
    fun deleteTripRemovesDaysPhotosAndFiles() = runTest {
        val tripId = newTrip()
        val dayId = firstDayId(tripId)
        val photo = mediaStorage.importPhoto(fileUri("photo.jpg"))
        days.setPhoto(dayId, PhotoCategory.SELFIE, photo)
        val video = createFile("video.mp4")
        trips.setVideo(tripId, video)
        assertTrue(File(photo).exists())

        trips.deleteTrip(tripId)
        trips.deleteTrip(tripId) // drugi raz: podróży już nie ma, nic się nie dzieje

        assertNull(trips.observeTripDetail(tripId).first())
        assertNull(trips.observeGallery(tripId).first())
        assertNull(days.observeDay(dayId).first())
        assertFalse(File(photo).exists())
        assertFalse(File(video).exists())
    }

    @Test
    fun cameraPhotoGetsFileProviderUri() {
        val photo = mediaStorage.createCameraPhoto()
        assertEquals("content", photo.uri.scheme)
        assertTrue(photo.path.endsWith(".jpg"))
    }
}
