package echo.music.iad1tya.voice
import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
object HourlyAnnouncer {
  fun scheduleIfEnabled(context: Context) { if (VoiceListenPrefs.isHourlyEnabled(context)) schedule(context) }
  private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 1388, Intent(context, HourlyReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  fun schedule(context: Context) {
  val cal = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 2); set(Calendar.MILLISECOND, 0) }
  val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
  val shown = runCatching { val launch = context.packageManager.getLaunchIntentForPackage(context.packageName); val showPi = if (launch != null) PendingIntent.getActivity(context, 9912, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) else pending(context); am.setAlarmClock(AlarmManager.AlarmClockInfo(cal.timeInMillis, showPi), pending(context)) }.isSuccess
  if (shown) return
  try {
  if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(context))
  else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(context))
  } catch (_: Exception) { runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(context)) } }
  }
   fun maybeRequestExactAlarmPermission(context: Context) {
  if (Build.VERSION.SDK_INT < 31) return
  if (!VoiceListenPrefs.isHourlyEnabled(context)) return
  val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
  if (am.canScheduleExactAlarms()) return
  val prefs = context.getSharedPreferences("dj_capuchino", Context.MODE_PRIVATE)
  if (prefs.getBoolean("exact_alarm_asked_1312", false)) return
  prefs.edit().putBoolean("exact_alarm_asked_1312", true).apply()
  runCatching { Toast.makeText(context, "Capuchino: activa Alarmas y recordatorios para decir la hora en punto.", Toast.LENGTH_LONG).show(); val i = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(i) }
 }
fun cancel(context: Context) { runCatching { (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(context)) } }
  /** Frase del anuncio: «Son las [hora]» + clima; sin clima, solo la hora. */
  fun phrase(context: Context): String =
    runCatching { buildPhrase(context) }.getOrNull() ?: timeOnlyPhrase()
  /**
   * Reclama la hora actual una sola vez: la alarma y la revision del
   * servicio de escucha pueden llegar a la vez y no debe decirla doble.
   */
  @Synchronized
  fun claimHour(context: Context): Boolean {
    val cal = Calendar.getInstance()
    val key = "%04d%02d%02d%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.HOUR_OF_DAY))
    val prefs = context.getSharedPreferences("dj_capuchino", Context.MODE_PRIVATE)
    if (prefs.getString("last_hour_announced", null) == key) return false
    prefs.edit().putString("last_hour_announced", key).apply()
    return true
  }
  fun inCall(context: Context): Boolean = runCatching {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
  }.getOrDefault(false)
  fun announce(context: Context, done: () -> Unit) {
  if (!claimHour(context) || inCall(context)) { done(); return }
  Thread {
  val phrase = phrase(context)
  Handler(Looper.getMainLooper()).post { speak(context, phrase, done) }
  }.start()
  }
   private fun timeOnlyPhrase(): String {
  val cal = Calendar.getInstance()
  var h = cal.get(Calendar.HOUR_OF_DAY)
  val ampm = when (h) { in 0..5 -> "de la madrugada"; in 6..11 -> "de la mañana"; in 12..18 -> "de la tarde"; else -> "de la noche" }
  if (h == 0) h = 12 else if (h > 12) h -= 12
  val verb = if (h == 1) "es la 1" else "son las $h"
  return "Capuchino te informa que: $verb en punto $ampm."
 }
