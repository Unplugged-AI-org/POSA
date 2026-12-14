package ai.unplugged.posa

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** All transfers, extraction and removal run in order on one worker. */
class StatePackStore internal constructor(
    private val directory: File,
    val packs: List<StatePack>,
    private val worker: Executor,
    private val main: Executor,
    private val connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val catalog = packs.associateBy { it.code }
    private val states = packs.associate { it.code to PackState(PackStatus.NOT_INSTALLED, 0, it.bytes) }.toMutableMap()
    private data class Installed(val files: List<File>, val bytes: Long)
    private val installed = mutableMapOf<String, Installed>()
    private val transfers = mutableMapOf<String, Transfer>()
    private val observers = mutableSetOf<() -> Unit>()

    init {
        for (pack in packs) {
            val folder = pack.folder()
            if (!folder.exists()) continue
            val files = pack.readInstalled(pack.ready())
            if (files != null) {
                markInstalled(pack, files)
                // The app may have stopped between the atomic move and deleting the archive.
                worker.execute { pack.partial().delete() }
            } else {
                states[pack.code] = PackState(PackStatus.INTERRUPTED, pack.partial().length(), pack.bytes,
                    "Retry to finish downloading the area.")
                worker.execute { pack.staging().deleteRecursively() }
            }
        }
    }

    private fun StatePack.folder() = File(directory, "$code-$version")
    private fun StatePack.ready() = File(folder(), "ready")
    private fun StatePack.partial() = File(folder(), "download.zip.part")
    private fun StatePack.staging() = File(folder(), "extracting")

    fun pack(code: String?): StatePack? = catalog[code]

    @Synchronized
    fun installedPacks(): List<StatePack> = packs.filter { it.code in installed }

    @Synchronized
    fun state(code: String): PackState = states.getValue(code)

    @Synchronized
    fun installedBytes(code: String): Long = installed[code]?.bytes ?: 0L

    @Synchronized
    fun mapFiles(code: String): List<File> = installed[code]?.files.orEmpty().filter { it.extension == "map" }

    @Synchronized
    fun poiFile(code: String): File = installed.getValue(code).files.single { it.extension == "poi" }

    @Synchronized
    fun observe(listener: () -> Unit): () -> Unit {
        observers.add(listener)
        main.execute { if (synchronized(this) { listener in observers }) listener() }
        return { synchronized(this) { observers.remove(listener) } }
    }

    @Synchronized
    fun download(code: String) {
        val pack = catalog.getValue(code)
        if (code in transfers || code in installed) return
        val request = Transfer()
        transfers[code] = request
        publish(code, PackState(PackStatus.DOWNLOADING, state(code).downloadedBytes, pack.bytes, "Queued for download."))
        worker.execute { install(pack, request) }
    }

    @Synchronized
    fun cancel(code: String) {
        val request = transfers.remove(code) ?: return
        request.cancelled = true
        request.connection?.let { connection ->
            // disconnect() can wait for a blocking read on some network stacks.
            Thread({ connection.disconnect() }, "POSA-state-disconnect").start()
        }
        publish(code, state(code).copy(status = PackStatus.INTERRUPTED, message = "Download paused. Retry to continue."))
    }

    @Synchronized
    fun remove(code: String) {
        if (code in transfers) return
        val pack = catalog.getValue(code)
        installed.remove(code)
        publish(code, PackState(PackStatus.NOT_INSTALLED, 0, pack.bytes))
        worker.execute {
            if (!pack.folder().deleteRecursively()) synchronized(this) {
                if (code !in transfers) {
                    publish(code, PackState(PackStatus.INTERRUPTED, 0, pack.bytes, "Could not remove all files. Try again."))
                }
            }
        }
    }

    private fun install(pack: StatePack, request: Transfer) {
        val partial = pack.partial()
        val staging = pack.staging()
        try {
            request.checkActive()
            staging.deleteRecursively()
            Files.createDirectories(staging.toPath())
            if (partial.length() > pack.bytes) Files.delete(partial.toPath())
            ensureStorage(staging, pack.bytes * 2 - partial.length())
            downloadArchive(pack, partial, request)
            request.checkActive()
            val artifacts = pack.extract(partial, staging, request::checkActive)
            // Never replace a verified installation. Any remnants here failed the startup checks.
            if (pack.ready().exists() && !pack.ready().deleteRecursively()) throw IOException()
            synchronized(this) {
                request.checkActive()
                Files.move(staging.toPath(), pack.ready().toPath(), StandardCopyOption.ATOMIC_MOVE)
                transfers.remove(pack.code)
                markInstalled(pack, artifacts)
            }
            partial.delete()
        } catch (error: Exception) {
            val message = when (error) {
                is StatePackError -> error.message
                is IOException -> "Download interrupted. Check your connection and retry."
                else -> "Map files failed verification. Retry the download."
            }
            synchronized(this) {
                if (transfers[pack.code] === request) {
                    transfers.remove(pack.code)
                    publish(pack.code, PackState(PackStatus.INTERRUPTED, partial.length(), pack.bytes, message))
                }
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun markInstalled(pack: StatePack, artifacts: List<StateArtifact>) {
        // The catalog measures the ZIP. The verified manifest measures every installed map and index.
        installed[pack.code] = Installed(artifacts.map { File(pack.ready(), it.name) }, artifacts.sumOf { it.bytes })
        publish(pack.code, PackState(PackStatus.READY, pack.bytes, pack.bytes))
    }

    private fun downloadArchive(pack: StatePack, partial: File, request: Transfer) {
        val offset = partial.length()
        progress(pack, request, offset)
        if (offset == pack.bytes) return
        val connection = connect(URL(pack.downloadUrl))
        request.connection = connection
        try {
            request.checkActive()
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            val append = when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> false // The server may ignore Range. Restart safely.
                HttpURLConnection.HTTP_PARTIAL -> {
                    val expected = "bytes $offset-${pack.bytes - 1}/${pack.bytes}"
                    if (connection.getHeaderField("Content-Range") != expected) {
                        partial.delete()
                        throw StatePackError("Could not resume the download. Retry to start over.")
                    }
                    true
                }
                else -> {
                    if (status == 416) partial.delete()
                    throw StatePackError("Server returned HTTP $status. Retry the download.")
                }
            }
            var size = if (append) offset else 0L
            var reported = size
            connection.inputStream.use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        request.checkActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        if (size + count > pack.bytes) {
                            partial.delete()
                            throw StatePackError("Download exceeded the expected file size. Retry the download.")
                        }
                        output.write(buffer, 0, count)
                        size += count
                        if (size - reported >= 512 * 1024 || size == pack.bytes) {
                            progress(pack, request, size)
                            reported = size
                        }
                    }
                    output.fd.sync()
                }
            }
            if (size != pack.bytes) throw IOException("Incomplete archive")
        } finally {
            request.connection = null
            connection.disconnect()
        }
    }

    @Synchronized
    private fun progress(pack: StatePack, request: Transfer, bytes: Long) {
        request.checkActive()
        publish(pack.code, PackState(PackStatus.DOWNLOADING, bytes, pack.bytes))
    }

    private fun publish(code: String, updated: PackState) {
        states[code] = updated
        if (observers.isEmpty()) return
        main.execute {
            val listeners = synchronized(this) { if (states[code] === updated) observers.toList() else emptyList() }
            listeners.forEach { it() }
        }
    }

    private class Transfer {
        @Volatile var cancelled = false
        @Volatile var connection: HttpURLConnection? = null

        fun checkActive() {
            if (cancelled) throw IOException("Paused")
        }
    }

    companion object {
        private var instance: StatePackStore? = null

        @Synchronized
        fun get(context: Context): StatePackStore {
            val app = context.applicationContext
            return instance ?: StatePackStore(
                File(app.filesDir, "map-packs/states"),
                StatePack.readCatalog(app.assets.open(StatePack.CATALOG)),
                Executors.newSingleThreadExecutor(),
                app.mainExecutor,
            ).also { instance = it }
        }
    }
}
