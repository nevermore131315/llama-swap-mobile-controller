package io.github.nevermore131315.llamaswapcontroller.data.llamaswap

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns a picked photo into something worth sending: upright, scaled down, JPEG, no metadata. */
object PlaygroundImages {
    const val MAX_PER_MESSAGE = 5

    /** Longest side sent, in pixels. Large enough to keep small text in a screenshot readable. */
    const val MAX_SIDE = 2048
    private const val JPEG_QUALITY = 90
    private const val CAMERA_DIR = "camera"

    /** [width] x [height] shrunk to fit [maxSide]; never enlarged. */
    fun fit(
        width: Int,
        height: Int,
        maxSide: Int = MAX_SIDE,
    ): Pair<Int, Int> {
        val longest = max(width, height)
        if (longest <= maxSide) return width to height
        val scale = maxSide.toDouble() / longest
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    /** Largest power-of-two subsampling that still leaves at least [maxSide] on the longest side. */
    fun sampleSize(
        width: Int,
        height: Int,
        maxSide: Int,
    ): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    suspend fun load(
        resolver: ContentResolver,
        uri: Uri,
    ): LlamaSwapChatImage =
        withContext(Dispatchers.IO) {
            val bitmap =
                if (Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.P
                ) {
                    decode(resolver, uri)
                } else {
                    decodeLegacy(resolver, uri)
                }
            // JPEG has no transparency: without this, clear areas of a PNG turn black.
            android.graphics.Canvas(bitmap).drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER)
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    JPEG_QUALITY,
                    out,
                )
            ) {
                throw IOException("JPEG encoding failed")
            }
            bitmap.recycle()
            LlamaSwapChatImage(out.toByteArray())
        }

    /** A small preview of an already prepared image. */
    fun thumbnail(
        image: LlamaSwapChatImage,
        side: Int,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image.jpeg, 0, image.jpeg.size, options)
        options.inSampleSize = sampleSize(options.outWidth, options.outHeight, side)
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(image.jpeg, 0, image.jpeg.size, options)
    }

    // Applies the photo's rotation itself.
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decode(
        resolver: ContentResolver,
        uri: Uri,
    ): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (w, h) = fit(info.size.width, info.size.height)
            decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
        }

    private fun decodeLegacy(
        resolver: ContentResolver,
        uri: Uri,
    ): Bitmap {
        fun open() = resolver.openInputStream(uri) ?: throw IOException("Can't open image")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, options) }
        options.inSampleSize = sampleSize(options.outWidth, options.outHeight, MAX_SIDE)
        options.inJustDecodeBounds = false
        val raw =
            open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Not a readable image")
        val degrees =
            open().use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        val (w, _) = fit(raw.width, raw.height)
        val scale = w.toFloat() / raw.width
        val matrix =
            Matrix().apply {
                postScale(scale, scale)
                postRotate(degrees)
            }
        val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        return if (upright.isMutable) upright else upright.copy(Bitmap.Config.ARGB_8888, true)
    }

    /** An empty private file for the camera app to write into. */
    fun newCameraUri(context: Context): Uri {
        val dir = File(context.cacheDir, CAMERA_DIR).apply { mkdirs() }
        // Leftovers from a capture that never came back.
        dir.listFiles()?.forEach { it.delete() }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            File(dir, "${UUID.randomUUID()}.jpg"),
        )
    }
}
