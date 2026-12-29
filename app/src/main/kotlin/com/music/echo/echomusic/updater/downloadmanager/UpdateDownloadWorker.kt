package echo.music.iad1tya.echomusic.updater.downloadmanager

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.echomusic.updater.isNewerVersion
import echo.music.iad1tya.R
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.security.MessageDigest
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class UpdateDownloadWorker(private val context: Context, workerParams: WorkerParameters) :
  CoroutineWorker(context, workerParams) {

  override suspend fun doWork(): Result =
    withContext(Dispatchers.IO) {
      val apkUrl = inputData.getString("apk_url") ?: return@withContext Result.failure()
      val version = inputData.getString("version") ?: "unknown"
      val fileSize = inputData.getString("file_size") ?: ""
      // DJ Capuchino: initialize here so the red home Update button works
      // without opening Settings > Update first (that screen was the only
      // place calling initialize, so home-button downloads always failed).
      DownloadNotificationManager.initialize(context)

      try {
        val startingNotification =
          DownloadNotificationManager.getDownloadStartingNotification(version, fileSize)
        val foregroundInfo =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
              DownloadNotificationManager.NOTIFICATION_ID,
              startingNotification,
              ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
          } else {
            ForegroundInfo(DownloadNotificationManager.NOTIFICATION_ID, startingNotification)
          }
        setForeground(foregroundInfo)
      } catch (e: Exception) {}

      // DJ Capuchino: robust download. GitHub answers the asset URL with a
      // 302 to a short-lived signed URL on release-assets.githubusercontent.com;
      // follow redirects by hand with a browser-like User-Agent (some
      // networks/edges reject the default Java agent), retry transient
      // failures a few times inside the job, and verify the byte count.
      // On final failure the apk_url goes back in the output data so the
      // UI can open the direct link in the browser as a fallback.
      var lastError: String? = null
      for (attempt in 1..MAX_ATTEMPTS) {
        try {
          val finalFile = downloadOnce(apkUrl, version)
          if (version.startsWith("nightly-r")) {
            val runNumberString = version.removePrefix("nightly-r")
            val runNumber = runNumberString.toIntOrNull()
            if (runNumber != null) {
              val sharedPreferences =
                context.getSharedPreferences("update_settings", Context.MODE_PRIVATE)
              sharedPreferences.edit().putInt("last_installed_nightly_run", runNumber).apply()
            }
          }
          // Never post a tap-to-install notification for a version that
          // is not newer than the installed one (stale/replayed job).
          if (isNewerVersion(version, BuildConfig.VERSION_NAME)) {
            DownloadNotificationManager.showDownloadComplete(version, finalFile.absolutePath)
          } else {
            DownloadNotificationManager.cancelNotification()
          }
          return@withContext Result.success(
            workDataOf("file_path" to finalFile.absolutePath, "version" to version)
          )
        } catch (e: RetryableDownloadException) {
          lastError = e.message
          Log.w(TAG, "Update download attempt $attempt failed: ${e.message}")
          if (isStopped) break
          if (attempt < MAX_ATTEMPTS) delay(attempt * 3_000L)
        } catch (e: Exception) {
          lastError = e.message
          Log.e(TAG, "Update download failed: ${e.message}", e)
          break
        }
      }

      DownloadNotificationManager.showDownloadFailed(
        version,
        lastError ?: context.getString(R.string.download_failed),
      )
      Result.failure(workDataOf("apk_url" to apkUrl))
    }

  private class RetryableDownloadException(message: String) : IOException(message)

  private suspend fun downloadOnce(apkUrl: String, version: String): File {
    val connection = openFollowingRedirects(apkUrl)
    try {
      val responseCode = connection.responseCode
      if (responseCode != HttpURLConnection.HTTP_OK) {
        throw RetryableDownloadException(
          context.getString(R.string.server_error, responseCode)
        )
      }

      val fileLength = connection.contentLengthLong
      val downloadDir =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "dj_capuchino_updates")
      if (!downloadDir.exists()) {
        downloadDir.mkdirs()
      }

      // DJ Capuchino: never download over the previous version's file and
      // never hand the installer a partial file. Each version downloads to
      // its own .part file; only a validated APK is renamed to the final
      // per-version name. Stale partials from earlier attempts are removed.
      downloadDir.listFiles()?.forEach { stale ->
        // 1.4.13.17: borrar tambien APK finales de versiones anteriores
        // (p. ej. la .15 cacheada) para que nunca se instale uno viejo.
        if (stale.name.endsWith(".part") || stale.name == "DJ-Capuchino-Music.apk" ||
          (stale.name.startsWith("DJ-Capuchino-Music-") && stale.name.endsWith(".apk"))
        ) stale.delete()
      }
      if (fileLength > 0 && downloadDir.usableSpace < fileLength + 32L * 1024 * 1024) {
        throw IOException(
          "No hay espacio suficiente en el teléfono para descargar la actualización. " +
            "Libera espacio y vuelve a tocar Actualizar."
        )
      }
      val safeVersion = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
      val isZip = apkUrl.contains("nightly.link") || apkUrl.endsWith(".zip")
      val downloadFile =
        if (isZip) File(downloadDir, "dj_capuchino_temp.zip.part")
        else File(downloadDir, "DJ-Capuchino-Music-$safeVersion.apk.part")

      var totalBytesRead: Long = 0
      connection.inputStream.use { inputStream ->
        FileOutputStream(downloadFile).use { outputStream ->
          val buffer = ByteArray(64 * 1024)
          var bytesRead: Int
          var lastProgress = -1
          var lastNotificationTime = 0L
          while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            if (isStopped) {
              if (downloadFile.exists()) downloadFile.delete()
              throw RetryableDownloadException("Download stopped")
            }
            outputStream.write(buffer, 0, bytesRead)
            totalBytesRead += bytesRead

            if (fileLength > 0) {
              val progress = (totalBytesRead.toFloat() / fileLength.toFloat() * 100).toInt()
              val currentTime = System.currentTimeMillis()
              if (progress > lastProgress && currentTime - lastNotificationTime >= 1000) {
                lastProgress = progress
                lastNotificationTime = currentTime
                val progressNotification =
                  DownloadNotificationManager.getDownloadProgressNotification(progress, version)
                val notificationManager =
                  context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as android.app.NotificationManager
                notificationManager.notify(
                  DownloadNotificationManager.NOTIFICATION_ID,
                  progressNotification,
                )
                setProgress(workDataOf("progress" to progress.toFloat() / 100f))
              }
            }
          }
          outputStream.flush()
        }
      }

      if (fileLength > 0 && totalBytesRead != fileLength) {
        if (downloadFile.exists()) downloadFile.delete()
        throw RetryableDownloadException(
          "Incomplete download: $totalBytesRead of $fileLength bytes"
        )
      }
      if (totalBytesRead == 0L) {
        if (downloadFile.exists()) downloadFile.delete()
        throw RetryableDownloadException("Empty download")
      }

      if (!isZip) {
        val finalApk = File(downloadDir, "DJ-Capuchino-Music-$safeVersion.apk")
        validateApkOrThrow(downloadFile, apkUrl, version)
        if (finalApk.exists()) finalApk.delete()
        if (!downloadFile.renameTo(finalApk)) {
          downloadFile.copyTo(finalApk, overwrite = true)
          downloadFile.delete()
        }
        return finalApk
      }

      val targetApkFile = File(downloadDir, "DJ-Capuchino-Music-$safeVersion.apk.part")
      var extracted = false
      try {
        ZipInputStream(downloadFile.inputStream()).use { zis ->
          var entry = zis.nextEntry
          while (entry != null) {
            if (!entry.isDirectory && entry.name.endsWith(".apk")) {
              FileOutputStream(targetApkFile).use { fos -> zis.copyTo(fos) }
              extracted = true
              break
            }
            entry = zis.nextEntry
          }
        }
      } finally {
        if (downloadFile.exists()) downloadFile.delete()
      }
      if (!extracted) throw IOException("Could not find APK in zip")
      validateApkOrThrow(targetApkFile, apkUrl, version)
      val finalZipApk = File(downloadDir, "DJ-Capuchino-Music-$safeVersion.apk")
      if (finalZipApk.exists()) finalZipApk.delete()
      if (!targetApkFile.renameTo(finalZipApk)) {
        targetApkFile.copyTo(finalZipApk, overwrite = true)
        targetApkFile.delete()
      }
      return finalZipApk
    } finally {
      connection.disconnect()
    }
  }


  /**
   * DJ Capuchino: a download that merely has the right byte count can still
   * be unusable on the device (truncated by a proxy, wrong file, corrupted
   * storage). Verify it really is an installable, newer DJ Capuchino APK
   * before the installer ever sees it; otherwise delete it and retry clean
   * instead of showing Android's package-parse error.
   */
  private fun validateApkOrThrow(file: File, apkUrl: String = "", version: String = "") {
    fun invalid(reason: String): Nothing {
      if (file.exists()) file.delete()
      throw RetryableDownloadException("Descarga no válida ($reason); reintentando")
    }
    if (file.length() < 10L * 1024 * 1024) invalid("archivo demasiado pequeño")
    try {
      ZipFile(file).use { zip ->
        if (zip.getEntry("AndroidManifest.xml") == null) invalid("sin AndroidManifest")
        if (zip.entries().asSequence().none { it.name.endsWith(".dex") }) invalid("sin código")
      }
    } catch (e: RetryableDownloadException) {
      throw e
    } catch (e: Exception) {
      invalid("no es un APK íntegro")
    }
    val archiveInfo =
      context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        ?: invalid("Android no pudo leer el paquete")
    if (archiveInfo.packageName != context.packageName) invalid("paquete distinto")
    val archiveVersion =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archiveInfo.longVersionCode
      else @Suppress("DEPRECATION") archiveInfo.versionCode.toLong()
    if (archiveVersion <= BuildConfig.VERSION_CODE.toLong()) {
      invalid("versión no es más nueva")
    }
    verifyAgainstGitHubDigest(file, apkUrl, version)
  }

  /**
   * 1.4.13.17: el conteo de bytes y leer el manifiesto no bastan (un
   * archivo corrupto a mitad puede pasar ambas y Android muestra
   * "error durante el analisis del paquete"). GitHub publica el
   * SHA-256 y el tamano exacto de cada asset: se comparan aqui y, si
   * no coinciden, se borra y se reintenta limpio sin abrir el
   * instalador. Si la API no responde, no se bloquea la actualizacion.
   */
  private fun verifyAgainstGitHubDigest(file: File, apkUrl: String, version: String) {
    if (apkUrl.isBlank() || version.isBlank()) return
    val assetName = apkUrl.substringAfterLast('/').substringBefore('?')
    val tag = if (version.startsWith("v")) version else "v$version"
    val expected = runCatching {
      val conn = openFollowingRedirects(
        "https://api.github.com/repos/Jershonben-pixel/Echo-Music/releases/tags/$tag"
      )
      try {
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val assets = json.optJSONArray("assets") ?: return@runCatching null
        var found: Pair<Long, String?>? = null
        for (i in 0 until assets.length()) {
          val asset = assets.getJSONObject(i)
          if (asset.optString("name") == assetName) {
            found = asset.optLong("size", -1L) to
              asset.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 }
            break
          }
        }
        found
      } finally {
        conn.disconnect()
      }
    }.getOrNull() ?: return
    val (expectedSize, expectedSha) = expected
    if (expectedSize > 0 && file.length() != expectedSize) {
      if (file.exists()) file.delete()
      throw RetryableDownloadException(
        "Descarga incompleta (${file.length()} de $expectedSize bytes); reintentando"
      )
    }
    if (expectedSha != null) {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          val read = input.read(buffer)
          if (read <= 0) break
          digest.update(buffer, 0, read)
        }
      }
      val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
      if (!actualSha.equals(expectedSha, ignoreCase = true)) {
        if (file.exists()) file.delete()
        throw RetryableDownloadException("Descarga danada (SHA-256 no coincide); reintentando")
      }
    }
  }

  private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
    var currentUrl = startUrl
    repeat(MAX_REDIRECTS) {
      val connection = URL(currentUrl).openConnection() as HttpURLConnection
      connection.requestMethod = "GET"
      connection.instanceFollowRedirects = false
      connection.connectTimeout = 20_000
      // 60s read timeout: the APK is ~195 MB, and a short stall on a
      // slow connection used to kill the whole download.
      connection.readTimeout = 60_000
      connection.setRequestProperty(
        "User-Agent",
        "Mozilla/5.0 (Linux; Android) DJCapuchinoMusic-Update",
      )
      connection.setRequestProperty("Accept", "*/*")
      connection.connect()
      val code = connection.responseCode
      if (
        code == HttpURLConnection.HTTP_MOVED_PERM ||
          code == HttpURLConnection.HTTP_MOVED_TEMP ||
          code == HttpURLConnection.HTTP_SEE_OTHER ||
          code == 307 ||
          code == 308
      ) {
        val location = connection.getHeaderField("Location")
        connection.disconnect()
        if (location.isNullOrBlank()) {
          throw RetryableDownloadException("Redirect without Location")
        }
        currentUrl = URL(URL(currentUrl), location).toString()
      } else {
        return connection
      }
    }
    throw RetryableDownloadException("Too many redirects")
  }

  companion object {
    private const val TAG = "UpdateDownload"
    private const val MAX_ATTEMPTS = 3
    private const val MAX_REDIRECTS = 6
  }
}
