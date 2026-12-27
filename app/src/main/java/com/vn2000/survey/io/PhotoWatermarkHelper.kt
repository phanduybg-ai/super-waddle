package com.vn2000.survey.io

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Geocoder
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.vn2000.survey.geo.Vn2000Params
import com.vn2000.survey.geo.Vn2000Projection
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class WatermarkMeta(
    val prefix: String,
    val timestamp: Long,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val accuracy: Float,
    val locationName: String,
    val note: String
)

data class SavedPhotoResult(
    val appFilePath: String,
    val fileName: String,
    val savedToGallery: Boolean
)

object PhotoWatermarkHelper {

    fun sanitizePrefix(raw: String): String {
        val trimmed = raw.trim().ifBlank { "KhaoSat" }
        val map = mapOf(
            'à' to 'a', 'á' to 'a', 'ả' to 'a', 'ã' to 'a', 'ạ' to 'a',
            'ă' to 'a', 'ằ' to 'a', 'ắ' to 'a', 'ẳ' to 'a', 'ẵ' to 'a', 'ặ' to 'a',
            'â' to 'a', 'ầ' to 'a', 'ấ' to 'a', 'ẩ' to 'a', 'ẫ' to 'a', 'ậ' to 'a',
            'đ' to 'd', 'Đ' to 'D',
            'è' to 'e', 'é' to 'e', 'ẻ' to 'e', 'ẽ' to 'e', 'ẹ' to 'e',
            'ê' to 'e', 'ề' to 'e', 'ế' to 'e', 'ể' to 'e', 'ễ' to 'e', 'ệ' to 'e',
            'ì' to 'i', 'í' to 'i', 'ỉ' to 'i', 'ĩ' to 'i', 'ị' to 'i',
            'ò' to 'o', 'ó' to 'o', 'ỏ' to 'o', 'õ' to 'o', 'ọ' to 'o',
            'ô' to 'o', 'ồ' to 'o', 'ố' to 'o', 'ổ' to 'o', 'ỗ' to 'o', 'ộ' to 'o',
            'ơ' to 'o', 'ờ' to 'o', 'ớ' to 'o', 'ở' to 'o', 'ỡ' to 'o', 'ợ' to 'o',
            'ù' to 'u', 'ú' to 'u', 'ủ' to 'u', 'ũ' to 'u', 'ụ' to 'u',
            'ư' to 'u', 'ừ' to 'u', 'ứ' to 'u', 'ử' to 'u', 'ữ' to 'u', 'ự' to 'u',
            'ỳ' to 'y', 'ý' to 'y', 'ỷ' to 'y', 'ỹ' to 'y', 'ỵ' to 'y',
            'À' to 'A', 'Á' to 'A', 'Ả' to 'A', 'Ã' to 'A', 'Ạ' to 'A',
            'Ă' to 'A', 'Ằ' to 'A', 'Ắ' to 'A', 'Ẳ' to 'A', 'Ẵ' to 'A', 'Ặ' to 'A',
            'Â' to 'A', 'Ầ' to 'A', 'Ấ' to 'A', 'Ẩ' to 'A', 'Ẫ' to 'A', 'Ậ' to 'A',
            'È' to 'E', 'É' to 'E', 'Ẻ' to 'E', 'Ẽ' to 'E', 'Ẹ' to 'E',
            'Ê' to 'E', 'Ề' to 'E', 'Ế' to 'E', 'Ể' to 'E', 'Ễ' to 'E', 'Ệ' to 'E',
            'Ì' to 'I', 'Í' to 'I', 'Ỉ' to 'I', 'Ĩ' to 'I', 'Ị' to 'I',
            'Ò' to 'O', 'Ó' to 'O', 'Ỏ' to 'O', 'Õ' to 'O', 'Ọ' to 'O',
            'Ô' to 'O', 'Ồ' to 'O', 'Ố' to 'O', 'Ổ' to 'O', 'Ỗ' to 'O', 'Ộ' to 'O',
            'Ơ' to 'O', 'Ờ' to 'O', 'Ớ' to 'O', 'Ở' to 'O', 'Ỡ' to 'O', 'Ợ' to 'O',
            'Ù' to 'U', 'Ú' to 'U', 'Ủ' to 'U', 'Ũ' to 'U', 'Ụ' to 'U',
            'Ư' to 'U', 'Ừ' to 'U', 'Ứ' to 'U', 'Ử' to 'U', 'Ữ' to 'U', 'Ự' to 'U',
            'Ỳ' to 'Y', 'Ý' to 'Y', 'Ỷ' to 'Y', 'Ỹ' to 'Y', 'Ỵ' to 'Y'
        )
        val ascii = trimmed.map { ch ->
            when {
                map.containsKey(ch) -> map[ch]!!
                ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '+' || ch == '.' -> ch
                ch == ' ' -> '_'
                else -> '_'
            }
        }.joinToString("")
        return ascii.replace(Regex("_+"), "_").trim('_').ifBlank { "KhaoSat" }
    }

