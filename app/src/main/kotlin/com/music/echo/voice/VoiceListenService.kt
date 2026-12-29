package echo.music.iad1tya.voice

import android.Manifest
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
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
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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
  private const val KEY_STATUS = "dj_voice_status"
  private const val KEY_LAST_HEARD = "dj_voice_last_heard"
  private const val KEY_LAST_ERROR = "dj_voice_last_error"
  private const val KEY_USER_NAME = "capuchino_user_name"
  private const val KEY_NAME_ASKED = "capuchino_name_asked"
  const val VOICE_HOMBRE = "hombre"
  const val VOICE_MUJER = "mujer"
  const val VOICE_PERRUNO = "perruno"

  /**
   * Solo es true desde que se oye "Capuchino" hasta que el asistente
   * termina de obedecer/responder. Mientras solo escucha (sin la palabra
   * Capuchino) es false y la musica conserva su volumen normal: el
   * reconocedor pide foco de audio en cada ciclo y eso NO debe bajarla.
   */
  @Volatile
  var wakeCommandActive: Boolean = false

  fun isEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

  fun setEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putBoolean(KEY_ENABLED, enabled).apply()
  }

  // Por defecto voz de mujer; quien ya eligió otra en Ajustes conserva
  // su elección guardada (hombre/mujer/perruno).
  fun voiceStyle(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_VOICE, VOICE_MUJER) ?: VOICE_MUJER

  fun setVoiceStyle(context: Context, style: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString(KEY_VOICE, style).apply()
  }

  fun userName(context: Context): String =
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_USER_NAME, "").orEmpty().trim()
    fun setUserName(context: Context, name: String) {
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_USER_NAME, name.trim()).apply()
    }
    fun nameAsked(context: Context): Boolean =
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NAME_ASKED, false)
    fun setNameAsked(context: Context) {
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_NAME_ASKED, true).apply()
    }
    fun hasMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

  /** Estado visible de diagnóstico para Ajustes y el botón principal. */
  fun status(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_STATUS, "Apagada") ?: "Apagada"

  fun lastHeard(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_LAST_HEARD, "") ?: ""

  fun lastError(context: Context): String =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_LAST_ERROR, "") ?: ""

  fun setStatus(context: Context, status: String, lastHeard: String? = null, lastError: String? = null) {
    val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString(KEY_STATUS, status)
    if (lastHeard != null) editor.putString(KEY_LAST_HEARD, lastHeard)
    if (lastError != null) editor.putString(KEY_LAST_ERROR, lastError)
    editor.apply()
  }

  /**
   * Enciende la escucha. Llamar solo con la app visible. Sin permiso de
   * micrófono NO arranca el servicio ni finge que escucha: deja el estado
   * visible «Sin permiso de micrófono» y regresa false.
   */
  fun start(context: Context, greet: Boolean = false): Boolean {
    if (!hasMicPermission(context)) {
      setEnabled(context, false)
      setStatus(context, "Sin permiso de micrófono", lastError = "Falta el permiso de micrófono")
      return false
    }
    setEnabled(context, true)
    setStatus(context, "Encendiendo…", lastError = "")
    val intent = Intent(context, VoiceListenService::class.java)
    if (greet) intent.action = VoiceListenService.ACTION_GREET
    val started = runCatching { ContextCompat.startForegroundService(context, intent) }
      .onFailure {
        Timber.tag("VoiceListen").e(it, "No se pudo iniciar la escucha por voz")
        setStatus(context, "No se pudo encender la escucha", lastError = it.message ?: "Error al iniciar")
      }
      .isSuccess
    if (!started) setEnabled(context, false)
    return started
  }

  fun stop(context: Context) {
    setEnabled(context, false)
    setStatus(context, "Apagada")
    runCatching { context.stopService(Intent(context, VoiceListenService::class.java)) }
  }

  /** Si el usuario la dejó prendida y el permiso sigue, vuelve a encenderla. */
  fun ensureRunning(context: Context) {
    if (!isEnabled(context)) return
    if (!hasMicPermission(context)) {
      setEnabled(context, false)
      setStatus(context, "Sin permiso de micrófono", lastError = "Falta el permiso de micrófono")
      return
    }
    val intent = Intent(context, VoiceListenService::class.java)
    runCatching { ContextCompat.startForegroundService(context, intent) }
      .onFailure { Timber.tag("VoiceListen").e(it, "No se pudo reanudar la escucha por voz") }
  }
    fun hasLocationPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
		fun hasAskedFirstPermissions(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("first_permissions_asked", false)
        fun markFirstPermissionsAsked(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("first_permissions_asked", true).apply() }
        fun ensureForcedOn1312(context: Context) {
    val pr = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (!pr.getBoolean("forced_on_1312", false)) {
        pr.edit().putBoolean(KEY_ENABLED, true).putBoolean("hourly_enabled", true).putBoolean("forced_on_1312", true).putBoolean("first_permissions_asked", false).apply()
    }
}
fun isHourlyEnabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("hourly_enabled", true)
    fun setHourlyEnabled(context: Context, enabled: Boolean) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("hourly_enabled", enabled).apply() }
    fun tempUnit(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("temp_unit", "C") ?: "C"
    fun setTempUnit(context: Context, unit: String) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("temp_unit", unit).apply() }
}

class VoiceListenService : Service() {

