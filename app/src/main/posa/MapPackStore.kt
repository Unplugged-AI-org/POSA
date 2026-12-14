package ai.unplugged.posa

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.concurrent.Executors

enum class PackStatus { NOT_INSTALLED, DOWNLOADING, INTERRUPTED, READY }

data class PackState(
    val status: PackStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val message: String? = null,
)

class MapPackStore internal constructor(
    directory: File,
    private val worker: Executor,
    private val main: Executor,
    private val connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val staging = File(directory, "staging")
    private val installed = File(directory, "ready")
    val mapFile = File(installed, artifacts[0].name)
    val poiFile = File(installed, artifacts[1].name)
    private val total = artifacts.sumOf { it.bytes }
    private val observers = mutableSetOf<(PackState) -> Unit>()
    private var active: Transfer? = null

    @Volatile
    var state = PackState(PackStatus.NOT_INSTALLED, 0, total)
        private set

    init {
        val initial = state
        worker.execute {
            val restored = try {
                inspectFiles()
            } catch (error: IOException) {
                PackState(PackStatus.INTERRUPTED, 0, total, "Could not open the saved area. Retry the download.")
            }
            synchronized(this) {
                // A removal queued during startup must supersede the earlier disk snapshot.
                if (state === initial || (state.status == PackStatus.INTERRUPTED && restored.status == PackStatus.READY)) {
                    publish(restored)
                }
            }
        }
    }

    @Synchronized
    fun observe(listener: (PackState) -> Unit): () -> Unit {
        observers.add(listener)
        main.execute { if (synchronized(this) { listener in observers }) listener(state) }
        return { synchronized(this) { observers.remove(listener) } }
    }

    fun download() {
        val request = synchronized(this) {
            if (active != null || state.status == PackStatus.READY) return
            Transfer().also {
                active = it
                publish(PackState(PackStatus.DOWNLOADING, state.downloadedBytes, total))
            }
        }
        worker.execute { install(request) }
    }

    @Synchronized
    fun cancel() {
        val request = active ?: return
        request.cancelled = true
        active = null
        // Network stacks can block in disconnect(). Keep that work off the UI thread.
        request.connection?.let { connection ->
            Thread({ connection.disconnect() }, "POSA-map-disconnect").start()
        }
        publish(PackState(PackStatus.INTERRUPTED, request.verifiedBytes, total, "Download paused."))
    }

    @Synchronized
    fun remove() {
        if (active != null || state.status == PackStatus.NOT_INSTALLED) return
        val removed = PackState(PackStatus.NOT_INSTALLED, 0, total)
        publish(removed)
        // The same single worker finishes any cancelled transfer before removing its files.
        worker.execute {
            val readyRemoved = installed.deleteRecursively()
            val stagingRemoved = staging.deleteRecursively()
            if (!readyRemoved || !stagingRemoved) synchronized(this) {
                if (state === removed) {
                    publish(PackState(PackStatus.INTERRUPTED, 0, total, "Could not remove all files. Try again."))
                }
            }
        }
    }

    private fun install(request: Transfer) {
        try {
            request.checkActive()
            val previous = inspectFiles()
            if (previous.status == PackStatus.READY) {
                synchronized(this) {
                    if (active === request) {
                        active = null
                        publish(previous)
                    }
                }
                return
            }
            // The directory persists the interrupted state even if no file finished.
            Files.createDirectories(staging.toPath())
            request.verifiedBytes = previous.downloadedBytes
            for (artifact in artifacts) {
                request.checkActive()
                val target = File(staging, artifact.name)
                // inspectFiles has already rechecked every completed staged artifact.
                if (target.isFile) continue
                downloadFile(artifact, target, request)
            }
            synchronized(this) {
                request.checkActive()
                // One rename exposes both already-verified files, including after process death.
                Files.move(staging.toPath(), installed.toPath(), StandardCopyOption.ATOMIC_MOVE)
                active = null
                publish(PackState(PackStatus.READY, total, total))
            }
        } catch (failure: IOException) {
            synchronized(this) {
                if (active === request) {
                    active = null
                    val message = failure.message?.takeIf { failure is PackDownloadException }
                        ?: "Download interrupted. Check your connection and retry."
                    publish(PackState(PackStatus.INTERRUPTED, request.verifiedBytes, total, message))
                }
            }
        }
    }

    private fun inspectFiles(): PackState {
        if (installed.exists()) {
            if (artifacts.all { it.valid(File(installed, it.name)) }) return PackState(PackStatus.READY, total, total)
            if (!installed.deleteRecursively()) throw IOException("Could not remove the damaged package.")
            Files.createDirectories(staging.toPath())
        }
        if (!staging.exists()) return PackState(PackStatus.NOT_INSTALLED, 0, total)
        var verified = 0L
        for (artifact in artifacts) {
            val file = File(staging, artifact.name)
            Files.deleteIfExists(File(staging, artifact.name + ".part").toPath())
            if (artifact.valid(file)) verified += artifact.bytes else Files.deleteIfExists(file.toPath())
        }
        return PackState(PackStatus.INTERRUPTED, verified, total, "Retry to finish downloading the area.")
    }

    private fun downloadFile(artifact: Artifact, target: File, request: Transfer) {
        val pending = File(staging, artifact.name + ".part")
        val connection = connect(URL("$BASE_URL/${artifact.name}"))
        request.connection = connection
        try {
            request.checkActive()
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept-Encoding", "identity")
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK) throw PackDownloadException("Server returned HTTP $status. Retry the download.")
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            connection.inputStream.use { input ->
                pending.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        request.checkActive()
                        val n = input.read(buffer)
                        if (n == -1) break
                        size += n
                        if (size > artifact.bytes) throw PackDownloadException("The file exceeds its expected size. Retry the download.")
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        synchronized(this) {
                            if (active === request) publish(PackState(PackStatus.DOWNLOADING, request.verifiedBytes + size, total))
                        }
                    }
                    output.fd.sync()
                }
            }
            request.checkActive()
            if (size != artifact.bytes || digest.hex() != artifact.sha256) {
                throw PackDownloadException("The downloaded file failed verification. Retry the download.")
            }
            synchronized(this) {
                request.checkActive()
                Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                request.verifiedBytes += artifact.bytes
            }
        } finally {
            request.connection = null
            connection.disconnect()
            Files.deleteIfExists(pending.toPath())
        }
    }

    // Call with the store lock held. Drop superseded progress and detached UI listeners.
    private fun publish(next: PackState) {
        state = next
        main.execute {
            val listeners = synchronized(this) { if (state !== next) emptyList() else observers.toList() }
            listeners.forEach { it(next) }
        }
    }

    private class Transfer {
        @Volatile var cancelled = false
        @Volatile var connection: HttpURLConnection? = null
        @Volatile var verifiedBytes = 0L

        fun checkActive() {
            if (cancelled) throw IOException("Paused")
        }
    }

    private class PackDownloadException(message: String) : IOException(message)

    private data class Artifact(val name: String, val bytes: Long, val sha256: String) {
        fun valid(file: File): Boolean {
            if (!file.isFile || file.length() != bytes) return false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.hex() == sha256
        }
    }

    companion object {
        const val TITLE = "Downtown Pittsburgh"
        const val VERSION = "2026-12-06.1"
        const val KNOWN_NAME = "Fort Pitt Museum"
        private const val BASE_URL = "https://github.com/Unplugged-AI-org/POSA/releases/download/map-pittsburgh-$VERSION"
        // Matches tools/map-packs/pittsburgh/manifest.json. Both digests pin the installable pair.
        private val artifacts = listOf(
            Artifact("pittsburgh.map", 263901, "55dbd43c119b9642d9db2fbdb1b012e115e37dce5e49380279fc6ae894576ebe"),
            Artifact("pittsburgh.poi", 274432, "a69eed8ce88fcddf90bdb3b4dd2aacddac1de6bf392d7acebcfd12784d1a2569"),
        )
        private var instance: MapPackStore? = null

        @Synchronized
        fun get(context: Context): MapPackStore {
            val app = context.applicationContext
            return instance ?: MapPackStore(
                File(app.filesDir, "map-packs/pittsburgh-$VERSION"),
                Executors.newSingleThreadExecutor(),
                app.mainExecutor,
            ).also { instance = it }
        }

        private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
    }
}
