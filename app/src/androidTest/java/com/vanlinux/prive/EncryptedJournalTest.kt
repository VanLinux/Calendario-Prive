package com.vanlinux.prive

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vanlinux.prive.backup.BackupCodec
import com.vanlinux.prive.data.*
import com.vanlinux.prive.security.PhotoCrypt
import com.vanlinux.prive.security.PhotoInput
import com.vanlinux.prive.security.Photos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

@RunWith(AndroidJUnit4::class)
class EncryptedJournalTest {
    @Test
    fun durableEncryptedPhotosGroupDeletionAndRollback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<PriveApp>()
        val directory = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "synthetic-").toFile()
        val sourcePath = File(directory, "synthetic-source.db")
        val destPath = File(directory, "synthetic-dest.db")
        val dbKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val imgKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val destDbKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val destImgKey = ByteArray(32).also(SecureRandom()::nextBytes)
        val a = Person(alias = "Participante Sintético Alfa")
        val b = Person(alias = "Participante Sintético Beta")
        val category = ActivityType(name = "Actividad de integración")
        val entry = Encounter(date = "2024-03-10")
        val single = Encounter(date = "2024-02-29")
        val buffer = ByteArrayOutputStream()
        Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(android.graphics.Color.MAGENTA)
            it.compress(Bitmap.CompressFormat.JPEG, 90, buffer)
            it.recycle()
        }
        val input = PhotoInput(buffer.toByteArray(), 64, 48)
        try {
            var expected = Journal()
            withDb(context, dbKey, sourcePath) { db ->
                val repo = JournalRepository(db, PhotoCrypt(imgKey))
                repo.savePerson(a, input)
                repo.savePerson(b)
                repo.saveActivity(category)
                repo.saveEntry(Entry(entry, setOf(a.id, b.id), setOf(category.id)))
                repo.saveEntry(Entry(single, setOf(a.id), setOf(category.id)))
                expected = repo.snapshot()
            }
            val prefix = sourcePath.inputStream().use { inputStream -> ByteArray(16).also { inputStream.read(it) } }
            assertFalse(prefix.decodeToString().startsWith("SQLite format 3"))
            val export = File(directory, "synthetic.prive")
            val codec = BackupCodec(Photos::verify)
            val password = "frase exclusiva de pruebas".toCharArray()
            withDb(context, dbKey, sourcePath) { db ->
                val repo = JournalRepository(db, PhotoCrypt(imgKey))
                assertEquals(expected, repo.snapshot())
                assertArrayEquals(input.bytes, repo.photo(expected.photos.single().id))
                repo.exportSnapshot { journal, reader -> codec.write(export, password, journal, reader) }
            }
            codec.inspect(export, password).use { provided ->
                withDb(context, destDbKey, destPath) { db ->
                    val repo = JournalRepository(db, PhotoCrypt(destImgKey))
                    val existing = Person(alias = "Otro registro sintético")
                    repo.savePerson(existing)
                    val error = runCatching {
                        repo.replace(provided.journal) { throw java.io.IOException("Interrupción sintética") }
                    }.exceptionOrNull()
                    assertNotNull(error)
                    assertEquals(existing, repo.snapshot().people.single())
                    repo.replace(provided.journal) { provided.photo(it) }
                    assertEquals(expected, repo.snapshot())
                    assertArrayEquals(input.bytes, repo.photo(expected.photos.single().id))
                    repo.erasePerson(a.id, eraseExclusive = false)
                    val restored = repo.snapshot()
                    assertTrue(restored.entryById.getValue(single.id).encounter.anonymous)
                    assertEquals(setOf(b.id), restored.entryById.getValue(entry.id).people)
                    assertTrue(restored.photos.isEmpty())
                }
            }
        } finally {
            directory.deleteRecursively()
            dbKey.fill(0)
            imgKey.fill(0)
            destDbKey.fill(0)
            destImgKey.fill(0)
        }
    }
    private suspend fun withDb(context: PriveApp, key: ByteArray, path: File, block: suspend (JournalDatabase) -> Unit) {
        val database = JournalDatabase.open(context, key, path)
        try {
            block(database)
        } finally {
            database.close()
        }
    }
}
