package dev.blazelight.p4oc.core.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleCoroutineScope
import dev.blazelight.p4oc.BuildConfig
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.core.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Checks the latest GitHub release of [BuildConfig.UPDATE_REPO] and offers to install a newer APK.
 *
 * Release APKs are named `opencode-mobile-<versionCode>.apk`; the number is compared with
 * [BuildConfig.VERSION_CODE]. Builds with an empty UPDATE_REPO (debug, Play) never check.
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private val APK_NAME = Regex("""opencode-mobile-(\d+)\.apk""")

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private data class Release(val versionName: String, val versionCode: Int, val apkUrl: String)

    fun checkOnLaunch(activity: Activity, scope: LifecycleCoroutineScope) {
        if (BuildConfig.UPDATE_REPO.isEmpty()) return
        scope.launch {
            val release = try {
                withContext(Dispatchers.IO) { fetchLatest() }
            } catch (e: IOException) {
                AppLog.w(TAG, "Update check failed", e)
                null
            } catch (e: org.json.JSONException) {
                AppLog.w(TAG, "Update check: bad response", e)
                null
            }
            if (release != null && release.versionCode > BuildConfig.VERSION_CODE && !activity.isFinishing) {
                AlertDialog.Builder(activity)
                    .setTitle(R.string.update_title)
                    .setMessage(activity.getString(R.string.update_message, release.versionName, BuildConfig.VERSION_NAME))
                    .setPositiveButton(R.string.update_install) { _, _ -> download(activity, scope, release) }
                    .setNegativeButton(R.string.update_later, null)
                    .show()
            }
        }
    }

    private fun fetchLatest(): Release? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body.string())
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val match = APK_NAME.matchEntire(asset.getString("name")) ?: continue
                return Release(
                    versionName = json.getString("tag_name").removePrefix("v"),
                    versionCode = match.groupValues[1].toInt(),
                    apkUrl = asset.getString("browser_download_url"),
                )
            }
        }
        return null
    }

    private fun download(activity: Activity, scope: LifecycleCoroutineScope, release: Release) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(activity, R.string.update_allow_install, Toast.LENGTH_LONG).show()
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
            )
            return
        }
        Toast.makeText(activity, R.string.update_downloading, Toast.LENGTH_SHORT).show()
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) { downloadApk(activity, release.apkUrl) }
            } catch (e: IOException) {
                AppLog.w(TAG, "Update download failed", e)
                null
            }
            if (file == null) {
                Toast.makeText(activity, R.string.update_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
            activity.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun downloadApk(activity: Activity, url: String): File? {
        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "update.apk")
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return null
            target.outputStream().use { out -> response.body.byteStream().copyTo(out) }
        }
        return target
    }
}
