package com.mignnlapin.jilu.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.mignnlapin.jilu.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {

    private const val TAG = "UpdateManager"
    private const val OWNER = "MignnLapin"
    private const val REPO = "JiLu"
    private const val API_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    private const val LATEST_PAGE_URL = "https://github.com/$OWNER/$REPO/releases/latest"

    private const val PREFS = "update_manager"
    private const val PREF_PENDING = "pending_apk"
    private const val PREF_LAST = "last_check"
    private const val INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var checking = false

    fun check(activity: Activity, manual: Boolean) {
        if (checking) return

        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!manual && System.currentTimeMillis() - prefs.getLong(PREF_LAST, 0) < INTERVAL_MS) {
            return
        }

        checking = true
        if (manual) {
            Toast.makeText(activity, "正在检查更新…", Toast.LENGTH_SHORT).show()
        }

        scope.launch {
            val release = try {
                fetchLatest()
            } catch (e: Exception) {
                Log.w(TAG, "check failed", e)
                null
            }
            checking = false

            withContext(Dispatchers.Main) {
                if (activity.isFinishing || activity.isDestroyed) return@withContext
                prefs.edit().putLong(PREF_LAST, System.currentTimeMillis()).apply()

                if (release == null) {
                    if (manual) Toast.makeText(activity, "检查更新失败", Toast.LENGTH_SHORT).show()
                    return@withContext
                }
                if (release.versionCode <= BuildConfig.VERSION_CODE) {
                    if (manual) Toast.makeText(activity, "已是最新版本", Toast.LENGTH_SHORT).show()
                    return@withContext
                }

                AlertDialog.Builder(activity)
                    .setTitle("发现新版本 ${release.tag}")
                    .setMessage("是否立即下载并安装？")
                    .setPositiveButton("安装") { _, _ -> downloadAndInstall(activity, release) }
                    .setNegativeButton("以后再说", null)
                    .show()
            }
        }
    }

    fun resumePendingInstall(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val path = prefs.getString(PREF_PENDING, null) ?: return
        val file = File(path)
        if (!file.exists()) {
            prefs.edit().remove(PREF_PENDING).apply()
            return
        }
        if (activity.packageManager.canRequestPackageInstalls()) {
            prefs.edit().remove(PREF_PENDING).apply()
            install(activity, file)
        }
    }

    private fun downloadAndInstall(activity: Activity, release: ReleaseInfo) {
        Toast.makeText(activity, "正在下载更新…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val file = try {
                download(activity.applicationContext, release.apkUrl)
            } catch (e: Exception) {
                Log.w(TAG, "download failed", e)
                null
            }
            withContext(Dispatchers.Main) {
                if (activity.isFinishing || activity.isDestroyed) return@withContext
                if (file == null) {
                    Toast.makeText(activity, "更新下载失败", Toast.LENGTH_LONG).show()
                } else {
                    install(activity, file)
                }
            }
        }
    }

    private fun install(activity: Activity, apk: File) {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(PREF_PENDING, apk.absolutePath).apply()
            Toast.makeText(activity, "请允许 JiLu 安装应用，然后返回继续", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.packageName)
            )
            activity.startActivity(intent)
            return
        }

        val uri = FileProvider.getUriForFile(activity, "${BuildConfig.APPLICATION_ID}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "no installer", e)
            Toast.makeText(activity, "没有可用的安装程序", Toast.LENGTH_LONG).show()
        }
    }

    private fun fetchLatest(): ReleaseInfo? {
        return try {
            fetchFromApi()
        } catch (e: Exception) {
            Log.w(TAG, "api failed, fallback", e)
            fetchFromPage()
        }
    }

    private fun fetchFromApi(): ReleaseInfo {
        val connection = URL(API_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 20000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "JiLu-Updater")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            val json = JSONObject(connection.inputStream.readBytes().toString(Charsets.UTF_8))
            val tag = json.optString("tag_name", "")
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url", null)
                        break
                    }
                }
            }
            if (tag.isEmpty() || apkUrl == null) {
                throw IllegalStateException("no apk asset")
            }
            return ReleaseInfo(tag, apkUrl, versionCodeFromTag(tag))
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchFromPage(): ReleaseInfo {
        val connection = URL(LATEST_PAGE_URL).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 20000
        connection.readTimeout = 20000
        connection.setRequestProperty("User-Agent", "JiLu-Updater")
        try {
            connection.responseCode
            val finalUrl = connection.url.toString()
            val index = finalUrl.indexOf("/tag/")
            if (index < 0) throw IllegalStateException("no tag")
            val tag = finalUrl.substring(index + 5)
            val url = "https://github.com/$OWNER/$REPO/releases/download/$tag/JiLu-$tag.apk"
            return ReleaseInfo(tag, url, versionCodeFromTag(tag))
        } finally {
            connection.disconnect()
        }
    }

    private fun download(context: Context, url: String): File {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("no cache dir")
        val target = File(dir, "update.apk")
        if (target.exists() && !target.delete()) throw IllegalStateException("cannot replace apk")

        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.setRequestProperty("User-Agent", "JiLu-Updater")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            }
        } finally {
            connection.disconnect()
        }

        val info = context.packageManager.getPackageArchiveInfo(target.absolutePath, 0)
            ?: run {
                target.delete()
                throw IllegalStateException("not an apk")
            }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        if (code <= BuildConfig.VERSION_CODE) {
            target.delete()
            throw IllegalStateException("not newer")
        }
        return target
    }

    private fun versionCodeFromTag(tag: String): Long {
        val version = tag.removePrefix("v").removePrefix("V")
        val parts = version.split(".")
        val major = parts.getOrNull(0)?.toLongOrNull() ?: 0
        val minor = parts.getOrNull(1)?.toLongOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toLongOrNull() ?: 0
        return major * 10000 + minor * 1000 + patch
    }

    private data class ReleaseInfo(val tag: String, val apkUrl: String, val versionCode: Long)
}
