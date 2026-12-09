package com.vanlinux.prive

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.vanlinux.prive.backup.BackupCodec
import com.vanlinux.prive.data.*
import com.vanlinux.prive.security.digest
import kotlinx.coroutines.runBlocking
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

class BackupCodecTest {
    @get:Rule val files = TemporaryFolder()
    private val password = "frase de pruebas íntegra".toCharArray()
    private val codec = BackupCodec { bytes, photo ->
        rule(bytes.size == photo.byteCount && digest(bytes) == photo.sha256, "Foto inválida.")
    }

    @Test
    fun logicalSnapshotAndPhotosSurviveAcrossFilesWithDifferentSalts() = runBlocking {
        val person = Person(alias = "Perfil sintético", archived = true, tracking = true)
        val place = Place(name = "Ubicación de muestra", archived = true)
        val activity = ActivityType(name = "Actividad de muestra")
        val encounter = Encounter(date = "2024-02-29", time = "23:00", zone = "America/Mexico_City",
            placeId = place.id, rating = 4, protection = Protection.UNRECORDED, notes = "Texto de prueba privado")
        val bytes = ByteArray(500_000).also { Random(5).nextBytes(it) }
        val photo = PhotoAsset(personId = person.id, width = 720, height = 480, byteCount = bytes.size,
            sha256 = digest(bytes))
        val journal = Journal(listOf(person), listOf(place), listOf(activity), listOf(encounter),
            listOf(EncounterPerson(encounter.id, person.id)), listOf(EncounterActivity(encounter.id, activity.id)),
            listOf(ProtectionDetail(encounterId = encounter.id, personId = person.id, status = Protection.YES)),
            listOf(MenstrualSettings(person.id, typicalCycle = 30)),
            listOf(Period(personId = person.id, start = "2024-01-02")), listOf(photo), Options(appearance = Appearance.AMOLED))
        val first = files.newFile()
        val second = files.newFile()
        codec.write(first, password, journal) { bytes.copyOf() }
        codec.write(second, password, journal) { bytes.copyOf() }
        val raw = first.readBytes()
        assertFalse(raw.copyOfRange(20, 36).contentEquals(second.readBytes().copyOfRange(20, 36)))
        assertFalse(raw.decodeToString().contains(person.alias))
        assertFalse(raw.decodeToString().contains(encounter.notes))
        codec.inspect(first, password).use {
            assertEquals(journal, it.journal)
            assertArrayEquals(bytes, it.photo(photo))
            assertEquals(1, it.manifest.counts["photos"])
        }
        assertFalse(first.exists())
    }

    @Test
    fun wrongPasswordCorruptionTruncationAndKdfBoundsAreRejected() = runBlocking {
        val valid = files.newFile()
        codec.write(valid, password, Journal()) { error("Sin fotos") }
        suspend fun rejected(file: File, pass: CharArray = password) {
            val failure = runCatching { codec.inspect(file, pass).close() }.exceptionOrNull()
            assertTrue("Se debe rechazar el archivo inválido", failure is RuleViolation)
        }
        rejected(valid, "contraseña de prueba distinta".toCharArray())
        val original = valid.readBytes()
        val damaged = files.newFile().apply { writeBytes(original.copyOf().also { it[it.lastIndex] = 0x55.toByte() xor it.last() }) }
        val short = files.newFile().apply { writeBytes(original.copyOf(original.size - 28)) }
        val header = files.newFile().apply { writeBytes(original.copyOf().also { it[13] = 73 }) }
        val future = files.newFile().apply { writeBytes(original.copyOf().also { it[8] = 2 }) }
        val salted = files.newFile().apply { writeBytes(original.copyOf().also { it[31] = (it[31].toInt() xor 1).toByte() }) }
        listOf(damaged, short, header, future, salted).forEach { rejected(it) }
        codec.inspect(valid, password).use { assertEquals(0, it.journal.encounters.size) }
    }

    @Test
    fun authenticatedArchivesWithUnsafeOrDuplicatedNamesAreRejected() = runBlocking {
        val valid = files.newFile()
        codec.write(valid, password, Journal()) { error("Sin fotos") }
        val raw = valid.readBytes()
        val header = raw.copyOfRange(0, 36)
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withMemoryAsKB(65_536).withIterations(3).withParallelism(1)
            .withSalt(header.copyOfRange(20, 36)).build()
        val key = ByteArray(32)
        Argon2BytesGenerator().apply { init(params) }.generateBytes(password, key)
        val stream = AesGcmHkdfStreaming(key, "HmacSha256", 32, 256 * 1024, 36)
        val clear = stream.newDecryptingStream(raw.inputStream().apply { skip(36) }, header).use { it.readBytes() }
        for (replacement in listOf("../x/persons.json", "data/periods.json")) {
            val archive = clear.copyOf()
            val entry = "data/persons.json".encodeToByteArray()
            val bytes = replacement.encodeToByteArray()
            assertEquals(entry.size, bytes.size)
            for (start in 0..archive.size - entry.size) {
                if (entry.indices.all { archive[start + it] == entry[it] }) bytes.copyInto(archive, start)
            }
            val damaged = files.newFile()
            damaged.outputStream().use { output ->
                output.write(header)
                stream.newEncryptingStream(output, header).use { it.write(archive) }
            }
            assertTrue(runCatching { codec.inspect(damaged, password).close() }.exceptionOrNull() is RuleViolation)
        }
        key.fill(0)
    }


    @Test
    fun representativeMultiYearBackupWithThousandsOfEncounters() = runBlocking {
        val profiles = List(180) { Person(alias = "Perfil sintético ${it + 1}") }
        val start = java.time.LocalDate.of(2020, 1, 1)
        val encounters = List(7_200) { index ->
            Encounter(date = start.plusDays((index % 1_800).toLong()).toString(),
                protection = Protection.entries[index % Protection.entries.size],
                rating = (index % 6).takeIf { it > 0 })
        }
        val activity = ActivityType(name = "Actividad sintética")
        val images = linkedMapOf<String, ByteArray>()
        val metadata = profiles.mapIndexed { index, person ->
            val bytes = ByteArray(8_192).also { Random(index.toLong()).nextBytes(it) }
            PhotoAsset(personId = person.id, width = 80, height = 80, byteCount = bytes.size,
                sha256 = digest(bytes)).also { images[it.id] = bytes }
        }
        val records = Journal(people = profiles, activities = listOf(activity), encounters = encounters,
            participants = encounters.mapIndexed { index, e -> EncounterPerson(e.id, profiles[index % profiles.size].id) },
            assignments = encounters.map { EncounterActivity(it.id, activity.id) }, photos = metadata)
        val file = files.newFile()
        codec.write(file, password, records) { images.getValue(it).copyOf() }
        codec.inspect(file, password).use { prepared ->
            assertEquals(records, prepared.journal)
            assertArrayEquals(images.getValue(metadata.last().id), prepared.photo(metadata.last()))
        }
    }

    private infix fun Byte.xor(other: Byte): Byte = (toInt() xor other.toInt()).toByte()
}
