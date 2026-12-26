package echo.music.iad1tya.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.MusicService
import echo.music.iad1tya.playback.queues.YouTubeQueue
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Escucha por voz siempre activa de DJ Capuchino Music.
 *
 * Solo funciona si el usuario la autoriza en Ajustes. Al autorizarla queda
 * prendida, con notificación visible, hasta que el usuario la apague desde
 * el interruptor, desde la notificación o diciendo "Capuchino, apágate".
 * La frase de activación es "Capuchino" (también "oye Capuchino"): sin
 * decir Capuchino no se ejecuta ningún comando. La voz de respuesta la
 * elige el usuario en Ajustes: hombre, mujer o perruno.
 * El audio solo lo procesa el reconocedor de voz de Android; la app no
 * envía audio a ningún servidor propio.
 */
object VoiceListenPrefs {
  private const val PREFS = "dj_capuchino"
  private const val KEY_ENABLED = "dj_voice_always_on"
  private const val KEY_VOICE = "dj_voice_style"
  const val VOICE_HOMBRE = "hombre"
  const val VOICE_MUJER = "mujer"
  const val VOICE_PERRUNO = "perruno"

  fun isEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

  fun setEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putBoolean(KEY_ENABLED, enabled).apply()
  }

  fun voiceStyle(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_VOICE, VOICE_PERRUNO) ?: VOICE_PERRUNO

  fun setVoiceStyle(context: Context, style: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString(KEY_VOICE, style).apply()
  }

  fun hasMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  /** Enciende la escucha. Llamar solo con la app visible y permiso concedido. */
  fun start(context: Context) {
    setEnabled(context, true)
    val intent = Intent(context, VoiceListenService::class.java)
    runCatching { ContextCompat.startForegroundService(context, intent) }
      .onFailure { Timber.tag("VoiceListen").e(it, "No se pudo iniciar la escucha por voz") }
  }

  fun stop(context: Context) {
    setEnabled(context, false)
    runCatching { context.stopService(Intent(context, VoiceListenService::class.java)) }
  }

  /** Si el usuario la dejó prendida y el permiso sigue, vuelve a encenderla. */
  fun ensureRunning(context: Context) {
    if (!isEnabled(context)) return
    if (!hasMicPermission(context)) {
      setEnabled(context, false)
      return
    }
    val intent = Intent(context, VoiceListenService::class.java)
    runCatching { ContextCompat.startForegroundService(context, intent) }
      .onFailure { Timber.tag("VoiceListen").e(it, "No se pudo reanudar la escucha por voz") }
  }
}

class VoiceListenService : Service() {

  private val handler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(Dispatchers.Main + Job())
  private var recognizer: SpeechRecognizer? = null
  private var listening = false
  private var speaking = false
  private var destroyed = false
  private var awaitingCommandUntil = 0L
  private var musicService: MusicService? = null
  private var bound = false
  private var savedVolume: Float? = null

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var pendingSpeech: String? = null
  private var utteranceSeq = 0

  private val musicConnection = object : ServiceConnection {
    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
      if (service is MusicService.MusicBinder) musicService = service.service
    }

