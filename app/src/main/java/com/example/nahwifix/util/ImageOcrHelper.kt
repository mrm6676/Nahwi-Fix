package com.example.nahwifix.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ImageOcrHelper {
    private const val MAX_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 85

    suspend fun loadCompressedJpeg(context: Context, uri: Uri): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
                var sampleSize = 1
                while (maxSide / sampleSize > MAX_DIMENSION_PX) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalStateException("Unable to decode image."))

                val scaled = if (max(decoded.width, decoded.height) > MAX_DIMENSION_PX) {
                    val ratio = MAX_DIMENSION_PX.toFloat() / max(decoded.width, decoded.height).toFloat()
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * ratio).toInt().coerceAtLeast(1),
                        (decoded.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    decoded
                }

                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
                if (scaled !== decoded) scaled.recycle()
                decoded.recycle()

                Result.success(baos.toByteArray())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
