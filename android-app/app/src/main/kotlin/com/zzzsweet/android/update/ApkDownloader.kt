package com.zzzsweet.android.update

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** APK 下载状态 */
sealed interface DownloadState {
    /** indeterminate=true 表示响应无 Content-Length，进度不可知 */
    data class Progress(val percent: Int, val indeterminate: Boolean) : DownloadState
    data class Done(val file: File) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/**
 * 应用内 APK 下载器：流式下载到 cacheDir/apk/，发射进度。
 *
 * 自带 plain OkHttpClient（镜像 UpdateChecker）——不复用 NetworkModule 的带鉴权拦截器的 client，
 * 否则会给静态站 zzzsweet.com 塞 JWT 并触发 401 刷新逻辑。
 *
 * 不做断点续传：每次先清旧文件、下到 .part、完成后 rename；进程被杀重下即可（简单可靠）。
 */
@Singleton
class ApkDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS) // 大文件流式读，超时放宽
        .build()

    private fun apkDir(): File = File(context.cacheDir, "apk").apply { mkdirs() }

    fun targetFile(versionName: String?, versionCode: Int): File =
        File(apkDir(), "ZzzSweet-${versionName ?: "x"}-$versionCode.apk")

    fun download(url: String, dest: File): Flow<DownloadState> = flow {
        cleanupOld(dest)
        runCatching { dest.delete() }
        val tmp = File(dest.parentFile, dest.name + ".part")
        runCatching { tmp.delete() }

        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                emit(DownloadState.Failed("HTTP ${resp.code}"))
                return@flow
            }
            val body = resp.body ?: run {
                emit(DownloadState.Failed("空响应"))
                return@flow
            }
            val total = body.contentLength()
            if (total <= 0) emit(DownloadState.Progress(0, indeterminate = true))

            var read = 0L
            var lastPct = -1
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var n: Int
                    while (input.read(buf).also { n = it } != -1) {
                        currentCoroutineContext().ensureActive() // 协程取消即清理 .part（下次 cleanupOld 删）
                        output.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = ((read * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                emit(DownloadState.Progress(pct, indeterminate = false))
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (tmp.length() <= 0) {
                runCatching { tmp.delete() }
                emit(DownloadState.Failed("下载内容为空"))
                return@flow
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                runCatching { tmp.delete() }
            }
            emit(DownloadState.Done(dest))
        }
    }.flowOn(Dispatchers.IO)

    /** 清掉目录里除目标外的旧 .apk 以及任何残留 .part */
    private fun cleanupOld(keep: File) {
        apkDir().listFiles()?.forEach { f ->
            if (f.name.endsWith(".part") || (f.name.endsWith(".apk") && f.name != keep.name)) {
                runCatching { f.delete() }
            }
        }
    }
}
