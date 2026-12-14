package ai.unplugged.posa

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MapPackRetryPolicyTest {
    @get:Rule val temporary = TemporaryFolder()

    private val immediate = Executor { it.run() }
    private val fixture = File("../tools/map-packs/pittsburgh")
    private val map = File(fixture, "pittsburgh.map")
    private val poi = File(fixture, "pittsburgh.poi")

    @Test
    fun interruptedDownloadSurvivesRestartAndReusesOnlyVerifiedMap() {
        val directory = temporary.newFolder()
        val requested = mutableListOf<String>()
        fun open(truncate: Boolean) = MapPackStore(directory, immediate, immediate) { url ->
            val file = File(fixture, url.path.substringAfterLast('/'))
            requested += file.name
            val bytes = file.readBytes()
            response(url, if (truncate && file == poi) bytes.copyOf(32_768) else bytes)
        }
        val first = open(true)
        assertEquals(PackStatus.NOT_INSTALLED, first.state.status)
        val observed = mutableListOf<PackState>()
        first.observe { observed.add(it) }
        first.download()
        assertEquals(PackStatus.INTERRUPTED, first.state.status)
        assertEquals(map.length(), first.state.downloadedBytes)
        assertFalse(first.mapFile.exists())
        assertFalse(first.poiFile.exists())
        assertTrue(directory.walk().none { it.name.endsWith(".part") })
        assertTrue(observed.any { it.status == PackStatus.DOWNLOADING && it.downloadedBytes in 1 until map.length() })

        val retry = open(false)
        assertEquals(PackStatus.INTERRUPTED, retry.state.status)
        retry.download()
        assertEquals(PackStatus.READY, retry.state.status)
        assertEquals(map.length() + poi.length(), retry.state.downloadedBytes)
        assertEquals(listOf(map.name, poi.name, poi.name), requested)
        val offline = open(false)
        assertEquals(PackStatus.READY, offline.state.status)
        offline.download()
        assertEquals(3, requested.size)
    }

    @Test
    fun rejectsWrongSameLengthBytesAndRechecksBothFilesOnRestart() {
        val directory = temporary.newFolder()
        var corrupt = true
        fun open() = MapPackStore(directory, immediate, immediate) { url ->
            val file = File(fixture, url.path.substringAfterLast('/'))
            val bytes = file.readBytes()
            if (file == map && corrupt) bytes[0] = 0
            response(url, bytes)
        }
        val store = open()
        store.download()
        assertEquals(PackStatus.INTERRUPTED, store.state.status)
        assertEquals(0L, store.state.downloadedBytes)
        assertFalse(store.mapFile.exists())
        corrupt = false
        store.download()
        assertEquals(PackStatus.READY, store.state.status)
        val badIndex = store.poiFile.readBytes().apply { this[0] = 0 }
        store.poiFile.writeBytes(badIndex)
        val reopened = open()
        assertEquals(PackStatus.INTERRUPTED, reopened.state.status)
        assertFalse(reopened.poiFile.exists())
        reopened.download()
        assertEquals(PackStatus.READY, reopened.state.status)
    }

    @Test
    fun pauseDuringTransferDiscardsPartialAndRetryInstallsBothFiles() {
        val directory = temporary.newFolder()
        val requested = mutableListOf<String>()
        val store = MapPackStore(directory, immediate, immediate) { url ->
            val file = File(fixture, url.path.substringAfterLast('/'))
            requested += file.name
            response(url, file.readBytes())
        }
        val unsubscribe = store.observe {
            if (it.status == PackStatus.DOWNLOADING && it.downloadedBytes > 0) store.cancel()
        }
        store.download()
        assertEquals(PackStatus.INTERRUPTED, store.state.status)
        assertEquals(0L, store.state.downloadedBytes)
        assertFalse(store.mapFile.exists())
        assertTrue(directory.walk().none { it.name.endsWith(".part") })
        unsubscribe()
        store.download()
        assertEquals(PackStatus.READY, store.state.status)
        assertEquals(listOf(map.name, map.name, poi.name), requested)
    }

    @Test
    fun offlineAttemptEnablesRetryAndDuplicateRequestsShareOneTransfer() {
        val directory = temporary.newFolder()
        val tasks = ArrayDeque<Runnable>()
        var online = false
        val store = MapPackStore(directory, Executor { tasks.addLast(it) }, immediate) { url ->
            if (!online) throw IOException("Network unavailable")
            response(url, File(fixture, url.path.substringAfterLast('/')).readBytes())
        }
        tasks.removeFirst().run()
        store.download()
        store.download()
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()
        assertEquals(PackStatus.INTERRUPTED, store.state.status)
        online = true
        store.download()
        tasks.removeFirst().run()
        assertEquals(PackStatus.READY, store.state.status)
    }

    @Test
    fun removingReadyCityUpdatesObserversAndQueuesDeletionBeforeRedownload() {
        val directory = temporary.newFolder()
        val tasks = ArrayDeque<Runnable>()
        val requested = mutableListOf<String>()
        val store = MapPackStore(directory, Executor { tasks.addLast(it) }, immediate) { url ->
            val file = File(fixture, url.path.substringAfterLast('/'))
            requested += file.name
            response(url, file.readBytes())
        }
        tasks.removeFirst().run()
        store.download()
        store.remove()
        assertEquals(PackStatus.DOWNLOADING, store.state.status)
        tasks.removeFirst().run()
        assertEquals(PackStatus.READY, store.state.status)
        val observed = mutableListOf<PackState>()
        store.observe { observed += it }
        store.remove()
        assertEquals(PackStatus.NOT_INSTALLED, observed.last().status)
        assertEquals(0L, observed.last().downloadedBytes)
        assertTrue(store.mapFile.exists())
        store.download()
        tasks.removeFirst().run()
        assertFalse(store.mapFile.exists())
        assertFalse(store.poiFile.exists())
        tasks.removeFirst().run()
        assertEquals(PackStatus.READY, store.state.status)
        assertEquals(listOf(map.name, poi.name, map.name, poi.name), requested)
    }

    @Test
    fun removingAnInterruptedCityClearsItsVerifiedStagingFilesAcrossRestart() {
        val directory = temporary.newFolder()
        val store = MapPackStore(directory, immediate, immediate) { url ->
            if (url.path.endsWith(poi.name)) throw IOException("Interrupted")
            response(url, map.readBytes())
        }
        store.download()
        assertEquals(PackStatus.INTERRUPTED, store.state.status)
        assertEquals(map.length(), store.state.downloadedBytes)
        store.remove()
        assertTrue(directory.listFiles().orEmpty().isEmpty())
        val reopened = MapPackStore(directory, immediate, immediate)
        assertEquals(PackStatus.NOT_INSTALLED, reopened.state.status)
    }

    @Test
    fun removingAPausedCityWhileStartupIsQueuedDiscardsStaleReadySnapshot() {
        val directory = temporary.newFolder()
        val ready = File(directory, "ready").apply { mkdirs() }
        map.copyTo(File(ready, map.name))
        poi.copyTo(File(ready, poi.name))
        val tasks = ArrayDeque<Runnable>()
        val store = MapPackStore(directory, Executor { tasks.addLast(it) }, immediate) { error("Unexpected request") }
        store.download()
        store.cancel()
        store.remove()
        while (tasks.isNotEmpty()) tasks.removeFirst().run()
        assertEquals(PackStatus.NOT_INSTALLED, store.state.status)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    private fun response(url: URL, data: ByteArray) = object : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getInputStream() = ByteArrayInputStream(data)
    }
}
