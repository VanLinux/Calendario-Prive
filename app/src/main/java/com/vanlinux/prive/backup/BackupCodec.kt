@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.vanlinux.prive.backup

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.vanlinux.prive.data.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.io.DataInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val MAX_CONTAINER = 800L * 1024 * 1024
private const val MAX_UNCOMPRESSED = 768L * 1024 * 1024
private const val MAX_JSON = 16L * 1024 * 1024
private const val MAX_ALL_JSON = 48L * 1024 * 1024
private const val MAX_MANIFEST = 1024L * 1024
private const val MEMORY_KIB = 65_536
private const val ITERATIONS = 3
private const val SEGMENT = 256 * 1024
internal const val HEADER_LENGTH = 36
private val magic = "PRIVEBK\u0000".encodeToByteArray()
private const val MANIFEST = "manifest.json"
private val json = Json { encodeDefaults = true; explicitNulls = true }

private const val PEOPLE = "data/persons.json"
private const val PLACES = "data/places.json"
private const val ACTIVITIES = "data/activities.json"
private const val ENCOUNTERS = "data/encounters.json"
private const val PARTICIPANTS = "data/encounter_persons.json"
private const val ASSIGNMENTS = "data/encounter_activities.json"
private const val DETAILS = "data/protection_details.json"
private const val SETTINGS = "data/menstrual_settings.json"
private const val PERIODS = "data/menstrual_periods.json"
private const val PHOTOS = "data/photo_assets.json"
private const val PREFERENCES = "data/preferences.json"
private val dataPaths = setOf(PEOPLE, PLACES, ACTIVITIES, ENCOUNTERS, PARTICIPANTS,
    ASSIGNMENTS, DETAILS, SETTINGS, PERIODS, PHOTOS, PREFERENCES)
private val photoPath = Regex("photos/[0-9a-f-]{36}\\.jpg")
private fun path(asset: PhotoAsset) = "photos/${asset.id}.jpg"
private fun safePath(name: String) = name == MANIFEST || name in dataPaths || photoPath.matches(name)

@Serializable
data class Digest(val bytes: Long, val sha256: String)

@Serializable
data class Manifest(
    val schema: Int, val app: String, val createdUtc: String,
    val counts: Map<String, Int>, val files: Map<String, Digest>
)

private fun Journal.counts() = linkedMapOf(
    "people" to people.size, "places" to places.size, "activities" to activities.size,
    "encounters" to encounters.size, "participants" to participants.size,
    "assignments" to assignments.size, "details" to details.size, "tracking" to tracking.size,
    "periods" to periods.size, "photos" to photos.size
)

private fun sha256() = MessageDigest.getInstance("SHA-256")
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

private fun header(): ByteArray = ByteBuffer.allocate(HEADER_LENGTH).apply {
    put(magic)
    put(1)
    put(1)
    put(1)
    put(1)
    putInt(MEMORY_KIB)
    putInt(ITERATIONS)
    put(ByteArray(16).also(SecureRandom()::nextBytes))
}.array()

private fun primitive(header: ByteArray, password: CharArray): AesGcmHkdfStreaming {
    val buffer = ByteBuffer.wrap(header)
    val marker = ByteArray(magic.size).also { buffer.get(it) }
    rule(marker.contentEquals(magic), "Selecciona un archivo .prive válido.")
    rule(buffer.get().toInt() == 1, "Esta versión de Privé no es compatible con el formato del respaldo.")
    rule(buffer.get().toInt() == 1 && buffer.get().toInt() == 1 &&
        buffer.get().toInt() == 1 && buffer.int == MEMORY_KIB && buffer.int == ITERATIONS,
        "Los algoritmos o parámetros del respaldo no son compatibles.")
    rule(password.isNotEmpty() && password.size <= 256, "La contraseña admite hasta 256 caracteres.")
    val salt = ByteArray(16).also { buffer.get(it) }
    val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
        .withMemoryAsKB(MEMORY_KIB).withIterations(ITERATIONS).withParallelism(1).build()
    val ikm = ByteArray(32)
    try {
        Argon2BytesGenerator().apply { init(params) }.generateBytes(password, ikm)
        return AesGcmHkdfStreaming(ikm, "HmacSha256", 32, SEGMENT, HEADER_LENGTH)
    } finally {
        ikm.fill(0)
        params.clear()
    }
}

