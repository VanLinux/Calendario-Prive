package com.vanlinux.prive.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.vanlinux.prive.data.JournalDatabase
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal const val IV_LENGTH = 12

internal object DeviceKeys {
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    fun key(alias: String, authenticated: Boolean, allowCreate: Boolean): SecretKey {
        val existing = store().getKey(alias, null)
        if (existing is SecretKey) return existing
        check(allowCreate) { "La clave del dispositivo ya no está disponible." }
        val spec = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (authenticated) {
            spec.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= 30) {
                spec.setUserAuthenticationParameters(
                    30, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                spec.setUserAuthenticationValidityDurationSeconds(30)
            }
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec.build())
            generateKey()
        }
    }
}

internal fun encrypt(key: SecretKey, clear: ByteArray, aad: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    check(cipher.iv.size == IV_LENGTH)
    cipher.updateAAD(aad)
    return cipher.iv + cipher.doFinal(clear)
}

internal fun decrypt(key: SecretKey, envelope: ByteArray, aad: ByteArray): ByteArray {
    check(envelope.size >= IV_LENGTH + 16)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, envelope, 0, IV_LENGTH))
    cipher.updateAAD(aad)
    return cipher.doFinal(envelope, IV_LENGTH, envelope.size - IV_LENGTH)
}

class PhotoCrypt(private val secret: ByteArray) {
    private fun aad(id: String) = "Privé/foto/1/$id".encodeToByteArray()

    fun seal(id: String, clear: ByteArray): ByteArray =
        encrypt(SecretKeySpec(secret, "AES"), clear, aad(id))

    fun open(id: String, ciphertext: ByteArray): ByteArray =
        decrypt(SecretKeySpec(secret, "AES"), ciphertext, aad(id))
}

class VaultKeys(context: Context) {
    private val root = context.noBackupFilesDir
    private val file = AtomicFile(File(root, "vault-key.v1"))
    private val dbFile = JournalDatabase.path(context)
    private val aad = "Privé/vault-key/1".encodeToByteArray()

    @Synchronized
    fun unwrap(): ByteArray {
        val stored = try {
            file.openRead().use { input ->
                val bytes = ByteArray(64 + IV_LENGTH + 16)
                java.io.DataInputStream(input).readFully(bytes)
                check(input.read() == -1)
                bytes
            }
        } catch (_: FileNotFoundException) {
            if (file.baseFile.exists()) error("El sobre local está inaccesible.")
            null
        }
        if (stored != null) {
            check(stored.size == 64 + IV_LENGTH + 16) { "El sobre local está incompleto." }
            return decrypt(DeviceKeys.key("prive-vault-v1", authenticated = true, allowCreate = false), stored, aad)
        }
        check(!dbFile.exists()) { "Falta la clave de la base existente." }
        val key = DeviceKeys.key("prive-vault-v1", authenticated = true, allowCreate = true)
        val clear = ByteArray(64).also(SecureRandom()::nextBytes)
        try {
            val sealed = encrypt(key, clear, aad)
            val stream = file.startWrite()
            try {
                stream.write(sealed)
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
            return clear
        } catch (error: Exception) {
            clear.fill(0)
            throw error
        }
    }
}
