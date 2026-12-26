package echo.music.iad1tya.utils

import android.content.Context
import java.io.File
import timber.log.Timber

/**
 * Limpieza automática y silenciosa de caché.
 *
 * Si la caché total de la app llega a [MAX_CACHE_BYTES] (1.6 GB), se borra su
 * contenido sin avisar al usuario, para que la reproducción no se quede en
 * "cargando" por una caché demasiado grande o dañada.
 *
 * Solo se toca caché regenerable:
 * - cacheDir (incluye la caché de imágenes de Coil)
 * - externalCacheDir
 * - filesDir/exoplayer (caché de reproducción de Media3/ExoPlayer)
 *
 * Nunca se toca filesDir/download (descargas guardadas por el usuario), la
 * base de datos, DataStore ni la sesión.
 *
 * Se ejecuta de forma síncrona al arrancar, en el proceso principal y antes
 * de cualquier reproducción: en ese momento todavía no se abrió el
 * SimpleCache de ExoPlayer ni hay una canción sonando, así que borrar no
 * puede cortar la música. El conteo se detiene en cuanto se alcanza el
 * límite, por lo que el arranque normal solo recorre metadatos de archivos.
 * La limpieza completa ocurre únicamente cuando se supera el límite.
 */
object CacheAutoCleaner {

  /** 1.6 GB en bytes. */
  const val MAX_CACHE_BYTES: Long = (1.6 * 1024 * 1024 * 1024).toLong()

  fun cleanIfNeeded(context: Context) {
    try {
      val dirs = cacheDirs(context)
      var total = 0L
      for (dir in dirs) {
        total += sizeOf(dir, MAX_CACHE_BYTES - total)
        if (total >= MAX_CACHE_BYTES) break
      }
      if (total < MAX_CACHE_BYTES) return

      Timber.i("CacheAutoCleaner: caché >= 1.6 GB, limpiando en silencio")
      for (dir in dirs) {
        deleteContents(dir)
      }
    } catch (e: Exception) {
      // Silencio total: la limpieza nunca debe impedir que la app arranque.
      Timber.w(e, "CacheAutoCleaner: no se pudo limpiar la caché")
    }
  }

  private fun cacheDirs(context: Context): List<File> =
    listOfNotNull(
      context.cacheDir,
      context.externalCacheDir,
      // Caché de reproducción (ver providePlayerCache en AppModule).
      // OJO: no incluir filesDir/download, ahí viven las descargas del usuario.
      context.filesDir?.resolve("exoplayer"),
    )

  /** Suma tamaños recorriendo [dir]; se detiene al llegar a [limit]. */
  private fun sizeOf(dir: File, limit: Long): Long {
    if (limit <= 0 || !dir.exists()) return 0L
    var total = 0L
    val stack = ArrayDeque<File>()
    stack.add(dir)
    while (stack.isNotEmpty()) {
      val file = stack.removeLast()
      val children = if (file.isDirectory) file.listFiles() else null
      if (children != null) {
        for (child in children) stack.add(child)
      } else {
        total += file.length()
        if (total >= limit) return total
      }
    }
    return total
  }

  /** Borra el contenido de [dir] conservando el directorio raíz. */
  private fun deleteContents(dir: File) {
    if (!dir.exists()) return
    val rootPath = dir.canonicalPath
    dir.listFiles()?.forEach { child ->
      try {
        // Seguridad: nunca salir del directorio de caché (enlaces, rutas raras).
        if (child.canonicalPath.startsWith(rootPath + File.separator)) {
          child.deleteRecursively()
        }
      } catch (e: Exception) {
        Timber.w(e, "CacheAutoCleaner: no se pudo borrar ${child.name}")
      }
    }
  }
}