private fun buildPhrase(context: Context): String? {
  val prefs = context.getSharedPreferences("dj_capuchino", Context.MODE_PRIVATE)
  var lat = prefs.getString("last_lat", null)?.toDoubleOrNull()
  var lon = prefs.getString("last_lon", null)?.toDoubleOrNull()
  var city = prefs.getString("last_city", null)
  val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
  if (hasPerm) {
  val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
  val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.time }
  if (loc != null) {
  lat = loc.latitude; lon = loc.longitude
  city = runCatching { @Suppress("DEPRECATION") Geocoder(context, Locale("es", "MX")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea } }.getOrNull() ?: city
  prefs.edit().putString("last_lat", lat.toString()).putString("last_lon", lon.toString()).putString("last_city", city).apply()
  }
  }
  if (lat == null || lon == null) return timeOnlyPhrase()
  val unit = VoiceListenPrefs.tempUnit(context)
  val unitParam = if (unit == "F") "fahrenheit" else "celsius"
  val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&temperature_unit=$unitParam"
  val conn = URL(url).openConnection() as java.net.HttpURLConnection; conn.connectTimeout = 4000; conn.readTimeout = 4000; val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
  val current = json.getJSONObject("current")
  val temp = current.getDouble("temperature_2m").roundToInt()
  val desc = weatherDesc(current.optInt("weather_code", -1))
  val hour24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
  val hour12 = when { hour24 == 0 -> 12; hour24 > 12 -> hour24 - 12; else -> hour24 }
  val part = when (hour24) { in 0..5 -> "de la madrugada"; in 6..11 -> "de la mañana"; in 12..18 -> "de la tarde"; else -> "de la noche" }
  val verb = if (hour12 == 1) "es la 1" else "son las $hour12"
  val where = if (city.isNullOrBlank()) "en tu ciudad" else "en $city"
  val unitName = if (unit == "F") "grados Fahrenheit" else "grados centígrados"
  return "Capuchino te informa que: $verb $part y $where hay $temp $unitName, $desc."
  }
  private fun weatherDesc(code: Int): String = when (code) {
  0 -> "despejado"; 1, 2 -> "parcialmente nublado"; 3 -> "nublado"; 45, 48 -> "con niebla"
  51, 53, 55, 56, 57 -> "con llovizna"; 61, 63, 65, 66, 67, 80, 81, 82 -> "con lluvia"
  71, 73, 75, 77, 85, 86 -> "con nieve"; 95, 96, 99 -> "con tormenta"; else -> "con clima variable"
  }
  private fun speak(context: Context, phrase: String, done: () -> Unit) {
  val finished = AtomicBoolean(false)
  val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  var focus: AudioFocusRequest? = null
  var tts: TextToSpeech? = null
  val volMusicaAntes1311 = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
  fun finish() { if (finished.compareAndSet(false, true)) { VoiceListenPrefs.wakeCommandActive = false
  // volMusicaAntes1311: al terminar la hora, el volumen vuelve exacto aunque falle la voz o llegue una notificacion
  for (espera in longArrayOf(700L, 2000L, 4000L)) {
  android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
  runCatching {
  if (volMusicaAntes1311 > 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) < volMusicaAntes1311) {
  am.setStreamVolume(AudioManager.STREAM_MUSIC, volMusicaAntes1311, 0)
  }
  }
  }, espera)
  }; runCatching { focus?.let { am.abandonAudioFocusRequest(it) } }; runCatching { tts?.shutdown() }; done() } }
  VoiceListenPrefs.wakeCommandActive = true
  focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
  runCatching { am.requestAudioFocus(focus!!) }
  Handler(Looper.getMainLooper()).postDelayed({ finish() }, 40000)
  tts = TextToSpeech(context.applicationContext) { status ->
  if (status != TextToSpeech.SUCCESS) { finish(); return@TextToSpeech }
  val engine = tts ?: return@TextToSpeech
  engine.language = Locale("es", "MX")
  // Voz elegida por el usuario (mujer por defecto, hombre o perruno).
  when (VoiceListenPrefs.voiceStyle(context)) {
    VoiceListenPrefs.VOICE_HOMBRE -> { engine.setPitch(0.85f); engine.setSpeechRate(0.95f) }
    VoiceListenPrefs.VOICE_PERRUNO -> { engine.setPitch(1.65f); engine.setSpeechRate(1.12f) }
    else -> { engine.setPitch(1.2f); engine.setSpeechRate(1.0f) }
  }
  engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
  override fun onStart(id: String?) {}
  override fun onDone(id: String?) { Handler(Looper.getMainLooper()).post { finish() } }
  @Deprecated("deprecated") override fun onError(id: String?) { Handler(Looper.getMainLooper()).post { finish() } }
  })
  engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); BluetoothSpeech.speak(context, engine, if (VoiceListenPrefs.voiceStyle(context) == VoiceListenPrefs.VOICE_PERRUNO) "¡Guau! $phrase" else phrase, "capuchino-hora-1315") { finish() }
  }
  }
}
class HourlyReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
  if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) runCatching { VoiceListenPrefs.ensureForcedOn1312(context) }
  HourlyAnnouncer.scheduleIfEnabled(context)
  if (intent?.action == Intent.ACTION_BOOT_COMPLETED || intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent?.action == Intent.ACTION_TIME_CHANGED || intent?.action == Intent.ACTION_TIMEZONE_CHANGED) return
  if (!VoiceListenPrefs.isHourlyEnabled(context)) return
  // Con la escucha prendida anuncia el servicio de voz: pausa la musica,
  // habla con la voz elegida y reanuda sola. Si no puede arrancar, habla
  // directo desde aqui como respaldo.
  if (VoiceListenPrefs.isEnabled(context) && VoiceListenPrefs.hasMicPermission(context)) {
    val started = runCatching {
      androidx.core.content.ContextCompat.startForegroundService(
        context,
        Intent(context, VoiceListenService::class.java).setAction(VoiceListenService.ACTION_HOURLY),
      )
    }.isSuccess
    if (started) return
  }
  val pending = goAsync()
  val wl = runCatching { (context.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "capuchino:hourly").apply { acquire(90000) } }.getOrNull()
  HourlyAnnouncer.announce(context.applicationContext) { runCatching { runCatching { if (wl?.isHeld == true) wl.release() }; pending.finish() } }
  }
}
