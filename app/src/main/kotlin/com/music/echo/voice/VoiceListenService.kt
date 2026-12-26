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
      text.contains("que hora es") || text == "la hora" -> speakTime()
      text.contains("que dia es") || text.contains("que fecha es") || text.contains("dia de hoy") -> speakDate()
      text.contains("temporizador") && (text.contains("cancela") || text.contains("quita") || text.contains("deten")) -> cancelTimer()
      text.contains("cuanto falta") -> speakTimerRemaining()
      text.contains("temporizador") || text.contains("cuenta regresiva") -> startTimer(text)
      text.contains("despiertame") || text.contains("pon una alarma") || text.contains("pon la alarma") -> handleAlarm(text)
      text.contains("recuerdame") || text.contains("recordatorio") || text.contains("avisame en") -> handleReminder(text)
      text.contains("clima") || text.contains("temperatura") || text.contains("va a llover") -> handleWeather(text)
      text.contains("chiste") -> speakJoke()
      text.contains("dato curioso") || text.contains("dato interesante") -> speakFact()
      text.contains("como estas") -> speak("¡Muy bien, gracias! Con la cola moviéndose y listo para poner música. ¿Y tú?")
      text.contains("que puedes hacer") || text == "ayuda" || text.contains("que sabes hacer") -> speakHelp()
      text.contains("lista") -> handleList(text)
      text.startsWith("cuanto es") || text.startsWith("calcula") || text.contains(" a millas") ||
        text.contains(" a kilometros") || text.contains(" a fahrenheit") || text.contains(" a libras") ||
        text.contains(" a pies") -> {
        if (!handleCalculator(text)) speak("Perdón, no entendí la cuenta. Dime, por ejemplo: cuánto es 15 por 4.")
      }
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


  // ---------- Funciones tipo asistente (hora, temporizador, clima, lista…) ----------

  private val numberWords = mapOf(
    "cero" to 0.0, "un" to 1.0, "una" to 1.0, "uno" to 1.0, "dos" to 2.0, "tres" to 3.0,
    "cuatro" to 4.0, "cinco" to 5.0, "seis" to 6.0, "siete" to 7.0, "ocho" to 8.0,
    "nueve" to 9.0, "diez" to 10.0, "once" to 11.0, "doce" to 12.0, "trece" to 13.0,
    "catorce" to 14.0, "quince" to 15.0, "dieciseis" to 16.0, "diecisiete" to 17.0,
    "dieciocho" to 18.0, "diecinueve" to 19.0, "veinte" to 20.0, "veintiuno" to 21.0,
    "veintidos" to 22.0, "veintitres" to 23.0, "veinticuatro" to 24.0, "veinticinco" to 25.0,
    "treinta" to 30.0, "cuarenta" to 40.0, "cincuenta" to 50.0, "sesenta" to 60.0,
    "setenta" to 70.0, "ochenta" to 80.0, "noventa" to 90.0, "cien" to 100.0,
    "ciento" to 100.0, "media" to 0.5, "medio" to 0.5,
  )

  private fun parseNumber(token: String): Double? =
    token.replace(',', '.').toDoubleOrNull() ?: numberWords[token]

  /** Busca la primera cantidad (dígitos o palabra) en el texto. */
  private fun firstNumber(text: String): Double? =
    text.split(" ").firstNotNullOfOrNull { parseNumber(it) }

  private fun formatNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale("es", "MX"), "%.2f", value).trimEnd('0').trimEnd('.', ',')

  private fun speakTime() {
    val now = java.util.Calendar.getInstance()
    var hour = now.get(java.util.Calendar.HOUR)
    if (hour == 0) hour = 12
    val minute = now.get(java.util.Calendar.MINUTE)
    val ampm = if (now.get(java.util.Calendar.AM_PM) == java.util.Calendar.AM) "de la mañana" else "de la tarde"
    speak(
      if (minute == 0) "Son las $hour en punto $ampm."
      else "Son las $hour y $minute $ampm.",
    )
  }

  private fun speakDate() {
    val format = java.text.SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es", "MX"))
    speak("Hoy es ${format.format(java.util.Date())}.")
  }

  private var timerEndAt = 0L
  private var timerRunnable: Runnable? = null

  private fun startTimer(text: String) {
    val amount = firstNumber(text)
    if (amount == null || amount <= 0) {
      speak("Claro, ¿de cuánto tiempo pongo el temporizador? Por ejemplo: 5 minutos.")
      return
    }
    val millis = when {
      text.contains("hora") -> (amount * 3600_000).toLong()
      text.contains("segundo") -> (amount * 1000).toLong()
      else -> (amount * 60_000).toLong() // minutos por defecto
    }
    cancelTimer(silent = true)
    timerEndAt = System.currentTimeMillis() + millis
    val runnable = Runnable {
      timerEndAt = 0L
      beep()
      speak("¡Tiempo! Tu temporizador terminó.")
      notifyAlert("⏰ Temporizador", "Tu temporizador de DJ Capuchino terminó.")
    }
    timerRunnable = runnable
    handler.postDelayed(runnable, millis)
    val unit = when {
      text.contains("hora") -> if (amount == 1.0) "hora" else "horas"
      text.contains("segundo") -> "segundos"
      else -> if (amount == 1.0) "minuto" else "minutos"
    }
    speak("Listo, temporizador de ${formatNumber(amount)} $unit.")
  }

  private fun cancelTimer(silent: Boolean = false) {
    timerRunnable?.let { handler.removeCallbacks(it) }
    timerRunnable = null
    val had = timerEndAt > 0L
    timerEndAt = 0L
    if (!silent) speak(if (had) "Listo, cancelé el temporizador." else "No tienes ningún temporizador activo.")
  }

  private fun speakTimerRemaining() {
    val remaining = timerEndAt - System.currentTimeMillis()
    if (timerEndAt == 0L || remaining <= 0) {
      speak("No tienes ningún temporizador activo.")
      return
    }
    val totalSeconds = remaining / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    speak(
      when {
        minutes >= 60 -> "Faltan ${minutes / 60} horas y ${minutes % 60} minutos."
        minutes > 0 -> "Faltan $minutes minutos y $seconds segundos."
        else -> "Faltan $seconds segundos."
      },
    )
  }

  private fun beep() {
    runCatching {
      val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 90)
      tone.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
      handler.postDelayed({ runCatching { tone.release() } }, 1200L)
    }
  }

  private fun notifyAlert(title: String, body: String) {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      manager.createNotificationChannel(
        NotificationChannel(ALERT_CHANNEL_ID, "Avisos de DJ Capuchino", NotificationManager.IMPORTANCE_HIGH)
          .apply { description = "Temporizadores, alarmas y recordatorios por voz" },
      )
    }
    val openIntent = PendingIntent.getActivity(
      this, 7, Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setContentIntent(openIntent)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .build()
    runCatching { manager.notify((System.currentTimeMillis() % 100000).toInt() + 5000, notification) }
  }

  /** Programa alarma/recordatorio local con AlarmManager (exacta si el sistema lo permite). */
  private fun scheduleAlarm(triggerAt: Long, title: String, body: String) {
    val alarmManager = getSystemService(android.app.AlarmManager::class.java) ?: return
    val intent = Intent(this, VoiceAlarmReceiver::class.java).apply {
      putExtra(VoiceAlarmReceiver.EXTRA_TITLE, title)
      putExtra(VoiceAlarmReceiver.EXTRA_BODY, body)
    }
    val pending = PendingIntent.getBroadcast(
      this, (triggerAt % 100000).toInt() + 9000, intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
      runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
    runCatching {
      if (canExact) {
        alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerAt, pending)
      } else {
        alarmManager.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerAt, pending)
      }
    }.onFailure {
      runCatching {
        alarmManager.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerAt, pending)
      }
    }
  }

  /** Interpreta "a las 7", "a las 7 30", "a las 7 de la noche" → próxima ocurrencia. */
  private fun parseClockTime(text: String): Long? {
    val match = Regex("a las? ([a-z0-9]+)(?: y ([a-z0-9]+))?").find(text) ?: return null
    var hour = parseNumber(match.groupValues[1])?.toInt() ?: return null
    val minute = match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
      ?.let { parseNumber(it)?.toInt() } ?: 0
    when {
      text.contains("de la tarde") || text.contains("de la noche") -> if (hour < 12) hour += 12
      text.contains("de la manana") || text.contains("de la madrugada") -> if (hour == 12) hour = 0
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    val cal = java.util.Calendar.getInstance().apply {
      set(java.util.Calendar.HOUR_OF_DAY, hour)
      set(java.util.Calendar.MINUTE, minute)
      set(java.util.Calendar.SECOND, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
    return cal.timeInMillis
  }

  private fun handleAlarm(text: String) {
    val triggerAt = parseClockTime(text)
    if (triggerAt == null) {
      speak("Claro, ¿a qué hora te despierto? Por ejemplo: despiértame a las 7 de la mañana.")
      return
    }
    scheduleAlarm(triggerAt, "⏰ ¡A despertar!", "Tu alarma de DJ Capuchino está sonando.")
    val format = java.text.SimpleDateFormat("h:mm a", Locale("es", "MX"))
    speak("Listo, alarma puesta para las ${format.format(java.util.Date(triggerAt))}.")
  }

  private fun handleReminder(text: String) {
    val note = text
      .replace(Regex("^(recuerdame|recordatorio|avisame)"), "")
      .replace(Regex("en [a-z0-9]+ (minutos|minuto|horas|hora|segundos)"), "")
      .replace(Regex("a las? [a-z0-9]+( y [a-z0-9]+)?( de la (manana|tarde|noche|madrugada))?"), "")
      .trim().removePrefix("que ").trim()
    val body = if (note.isBlank()) "Tu recordatorio de DJ Capuchino." else note.replaceFirstChar { it.uppercase() }
    val inMatch = Regex("en ([a-z0-9]+) (minutos|minuto|horas|hora|segundos)").find(text)
    if (inMatch != null) {
      val amount = parseNumber(inMatch.groupValues[1]) ?: 0.0
      val millis = when {
        inMatch.groupValues[2].startsWith("hora") -> (amount * 3600_000).toLong()
        inMatch.groupValues[2] == "segundos" -> (amount * 1000).toLong()
        else -> (amount * 60_000).toLong()
      }
      if (millis <= 0) { speak("Perdón, no entendí en cuánto tiempo."); return }
      scheduleAlarm(System.currentTimeMillis() + millis, "🔔 Recordatorio", body)
      speak("Listo, te recuerdo en ${formatNumber(amount)} ${inMatch.groupValues[2]}: $body")
      return
    }
    val triggerAt = parseClockTime(text)
    if (triggerAt == null) {
      speak("Claro, dime cuándo: por ejemplo, recuérdame en 10 minutos comprar leche.")
      return
    }
    scheduleAlarm(triggerAt, "🔔 Recordatorio", body)
    val format = java.text.SimpleDateFormat("h:mm a", Locale("es", "MX"))
    speak("Listo, te recuerdo a las ${format.format(java.util.Date(triggerAt))}: $body")
  }

  private fun handleWeather(text: String) {
    val city = Regex("(?:clima|tiempo|temperatura)(?: hace| hay)? en (.+)").find(text)
      ?.groupValues?.get(1)?.trim()?.removeSuffix("por favor")?.trim()
    scope.launch {
      val coords: Pair<Double, Double>?
      val placeName: String
      if (!city.isNullOrBlank()) {
        val found = withContext(Dispatchers.IO) { geocodeCity(city) }
        if (found == null) {
          speak("Perdón, no encontré la ciudad $city.")
          return@launch
        }
        coords = found.first to found.second
        placeName = found.third
      } else {
        val location = lastKnownLocation()
        if (location == null) {
          speak("Dime la ciudad, por ejemplo: Capuchino, clima en Ciudad de México. O concede el permiso de ubicación a la app.")
          return@launch
        }
        coords = location.first to location.second
        placeName = "tu zona"
      }
      val report = withContext(Dispatchers.IO) { fetchWeather(coords.first, coords.second) }
      if (report == null) speak("Perdón, no pude consultar el clima ahorita.")
      else speak("En $placeName $report")
    }
  }

  private fun lastKnownLocation(): Pair<Double, Double>? {
    val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    val manager = getSystemService(android.location.LocationManager::class.java) ?: return null
    return runCatching {
      listOf(
        android.location.LocationManager.NETWORK_PROVIDER,
        android.location.LocationManager.GPS_PROVIDER,
        android.location.LocationManager.PASSIVE_PROVIDER,
      ).firstNotNullOfOrNull { provider ->
        @Suppress("MissingPermission")
        manager.getLastKnownLocation(provider)?.let { it.latitude to it.longitude }
      }
    }.getOrNull()
  }

  private fun httpGetJson(url: String): org.json.JSONObject? = runCatching {
    val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
      connectTimeout = 8000
      readTimeout = 8000
      setRequestProperty("User-Agent", "DJCapuchinoMusic")
    }
    connection.inputStream.bufferedReader().use { org.json.JSONObject(it.readText()) }
  }.getOrNull()

  private fun geocodeCity(city: String): Triple<Double, Double, String>? {
    val encoded = java.net.URLEncoder.encode(city, "UTF-8")
    val json = httpGetJson(
      "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=es&format=json",
    ) ?: return null
    val results = json.optJSONArray("results") ?: return null
    if (results.length() == 0) return null
    val first = results.optJSONObject(0) ?: return null
    val name = first.optString("name").ifBlank { city }
    val country = first.optString("country")
    return Triple(
      first.optDouble("latitude"),
      first.optDouble("longitude"),
      if (country.isBlank()) name else "$name, $country",
    )
  }

  private fun fetchWeather(lat: Double, lon: Double): String? {
    val json = httpGetJson(
      "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=auto",
    ) ?: return null
    val current = json.optJSONObject("current") ?: return null
    val temp = current.optDouble("temperature_2m")
    val humidity = current.optInt("relative_humidity_2m", -1)
    val wind = current.optDouble("wind_speed_10m")
    val code = current.optInt("weather_code", -1)
    val condition = when (code) {
      0 -> "está despejado"
      1, 2 -> "está mayormente despejado"
      3 -> "está nublado"
      45, 48 -> "hay niebla"
      51, 53, 55 -> "hay llovizna"
      56, 57 -> "hay llovizna helada"
      61, 63, 65 -> "está lloviendo"
      66, 67 -> "hay lluvia helada"
      71, 73, 75, 77 -> "está nevando"
      80, 81, 82 -> "hay chubascos"
      85, 86 -> "hay chubascos de nieve"
      95 -> "hay tormenta"
      96, 99 -> "hay tormenta con granizo"
      else -> "así está el clima"
    }
    val extra = buildString {
      if (humidity >= 0) append(", humedad del $humidity por ciento")
      if (!wind.isNaN()) append(", viento de ${formatNumber(wind)} kilómetros por hora")
    }
    return "$condition, con ${formatNumber(temp)} grados$extra."
  }

  private var jokeIndex = 0
  private var factIndex = 0

  private fun speakJoke() {
    val jokes = listOf(
      "¿Por qué el perro DJ nunca se pierde? Porque siempre sigue el ritmo. ¡Guau!",
      "¿Qué le dice una bocina a la otra? ¡Qué buen bajo tienes!",
      "¿Por qué el capuchino fue al estudio? Para grabar su primer ladrido en estéreo.",
      "¿Cuál es el colmo de un DJ? Que se le raye el disco… y también la tarea.",
      "¿Qué hace una abeja en el gimnasio? ¡Zum-ba!",
      "¿Por qué la computadora fue al doctor? Porque tenía un virus… y no era de música.",
      "¿Qué le dice el semáforo al coche? No me mires, me estoy cambiando.",
      "¿Cuál es el animal más antiguo? La cebra, porque está en blanco y negro.",
    )
    speak(jokes[jokeIndex % jokes.size])
    jokeIndex++
  }

  private fun speakFact() {
    val facts = listOf(
      "Dato curioso: el corazón de una ballena azul late tan fuerte que se puede escuchar a kilómetros.",
      "Dato curioso: hay más combinaciones posibles en una baraja de cartas que átomos en la Tierra.",
      "Dato curioso: la miel nunca se echa a perder; se ha encontrado miel comestible de miles de años.",
      "Dato curioso: los pulpos tienen tres corazones y sangre azul.",
      "Dato curioso: el primer instrumento musical conocido es una flauta de hueso de hace unos 40 mil años.",
      "Dato curioso: tu nariz puede recordar hasta 50 mil olores diferentes.",
      "Dato curioso: en Venus un día dura más que un año.",
      "Dato curioso: los perros pueden oler sonidos… bueno, casi: escuchan frecuencias que nosotros no.",
    )
    speak(facts[factIndex % facts.size])
    factIndex++
  }

  private fun voiceList(): MutableList<String> {
    val raw = getSharedPreferences("dj_capuchino", MODE_PRIVATE)
      .getString("dj_voice_list", "").orEmpty()
    return if (raw.isBlank()) mutableListOf() else raw.split("\n").toMutableList()
  }

  private fun saveVoiceList(items: List<String>) {
    getSharedPreferences("dj_capuchino", MODE_PRIVATE).edit()
      .putString("dj_voice_list", items.joinToString("\n")).apply()
  }

  private fun handleList(text: String) {
    when {
      text.contains("borra la lista") || text.contains("vacia la lista") ||
        text.contains("limpia la lista") -> {
        saveVoiceList(emptyList())
        speak("Listo, borré tu lista.")
      }
      text.contains("que hay en mi lista") || text.contains("que tengo en la lista") ||
        text.contains("lee mi lista") || text.contains("mi lista") -> {
        val items = voiceList()
        if (items.isEmpty()) speak("Tu lista está vacía. Dime: Capuchino, agrega leche a la lista.")
        else speak("En tu lista tienes: ${items.joinToString(", ")}.")
      }
      else -> {
        val item = Regex("(?:agrega|anade|pon|apunta) (.+?) (?:a la lista|en la lista|a mi lista)$")
          .find(text)?.groupValues?.get(1)?.trim()
          ?: Regex("(?:agrega|anade|apunta) (.+)").find(text)?.groupValues?.get(1)?.trim()
        if (item.isNullOrBlank()) {
          speak("Claro, ¿qué agrego a tu lista?")
        } else {
          val items = voiceList()
          items.add(item)
          saveVoiceList(items)
          speak("Listo, agregué $item a tu lista. Tienes ${items.size} cosas.")
        }
      }
    }
  }

  private fun handleCalculator(text: String): Boolean {
    val conversion = Regex("([a-z0-9.]+) (kilometros|km|millas|grados|kilos|kilogramos|metros) a (millas|kilometros|km|fahrenheit|libras|pies)")
      .find(text)
    if (conversion != null) {
      val value = parseNumber(conversion.groupValues[1]) ?: return false
      val from = conversion.groupValues[2]
      val to = conversion.groupValues[3]
      val result = when {
        (from == "kilometros" || from == "km") && to == "millas" -> value * 0.621371
        from == "millas" && (to == "kilometros" || to == "km") -> value * 1.60934
        from == "grados" && to == "fahrenheit" -> value * 9 / 5 + 32
        (from == "kilos" || from == "kilogramos") && to == "libras" -> value * 2.20462
        from == "metros" && to == "pies" -> value * 3.28084
        else -> return false
      }
      speak("${formatNumber(value)} $from son ${formatNumber(result)} $to.")
      return true
    }
    val match = Regex("(?:cuanto es |calcula )?([a-z0-9.]+) (por|mas|menos|entre|dividido entre|x) ([a-z0-9.]+)")
      .find(text) ?: return false
    val a = parseNumber(match.groupValues[1]) ?: return false
    val b = parseNumber(match.groupValues[3]) ?: return false
    val op = match.groupValues[2]
    if ((op == "entre" || op == "dividido entre") && b == 0.0) {
      speak("Eso no se puede: no se divide entre cero.")
      return true
    }
    val result = when (op) {
      "por", "x" -> a * b
      "mas" -> a + b
      "menos" -> a - b
      else -> a / b
    }
    speak("${formatNumber(a)} $op ${formatNumber(b)} es ${formatNumber(result)}.")
    return true
  }

  private fun speakHelp() {
    speak(
      "Puedo poner música, pausar, siguiente, anterior y volumen. También decirte la hora y la fecha, " +
        "poner temporizadores, alarmas y recordatorios, decirte el clima, contar chistes y datos curiosos, " +
        "guardar tu lista de compras y hacer cuentas. Solo di Capuchino y tu pedido. " +
        "Para apagarme di: Capuchino, apágate.",
    )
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
    private const val ALERT_CHANNEL_ID = "dj_voice_alerts"
    private const val NOTIFICATION_ID = 4711
    const val ACTION_STOP = "echo.music.iad1tya.voice.STOP_LISTENING"
    private val WAKE_PHRASES = listOf(
      "oye dj capuchino", "oye capuchino", "dj capuchino", "capuchino",
    )
  }
}