  private val handler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(Dispatchers.Main + Job())
  private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var voskModel: org.vosk.Model? = null
    private var voskRecognizer: org.vosk.Recognizer? = null
    private var voskService: org.vosk.android.SpeechService? = null
    @Volatile private var wakeListening = false
    @Volatile private var wakePreparing = false
    @Volatile private var voskUnavailable = false
    @Volatile private var lastPrepareTry = 0L
    private var beepMuted = false
    private var silentWaitSince = 0L
    private val savedBeepVolumes = mutableMapOf<Int, Int>()
    @Volatile private var lastWakeAt = 0L
  private var speaking = false
  private var destroyed = false
  private var awaitingCommandUntil = 0L
  private var replyLang = "es"
  private var recognizerLang = "es-MX"
  private var ttsLangMissingNotified = false
  private var musicService: MusicService? = null
  private var bound = false
  private var savedVolume: Float? = null
  // Si la música sonaba (o el comando fue poner música), al terminar de
  // hablar debe seguir sonando: nunca quedarse pausada por el audio focus
  // del reconocedor/TTS. Solo pausa si el comando fue pausa/silencio/apagar.
  private var resumeMusicAfterSpeech = false
  // Comportamiento tipo Alexa pedido por Popocho: al oír «Capuchino» la
  // música se pausa mientras escucha/responde y reanuda sola al terminar;
  // si pidieron otra canción, arranca la nueva en vez de la anterior.
  private var wasPlayingBeforeCommand = false
  private var commandPauseActive = false
  private var audioFocusRequest: AudioFocusRequest? = null
  private var wakeBarkedAt = 0L
  private var consecutiveErrors = 0
  private var listenWatchdog: Runnable? = null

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
      VoiceListenPrefs.setStatus(this, "Sin permiso de micrófono", lastError = "Falta el permiso de micrófono")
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
    HourlyAnnouncer.scheduleIfEnabled(this)
    handler.postDelayed(hourlyWatchdog, 15000L)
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
      VoiceListenPrefs.setStatus(this, "Sin permiso de micrófono", lastError = "Falta el permiso de micrófono")
      stopSelf()
      return START_NOT_STICKY
    }
    if (recognizer == null) initRecognizer()
    if (intent?.action == ACTION_HOURLY) {
      announceHourly()
    } else if (intent?.action == ACTION_GREET) {
      if (VoiceListenPrefs.voiceStyle(this) == VoiceListenPrefs.VOICE_PERRUNO) bark()
      speakL("¡Hola! Ya te escucho. Di: Capuchino, pon música.", "Hi! I am listening. Say Capuchino and your request.", "Hallo! Ich höre zu. Sag Capuchino und deinen Wunsch.", "Salut ! Je t'écoute. Dis Capuchino et ta demande.", "Ciao! Ti ascolto. Di Capuchino e la tua richiesta.", "Oi! Estou ouvindo. Diga Capuchino e o seu pedido.")
    } else if (!listening && !speaking) {
      scheduleListen(300L)
    }
    return START_STICKY
  }

  override fun onDestroy() {
        destroyed = true
        runCatching { voskModel?.close() }; voskModel = null; VoiceListenPrefs.wakeCommandActive = false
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
      // Canal nuevo con importancia normal: el anterior quedó silencioso y
      // oculto en la cortina; este se ve, sin sonido ni vibración.
      manager?.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Escucha por voz", NotificationManager.IMPORTANCE_DEFAULT)
          .apply {
            description = "DJ Capuchino te escucha hasta que lo apagues"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
          },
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
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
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


  /**
   * Respaldo del anuncio cada hora: mientras la escucha esta prendida el
   * servicio vive en primer plano y revisa el reloj cada 20 segundos, asi
   * dice la hora en punto aunque el fabricante bloquee la alarma. La hora
   * se reclama una sola vez (claimHour) para no decirla doble con la alarma.
   */
  private val hourlyWatchdog = object : Runnable {
    override fun run() {
      if (destroyed) return
      val cal = java.util.Calendar.getInstance()
      if (cal.get(java.util.Calendar.MINUTE) == 0 && cal.get(java.util.Calendar.SECOND) < 50) {
        announceHourly()
      }
      handler.postDelayed(this, 20000L)
    }
  }

  /** Dice «Son las [hora]» + clima, pausando la musica y reanudando sola. */
  private fun announceHourly() {
    if (destroyed || speaking) return
    if (!VoiceListenPrefs.isHourlyEnabled(this)) return
    if (HourlyAnnouncer.inCall(this)) return
    if (!HourlyAnnouncer.claimHour(this)) return
    Thread {
      val phrase = HourlyAnnouncer.phrase(this)
      handler.post {
        if (destroyed) return@post
        pauseMusicForCommand()
        if (VoiceListenPrefs.voiceStyle(this) == VoiceListenPrefs.VOICE_PERRUNO) bark()
        speak(phrase)
      }
    }.start()
  }

  /** Pausa temporal al oír «Capuchino»: la música espera mientras escucha/responde. */
  private fun pauseMusicForCommand() {
    // Solo se llega aqui tras oir "Capuchino": ahora si baja la musica.
    VoiceListenPrefs.wakeCommandActive = true
    // 1.4.13.17: si wakeCommandActive se quedara prendido, cada ciclo
    // del reconocedor bajaria el volumen (ducking) sin parar. Vigilancia:
    // a los 25 s, si ya no habla ni espera comando, se apaga solo.
    handler.postDelayed({
      if (!speaking && System.currentTimeMillis() > awaitingCommandUntil) {
        VoiceListenPrefs.wakeCommandActive = false
        restoreVolume()
      }
    }, 25000L)
    val player = runCatching { musicService?.player }.getOrNull() ?: return
    if (!commandPauseActive) {
      wasPlayingBeforeCommand = player.isPlaying || player.playWhenReady
      commandPauseActive = true
    }
    if (player.isPlaying) runCatching { player.pause() }
  }

  /** Al terminar de responder: reanuda la misma, o la nueva si pidieron otra. */
  private fun resumeMusicAfterCommand() {
    // Dijo «Capuchino» a secas y estamos esperando el pedido: la música
    // sigue en pausa mientras escucha; si no llega pedido, reanuda sola.
    if (System.currentTimeMillis() < awaitingCommandUntil) {
      val waitMs = awaitingCommandUntil - System.currentTimeMillis() + 400L
      handler.postDelayed({
        if (System.currentTimeMillis() >= awaitingCommandUntil && !speaking) {
          resumeMusicAfterCommand()
        }
      }, waitMs)
      return
    }
    // Termino de obedecer/responder: vuelve el volumen normal y, de ahi
    // en adelante, solo escuchar ya no baja la musica.
    VoiceListenPrefs.wakeCommandActive = false
    val shouldResume = resumeMusicAfterSpeech ||
      (commandPauseActive && wasPlayingBeforeCommand)
    resumeMusicAfterSpeech = false
    commandPauseActive = false
    wasPlayingBeforeCommand = false
    if (!shouldResume) return
    handler.postDelayed({
      runCatching {
        val player = musicService?.player
        if (player != null && !player.isPlaying && player.currentMediaItem != null) {
          player.play()
        }
      }
    }, 350L)
  }

  private fun onSpeechDone() {
    handler.post {
      speaking = false
      abandonSpeechAudioFocus()
      restoreVolume()
      resumeMusicAfterCommand()
      scheduleListen(150L)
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
    val locale = when (replyLang) {
      "en" -> Locale.US
      "de" -> Locale.GERMANY
      "fr" -> Locale.FRANCE
      "it" -> Locale.ITALY
      "pt" -> Locale("pt", "BR")
      else -> Locale("es", "MX")
    }
    val langResult = engine.setLanguage(locale)
    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
      engine.setLanguage(Locale("es", "MX"))
      if (!ttsLangMissingNotified) {
        ttsLangMissingNotified = true
        handler.post {
          speak("Tu teléfono no tiene voz en ese idioma, te respondo en español.")
        }
      }
    }
    val spanish = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
      .filter { it.locale?.language.equals(replyLang, ignoreCase = true) }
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
          v.locale?.country.equals(locale.country, ignoreCase = true)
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
    // Respondiendo: solo en este momento se baja la musica.
    VoiceListenPrefs.wakeCommandActive = true
    applyVoiceStyle()
    requestSpeechAudioFocus()
    runCatching { recognizer?.stopListening() }
    listening = false
    duckVolume()
    val id = "dj_voice_${++utteranceSeq}"
    val result = BluetoothSpeech.speak(this, tts, text, id) { onSpeechDone() }
    if (result == TextToSpeech.ERROR) onSpeechDone()
    // Red de seguridad por si el TTS no avisa que terminó.
    handler.postDelayed({
      if (speaking) onSpeechDone()
    }, (text.length * 110L + 4000L).coerceAtMost(30000L))
  }

  private fun requestSpeechAudioFocus() {
    val manager = getSystemService(AudioManager::class.java) ?: return
    val attributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_MEDIA)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build()
    runCatching { tts?.setAudioAttributes(attributes) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { }
        .build()
      audioFocusRequest = request
      runCatching { manager.requestAudioFocus(request) }
    }
  }

  private fun abandonSpeechAudioFocus() {
    val manager = getSystemService(AudioManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { req -> runCatching { manager.abandonAudioFocusRequest(req) } }
    }
    audioFocusRequest = null
  }

  private fun duckVolume() {
    val player = runCatching { musicService?.player }.getOrNull() ?: return
    if (savedVolume == null) {
      savedVolume = player.volume.coerceAtLeast(0.5f) // restaurarVolumenSeguro1311: no guardar un volumen ya bajado
      runCatching { player.volume = (player.volume * 0.16f).coerceIn(0.02f, 1f) }
    }
  }

  private fun restoreVolume() {
    // restaurarVolumenSeguro1311: vuelve exacto, y se reaplica por si una notificacion lo pisa
    val saved = savedVolume ?: return
    savedVolume = null
    runCatching { musicService?.player?.volume = saved }
    for (espera in longArrayOf(700L, 1800L, 3500L)) {
        handler.postDelayed({
            if (!speaking && savedVolume == null) {
                runCatching {
                    val pl = musicService?.player
                    if (pl != null && pl.volume < saved) pl.volume = saved
                }
            }
        }, espera)
    }
}

  private fun initRecognizer() {
    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            VoiceListenPrefs.setStatus(this, "Este teléfono no tiene la otra voz compatible. Capuchino intentará con la voz sin internet: di Capuchino y tu orden.", lastError = "Sin reconocedor de voz del teléfono")
            if (voskModel != null && !voskUnavailable) startSilentWake() else prepareWakeModel()
            handler.postDelayed({ if (!destroyed) scheduleListen(1000L) }, 15000L)
            return
        }
    recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
      setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
        unmuteBeep()
          listening = true
          if (!wakePreparing) VoiceListenPrefs.setStatus(this@VoiceListenService, "Listo. Di: Capuchino, pon música.")
        }
        override fun onBeginningOfSpeech() {
          VoiceListenPrefs.setStatus(this@VoiceListenService, "Te estoy oyendo…")
        }
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { listening = false }
        override fun onError(error: Int) {
        unmuteBeep()
          listening = false
          if (destroyed || speaking) return
          consecutiveErrors++
          val message = when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Sin permiso de micrófono"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El reconocedor estaba ocupado, reintentando"
            SpeechRecognizer.ERROR_NO_MATCH -> "No entendí nada, sigo escuchando"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No oí nada, sigo escuchando"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
              "Sin conexión para reconocer la voz, reintentando"
            SpeechRecognizer.ERROR_SERVER -> "El servidor de voz falló, reintentando"
            SpeechRecognizer.ERROR_AUDIO -> "Problema con el micrófono, reintentando"
            SpeechRecognizer.ERROR_CLIENT -> "El reconocedor se cerró, reintentando"
            else -> "Error del reconocedor ($error), reintentando"
          }
          VoiceListenPrefs.setStatus(this@VoiceListenService, "Escuchando… di «Capuchino»", lastError = message)
          // Si dijo «Capuchino» (ladrido en parcial) pero no llegó el
          // comando completo, responde igual para que sepa que sí oyó.
          if (System.currentTimeMillis() - wakeBarkedAt in 1..6000 &&
            (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
          ) {
            wakeBarkedAt = 0L
            awaitingCommandUntil = System.currentTimeMillis() + 9000L
            speakL("Dime, te escucho.", "Tell me, I am listening.", "Sag es mir, ich höre zu.", "Dis-moi, je t'écoute.", "Dimmi, ti ascolto.", "Diga, estou ouvindo.")
            return
          }
          when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
              VoiceListenPrefs.setEnabled(this@VoiceListenService, false)
              VoiceListenPrefs.setStatus(this@VoiceListenService, "Sin permiso de micrófono", lastError = message)
              stopSelf()
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
              if (consecutiveErrors >= 3) recreateRecognizer()
              scheduleListen(600L)
            }
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleListen(200L)
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER -> scheduleListen(1200L)
            else -> scheduleListen(1200L)
          }
        }
        override fun onResults(results: Bundle?) {
        unmuteBeep()
          listening = false
          consecutiveErrors = 0
          if (destroyed || speaking) return
          val alternatives = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            .orEmpty().filter { it.isNotBlank() }
          // Revisa todas las alternativas, no solo la primera: a veces
          // «Capuchino» viene en la segunda o tercera opción.
          val heard = alternatives.firstOrNull { findWake(normalize(it)) != null }
            ?: alternatives.firstOrNull().orEmpty()
          if (heard.isNotBlank()) {
            VoiceListenPrefs.setStatus(
              this@VoiceListenService, "Escuchando… di «Capuchino»",
              lastHeard = heard, lastError = "",
            )
            handleHeard(heard)
          }
          if (!destroyed && !speaking) scheduleListen(150L)
        }
        override fun onPartialResults(partialResults: Bundle?) {
          if (destroyed || speaking) return
          val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull().orEmpty()
          if (partial.isBlank()) return
          VoiceListenPrefs.setStatus(
            this@VoiceListenService, "Te estoy oyendo…", lastHeard = partial,
          )
          // Detecta «Capuchino» en cuanto se oye, aunque la frase siga:
          // ladra de inmediato para que el usuario sepa que sí lo oyó.
          if (findWake(normalize(partial)) != null &&
            System.currentTimeMillis() - wakeBarkedAt > 6000
          ) {
            wakeBarkedAt = System.currentTimeMillis()
            pauseMusicForCommand()
            if (VoiceListenPrefs.voiceStyle(this@VoiceListenService) ==
              VoiceListenPrefs.VOICE_PERRUNO
            ) bark()
          }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
      })
    }
  }

  private fun recreateRecognizer() {
    consecutiveErrors = 0
    runCatching { recognizer?.destroy() }
    recognizer = null
    listening = false
    initRecognizer()
  }

  private fun scheduleListen(delayMs: Long) {
    if (destroyed) return
    handler.postDelayed({ startListening() }, delayMs)
  }

        private fun muteBeep() {
    try {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!beepMuted) {
            // 1.4.13.17: nunca silenciar STREAM_MUSIC (ni alarma/timbre):
            // hacerlo en cada ciclo del reconocedor bajaba y subia el
            // volumen de la musica constantemente. Solo el pitido.
            val streams = mutableListOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
            for (st in streams) { savedBeepVolumes[st] = am.getStreamVolume(st); try { am.setStreamVolume(st, 0, 0) } catch (_: Exception) {} }
            beepMuted = true
            handler.postDelayed({ unmuteBeep() }, 800L) // restaurarVolumenSeguro1311: nunca quedarse en silencio
        }
    } catch (_: Exception) {}
}
private fun unmuteBeep() {
    try {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (beepMuted) { for ((st, vol) in savedBeepVolumes) { try { am.setStreamVolume(st, vol, 0) } catch (_: Exception) {} }; savedBeepVolumes.clear(); beepMuted = false }
    } catch (_: Exception) {}
}
private fun startListening() {
if (destroyed || listening || speaking) return
        if (System.currentTimeMillis() > awaitingCommandUntil && voskModel != null && !voskUnavailable) { startSilentWake(); return }
        if (voskModel == null && !voskUnavailable) {
    prepareWakeModel()
    if (System.currentTimeMillis() > awaitingCommandUntil) {
        if (silentWaitSince == 0L) silentWaitSince = System.currentTimeMillis()
        if (System.currentTimeMillis() - silentWaitSince < 8000L) { scheduleListen(700L); return }
    }
} else { silentWaitSince = 0L }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { if (voskModel != null && !voskUnavailable) startSilentWake(); return }
    if (!VoiceListenPrefs.hasMicPermission(this)) {
      VoiceListenPrefs.setEnabled(this, false)
      VoiceListenPrefs.setStatus(this, "Sin permiso de micrófono", lastError = "Falta el permiso de micrófono")
      stopSelf()
      return
    }
    val rec = recognizer ?: run { initRecognizer(); recognizer } ?: return
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognizerLang)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, recognizerLang)
      putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      // NO forzar sin conexión: en muchos teléfonos el modelo offline de
      // es-MX no está descargado y el reconocedor falla en silencio.
      putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
      putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
    }
    listening = true
    VoiceListenPrefs.setStatus(this, "Escuchando… di «Capuchino»")
    runCatching { muteBeep()
        rec.startListening(intent) }
      .onFailure {
        listening = false
        VoiceListenPrefs.setStatus(this, "Escuchando… di «Capuchino»", lastError = "No pude arrancar el reconocedor, reintentando")
        scheduleListen(1500L)
      }
    // Vigilancia: si en 14 s no llegó resultado ni error, reinicia el bucle.
    listenWatchdog?.let { handler.removeCallbacks(it) }
    val watchdog = Runnable {
      if (!destroyed && listening && !speaking) {
        runCatching { recognizer?.cancel() }
        listening = false
        scheduleListen(500L)
      }
    }
    listenWatchdog = watchdog
    handler.postDelayed(watchdog, 14000L)
  }


    private fun disableVosk(e: Throwable) {
      voskUnavailable = true
      wakeListening = false
      wakePreparing = false
      try { voskService?.stop() } catch (_: Throwable) {}
      voskService = null
      VoiceListenPrefs.setStatus(this, "Listo. Di: Capuchino, pon música.", lastError = "La voz sin internet no cargó en este teléfono (" + e.javaClass.simpleName + ")")
      handler.post { if (!destroyed) scheduleListen(600L) }
    }

    private fun startSilentWake() {
        if (destroyed || speaking || listening || wakeListening || voskUnavailable) return
        if (System.currentTimeMillis() <= awaitingCommandUntil) { scheduleListen(200); return }
        val model = voskModel
        if (model == null) { prepareWakeModel(); return }
        try {
            val rec = org.vosk.Recognizer(model, 16000f, "[\"capuchino\", \"capuchino pon música\", \"capuchino pon una canción\", \"capuchino reproduce\", \"capuchino pausa\", \"capuchino para\", \"capuchino siguiente\", \"capuchino anterior\", \"capuchino sube el volumen\", \"capuchino baja el volumen\", \"capuchino qué hora es\", \"capuchina\", \"capuccino\", \"cappuccino\", \"[unk]\"]")
            rec.setWords(false)
            voskRecognizer = rec
            val svc = org.vosk.android.SpeechService(rec, 16000f)
            voskService = svc
            wakeListening = true
            VoiceListenPrefs.setStatus(this, "Escuchando en silencio… di «Capuchino»")
            svc.startListening(object : org.vosk.android.RecognitionListener {
                override fun onPartialResult(hypothesis: String?) { checkWake(hypothesis, false) }
                override fun onResult(hypothesis: String?) { checkWake(hypothesis, true) }
                override fun onFinalResult(hypothesis: String?) { checkWake(hypothesis, true) }
                override fun onError(exception: Exception?) { handler.post { wakeListening = false; if (!destroyed) scheduleListen(5000) } }
                override fun onTimeout() {}
            })
        } catch (e: Throwable) { if (e is Error) { disableVosk(e); return }
            wakeListening = false
            VoiceListenPrefs.setStatus(this, "Escuchando en silencio… di «Capuchino»", lastError = e.message)
            voskUnavailable = true; scheduleListen(600L)
        }
    }
    private fun checkWake(json: String?, finalResult: Boolean) {
      if (json.isNullOrBlank()) return
      val m = Regex("\"(text|partial)\"\\s*:\\s*\"([^\"]*)\"").find(json) ?: return
      val texto = m.groupValues[2].lowercase(Locale("es"))
      val clave = listOf("capuchino", "capuchina", "capuccino", "cappuccino").firstOrNull { texto.contains(it) } ?: return
      val resto = texto.substringAfter(clave).trim()
        .replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u")
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
      if (resto.isBlank()) { onWakeDetected(); return }
      // Latencia: si el parcial ya trae un comando conocido completo
      // («que hora es», «pausa»...), obedecer de inmediato sin esperar
      // al resultado final de Vosk, que tarda por el silencio de cierre.
      val comandoConocido = resto in setOf(
        "pon musica", "pon una cancion", "reproduce", "pausa", "para",
        "siguiente", "anterior", "sube el volumen", "baja el volumen",
        "que hora es",
      )
      if (!finalResult && !comandoConocido) return
      // El parcial pudo disparar onWakeDetected hace <3 s; el comando
      // final («que hora es») no debe perderse por esa guarda.
      if (System.currentTimeMillis() - lastWakeAt < 800) return
      lastWakeAt = System.currentTimeMillis()
      awaitingCommandUntil = 0L
      stopSilentWake()
      VoiceListenPrefs.setStatus(this, "Te escuché: " + resto)
      handler.post { pauseMusicForCommand(); handleCommand(resto) }
    }
    private fun onWakeDetected() {
        val now = System.currentTimeMillis()
        if (!wakeListening || now - lastWakeAt < 3000) return
        lastWakeAt = now
        handler.post {
            if (destroyed || speaking) return@post
            stopSilentWake()
            wakeBarkedAt = now
            awaitingCommandUntil = now + 9000
            pauseMusicForCommand()
            if (VoiceListenPrefs.voiceStyle(this) == VoiceListenPrefs.VOICE_PERRUNO) bark()
            VoiceListenPrefs.setStatus(this, "Te escucho…")
            scheduleListen(50)
        }
    }
    private fun stopSilentWake() {
        wakeListening = false
        runCatching { voskService?.stop() }
        runCatching { voskService?.shutdown() }
        voskService = null
        runCatching { voskRecognizer?.close() }
        voskRecognizer = null
    }
    private fun prepareWakeModel() {
      if (wakePreparing || voskModel != null || voskUnavailable) return
      val ahora = System.currentTimeMillis()
      if (ahora - lastPrepareTry < 60000) return
      lastPrepareTry = ahora
      wakePreparing = true
      val dirYa = java.io.File(filesDir, "vosk-model-small-es-0.42")
        val modeloYaGuardado = java.io.File(dirYa, "am/final.mdl").let { it.exists() && it.length() > 0 } && java.io.File(dirYa, "graph/words.txt").exists()
        if (modeloYaGuardado) { VoiceListenPrefs.setStatus(this, "Listo. Di: Capuchino, pon música.") } else { val dirYa = java.io.File(filesDir, "vosk-model-small-es-0.42")
        val modeloYaGuardado = java.io.File(dirYa, "am/final.mdl").let { it.exists() && it.length() > 0 } && java.io.File(dirYa, "graph/words.txt").exists()
        if (modeloYaGuardado) { VoiceListenPrefs.setStatus(this, "Listo. Di: Capuchino, pon música.") } else { val dirYa = java.io.File(filesDir, "vosk-model-small-es-0.42")
        val modeloYaGuardado = java.io.File(dirYa, "am/final.mdl").let { it.exists() && it.length() > 0 } && java.io.File(dirYa, "graph/words.txt").exists()
        if (modeloYaGuardado) { VoiceListenPrefs.setStatus(this, "Listo. Di: Capuchino, pon música.") } else { VoiceListenPrefs.setStatus(this, "Bajando el archivo de voz de Capuchino: 0%. Espera un poco; mientras tanto di: Capuchino, pon música.") } } }
      Thread {
        try {
          val dir = File(filesDir, "vosk-model-small-es-0.42")
          fun listo() = File(dir, "am/final.mdl").length() > 1000000 && File(dir, "graph/words.txt").exists()
          if (!listo()) {
            dir.deleteRecursively()
            dir.mkdirs()
            val conn = java.net.URL("https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip").openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DJ Capuchino Music")
            val total = conn.contentLengthLong
            var bajado = 0L
            var ultimo = -1
            ZipInputStream(conn.inputStream).use { zip ->
              var entrada = zip.nextEntry
              while (entrada != null) {
                val nombre = entrada.name.removePrefix("vosk-model-small-es-0.42/")
                if (nombre.isNotBlank() && !nombre.contains("..")) {
                  val destino = File(dir, nombre)
                  if (entrada.isDirectory) destino.mkdirs() else {
                    destino.parentFile?.mkdirs()
                    FileOutputStream(destino).use { salida ->
                      val buf = ByteArray(65536)
                      while (true) {
                        val leidos = zip.read(buf)
                        if (leidos <= 0) break
                        salida.write(buf, 0, leidos)
                        bajado += leidos
                        if (total > 0) {
                          val pct = (bajado * 100 / total).toInt().coerceIn(0, 99)
                          if (pct != ultimo) {
                            ultimo = pct
                            VoiceListenPrefs.setStatus(this@VoiceListenService, "Bajando el archivo de voz de Capuchino: " + pct + "%. Espera un poco; mientras tanto di: Capuchino, pon música.")
                          }
                        }
                      }
                    }
                  }
                }
                zip.closeEntry()
                entrada = zip.nextEntry
              }
            }
            conn.disconnect()
          }
          val raizModelo = dir.walkTopDown().firstOrNull { it.name == "final.mdl" }?.parentFile?.parentFile
                        if (raizModelo != null && raizModelo != dir) { raizModelo.listFiles()?.forEach { hijo -> hijo.copyRecursively(java.io.File(dir, hijo.name), overwrite = true) }; raizModelo.deleteRecursively() }
                        if (listo()) { java.io.File(dir, ".capuchino-voz-listo").writeText("ok") }
                        if (!listo()) throw IllegalStateException("archivo de voz incompleto")
          val modelo = org.vosk.Model(dir.absolutePath)
          handler.post {
            wakePreparing = false
            if (destroyed) return@post
            voskModel = modelo
            VoiceListenPrefs.setStatus(this, "Listo. Di: Capuchino, pon música.")
            try { recognizer?.cancel() } catch (_: Throwable) {}
            listening = false
            if (System.currentTimeMillis() > awaitingCommandUntil) startSilentWake() else scheduleListen(300L)
          }
        } catch (e: Throwable) {
          handler.post {
            wakePreparing = false
            if (destroyed) return@post
            if (e is Error) disableVosk(e) else {
              VoiceListenPrefs.setStatus(this, "No se pudo bajar el archivo de voz. Revisa tu internet. Mientras tanto di: Capuchino, pon música.", lastError = e.javaClass.simpleName)
              scheduleListen(1000L)
            }
          }
        }
      }.start()
    }
    private fun normalize(text: String): String {
    val map = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'ñ' to 'n')
    return text.lowercase(Locale("es", "MX")).map { map[it] ?: it }.joinToString("")
      .replace(Regex("[^a-z0-9 ]"), " ")
      .replace(Regex("\\s+"), " ").trim()
  }

  /** Busca «Capuchino» y variantes de transcripción en el texto normalizado. */
  private fun findWake(text: String): MatchResult? = WAKE_REGEX.find(text)

  private fun handleHeard(raw: String) {
    val text = normalize(raw)
    if (text.isBlank()) return
    // Solo responde si le dicen "Capuchino": sin eso no ejecuta nada,
    // ni siquiera el apagado (salvo la continuación inmediata tras
    // decir "Capuchino" a secas, que entra por awaitingCommandUntil).
    val wakeMatch = findWake(text)
    if (wakeMatch != null && isOffCommand(translateCommand(text, detectLanguage(text)))) {
      VoiceListenPrefs.setEnabled(this, false)
      replyLang = detectLanguage(text); speakL("Listo, dejo de escuchar. Hasta luego.", "Okay, I will stop listening. See you later.", "Alles klar, ich höre auf zuzuhören. Bis später.", "D'accord, j'arrête d'écouter. À plus tard.", "Va bene, smetto di ascoltare. A presto.", "Pronto, vou parar de ouvir. Até logo.")
      handler.postDelayed({ stopSelf() }, 2600L)
      return
    }
    if (wakeMatch != null) {
      wakeBarkedAt = 0L
      pauseMusicForCommand()
      if (VoiceListenPrefs.voiceStyle(this) == VoiceListenPrefs.VOICE_PERRUNO) bark()
      replyLang = detectLanguage(text)
      recognizerLang = when (replyLang) {
        "en" -> "en-US"; "de" -> "de-DE"; "fr" -> "fr-FR"
        "it" -> "it-IT"; "pt" -> "pt-BR"; else -> "es-MX"
      }
      val rawCommand = text.substring(wakeMatch.range.last + 1).trim()
        .removePrefix("por favor").trim()
      val command = translateCommand(rawCommand, replyLang)
      if (command.isBlank()) {
        awaitingCommandUntil = System.currentTimeMillis() + 9000L
        speakL("Dime, te escucho.", "Tell me, I am listening.", "Sag es mir, ich höre zu.", "Dis-moi, je t'écoute.", "Dimmi, ti ascolto.", "Diga, estou ouvindo.")
      } else {
        awaitingCommandUntil = 0L
        handleCommand(command)
      }
      return
    }
    if (System.currentTimeMillis() < awaitingCommandUntil) {
      awaitingCommandUntil = 0L
      // Ya dijo «Capuchino» y este es el pedido que seguía: autorizado.
      VoiceListenPrefs.wakeCommandActive = true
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
        // solo tras Capuchino: sin palabra clave no se obedece nada
        if (!VoiceListenPrefs.wakeCommandActive && System.currentTimeMillis() > awaitingCommandUntil && !text.lowercase().contains("capuchino")) { scheduleListen(400L); return }
    val player = runCatching { musicService?.player }.getOrNull()
    val wantsPause = text == "pausa" || text.startsWith("pausa ") || text.contains("pausa la") ||
      text == "para" || text == "deten" || text.contains("silencio") || text.contains("silencia")
    resumeMusicAfterSpeech = !wantsPause &&
      (wasPlayingBeforeCommand || player?.isPlaying == true ||
        player?.playWhenReady == true ||
        text.startsWith("pon") || text.startsWith("reproduce") || text.startsWith("toca") ||
        text == "sigue" || text == "continua" || text == "reanuda")
    if (wantsPause) {
      // Pausa pedida por el usuario: no reanudar al terminar de hablar.
      wasPlayingBeforeCommand = false
      commandPauseActive = false
    }
    when {
      text.contains("que hora es") || text.contains("que horas son") ||
        text == "la hora" || text == "hora" || text.contains("dime la hora") ||
        text.contains("la hora por favor") || text.contains("hora por favor") ||
        text.contains("dime que hora") -> speakTime()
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
        player?.pause(); speakL("Listo, pausé la canción.", "Done, I paused the song.", "Fertig, ich habe das Lied pausiert.", "C'est fait, j'ai mis la chanson en pause.", "Fatto, ho messo in pausa la canzone.", "Pronto, pausei a música.")
      }
      text == "sigue" || text == "continua" || text == "reanuda" ||
        text.contains("sigue la") || text.contains("continua la") -> {
        player?.play(); speakL("Claro, sigue la música.", "Sure, the music goes on.", "Klar, die Musik läuft weiter.", "Bien sûr, la musique continue.", "Certo, la musica continua.", "Claro, a música continua.")
      }
      text.contains("siguiente") -> { resumeMusicAfterSpeech = true; player?.seekToNextMediaItem(); speakL("Va, la siguiente.", "Okay, next one.", "Alles klar, das nächste Lied.", "D'accord, la suivante.", "Va bene, la prossima.", "Certo, a próxima.") }
      text.contains("anterior") -> { resumeMusicAfterSpeech = true; player?.seekToPreviousMediaItem(); speakL("Va, la anterior.", "Okay, previous one.", "Alles klar, das vorherige Lied.", "D'accord, la précédente.", "Va bene, la precedente.", "Certo, a anterior.") }
      text.contains("sube") && text.contains("volumen") -> {
        player?.let { it.volume = (it.volume + 0.2f).coerceIn(0f, 1f) }
        speakL("Listo, subí el volumen.", "Done, volume up.", "Fertig, lauter gestellt.", "C'est fait, volume augmenté.", "Fatto, volume alzato.", "Pronto, aumentei o volume.")
      }
      text.contains("baja") && text.contains("volumen") -> {
        player?.let { it.volume = (it.volume - 0.2f).coerceIn(0f, 1f) }
        speakL("Listo, bajé el volumen.", "Done, volume down.", "Fertig, leiser gestellt.", "C'est fait, volume baissé.", "Fatto, volume abbassato.", "Pronto, abaixei o volume.")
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
          else -> speakL("¡Guau! No te entendí, repítemelo. Dime, por ejemplo: Capuchino, pon una canción.", "Sorry, I did not understand. Say for example: Capuchino, play a song.", "Entschuldigung, ich habe dich nicht verstanden. Sag zum Beispiel: Capuchino, spiel ein Lied.", "Pardon, je n'ai pas compris. Dis par exemple : Capuchino, joue une chanson.", "Scusa, non ho capito. Di per esempio: Capuchino, riproduci una canzone.", "Desculpa, não entendi. Diga por exemplo: Capuchino, toca uma música.")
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
    when (replyLang) {
      "en" -> speak("It is $hour:${minute.toString().padStart(2, '0')} ${if (now.get(java.util.Calendar.AM_PM) == java.util.Calendar.AM) "AM" else "PM"}.")
      "de" -> speak("Es ist ${now.get(java.util.Calendar.HOUR_OF_DAY)} Uhr $minute.")
      "fr" -> speak("Il est ${now.get(java.util.Calendar.HOUR_OF_DAY)} heures $minute.")
      "it" -> speak("Sono le ${now.get(java.util.Calendar.HOUR_OF_DAY)} e $minute.")
      "pt" -> speak("São ${now.get(java.util.Calendar.HOUR_OF_DAY)} horas e $minute minutos.")
      else -> speak(
        if (minute == 0) "Son las $hour en punto $ampm."
        else "Son las $hour y $minute $ampm.",
      )
    }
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
    if (replyLang != "es") {
      speakL(
        "",
        "Why does the DJ dog never get lost? Because he always follows the beat. Woof!",
        "Warum verirrt sich der DJ-Hund nie? Weil er immer dem Rhythmus folgt. Wuff!",
        "Pourquoi le chien DJ ne se perd-il jamais ? Parce qu'il suit toujours le rythme. Ouaf !",
        "Perché il cane DJ non si perde mai? Perché segue sempre il ritmo. Bau!",
        "Por que o cachorro DJ nunca se perde? Porque ele sempre segue o ritmo. Au au!",
      )
      return
    }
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


  /** Responde en el idioma detectado del comando. */
  private fun speakL(es: String, en: String, de: String, fr: String, it: String, pt: String) {
    speak(
      when (replyLang) {
        "en" -> en; "de" -> de; "fr" -> fr; "it" -> it; "pt" -> pt; else -> es
      },
    )
  }

  /** Detecta idioma por palabras clave (es, en, de, fr, it, pt). */
  private fun detectLanguage(text: String): String {
    val scores = mutableMapOf("es" to 0, "en" to 0, "de" to 0, "fr" to 0, "it" to 0, "pt" to 0)
    fun hit(lang: String, vararg words: String) {
      words.forEach { if (text.contains(it)) scores[lang] = (scores[lang] ?: 0) + 1 }
    }
    hit("es", "pon", "pausa", "siguiente", "que hora", "temporizador", "chiste", "clima", "apagate", "cancion", "gracias", "hola")
    hit("en", "play", "pause", "next", "what time", "timer", "joke", "weather", "turn off", "song", "thank", "hello", "volume")
    hit("de", "spiel", "nachster", "wie spat", "witz", "wetter", "ausschalten", "lied", "danke", "hallo", "lautstarke", "wecker")
    hit("fr", "joue", "suivant", "quelle heure", "minuteur", "blague", "meteo", "eteins", "chanson", "merci", "bonjour", "reveille")
    hit("it", "riproduci", "successivo", "che ora", "barzelletta", "meteo", "spegniti", "canzone", "grazie", "ciao", "sveglia")
    hit("pt", "toca", "proxima", "que horas", "piada", "desliga", "musica", "obrigado", "ola", "despertador")
    val best = scores.maxByOrNull { it.value }
    return if (best == null || best.value == 0) "es" else best.key
  }

  /** Traduce comandos básicos de en/de/fr/it/pt a la forma interna en español. */
  private fun translateCommand(text: String, lang: String): String {
    if (lang == "es") return text
    var t = " $text "
    val table: List<Pair<String, String>> = when (lang) {
      "en" -> listOf(
        "what time is it" to "que hora es", "what day is it" to "que dia es",
        "turn yourself off" to "apagate", "turn off" to "apagate", "stop listening" to "deja de escuchar",
        "set a timer" to "pon un temporizador", "timer" to "temporizador",
        "how much time is left" to "cuanto falta", "cancel the timer" to "cancela el temporizador",
        "tell me a joke" to "cuentame un chiste", "joke" to "chiste",
        "weather in" to "clima en", "weather" to "clima",
        "wake me up" to "despiertame", "remind me" to "recuerdame",
        "volume up" to "sube el volumen", "volume down" to "baja el volumen",
        "next song" to "siguiente", "next" to "siguiente", "previous" to "anterior",
        "pause" to "pausa", "resume" to "continua", "play" to "pon",
        "minutes" to "minutos", "minute" to "minuto", "seconds" to "segundos",
        "what can you do" to "que puedes hacer", "how are you" to "como estas",
        "thank you" to "gracias", "hello" to "hola",
      )
      "de" -> listOf(
        "wie spat ist es" to "que hora es", "welcher tag ist heute" to "que dia es",
        "schalte dich aus" to "apagate", "ausschalten" to "apagate", "hor auf zuzuhoren" to "deja de escuchar",
        "stelle einen timer" to "pon un temporizador", "timer" to "temporizador",
        "wie viel zeit bleibt" to "cuanto falta", "timer abbrechen" to "cancela el temporizador",
        "erzahl einen witz" to "cuentame un chiste", "witz" to "chiste",
        "wetter in" to "clima en", "wetter" to "clima",
        "weck mich" to "despiertame", "erinnere mich" to "recuerdame",
        "lauter" to "sube el volumen", "leiser" to "baja el volumen",
        "nachstes lied" to "siguiente", "nachster" to "siguiente", "vorheriges" to "anterior",
        "pause" to "pausa", "weiter" to "continua", "spiel" to "pon",
        "minuten" to "minutos", "minute" to "minuto", "sekunden" to "segundos",
        "was kannst du" to "que puedes hacer", "wie geht es dir" to "como estas",
        "danke" to "gracias", "hallo" to "hola",
      )
      "fr" -> listOf(
        "quelle heure est il" to "que hora es", "quel jour sommes nous" to "que dia es",
        "eteins toi" to "apagate", "arrete d ecouter" to "deja de escuchar",
        "mets un minuteur" to "pon un temporizador", "minuteur" to "temporizador",
        "combien de temps reste" to "cuanto falta", "annule le minuteur" to "cancela el temporizador",
        "raconte une blague" to "cuentame un chiste", "blague" to "chiste",
        "meteo a" to "clima en", "meteo" to "clima",
        "reveille moi" to "despiertame", "rappelle moi" to "recuerdame",
        "monte le volume" to "sube el volumen", "baisse le volume" to "baja el volumen",
        "chanson suivante" to "siguiente", "suivant" to "siguiente", "precedent" to "anterior",
        "pause" to "pausa", "reprends" to "continua", "joue" to "pon",
        "minutes" to "minutos", "minute" to "minuto", "secondes" to "segundos",
        "que sais tu faire" to "que puedes hacer", "comment vas tu" to "como estas",
        "merci" to "gracias", "bonjour" to "hola",
      )
      "it" -> listOf(
        "che ora e" to "que hora es", "che giorno e oggi" to "que dia es",
        "spegniti" to "apagate", "smetti di ascoltare" to "deja de escuchar",
        "imposta un timer" to "pon un temporizador", "timer" to "temporizador",
        "quanto manca" to "cuanto falta", "annulla il timer" to "cancela el temporizador",
        "racconta una barzelletta" to "cuentame un chiste", "barzelletta" to "chiste",
        "meteo a" to "clima en", "meteo" to "clima",
        "svegliami" to "despiertame", "ricordami" to "recuerdame",
        "alza il volume" to "sube el volumen", "abbassa il volume" to "baja el volumen",
        "prossima canzone" to "siguiente", "successivo" to "siguiente", "precedente" to "anterior",
        "pausa" to "pausa", "riprendi" to "continua", "riproduci" to "pon",
        "minuti" to "minutos", "minuto" to "minuto", "secondi" to "segundos",
        "cosa sai fare" to "que puedes hacer", "come stai" to "como estas",
        "grazie" to "gracias", "ciao" to "hola",
      )
      else -> listOf( // pt
        "que horas sao" to "que hora es", "que dia e hoje" to "que dia es",
        "desliga te" to "apagate", "desliga" to "apagate", "para de ouvir" to "deja de escuchar",
        "poe um temporizador" to "pon un temporizador", "temporizador" to "temporizador",
        "quanto falta" to "cuanto falta", "cancela o temporizador" to "cancela el temporizador",
        "conta uma piada" to "cuentame un chiste", "piada" to "chiste",
        "clima em" to "clima en", "clima" to "clima",
        "acorda me" to "despiertame", "lembra me" to "recuerdame",
        "aumenta o volume" to "sube el volumen", "abaixa o volume" to "baja el volumen",
        "proxima musica" to "siguiente", "proxima" to "siguiente", "anterior" to "anterior",
        "pausa" to "pausa", "continua" to "continua", "toca" to "pon", "reproduz" to "pon",
        "minutos" to "minutos", "minuto" to "minuto", "segundos" to "segundos",
        "o que voce sabe fazer" to "que puedes hacer", "como voce esta" to "como estas",
        "obrigado" to "gracias", "ola" to "hola",
      )
    }
    for ((from, to) in table) {
      t = t.replace(" $from ", " $to ")
    }
    return t.trim().replace(Regex("\\s+"), " ")
  }

  /**
   * Ladrido sintetizado en la app (sin archivos): dos ladridos cortos con
   * barrido de tono y ruido, como gesto perruno al activarse/responder.
   */
  private fun bark() {
    Thread {
      runCatching {
        val sampleRate = 44100
        val barkMs = 160
        val gapMs = 90
        val totalMs = barkMs * 2 + gapMs
        val samples = ShortArray(sampleRate * totalMs / 1000)
        val random = java.util.Random(42)
        fun addBark(startMs: Int) {
          val start = sampleRate * startMs / 1000
          val count = sampleRate * barkMs / 1000
          var phase = 0.0
          for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 620.0 - 340.0 * t
            phase += 2.0 * Math.PI * freq / sampleRate
            val envelope = kotlin.math.sin(Math.PI * t).coerceAtLeast(0.0)
            val tone = kotlin.math.sin(phase) * 0.75 + kotlin.math.sin(phase * 2) * 0.25
            val noise = (random.nextDouble() * 2 - 1) * 0.18 * (1 - t)
            val value = ((tone + noise) * envelope * 0.85).coerceIn(-1.0, 1.0)
            val index = start + i
            if (index in samples.indices) samples[index] = (value * Short.MAX_VALUE).toInt().toShort()
          }
        }
        addBark(0)
        addBark(barkMs + gapMs)
        val track = android.media.AudioTrack.Builder()
          .setAudioAttributes(
            android.media.AudioAttributes.Builder()
              .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
              .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
              .build(),
          )
          .setAudioFormat(
            android.media.AudioFormat.Builder()
              .setSampleRate(sampleRate)
              .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
              .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
              .build(),
          )
          .setBufferSizeInBytes(samples.size * 2)
          .setTransferMode(android.media.AudioTrack.MODE_STATIC)
          .build()
        track.write(samples, 0, samples.size)
        track.play()
        Thread.sleep((totalMs + 120).toLong())
        track.stop()
        track.release()
      }
    }.start()
  }

  private fun playQuery(query: String) {
    val consultaGenerica = query.trim().lowercase(Locale("es"))
      .replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u") in
      setOf("", "musica", "una cancion", "cancion", "una", "algo", "musica por favor", "una cancion por favor")
    if (consultaGenerica) {
      val nombreGen = VoiceListenPrefs.userName(this)
      if (musicService?.player?.currentMediaItem != null) {
        resumeMusicAfterSpeech = true
        speak(if (nombreGen.isBlank()) "Claro, pongo tu canción." else "Claro, " + nombreGen + ", pongo tu canción.")
      } else {
        speak(if (nombreGen.isBlank()) "Claro, ¿qué canción o artista quieres que ponga?" else "Claro, " + nombreGen + ", ¿qué canción o artista quieres que ponga?")
      }
      return
    }
    
    if (query.isBlank()) {
      awaitingCommandUntil = System.currentTimeMillis() + 9000L
      val nombreUsuario = VoiceListenPrefs.userName(this)
        speak(if (nombreUsuario.isBlank()) "Claro, ¿qué canción o artista quieres que ponga?" else "Claro, " + nombreUsuario + ", ¿qué canción o artista quieres que ponga?")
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
          resumeMusicAfterSpeech = true
          musicService?.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
          val by = song.artists.joinToString(", ") { it.name }
          val nombreCancion = VoiceListenPrefs.userName(this@VoiceListenService)
speak(if (nombreCancion.isBlank()) { if (by.isBlank()) "Claro, pongo ${song.title}." else "Claro, pongo ${song.title}, de $by." } else { if (by.isBlank()) "Claro, $nombreCancion, pongo ${song.title}." else "Claro, $nombreCancion, pongo ${song.title}, de $by." })
        }
      }.onFailure {
        Timber.tag(TAG).e(it, "Error buscando por voz: $query")
        speak("Perdón, no pude buscar eso ahorita. Revisa tu conexión.")
      }
    }
  }

  companion object {
    private const val TAG = "VoiceListen"
    private const val CHANNEL_ID = "dj_voice_listen_v2"
    private const val ALERT_CHANNEL_ID = "dj_voice_alerts"
    private const val NOTIFICATION_ID = 4711
    const val ACTION_STOP = "echo.music.iad1tya.voice.STOP_LISTENING"
    const val ACTION_GREET = "echo.music.iad1tya.voice.GREET"
    const val ACTION_HOURLY = "echo.music.iad1tya.voice.HOURLY"
    // «Capuchino» con variantes que suele transcribir el reconocedor:
    // cappuccino, capuccino, capuchina, capuchinos, capuchin…
    private val WAKE_REGEX = Regex(
      "\\b(?:oye\\s+|hey\\s+|dj\\s+)?(?:capuchin[oa]s?|cappuccino|capuccino|capuchin)\\b"
    )
  }
}
