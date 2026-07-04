package com.zzzsweet.android.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * 用系统安装器就地更新本应用（侧载场景）。
 *
 * 采用 ACTION_VIEW + FileProvider：跨 API 26–34 / 各 ROM 最稳，就地更新保留数据。
 * 同包名 + 同签名（CI 用固定 keystore）才能就地更新，设备管理器不挡更新（只挡卸载）。
 */
object ApkInstaller {

    /** Android 8+：本应用是否已被允许安装未知来源应用 */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** 跳到"允许安装未知应用"设置页，package: uri 直达本应用条目（一次性授权） */
    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** 把下载好的 APK 交给系统安装器 */
    fun install(context: Context, apk: File) {
        // authority 必须用 ${applicationId}.fileprovider（= com.zzzsweet.app.fileprovider），
        // packageName 取的就是 applicationId，与相机流一致；用错会抛 Failed to find configured root
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
