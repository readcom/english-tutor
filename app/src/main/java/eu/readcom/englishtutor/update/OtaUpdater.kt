package eu.readcom.englishtutor.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import eu.readcom.englishtutor.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.Inet6Address
import java.util.concurrent.TimeUnit

@Serializable
data class OtaManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String = ""
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val manifest: OtaManifest) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * In-App OTA Updater pro osobní APK hostované na readcom.eu (nebo jakémkoliv HTTPS endpointu).
 * Stáhne version.json, porovná versionCode, stáhne APK do cache a spustí nativní instalátor.
 */
class OtaUpdater {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String) =
                Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
        })
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(manifestUrl: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (manifestUrl.isBlank()) {
            return@withContext UpdateCheckResult.Error("Update URL není nastaveno.")
        }
        try {
            val req = Request.Builder()
                .url(manifestUrl.trim())
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("Server vrátil HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val manifest = json.decodeFromString(OtaManifest.serializer(), body)
                if (manifest.versionCode > BuildConfig.VERSION_CODE) {
                    UpdateCheckResult.UpdateAvailable(manifest)
                } else {
                    UpdateCheckResult.UpToDate("${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Chyba kontroly: ${e.message}")
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(apkUrl.trim()).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Stažení selhalo (HTTP ${resp.code})"))
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Prázdná odpověď"))
                val totalBytes = body.contentLength()

                val otaDir = File(context.cacheDir, "ota").apply { mkdirs() }
                val apkFile = File(otaDir, "EnglishTutor-update.apk")

                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            copied += read
                            if (totalBytes > 0) {
                                onProgress(((copied * 100) / totalBytes).toInt().coerceIn(0, 100))
                            }
                        }
                    }
                }

                // Spustit nativní Android instalátor přes FileProvider
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