internal class LimitedInput(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    var count = 0L
        private set

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) consumed(1)
        return value
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        val read = super.read(bytes, offset, length)
        if (read > 0) consumed(read)
        return read
    }

    private fun consumed(amount: Int) {
        count += amount
        rule(count <= limit, "El archivo supera el límite de tamaño o declara datos inconsistentes.")
    }
}

private class LimitedOutput(output: OutputStream, private val limit: Long) : FilterOutputStream(output) {
    var count = 0L
        private set

    override fun write(value: Int) {
        added(1)
        out.write(value)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        added(length)
        out.write(bytes, offset, length)
    }

    private fun added(amount: Int) {
        count += amount
        rule(count <= limit, "El respaldo excede el tamaño máximo permitido.")
    }
}

internal suspend fun transfer(input: InputStream, output: OutputStream?): Long {
    val bytes = ByteArray(64 * 1024)
    var total = 0L
    try {
        while (true) {
            currentCoroutineContext().ensureActive()
            val length = input.read(bytes)
            if (length == -1) return total
            output?.write(bytes, 0, length)
            total += length
        }
    } finally {
        bytes.fill(0)
    }
}

private class ArchiveWriter(private val zip: ZipOutputStream) {
    val files = linkedMapOf<String, Digest>()
    private var expanded = 0L
    private var dataBytes = 0L

    fun write(name: String, limit: Long, output: (OutputStream) -> Unit) {
        zip.putNextEntry(ZipEntry(name))
        val hash = sha256()
        val bounded = LimitedOutput(DigestOutputStream(zip, hash), limit)
        output(bounded)
        zip.closeEntry()
        expanded += bounded.count
        if (name in dataPaths) dataBytes += bounded.count
        rule(expanded <= MAX_UNCOMPRESSED && dataBytes <= MAX_ALL_JSON, "Los datos exceden el límite de respaldo.")
        if (name != MANIFEST) files[name] = Digest(bounded.count, hash.digest().hex())
    }

    inline fun <reified T> table(name: String, value: T) =
        write(name, MAX_JSON) { json.encodeToStream(value, it) }
}

class BackupCodec(private val checkPhoto: (ByteArray, PhotoAsset) -> Unit) {
    suspend fun write(
        file: File,
        password: CharArray,
        journal: Journal,
        loadPhoto: suspend (String) -> ByteArray
    ) {
        validateJournal(journal)
        val header = header()
        val stream = primitive(header, password)
        file.outputStream().buffered().use { output ->
            val bounded = LimitedOutput(output, MAX_CONTAINER)
            bounded.write(header)
            ZipOutputStream(stream.newEncryptingStream(bounded, header)).use { zip ->
                val archive = ArchiveWriter(zip)
                archive.table(PEOPLE, journal.people)
                archive.table(PLACES, journal.places)
                archive.table(ACTIVITIES, journal.activities)
                archive.table(ENCOUNTERS, journal.encounters)
                archive.table(PARTICIPANTS, journal.participants)
                archive.table(ASSIGNMENTS, journal.assignments)
                archive.table(DETAILS, journal.details)
                archive.table(SETTINGS, journal.tracking)
                archive.table(PERIODS, journal.periods)
                archive.table(PHOTOS, journal.photos)
                archive.table(PREFERENCES, journal.options)
                for (photo in journal.photos) {
                    currentCoroutineContext().ensureActive()
                    val bytes = loadPhoto(photo.id)
                    try {
                        checkPhoto(bytes, photo)
                        archive.write(path(photo), MAX_PHOTO_BYTES.toLong()) { it.write(bytes) }
                    } finally {
                        bytes.fill(0)
                    }
                }
                val manifest = Manifest(1, "1.0.0", Instant.now().toString(), journal.counts(), archive.files)
                archive.write(MANIFEST, MAX_MANIFEST) { json.encodeToStream(manifest, it) }
                currentCoroutineContext().ensureActive()
            }
        }
    }