    override fun onServiceDisconnected(name: ComponentName?) {
      musicService = null
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    if (!VoiceListenPrefs.hasMicPermission(this)) {
      VoiceListenPrefs.setEnabled(this, false)
      stopSelf()
      return
    }
    startAsForeground()
    runCatching {
      bindService(Intent(this, MusicService::class.java), musicConnection, BIND_AUTO_CREATE)
      bound = true
    }.onFailure { Timber.tag(TAG).e(it, "No se pudo enlazar MusicService") }
    initTts()
    initRecognizer()
    scheduleListen(600L)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      VoiceListenPrefs.setEnabled(this, false)
      stopSelf()
      return START_NOT_STICKY
    }
    if (!VoiceListenPrefs.hasMicPermission(this)) {
      VoiceListenPrefs.setEnabled(this, false)
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  override fun onDestroy() {
    destroyed = true
    handler.removeCallbacksAndMessages(null)
    runCatching { recognizer?.stopListening() }
    runCatching { recognizer?.destroy() }
    recognizer = null
    restoreVolume()
    runCatching { tts?.stop() }
    runCatching { tts?.shutdown() }
    tts = null
    if (bound) runCatching { unbindService(musicConnection) }
    bound = false
    musicService = null
    super.onDestroy()
  }

  private fun startAsForeground() {
    val manager = getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      manager?.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Escucha por voz", NotificationManager.IMPORTANCE_LOW)
          .apply { description = "DJ Capuchino te escucha hasta que lo apagues" },
      )
    }
    val stopIntent = PendingIntent.getService(
      this, 1,
      Intent(this, VoiceListenService::class.java).setAction(ACTION_STOP),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val openIntent = PendingIntent.getActivity(
      this, 2,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle("DJ Capuchino te escucha 🎤")
      .setContentText("Di «Capuchino» y tu pedido. Toca Apagar para dejar de escuchar.")
      .setContentIntent(openIntent)
      .addAction(0, "Apagar", stopIntent)
      .setOngoing(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .build()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun initTts() {
    tts = TextToSpeech(applicationContext) { status ->
      if (status == TextToSpeech.SUCCESS) {
        val result = tts?.setLanguage(Locale("es", "MX"))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
          tts?.setLanguage(Locale("es"))
        }
        applyVoiceStyle()
        ttsReady = true
        pendingSpeech?.let { pendingSpeech = null; speak(it) }
      }
    }
    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onStart(utteranceId: String?) {}
      override fun onDone(utteranceId: String?) = onSpeechDone()
      override fun onError(utteranceId: String?) = onSpeechDone()
      @Deprecated("Deprecated in Java")
      override fun onError(utteranceId: String?, errorCode: Int) = onSpeechDone()
      override fun onStop(utteranceId: String?, interrupted: Boolean) = onSpeechDone()
    })
  }

  private fun onSpeechDone() {
    handler.post {
      speaking = false
      restoreVolume()
      scheduleListen(500L)
    }
  }

  /**
   * Aplica la voz elegida por el usuario (hombre, mujer o perruno).
   * Busca una voz es-MX/es del género pedido según el nombre que expone el
   * motor TTS; si el motor no diferencia voces, ajusta tono y ritmo:
   * hombre grave, mujer aguda, perruno agudo y juguetón tipo perrito.
   */
  private fun applyVoiceStyle() {
    val engine = tts ?: return
    val style = VoiceListenPrefs.voiceStyle(this)
    val spanish = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
      .filter { it.locale?.language.equals("es", ignoreCase = true) }
    fun genderOf(name: String): String? {
      val n = name.lowercase(Locale.ROOT)
      return when {
        listOf("female", "woman", "mujer", "femenin").any { n.contains(it) } -> VoiceListenPrefs.VOICE_MUJER
        listOf("male", "man", "hombre", "masculin").any { n.contains(it) } -> VoiceListenPrefs.VOICE_HOMBRE
        else -> null
      }
    }
    val wanted = if (style == VoiceListenPrefs.VOICE_PERRUNO) null else style
    val chosen = wanted?.let { w ->
      spanish.firstOrNull { v ->
        genderOf(v.name + " " + v.features.joinToString(" ")) == w &&
          v.locale?.country.equals("MX", ignoreCase = true)
      } ?: spanish.firstOrNull { v ->
        genderOf(v.name + " " + v.features.joinToString(" ")) == w
      }
    }
    if (chosen != null) runCatching { engine.voice = chosen }
    when (style) {
      VoiceListenPrefs.VOICE_HOMBRE -> { engine.setPitch(0.85f); engine.setSpeechRate(0.95f) }
      VoiceListenPrefs.VOICE_MUJER -> { engine.setPitch(1.2f); engine.setSpeechRate(1.0f) }
      else -> { engine.setPitch(1.65f); engine.setSpeechRate(1.12f) }
    }
  }

  private fun speak(rawText: String) {
    val text = if (
      VoiceListenPrefs.voiceStyle(this) == VoiceListenPrefs.VOICE_PERRUNO &&
      utteranceSeq % 3 == 0 && !rawText.startsWith("¡Guau!")
    ) "¡Guau! $rawText" else rawText
    if (destroyed) return
    if (!ttsReady) {
      pendingSpeech = text
      return
    }
    speaking = true
    applyVoiceStyle()
    runCatching { recognizer?.stopListening() }
    listening = false
    duckVolume()
    val id = "dj_voice_${++utteranceSeq}"
    val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    if (result == TextToSpeech.ERROR) onSpeechDone()
    // Red de seguridad por si el TTS no avisa que terminó.
    handler.postDelayed({
      if (speaking) onSpeechDone()
    }, (text.length * 110L + 4000L).coerceAtMost(30000L))
  }

