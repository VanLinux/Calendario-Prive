package com.vanlinux.prive.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.vanlinux.prive.data.JournalRepository
import com.vanlinux.prive.data.rule
import com.vanlinux.prive.security.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest

class BackupService(private val context: Context, private val repository: JournalRepository) {
    private val codec = BackupCodec(Photos::verify)
    private val resolver = context.contentResolver
    private val scratch = File(context.noBackupFilesDir, "backup-staging")

    private fun staging(): File {
        check(scratch.exists() || scratch.mkdirs())
        return File.createTempFile("vault-", ".bin", scratch)
    }

    suspend fun export(uri: Uri, password: CharArray, progress: (String) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            var completed = false
            var file: File? = null
            try {
                file = staging()
                progress("Creando copia cifrada…")
                repository.exportSnapshot { journal, photo -> codec.write(file, password, journal, photo) }
                progress("Verificando antes de escribir…")
                codec.inspect(file, password, deleteOnClose = false).close()
                val hash = file.inputStream().use { encryptedHash(it) }
                progress("Escribiendo el archivo…")
                val stream = resolver.openOutputStream(uri, "w") ?: throw IOException()
                stream.use { output -> file.inputStream().use { transfer(it, output) } }
                progress("Comprobando el archivo guardado…")
                val readback = try {
                    resolver.openInputStream(uri)?.use { encryptedHash(it) }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
                rule(readback == null || readback.contentEquals(hash), "El proveedor devolvió una copia diferente.")
                completed = true
                readback != null
            } finally {
                file?.delete()
                if (!completed) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            }
        }

    suspend fun inspect(uri: Uri, password: CharArray, progress: (String) -> Unit): PreparedBackup {
        var opened: PreparedBackup? = null
        try {
            val result = withContext(Dispatchers.IO) {
                val file = staging()
                try {
                    progress("Leyendo la copia cifrada…")
                    val source = resolver.openInputStream(uri) ?: throw IOException()
                    source.use { input ->
                        file.outputStream().use { transfer(LimitedInput(input, MAX_CONTAINER), it) }
                    }
                    progress("Autenticando y revisando los datos…")
                    codec.inspect(file, password).also { opened = it }
                } catch (error: Throwable) {
                    file.delete()
                    throw error
                }
            }
            opened = null
            return result
        } finally {
            opened?.close()
        }
    }

    suspend fun restore(prepared: PreparedBackup) = withContext(Dispatchers.IO) {
        repository.replace(prepared.journal) { photo -> prepared.photo(photo) }
    }

    private suspend fun encryptedHash(input: java.io.InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        transfer(LimitedInput(DigestInputStream(input, digest), MAX_CONTAINER), null)
        return digest.digest()
    }
}
