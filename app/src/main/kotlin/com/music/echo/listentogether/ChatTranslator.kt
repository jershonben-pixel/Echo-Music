package echo.music.iad1tya.listentogether

import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * On-device translation for Listen Together chat messages.
 *
 * Each phone translates incoming messages into its own system language using
 * ML Kit, so no API key, account or server change is needed. The language
 * models are downloaded once (Wi-Fi only) and translation then works offline.
 *
 * Every failure (no Play services, model download failed, unsupported
 * language, ...) returns null so the caller simply shows the original
 * message — translation must never crash the chat or show an error.
 */
object ChatTranslator {

  private val languageIdentifier = LanguageIdentification.getClient()

  /** Translators cached per (source, target) pair, bounded to avoid leaks. */
  private val translators = LinkedHashMap<Pair<String, String>, Translator>()
  private const val MAX_CACHED_TRANSLATORS = 8

  /** Translated results cached per (text, source, target). */
  private val translationCache = ConcurrentHashMap<Triple<String, String, String>, String>()
  private const val MAX_CACHED_TRANSLATIONS = 200

  /**
   * Translates [text] into [targetLanguageTag] (a BCP-47 tag such as "es" or
   * the phone's [Locale.getDefault] language). Returns the translated text,
   * or null when no translation is needed or possible.
   */
  suspend fun translate(text: String, targetLanguageTag: String): String? {
    if (text.isBlank()) return null
    return try {
      val target = TranslateLanguage.fromLanguageTag(targetLanguageTag) ?: return null

      val sourceTag = identifyLanguage(text) ?: return null
      val source = TranslateLanguage.fromLanguageTag(sourceTag) ?: return null
      if (source == target) return null

      val cacheKey = Triple(text, source, target)
      translationCache[cacheKey]?.let { return it }

      val translator = getTranslator(source, target)
      translator.downloadModelIfNeeded(
        com.google.mlkit.common.model.DownloadConditions.Builder().requireWifi().build(),
      ).await()
      val translated = translator.translate(text).await()

      if (translationCache.size >= MAX_CACHED_TRANSLATIONS) translationCache.clear()
      translationCache[cacheKey] = translated
      translated
    } catch (_: Exception) {
      null
    }
  }

  /** Identifies the language of [text], or null when it cannot be determined. */
  private suspend fun identifyLanguage(text: String): String? {
    return try {
      val tag = languageIdentifier.identifyLanguage(text).await()
      // ML Kit returns "und" when the language cannot be determined.
      if (tag == "und") null else tag
    } catch (_: Exception) {
      null
    }
  }

  @Synchronized
  private fun getTranslator(source: String, target: String): Translator {
    val key = source to target
    translators[key]?.let { return it }
    val translator =
      Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
      )
    if (translators.size >= MAX_CACHED_TRANSLATORS) {
      val oldest = translators.entries.firstOrNull()
      if (oldest != null) {
        translators.remove(oldest.key)
        runCatching { oldest.value.close() }
      }
    }
    translators[key] = translator
    return translator
  }

  private suspend fun <T> Task<T>.await(): T =
    suspendCancellableCoroutine { continuation ->
      addOnSuccessListener { result -> continuation.resume(result) }
      addOnFailureListener { error -> continuation.resumeWithException(error) }
      addOnCanceledListener { continuation.cancel() }
    }
}