    suspend fun inspect(file: File, password: CharArray, deleteOnClose: Boolean = true): PreparedBackup {
        rule(file.length() in (HEADER_LENGTH + 57L)..MAX_CONTAINER, "El respaldo está incompleto o es demasiado grande.")
        val header = ByteArray(HEADER_LENGTH)
        val primitive = file.inputStream().buffered().use { input ->
            DataInputStream(input).readFully(header)
            val candidate = primitive(header, password)
            try {
                candidate.newDecryptingStream(input, header).use { verified ->
                    transfer(LimitedInput(verified, MAX_CONTAINER), null)
                }
            } catch (_: IOException) {
                throw RuleViolation("Contraseña incorrecta o respaldo incompleto o alterado.")
            }
            candidate
        }
        val source = file.inputStream().channel
        try {
            val channel = primitive.newSeekableDecryptingChannel(source, header)
            val entryCount = checkDirectory(channel)
            val zip = ZipFile.builder().setSeekableByteChannel(channel).get()
            try {
                val reader = ArchiveReader(zip, entryCount)
                val manifest: Manifest = reader.manifest()
                rule(manifest.schema == 1, "El esquema del respaldo requiere otra versión de Privé.")
                rule(runCatching { Instant.parse(manifest.createdUtc) }.isSuccess && manifest.app.length in 1..30,
                    "El manifiesto del respaldo no es válido.")
                val journal = Journal(
                    reader.table(PEOPLE, manifest), reader.table(PLACES, manifest),
                    reader.table(ACTIVITIES, manifest), reader.table(ENCOUNTERS, manifest),
                    reader.table(PARTICIPANTS, manifest), reader.table(ASSIGNMENTS, manifest),
                    reader.table(DETAILS, manifest), reader.table(SETTINGS, manifest),
                    reader.table(PERIODS, manifest), reader.table(PHOTOS, manifest),
                    reader.table(PREFERENCES, manifest)
                )
                validateJournal(journal)
                val expected = dataPaths + journal.photos.map(::path)
                rule(reader.names == expected + MANIFEST && manifest.files.keys == expected &&
                    manifest.counts == journal.counts(), "El inventario del respaldo no coincide con sus datos.")
                for (photo in journal.photos) {
                    currentCoroutineContext().ensureActive()
                    val bytes = reader.photo(photo, manifest)
                    try {
                        checkPhoto(bytes, photo)
                    } finally {
                        bytes.fill(0)
                    }
                }
                return PreparedBackup(manifest, journal, zip, file.takeIf { deleteOnClose }) {
                    reader.photo(it, manifest)
                }
            } catch (error: Throwable) {
                zip.close()
                throw error
            }
        } catch (error: Throwable) {
            source.close()
            throw error
        }
    }
}

class PreparedBackup internal constructor(
    val manifest: Manifest,
    val journal: Journal,
    private val zip: ZipFile,
    private val temporary: File?,
    private val loader: (PhotoAsset) -> ByteArray
) : AutoCloseable {
    fun photo(photo: PhotoAsset): ByteArray = loader(photo)

    override fun close() {
        try {
            zip.close()
        } finally {
            temporary?.delete()
        }
    }
}

private class ArchiveReader(private val zip: ZipFile, expectedCount: Int) {
    private val entries = linkedMapOf<String, ZipArchiveEntry>()
    val names: Set<String> get() = entries.keys

