package com.zzzsweet.android.feature.diary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.safeApiCall
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

/** 日记图片：拍照/选图 → 落本地临时文件 → multipart 上传 → 返回可直链访问的 URL。 */
object DiaryImageUpload {

    /** 在 cacheDir 下新建一个用于本次拍照的临时 jpg 文件 */
    fun newCaptureFile(context: Context): File =
        File(context.cacheDir, "diary_${System.currentTimeMillis()}.jpg")

    /** 把相册/系统相机返回的 content Uri 拷到 cache 文件，便于统一上传 */
    fun copyUriToCache(context: Context, uri: Uri): File? = runCatching {
        val file = File(context.cacheDir, "diary_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        file
    }.getOrNull()

    /** 压缩目标：最长边像素 + JPEG 质量。手机原图常 3–5MB，压缩后约 200–500KB，上传/下载都更快。 */
    private const val MAX_EDGE = 1600
    private const val JPEG_QUALITY = 85

    /**
     * 上传前压缩：解码（带 inSampleSize 防 OOM）→ 缩放到最长边 [MAX_EDGE] → 按 EXIF 方向旋正 →
     * 写新的 JPEG 临时文件。任何环节失败（如个别 ROM 的 HEIC 解不出）或压缩后反而更大，
     * 都回退原文件，绝不阻断上传。CPU/IO 操作，调用方需放在后台线程（Dispatchers.IO）。
     */
    fun compressForUpload(src: File): File = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching src

        val opts = BitmapFactory.Options().apply {
            inSampleSize = calcInSampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        }
        val decoded = BitmapFactory.decodeFile(src.absolutePath, opts) ?: return@runCatching src
        val scaled = scaleToMaxEdge(decoded, MAX_EDGE)
        if (scaled !== decoded) decoded.recycle()
        val oriented = applyExifOrientation(scaled, src.absolutePath)
        if (oriented !== scaled) scaled.recycle()

        val out = File(src.parentFile, "diary_c_${System.currentTimeMillis()}.jpg")
        out.outputStream().use { oriented.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        oriented.recycle()
        // 压缩后非空且确实更小才用，否则（极少见）回退原图
        if (out.length() in 1L until src.length()) out else { out.delete(); src }
    }.getOrDefault(src)

    private fun calcInSampleSize(w: Int, h: Int, maxEdge: Int): Int {
        var sample = 1
        var longEdge = maxOf(w, h)
        while (longEdge / 2 >= maxEdge) {
            longEdge /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleToMaxEdge(bmp: Bitmap, maxEdge: Int): Bitmap {
        val longEdge = maxOf(bmp.width, bmp.height)
        if (longEdge <= maxEdge) return bmp
        val ratio = maxEdge.toFloat() / longEdge
        val w = (bmp.width * ratio).toInt().coerceAtLeast(1)
        val h = (bmp.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, w, h, true)
    }

    /** 按原文件 EXIF 方向把旋转烤进像素（BitmapFactory 解码不会自动转向，竖拍图否则会歪） */
    private fun applyExifOrientation(bmp: Bitmap, path: String): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return bmp
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
    }

    /** 上传单张图片，成功返回 URL */
    suspend fun upload(api: DiaryApi, file: File): ApiResult<String> {
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
        val part = MultipartBody.Part.createFormData(
            "file",
            file.name,
            file.asRequestBody(mime.toMediaTypeOrNull()),
        )
        return when (val r = safeApiCall { api.uploadImage(part) }) {
            is ApiResult.Success ->
                r.data.data?.url?.let { ApiResult.Success(it) }
                    ?: ApiResult.Error("上传失败：服务端未返回图片地址")
            is ApiResult.Error -> r
        }
    }
}
