package pl.wieczorek.planerpodrozy.testutil

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import pl.wieczorek.planerpodrozy.data.local.AppDatabase
import pl.wieczorek.planerpodrozy.data.media.AudioRecorder
import pl.wieczorek.planerpodrozy.data.media.CameraPhoto
import pl.wieczorek.planerpodrozy.data.media.FileMediaStorage
import pl.wieczorek.planerpodrozy.data.media.MediaStorage
import java.io.File

/** Kontekst aplikacji dostarczany przez Robolectric (symulowany Android). */
val testContext: Context get() = ApplicationProvider.getApplicationContext()

/** Baza Room tylko w pamięci: każdy test zaczyna od pustej bazy, nic nie zostaje na dysku. */
fun inMemoryDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder(testContext, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

/** Tworzy plik z treścią i zwraca jego ścieżkę (udaje zdjęcie lub nagranie zapisane przez aplikację). */
fun createFile(name: String, content: String = "test"): String =
    File(testContext.cacheDir, name).apply { writeText(content) }.absolutePath

/** Adres file:// do pliku, tak jak zwraca go galeria. */
fun fileUri(name: String): Uri = Uri.fromFile(File(createFile(name)))

/**
 * Podmienia Dispatchers.Main na dispatcher testowy, bo viewModelScope działa na Main,
 * a w teście jednostkowym nie ma prawdziwego wątku interfejsu.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

/** Udawany mikrofon: zapisuje wywołania, a na życzenie rzuca wyjątek. */
class FakeAudioRecorder(
    var failOnStart: Boolean = false,
    var failOnStop: Boolean = false,
) : AudioRecorder {
    var startedPath: String? = null
    var cancelled = false

    override fun start(outputPath: String) {
        if (failOnStart) error("Mikrofon zajęty")
        startedPath = outputPath
        File(outputPath).writeText("audio")
    }

    override fun stop() {
        if (failOnStop) error("Za krótkie nagranie")
    }

    override fun cancel() {
        cancelled = true
    }
}

/**
 * Prawdziwy zapis plików, ale zdjęcie z aparatu dostaje adres file:// zamiast content://.
 * FileProvider zapamiętuje katalog aplikacji z pierwszego testu, a Robolectric daje każdemu testowi nowy.
 */
class TestMediaStorage(
    private val files: FileMediaStorage = FileMediaStorage(testContext),
) : MediaStorage by files {
    override fun createCameraPhoto(): CameraPhoto {
        val path = createVoiceNoteFile().replace(".m4a", ".jpg")
        return CameraPhoto(path = path, uri = Uri.fromFile(File(path)))
    }
}

/** Usuwanie plików idzie w tle (Dispatchers.IO), więc czekamy chwilę, aż plik zniknie. */
fun awaitDeleted(path: String): Boolean {
    repeat(100) {
        if (!File(path).exists()) return true
        Thread.sleep(20)
    }
    return false
}