    init {
        var total = 0L
        var jsonTotal = 0L
        for (entry in zip.entries) {
            val name = entry.name
            rule(safePath(name) && !entry.isDirectory && !entry.isUnixSymlink &&
                zip.canReadEntryData(entry) && entry.method in setOf(0, 8) &&
                entries.put(name, entry) == null, "El ZIP contiene una entrada inesperada o duplicada.")
            val limit = when {
                name == MANIFEST -> MAX_MANIFEST
                name in dataPaths -> MAX_JSON
                else -> MAX_PHOTO_BYTES.toLong()
            }
            rule(entry.size in 1..limit && entry.compressedSize in 1..MAX_CONTAINER,
                "El ZIP contiene una entrada con un tamaño no admitido.")
            total += entry.size
            if (name in dataPaths) jsonTotal += entry.size
            rule(entries.size <= expectedCount && total <= MAX_UNCOMPRESSED && jsonTotal <= MAX_ALL_JSON,
                "El ZIP excede el límite de archivos o datos.")
        }
        rule(entries.size == expectedCount, "El directorio del ZIP es inconsistente.")
    }

    fun manifest(): Manifest = read(MANIFEST, null) { json.decodeFromStream(it) }

    inline fun <reified T> table(name: String, manifest: Manifest): T =
        read(name, manifest.files[name] ?: missing()) { json.decodeFromStream(it) }

    fun photo(asset: PhotoAsset, manifest: Manifest): ByteArray {
        val name = path(asset)
        val listed = manifest.files[name] ?: missing()
        rule(listed.bytes == asset.byteCount.toLong() && listed.sha256 == asset.sha256,
            "El inventario de fotos es inconsistente.")
        return read(name, listed) { it.readBytes() }
    }

    fun <T> read(name: String, expected: Digest?, parse: (InputStream) -> T): T {
        val entry = entries[name] ?: missing()
        rule(expected == null || expected.bytes == entry.size, "Un archivo del inventario está incompleto.")
        val hash = sha256()
        return zip.getInputStream(entry).use { raw ->
            val checked = LimitedInput(DigestInputStream(raw, hash), entry.size)
            val content = parse(checked)
            rule(checked.read() == -1 && checked.count == entry.size &&
                (expected == null || hash.digest().hex() == expected.sha256), "Un archivo del respaldo está dañado.")
            content
        }
    }

    private fun missing(): Nothing = throw RuleViolation("Falta un archivo obligatorio del respaldo.")
}

private fun checkDirectory(channel: SeekableByteChannel): Int {
    fun readAt(position: Long, count: Int): ByteBuffer {
        val result = ByteBuffer.allocate(count).order(ByteOrder.LITTLE_ENDIAN)
        channel.position(position)
        while (result.hasRemaining()) {
            rule(channel.read(result) > 0, "El directorio del ZIP está incompleto.")
        }
        (result as java.nio.Buffer).flip()
        return result
    }
    val end = channel.size() - 22
    rule(end >= 0, "Falta el directorio del ZIP.")
    val eocd = readAt(end, 22)
    rule(eocd.int == 0x06054b50 && eocd.short.toInt() == 0 && eocd.short.toInt() == 0, "El ZIP no es compatible.")
    val localCount = eocd.short.toInt() and 0xffff
    val count = eocd.short.toInt() and 0xffff
    val bytes = eocd.int.toLong() and 0xffffffffL
    var current = eocd.int.toLong() and 0xffffffffL
    rule(eocd.short.toInt() == 0 && localCount == count &&
        count in (dataPaths.size + 1)..(MAX_PHOTOS + dataPaths.size + 1) &&
        bytes in 1..(2 * 1024 * 1024L) && current + bytes == end, "El directorio del ZIP no cumple los límites.")
    repeat(count) {
        rule(current + 46 <= end, "El directorio del ZIP está incompleto.")
        val record = readAt(current, 46)
        rule(record.int == 0x02014b50, "Una entrada del directorio no es válida.")
        val name = record.getShort(28).toInt() and 0xffff
        val extra = record.getShort(30).toInt() and 0xffff
        val comment = record.getShort(32).toInt() and 0xffff
        rule(name in 1..120 && extra <= 256 && comment == 0, "El directorio contiene metadatos no admitidos.")
        current += 46 + name + extra
    }
    rule(current == end, "El directorio del ZIP contiene entradas adicionales.")
    return count
}
