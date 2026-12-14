package ai.unplugged.posa

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.json.JSONObject

data class StatePack(
    val code: String,
    val name: String,
    val version: String,
    val bytes: Long,
    val sha256: String,
    val downloadUrl: String,
) {
    companion object {
        const val CATALOG = "maps/states.json"

        fun readCatalog(input: InputStream): List<StatePack> {
            val root = JSONObject(input.bufferedReader().use { it.readText() })
            require(root.getInt("schemaVersion") == 1 && root.getString("region") == "US")
            val states = root.getJSONArray("states")
            val packs = List(states.length()) { index ->
                val row = states.getJSONObject(index)
                val pack = StatePack(
                    row.getString("stateCode"), row.getString("stateName"),
                    row.getString("version"), row.getLong("byteSize"),
                    row.getString("sha256"), row.getString("downloadUrl"),
                )
                require(pack.code.matches(Regex("[A-Z]{2}")) && pack.name.isNotBlank())
                require(pack.version.matches(Regex("[0-9.\\-]{1,32}")))
                require(pack.bytes in 1..MAX_PACK_BYTES && pack.sha256.matches(SHA256))
                val file = row.getString("fileName")
                require(file.matches(Regex("[a-z0-9.\\-]+\\.zip")))
                require(pack.downloadUrl == "https://github.com/Unplugged-AI/posa-data/releases/download/" +
                    "v${pack.version.replace('-', '.')}/$file")
                pack
            }
            require(packs.distinctBy { it.code }.size == packs.size && packs.size == root.getInt("stateCount"))
            return packs.sortedBy { it.name }
        }
    }
}

private const val MAX_PACK_BYTES = 4L * 1024 * 1024 * 1024
private const val MANIFEST = "manifest.json"
private const val MANIFEST_LIMIT = 256L * 1024
private val SHA256 = Regex("[a-f0-9]{64}")

internal data class StateArtifact(val name: String, val bytes: Long, val sha256: String)

// The signed catalog pins the whole ZIP. Its manifest identifies every file inside,
// including regions with multiple map tilesets and one shared place index.
private fun StatePack.parseManifest(json: String): List<StateArtifact> {
    val root = JSONObject(json)
    require(root.getInt("schemaVersion") == 1 && root.getString("stateCode") == code)
    require(root.getString("packVersion") == version)
    val entries = root.getJSONArray("artifacts")
    val artifacts = List(entries.length()) { index ->
        val row = entries.getJSONObject(index)
        val kind = row.getString("kind")
        val file = StateArtifact(row.getString("fileName"), row.getLong("byteSize"), row.getString("sha256"))
        require(kind == "map" || kind == "poi")
        require(file.name.matches(Regex("[A-Za-z0-9_-]{1,100}\\.(map|poi)")) && file.name.endsWith(".$kind"))
        require(file.bytes in 1..MAX_PACK_BYTES && file.sha256.matches(SHA256))
        file
    }
    require(artifacts.any { it.name.endsWith(".map") } && artifacts.count { it.name.endsWith(".poi") } == 1)
    require(artifacts.distinctBy { it.name }.size == artifacts.size)
    require(artifacts.sumOf { it.bytes } == root.getLong("totalBytes") && root.getLong("totalBytes") <= MAX_PACK_BYTES)
    return artifacts
}

internal fun StatePack.readInstalled(directory: File): List<StateArtifact>? {
    // This directory is app-private and only published after all digests pass.
    // Avoid rehashing gigabytes on the UI thread when reopening an offline map.
    return try {
        val manifest = File(directory, MANIFEST)
        if (manifest.length() !in 1..MANIFEST_LIMIT) return null
        parseManifest(manifest.readText()).takeIf { files ->
            files.all { File(directory, it.name).let { file -> file.isFile && file.length() == it.bytes } }
        }
    } catch (_: Exception) {
        null
    }
}

internal fun StatePack.extract(
    archive: File,
    staging: File,
    checkActive: () -> Unit,
): List<StateArtifact> {
    if (archive.length() != bytes || archive.inputStream().use { it.digest(checkActive) } != sha256) {
        archive.delete()
        throw StatePackError("Map download failed verification. Retry the download.")
    }
    return ZipFile(archive).use { zip ->
        val entry = requireNotNull(zip.getEntry(MANIFEST))
        require(entry.size in 1..MANIFEST_LIMIT)
        val manifest = zip.getInputStream(entry).bufferedReader().use { it.readText() }
        val artifacts = parseManifest(manifest)
        val counts = zip.entries().asSequence().groupingBy { it.name }.eachCount()
        require(counts[MANIFEST] == 1 && counts.size == artifacts.size + 1)
        ensureStorage(staging, artifacts.sumOf { it.bytes })
        for (file in artifacts) {
            checkActive()
            require(counts[file.name] == 1)
            val item = requireNotNull(zip.getEntry(file.name))
            require(!item.isDirectory && item.size == file.bytes)
            val output = File(staging, file.name)
            val hash = zip.getInputStream(item).use { source ->
                output.outputStream().use { destination ->
                    var written = 0L
                    source.digest(checkActive) { data, count ->
                        written += count
                        require(written <= file.bytes)
                        destination.write(data, 0, count)
                    }.also { destination.fd.sync() }
                }
            }
            require(hash == file.sha256 && output.length() == file.bytes)
        }
        File(staging, MANIFEST).writeText(manifest)
        artifacts
    }
}

private fun InputStream.digest(checkActive: () -> Unit, write: ((ByteArray, Int) -> Unit)? = null): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    while (true) {
        checkActive()
        val count = read(buffer)
        if (count < 0) break
        write?.invoke(buffer, count)
        digest.update(buffer, 0, count)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal class StatePackError(message: String) : IOException(message)

internal fun ensureStorage(directory: File, bytes: Long) {
    val missing = bytes + 32L * 1024 * 1024 - directory.usableSpace
    if (missing > 0) throw StatePackError("Free at least ${(missing + 999_999) / 1_000_000} MB and retry.")
}
