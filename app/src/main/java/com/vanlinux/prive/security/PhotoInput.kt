package com.vanlinux.prive.security

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.vanlinux.prive.data.MAX_PHOTO_BYTES
import com.vanlinux.prive.data.MAX_PHOTO_DIMENSION
import com.vanlinux.prive.data.PhotoAsset
import com.vanlinux.prive.data.newId
import com.vanlinux.prive.data.rule
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }

data class PhotoInput(val bytes: ByteArray, val width: Int, val height: Int) {
    fun asset(personId: String) = PhotoAsset(newId(), personId, width, height, bytes.size, digest(bytes))
}

object Photos {
    fun import(resolver: ContentResolver, uri: Uri): PhotoInput {
        fun input() = checkNotNull(resolver.openInputStream(uri))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        input().use { BitmapFactory.decodeStream(it, null, bounds) }
        rule(bounds.outWidth in 1..40_000 && bounds.outHeight in 1..40_000,
            "Selecciona una imagen compatible.")
        val orientation = input().use {
            runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
        }
        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / (sample * 2) >= MAX_PHOTO_DIMENSION) sample *= 2
        val bitmap = input().use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("No se pudo abrir la imagen.")
        try {
            val scale = minOf(1f, MAX_PHOTO_DIMENSION.toFloat() / maxOf(bitmap.width, bitmap.height))
            val transform = Matrix().apply {
                setScale(scale, scale)
                when (orientation) {
                    2 -> postScale(-1f, 1f)
                    3 -> postRotate(180f)
                    4 -> postScale(1f, -1f)
                    5 -> { postRotate(90f); postScale(-1f, 1f) }
                    6 -> postRotate(90f)
                    7 -> { postRotate(270f); postScale(-1f, 1f) }
                    8 -> postRotate(270f)
                }
            }
            val small = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
            try {
                for (quality in listOf(88, 76, 62, 50)) {
                    val output = ByteArrayOutputStream()
                    check(small.compress(Bitmap.CompressFormat.JPEG, quality, output))
                    if (output.size() <= MAX_PHOTO_BYTES) {
                        return PhotoInput(output.toByteArray(), small.width, small.height)
                    }
                }
                error("La imagen supera el límite de tamaño.")
            } finally {
                if (small !== bitmap) small.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun verify(bytes: ByteArray, asset: PhotoAsset) {
        rule(bytes.size == asset.byteCount && digest(bytes) == asset.sha256, "Una foto está dañada.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        rule(bounds.outMimeType == "image/jpeg" && bounds.outWidth == asset.width &&
            bounds.outHeight == asset.height, "El formato de una foto no coincide con el respaldo.")
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = 8 })
        rule(decoded != null, "Una de las fotos no se puede abrir.")
        decoded?.recycle()
    }
}