  private fun duckVolume() {
    val player = runCatching { musicService?.player }.getOrNull() ?: return
    if (savedVolume == null) {
      savedVolume = player.volume
      runCatching { player.volume = (player.volume * 0.16f).coerceIn(0.02f, 1f) }
    }
  }

  private fun restoreVolume() {
    val saved = savedVolume ?: return
    savedVolume = null
    runCatching { musicService?.player?.volume = saved }
  }

  private fun initRecognizer() {
    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
      Timber.tag(TAG).w("Reconocimiento de voz no disponible en este teléfono")
      VoiceListenPrefs.setEnabled(this, false)
      stopSelf()
      return
    }
    recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
      setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { listening = true }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { listening = false }
        override fun onError(error: Int) {
          listening = false
          if (destroyed || speaking) return
          when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
              VoiceListenPrefs.setEnabled(this@VoiceListenService, false)
              stopSelf()
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> scheduleListen(1400L)
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleListen(450L)
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER -> scheduleListen(2500L)
            else -> scheduleListen(1200L)
          }
        }
        override fun onResults(results: Bundle?) {
          listening = false
          if (destroyed || speaking) return
          val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull().orEmpty()
          if (heard.isNotBlank()) handleHeard(heard)
          if (!destroyed && !speaking) scheduleListen(400L)
        }
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
      })
    }
  }

  private fun scheduleListen(delayMs: Long) {
    if (destroyed) return
    handler.postDelayed({ startListening() }, delayMs)
  }

  private fun startListening() {
    if (destroyed || listening || speaking) return
    if (!VoiceListenPrefs.hasMicPermission(this)) {
      VoiceListenPrefs.setEnabled(this, false)
      stopSelf()
      return
    }
    val rec = recognizer ?: return
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-MX")
      putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
      putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
      putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
      putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
    }
    runCatching { rec.startListening(intent) }
      .onFailure {
        listening = false
        scheduleListen(1500L)
      }
  }

  private fun normalize(text: String): String {
    val map = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'ñ' to 'n')
    return text.lowercase(Locale("es", "MX")).map { map[it] ?: it }.joinToString("")
      .replace(Regex("[^a-z0-9 ]"), " ")
      .replace(Regex("\\s+"), " ").trim()
  }

  private fun handleHeard(raw: String) {
    val text = normalize(raw)
    if (text.isBlank()) return
    // Solo responde si le dicen "Capuchino": sin eso no ejecuta nada,
    // ni siquiera el apagado (salvo la continuación inmediata tras
    // decir "Capuchino" a secas, que entra por awaitingCommandUntil).
    val wakeEarly = WAKE_PHRASES.firstOrNull { text.contains(it) }
    if (wakeEarly != null && isOffCommand(text)) {
      VoiceListenPrefs.setEnabled(this, false)
      speak("Listo, dejo de escuchar. Hasta luego.")
      handler.postDelayed({ stopSelf() }, 2600L)
      return
    }
    val wake = WAKE_PHRASES.firstOrNull { text.contains(it) }
    if (wake != null) {
      val command = text.substringAfter(wake).trim()
        .removePrefix("por favor").trim()
      if (command.isBlank()) {
        awaitingCommandUntil = System.currentTimeMillis() + 9000L
        speak("Dime, te escucho.")
      } else {
        awaitingCommandUntil = 0L
        handleCommand(command)
      }
      return
    }
    if (System.currentTimeMillis() < awaitingCommandUntil) {
      awaitingCommandUntil = 0L
      handleCommand(text)
    }
    // Sin frase de activación se ignora: puede ser la letra de la canción o una plática.
  }

  private fun isOffCommand(text: String): Boolean =
    text.contains("deja de escuchar") ||
      text.contains("apaga dj capuchino") ||
      text.contains("apagate") ||
      text.contains("apaga la escucha") ||
      text.contains("deten la escucha")

  private fun handleCommand(text: String) {
    val player = runCatching { musicService?.player }.getOrNull()
    when {
      text.contains("que cancion es") || text.contains("quien canta") ||
        text.contains("como se llama") || text.contains("que esta sonando") -> {
        val meta = player?.currentMediaItem?.mediaMetadata
        val title = meta?.title?.toString()
        val artist = meta?.artist?.toString()
        if (title.isNullOrBlank()) speak("Todavía no hay ninguna canción sonando.")
        else speak(
          if (artist.isNullOrBlank()) "Esta canción es $title."
          else "Esta canción es $title, de $artist.",
        )
      }
      text == "pausa" || text.startsWith("pausa ") || text.contains("pausa la") ||
        text == "para" || text == "deten" -> {
        player?.pause(); speak("Listo, pausé la canción.")
      }
      text == "sigue" || text == "continua" || text == "reanuda" ||
        text.contains("sigue la") || text.contains("continua la") -> {
        player?.play(); speak("Claro, sigue la música.")
      }
      text.contains("siguiente") -> { player?.seekToNextMediaItem(); speak("Va, la siguiente.") }
      text.contains("anterior") -> { player?.seekToPreviousMediaItem(); speak("Va, la anterior.") }
      text.contains("sube") && text.contains("volumen") -> {
        player?.let { it.volume = (it.volume + 0.2f).coerceIn(0f, 1f) }
        speak("Listo, subí el volumen.")
      }
      text.contains("baja") && text.contains("volumen") -> {
        player?.let { it.volume = (it.volume - 0.2f).coerceIn(0f, 1f) }
        speak("Listo, bajé el volumen.")
      }
      text.contains("silencio") || text.contains("silencia") -> {
        player?.let { savedVolume = it.volume; it.volume = 0f }
        speak("Listo, silencio.")
      }
      text == "hola" || text.startsWith("hola ") ->
        speak("¡Hola! Soy DJ Capuchino. Dime qué canción pongo.")
      text.contains("gracias") -> speak("Con gusto. Aquí sigo escuchando.")
      else -> {
        val prefixes = listOf(
          "ponme la cancion", "pon la cancion", "ponme el tema", "pon el tema",
          "quiero escuchar", "reproduce la cancion", "reproduce", "reproducir",
          "busca la cancion", "buscar", "busca", "ponme", "pon", "toca", "escucha",
        )
        val prefix = prefixes.firstOrNull { text == it || text.startsWith("$it ") }
        when {
          prefix != null -> playQuery(text.removePrefix(prefix).trim().removePrefix("de ").trim())
          text.split(" ").size >= 2 -> playQuery(text)
          else -> speak("Perdón, no te entendí. Dime, por ejemplo: Capuchino, pon una canción.")
        }
      }
    }
  }

  private fun playQuery(query: String) {
    if (query.isBlank()) {
      awaitingCommandUntil = System.currentTimeMillis() + 9000L
      speak("Claro, ¿qué canción o artista quieres que ponga?")
      return
    }
    scope.launch {
      runCatching {
        val result = withContext(Dispatchers.IO) {
          YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow()
        }
        val songs = result.items.filterIsInstance<SongItem>()
        val words = normalize(query).split(" ").filter { it.length > 2 }
        val song = songs.firstOrNull { item ->
          val hay = normalize(item.title + " " + item.artists.joinToString(" ") { it.name })
          words.isNotEmpty() && words.all { hay.contains(it) }
        } ?: songs.firstOrNull()
        if (song == null) {
          speak("Perdón, no encontré $query.")
        } else {
          musicService?.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
          val by = song.artists.joinToString(", ") { it.name }
          speak(if (by.isBlank()) "Claro, pongo ${song.title}." else "Claro, pongo ${song.title}, de $by.")
        }
      }.onFailure {
        Timber.tag(TAG).e(it, "Error buscando por voz: $query")
        speak("Perdón, no pude buscar eso ahorita. Revisa tu conexión.")
      }
    }
  }

  companion object {
    private const val TAG = "VoiceListen"
    private const val CHANNEL_ID = "dj_voice_listen"
    private const val NOTIFICATION_ID = 4711
    const val ACTION_STOP = "echo.music.iad1tya.voice.STOP_LISTENING"
    private val WAKE_PHRASES = listOf(
      "oye dj capuchino", "oye capuchino", "dj capuchino", "capuchino",
    )
  }
}
