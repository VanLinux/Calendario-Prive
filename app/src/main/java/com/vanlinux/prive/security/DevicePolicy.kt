package com.vanlinux.prive.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class DevicePolicy(
    val allowCapture: Boolean = false,
    val graceSeconds: Int = 0,
    val credentialOnly: Boolean = false,
    val lastBackup: Long? = null,
    val lastBackupVerified: Boolean = false
)

private class PolicySerializer : Serializer<DevicePolicy> {
    private val alias = "prive-policy-v1"
    private val aad = "Privé/local-policy/1".encodeToByteArray()
    override val defaultValue = DevicePolicy()

    override suspend fun readFrom(input: InputStream): DevicePolicy {
        val sealed = input.readBytes()
        val key = DeviceKeys.key(alias, authenticated = false, allowCreate = false)
        val clear = decrypt(key, sealed, aad)
        return try {
            Json.decodeFromString(clear.decodeToString())
        } finally {
            clear.fill(0)
        }
    }

    override suspend fun writeTo(t: DevicePolicy, output: OutputStream) {
        val clear = Json.encodeToString(DevicePolicy.serializer(), t).encodeToByteArray()
        try {
            val key = DeviceKeys.key(alias, authenticated = false, allowCreate = true)
            output.write(encrypt(key, clear, aad))
        } finally {
            clear.fill(0)
        }
    }
}

fun createDevicePolicyStore(context: Context): DataStore<DevicePolicy> =
    DataStoreFactory.create(serializer = PolicySerializer()) {
        File(context.noBackupFilesDir, "policy.v1")
    }
