package ai.unplugged.posa

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StatePackStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val immediate = Executor { it.run() }

    @Test
    fun offlineCatalogListsEveryStateAndDistrictOnce() {
        val input = requireNotNull(javaClass.classLoader?.getResourceAsStream(StatePack.CATALOG))
        val packs = StatePack.readCatalog(input)
        val expected = "AL AK AZ AR CA CO CT DE DC FL GA HI ID IL IN IA KS KY LA ME MD MA MI MN MS " +
            "MO MT NE NV NH NJ NM NY NC ND OH OK OR PA RI SC SD TN TX UT VT VA WA WV WI WY"
        assertEquals(expected.split(" "), packs.map { it.code })
        assertEquals(51, packs.map { it.downloadUrl }.distinct().size)
        assertEquals(51, packs.map { it.sha256 }.distinct().size)
        assertEquals(21_476_610L, packs.single { it.code == "DE" }.bytes)
    }

    @Test
    fun interruptedDownloadResumesAfterRestartAndInstallsBothMapPartsAndIndex() {
        val directory = temporary.newFolder()
        val archive = archive("AK")
        val pack = pack("AK", archive)
        val first = StatePackStore(directory, listOf(pack), immediate, immediate) {
            Response(it, archive.copyOf(50))
        }
        first.download("AK")
        assertEquals(PackStatus.INTERRUPTED, first.state("AK").status)
        assertEquals(0L, first.installedBytes("AK"))
        assertTrue(first.mapFiles("AK").isEmpty())

        val retry = StatePackStore(directory, listOf(pack), immediate, immediate) {
            Response(it, archive, 50)
        }
        assertEquals(50L, retry.state("AK").downloadedBytes)
        retry.download("AK")
        assertEquals(PackStatus.READY, retry.state("AK").status)
        // Two four-byte maps and one six-byte place index. Exclude the ZIP and manifest.
        assertEquals(14L, retry.installedBytes("AK"))
        assertTrue(directory.walk().none { it.name.endsWith(".part") || it.name == "extracting" })

        val offline = StatePackStore(directory, listOf(pack), immediate, immediate) { error("Unexpected request") }
        offline.download("AK")
        assertEquals(PackStatus.READY, offline.state("AK").status)
        assertEquals(14L, offline.installedBytes("AK"))
        assertEquals(listOf("west", "east"), offline.mapFiles("AK").map { it.readText() })
        assertEquals("places", offline.poiFile("AK").readText())
        offline.poiFile("AK").delete()
        val damaged = StatePackStore(directory, listOf(pack), immediate, immediate)
        assertEquals(PackStatus.INTERRUPTED, damaged.state("AK").status)
        assertEquals(0L, damaged.installedBytes("AK"))
        assertTrue(damaged.mapFiles("AK").isEmpty())
    }

    @Test
    fun retryStartsOverWhenServerIgnoresRangeAndDeletionIsPerState() {
        val directory = temporary.newFolder()
        val de = archive("DE")
        val vt = archive("VT")
        val packs = listOf(pack("DE", de), pack("VT", vt))
        val responses = ArrayDeque(listOf(de.copyOf(50), de, vt))
        val store = StatePackStore(directory, packs, immediate, immediate) { Response(it, responses.removeFirst()) }
        store.download("DE")
        assertEquals(PackStatus.INTERRUPTED, store.state("DE").status)
        store.download("DE")
        store.download("VT")
        assertEquals(PackStatus.READY, store.state("DE").status)
        assertEquals(PackStatus.READY, store.state("VT").status)
        store.remove("DE")
        assertEquals(0L, store.installedBytes("DE"))
        assertEquals(14L, store.installedBytes("VT"))
        val reopened = StatePackStore(directory, packs, immediate, immediate)
        assertEquals(PackStatus.NOT_INSTALLED, reopened.state("DE").status)
        assertEquals(PackStatus.READY, reopened.state("VT").status)
        assertTrue(reopened.poiFile("VT").isFile)
    }

    @Test
    fun cancelWhileVerifyingKeepsTheArchiveForOfflineRetry() {
        val directory = temporary.newFolder()
        val archive = archive("DE")
        val packs = listOf(pack("DE", archive))
        val store = StatePackStore(directory, packs, immediate, immediate) { Response(it, archive) }
        val unsubscribe = store.observe {
            val state = store.state("DE")
            if (state.status == PackStatus.DOWNLOADING && state.downloadedBytes == state.totalBytes) {
                store.cancel("DE")
            }
        }
        store.download("DE")
        unsubscribe()
        assertEquals(PackStatus.INTERRUPTED, store.state("DE").status)
        assertTrue(store.mapFiles("DE").isEmpty())
        val offline = StatePackStore(directory, packs, immediate, immediate) { error("Unexpected request") }
        offline.download("DE")
        assertEquals(PackStatus.READY, offline.state("DE").status)
    }

    @Test
    fun corruptArchiveIsDiscardedBeforeRetry() {
        val directory = temporary.newFolder()
        val archive = archive("DE")
        var corrupt = true
        val store = StatePackStore(directory, listOf(pack("DE", archive)), immediate, immediate) {
            Response(it, if (corrupt) archive.copyOf().also { bytes -> bytes[0] = 0 } else archive)
        }
        store.download("DE")
        assertEquals(PackStatus.INTERRUPTED, store.state("DE").status)
        assertEquals(0L, store.state("DE").downloadedBytes)
        assertTrue(store.mapFiles("DE").isEmpty())
        corrupt = false
        store.download("DE")
        assertEquals(PackStatus.READY, store.state("DE").status)
    }

    @Test
    fun rejectsWrongStateBadIndexHashAndUnsafePathWithoutPublishingFiles() {
        for (archive in listOf(archive("AK"), archive("DE", corruptIndex = true), archive("DE", "../escaped.map"))) {
            val directory = temporary.newFolder()
            val store = StatePackStore(directory, listOf(pack("DE", archive)), immediate, immediate) {
                Response(it, archive)
            }
            store.download("DE")
            assertEquals(PackStatus.INTERRUPTED, store.state("DE").status)
            assertTrue(store.mapFiles("DE").isEmpty())
            assertFalse(directory.walk().any { it.name.endsWith(".map") || it.name == "ready" })
            store.remove("DE")
            assertEquals(PackStatus.NOT_INSTALLED, store.state("DE").status)
        }
    }

    @Test
    fun duplicateDownloadsShareOneTransferAndQueuedDownloadsCanBeCancelled() {
        val requests = ArrayDeque<Runnable>()
        val archive = archive("DE")
        val packs = listOf(pack("DE", archive), pack("AK", archive("AK")))
        var opened = 0
        val store = StatePackStore(temporary.newFolder(), packs, Executor { requests.addLast(it) }, immediate) {
            opened++
            Response(it, archive)
        }
        store.download("DE")
        store.download("DE")
        store.download("AK")
        store.cancel("AK")
        assertEquals(2, requests.size)
        while (requests.isNotEmpty()) requests.removeFirst().run()
        assertEquals(1, opened)
        assertEquals(PackStatus.READY, store.state("DE").status)
        assertEquals(PackStatus.INTERRUPTED, store.state("AK").status)
    }

    private fun pack(code: String, archive: ByteArray) =
        StatePack(code, code, "1", archive.size.toLong(), sha256(archive), "https://example.org/$code.zip")

    private fun archive(code: String, mapName: String = "west.map", corruptIndex: Boolean = false): ByteArray {
        val files = linkedMapOf(mapName to "west", "east.map" to "east", "places.poi" to "places")
        val artifacts = JSONArray()
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            files.forEach { (name, content) ->
                val bytes = content.toByteArray()
                val hash = if (corruptIndex && name.endsWith(".poi")) "0".repeat(64) else sha256(bytes)
                artifacts.put(JSONObject().put("kind", File(name).extension).put("fileName", name)
                    .put("byteSize", bytes.size).put("sha256", hash))
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            val manifest = JSONObject().put("schemaVersion", 1).put("stateCode", code)
                .put("packVersion", "1").put("totalBytes", files.values.sumOf { it.length }).put("artifacts", artifacts)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString().toByteArray())
        }
        return output.toByteArray()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class Response(url: URL, val data: ByteArray, val offset: Int = 0) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int {
            if (offset == 0) return 200
            assertEquals("bytes=$offset-", getRequestProperty("Range"))
            return 206
        }
        override fun getHeaderField(name: String): String? =
            if (name == "Content-Range") "bytes $offset-${data.lastIndex}/${data.size}" else null
        override fun getInputStream() = data.inputStream(offset, data.size - offset)
    }
}