    @Suppress("DEPRECATION")
    fun resolveAddressSync(ctx: Context, lat: Double, lon: Double): String {
        return try {
            if (!Geocoder.isPresent()) return ""
            val geocoder = Geocoder(ctx, Locale("vi", "VN"))
            val list = geocoder.getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull() ?: return ""
            val fullLine = addr.getAddressLine(0)
            if (!fullLine.isNullOrBlank()) {
                fullLine
            } else {
                listOfNotNull(addr.subLocality, addr.locality, addr.subAdminArea, addr.adminArea)
                    .distinct()
                    .joinToString(", ")
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun applyWatermarkAndSave(
        ctx: Context,
        rawPhotoFile: File,
        meta: WatermarkMeta,
        params: Vn2000Params,
        sequenceNum: Int
    ): SavedPhotoResult {
        val original = decodeAndOrientBitmap(rawPhotoFile)
        val mutableBmp = original.copy(Bitmap.Config.ARGB_8888, true)
        if (mutableBmp != original) original.recycle()

        drawWatermarkOverlay(mutableBmp, meta, params)

        val safePrefix = sanitizePrefix(meta.prefix)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(meta.timestamp))
        val seqStr = String.format(Locale.US, "%03d", sequenceNum)
        val fileName = "${safePrefix}_${seqStr}_${stamp}.jpg"

        // 1. Save into app external photos directory (for KMZ export & map popup)
        val photoDir = File(ctx.getExternalFilesDir(null), "photos").apply { if (!exists()) mkdirs() }
        val finalAppFile = File(photoDir, fileName)
        FileOutputStream(finalAppFile).use { fos ->
            mutableBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }

        // 2. Also export into Android Gallery (Pictures/VN2000Survey) so user can share directly on Zalo
        val savedGallery = saveToGallery(ctx, finalAppFile, fileName)

        mutableBmp.recycle()
        if (rawPhotoFile.exists() && rawPhotoFile.absolutePath != finalAppFile.absolutePath) {
            rawPhotoFile.delete()
        }

        return SavedPhotoResult(
            appFilePath = finalAppFile.absolutePath,
            fileName = fileName,
            savedToGallery = savedGallery
        )
    }

    private fun decodeAndOrientBitmap(file: File): Bitmap {
        // Cap max dimension around 2200px to avoid OOM on 50MP/108MP Android cameras while keeping crisp text
        val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, optsBounds)
        val maxDim = max(optsBounds.outWidth, optsBounds.outHeight)
        var sample = 1
        while (maxDim / sample > 2400) {
            sample *= 2
        }
        val optsDecode = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, optsDecode)
            ?: throw IllegalStateException("Không đọc được file ảnh vừa chụp.")

        val exif = try {
            ExifInterface(file.absolutePath)
        } catch (_: Exception) {
            null
        }
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (rotated != bmp) bmp.recycle()
        return rotated
    }

    private fun drawWatermarkOverlay(bmp: Bitmap, meta: WatermarkMeta, params: Vn2000Params) {
        val canvas = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val minSide = min(w, h)

        val textSize = (minSide * 0.030f).coerceIn(22f, 54f)
        val padX = textSize * 0.85f
        val padY = textSize * 0.65f
        val margin = minSide * 0.025f
        val lineGap = textSize * 0.35f
        val maxBoxWidth = w - margin * 2f
        val maxTextWidth = maxBoxWidth - padX * 2f

        val vn = Vn2000Projection.wgs84ToVn2000(meta.lat, meta.lon, meta.alt, params)
        val timeStr = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(Date(meta.timestamp))

        data class StyledLine(val text: String, val color: Int, val bold: Boolean)

        val rawItems = mutableListOf<StyledLine>()
        rawItems.add(StyledLine("Thời gian: $timeStr", Color.parseColor("#FFD54F"), true))
        rawItems.add(
            StyledLine(
                String.format(Locale.US, "VN-2000 (%s): X = %.3f | Y = %.3f | H = %.1fm", params.zoneName, vn.xNorthing, vn.yEasting, meta.alt),
                Color.WHITE,
                true
            )
        )
        val accPart = if (meta.accuracy > 0f) String.format(Locale.US, " (±%.1fm)", meta.accuracy) else ""
        rawItems.add(
            StyledLine(
                String.format(Locale.US, "WGS84: %.6f°, %.6f°%s", meta.lat, meta.lon, accPart),
                Color.parseColor("#CFD8DC"),
                false
            )
        )
        if (meta.locationName.isNotBlank()) {
            rawItems.add(StyledLine("Địa điểm: ${meta.locationName.trim()}", Color.WHITE, false))
        }
        if (meta.note.isNotBlank()) {
            rawItems.add(StyledLine("Ghi chú: ${meta.note.trim()}", Color.parseColor("#A5D6A7"), true))
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
        }

        // Wrap lines cleanly to fit photo width
        val wrapped = mutableListOf<StyledLine>()
        for (item in rawItems) {
            paint.typeface = if (item.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            for (seg in wrapText(item.text, paint, maxTextWidth)) {
                wrapped.add(StyledLine(seg, item.color, item.bold))
            }
        }

        val fm = paint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent) + lineGap
        val boxHeight = padY * 2f + wrapped.size * lineHeight - lineGap
        val boxTop = max(margin, h - margin - boxHeight)
        val rect = RectF(margin, boxTop, margin + maxBoxWidth, boxTop + boxHeight)

        // Draw translucent dark background card + subtle border
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(178, 12, 18, 26)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = max(2f, textSize * 0.06f)
        }
        val corner = textSize * 0.45f
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        canvas.drawRoundRect(rect, corner, corner, borderPaint)

        // Draw text lines with subtle shadow
        var y = boxTop + padY - fm.ascent
        for (line in wrapped) {
            paint.color = line.color
            paint.typeface = if (line.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.setShadowLayer(2f, 1f, 1f, Color.BLACK)
            canvas.drawText(line.text, margin + padX, y, paint)
            y += lineHeight
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.split("\n")) {
            val words = paragraph.split(" ")
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) result.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return if (result.isEmpty()) listOf(text) else result
    }

    private fun saveToGallery(ctx: Context, srcFile: File, displayName: String): Boolean {
        return try {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/VN2000Survey")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                srcFile.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
