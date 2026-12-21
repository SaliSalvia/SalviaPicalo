package com.salviapicalo.core.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.FaceDetector
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.annotation.DrawableRes
import androidx.exifinterface.media.ExifInterface
import com.salviapicalo.core.model.ImageQualityPreset
import com.salviapicalo.core.model.PreFlightReport
import com.salviapicalo.core.model.PreFlightWarning
import com.salviapicalo.core.model.PreparedMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MediaPipeline(private val context: Context) {

    suspend fun analyzePreFlight(
        uri: Uri? = null,
        @DrawableRes drawableRes: Int? = null,
        requireFaceCheck: Boolean = true
    ): PreFlightReport = withContext(Dispatchers.Default) {
        val raw = loadScaledBitmap(uri, drawableRes, maxEdge = 640) ?: return@withContext PreFlightReport(
            passed = false,
            faceDetected = false,
            faceCount = 0,
            widthPx = 0,
            heightPx = 0,
            brightnessScore = 0f,
            sharpnessScore = 0f,
            warnings = listOf(PreFlightWarning.LOW_RESOLUTION)
        )

        val dimensions = readOriginalDimensions(uri, drawableRes)
        val width = dimensions.first.takeIf { it > 0 } ?: raw.width
        val height = dimensions.second.takeIf { it > 0 } ?: raw.height

        val brightness = estimateBrightness(raw)
        val sharpness = estimateSharpness(raw)
        val faceCount = if (requireFaceCheck) detectFacesOffline(raw) else 0

        val warnings = mutableListOf<PreFlightWarning>()
        if (min(width, height) < 420) warnings.add(PreFlightWarning.LOW_RESOLUTION)
        if (brightness < 0.22f) warnings.add(PreFlightWarning.TOO_DARK)
        if (brightness > 0.88f) warnings.add(PreFlightWarning.TOO_BRIGHT)
        if (sharpness < 0.14f) warnings.add(PreFlightWarning.BLURRY_IMAGE)
        val ratio = max(width, height).toFloat() / max(1, min(width, height))
        if (ratio > 2.6f) warnings.add(PreFlightWarning.EXTREME_ASPECT_RATIO)
        if (requireFaceCheck && faceCount == 0) warnings.add(PreFlightWarning.NO_FACE_DETECTED)
        if (requireFaceCheck && faceCount > 1) warnings.add(PreFlightWarning.MULTIPLE_FACES)

        if (!raw.isRecycled) raw.recycle()

        PreFlightReport(
            passed = warnings.none {
                it == PreFlightWarning.LOW_RESOLUTION ||
                    it == PreFlightWarning.TOO_DARK ||
                    it == PreFlightWarning.NO_FACE_DETECTED
            },
            faceDetected = faceCount > 0,
            faceCount = faceCount,
            widthPx = width,
            heightPx = height,
            brightnessScore = brightness,
            sharpnessScore = sharpness,
            warnings = warnings
        )
    }

    suspend fun prepareForUpload(
        uri: Uri? = null,
        @DrawableRes drawableRes: Int? = null,
        preset: ImageQualityPreset,
        fileNamePrefix: String
    ): PreparedMedia = withContext(Dispatchers.Default) {
        val bitmap = loadScaledBitmap(uri, drawableRes, maxEdge = preset.maxEdgePx)
            ?: throw IllegalStateException("Unable to decode image for upload.")
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, output)
        val bytes = output.toByteArray()
        val w = bitmap.width
        val h = bitmap.height
        if (!bitmap.isRecycled) bitmap.recycle()
        PreparedMedia(
            bytes = bytes,
            mimeType = "image/jpeg",
            widthPx = w,
            heightPx = h,
            base64Raw = Base64.encodeToString(bytes, Base64.NO_WRAP),
            fileName = "${fileNamePrefix}_${System.currentTimeMillis()}.jpg"
        )
    }

    suspend fun saveBytesToAppStorage(bytes: ByteArray, prefix: String, ext: String = "jpg"): String =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "generations").apply { mkdirs() }
            val file = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
            FileOutputStream(file).use { it.write(bytes) }
            file.absolutePath
        }

    suspend fun copySourceToAppStorage(
        uri: Uri? = null,
        @DrawableRes drawableRes: Int? = null,
        prefix: String
    ): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "generations").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        val bitmap = loadScaledBitmap(uri, drawableRes, maxEdge = 1280)
            ?: throw IllegalStateException("Unable to cache source image.")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        if (!bitmap.isRecycled) bitmap.recycle()
        file.absolutePath
    }

    suspend fun exportToDeviceGallery(filePath: String, displayName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val srcFile = File(filePath)
                require(srcFile.exists()) { "File not found." }
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SalviaPicalo")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert failed.")
                resolver.openOutputStream(itemUri)?.use { out ->
                    srcFile.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Unable to open gallery output stream.")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                }
                itemUri
            }
        }

    fun createCameraOutputFile(): File {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    private fun readOriginalDimensions(uri: Uri?, @DrawableRes drawableRes: Int?): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        when {
            uri != null -> context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            drawableRes != null -> BitmapFactory.decodeResource(context.resources, drawableRes, opts)
        }
        return opts.outWidth to opts.outHeight
    }

    private fun loadScaledBitmap(uri: Uri?, @DrawableRes drawableRes: Int?, maxEdge: Int): Bitmap? {
        val (origW, origH) = readOriginalDimensions(uri, drawableRes)
        if (origW <= 0 || origH <= 0) return null

        var sample = 1
        while (max(origW / sample, origH / sample) > maxEdge * 1.6f) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = when {
            uri != null -> context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
            drawableRes != null -> BitmapFactory.decodeResource(context.resources, drawableRes, decodeOpts)
            else -> null
        } ?: return null

        val rotated = if (uri != null) applyExifRotation(decoded, uri) else decoded
        val largest = max(rotated.width, rotated.height)
        if (largest <= maxEdge) return rotated
        val scale = maxEdge.toFloat() / largest
        val scaled = Bitmap.createScaledBitmap(
            rotated,
            max(1, (rotated.width * scale).toInt()),
            max(1, (rotated.height * scale).toInt()),
            true
        )
        if (scaled != rotated && !rotated.isRecycled) rotated.recycle()
        return scaled
    }

    private fun applyExifRotation(bitmap: Bitmap, uri: Uri): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed != bitmap && !bitmap.isRecycled) bitmap.recycle()
        return transformed
    }

    private fun estimateBrightness(bitmap: Bitmap): Float {
        val stepX = max(1, bitmap.width / 32)
        val stepY = max(1, bitmap.height / 32)
        var sum = 0.0
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count == 0) 0.5f else (sum / count).toFloat()
    }

    private fun estimateSharpness(bitmap: Bitmap): Float {
        val step = max(2, min(bitmap.width, bitmap.height) / 40)
        var diffSum = 0.0
        var count = 0
        var y = step
        while (y < bitmap.height - step) {
            var x = step
            while (x < bitmap.width - step) {
                val c = luma(bitmap.getPixel(x, y))
                val r = luma(bitmap.getPixel(x + step, y))
                val d = luma(bitmap.getPixel(x, y + step))
                diffSum += abs(c - r) + abs(c - d)
                count++
                x += step
            }
            y += step
        }
        if (count == 0) return 0.5f
        val meanGradient = diffSum / (count * 2.0)
        return (meanGradient / 48.0).coerceIn(0.0, 1.0).toFloat()
    }

    private fun luma(pixel: Int): Double {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private fun detectFacesOffline(bitmap: Bitmap): Int = runCatching {
        // Android SDK FaceDetector requires even width and RGB_565
        val evenW = if (bitmap.width % 2 == 0) bitmap.width else max(2, bitmap.width - 1)
        val rgb565 = Bitmap.createBitmap(evenW, bitmap.height, Bitmap.Config.RGB_565)
        val canvas = android.graphics.Canvas(rgb565)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        val maxFaces = 3
        val faces = arrayOfNulls<FaceDetector.Face>(maxFaces)
        val detector = FaceDetector(evenW, bitmap.height, maxFaces)
        val found = detector.findFaces(rgb565, faces)
        rgb565.recycle()
        var valid = 0
        for (i in 0 until found) {
            if ((faces[i]?.confidence() ?: 0f) >= 0.4f) valid++
        }
        valid
    }.getOrDefault(0)
}
