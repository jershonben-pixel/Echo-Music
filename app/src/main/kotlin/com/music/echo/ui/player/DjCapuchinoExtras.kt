package echo.music.iad1tya.ui.player

import androidx.compose.foundation.layout.fillMaxWidth
import android.content.Context
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidthWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

object DjPrefs {
 const val GREETING = "dj_greeting_enabled"
 const val PARTY = "dj_party_enabled"
 fun get(c: Context, k: String, d: Boolean) = c.getSharedPreferences("dj_capuchino", Context.MODE_PRIVATE).getBoolean(k, d)
 fun set(c: Context, k: String, v: Boolean) { c.getSharedPreferences("dj_capuchino", Context.MODE_PRIVATE).edit().putBoolean(k, v).apply() }
}

class DjVoice(context: Context) {
 private var ready = false; var onSpeechFinished: (() -> Unit)? = null; var onSpeechStarted: (() -> Unit)? = null; private var utteranceSeq = 0; private var activeUtteranceId: String? = null; private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
 private var pending: String? = null; private var pendingNormalMale: Boolean = false
 private val tts = TextToSpeech(context.applicationContext) { s -> if (s == TextToSpeech.SUCCESS) { ready = true; pending?.let { val p = it; val n = pendingNormalMale; pending = null; speakNow(p, n) } } else { pending = null; mainHandler.post { onSpeechFinished?.invoke() } } }
 private fun speakNow(text: String, normalMale: Boolean = false) {
  val mx = Locale("es", "MX")
  val r = tts.setLanguage(mx)
  if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale("es"))
  if (normalMale) selectSpanishMaleVoice(); tts.setPitch(if (normalMale) 1.0f else 0.55f); tts.setSpeechRate(if (normalMale) 1.0f else 0.78f)
  val utteranceId = "dj_capuchino_${++utteranceSeq}"; activeUtteranceId = utteranceId; tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() { override fun onStart(id: String?) { if (id == activeUtteranceId) mainHandler.post { onSpeechStarted?.invoke() } } override fun onDone(id: String?) { notifySpeechFinished(id) } override fun onError(id: String?) { notifySpeechFinished(id) } override fun onError(id: String?, errorCode: Int) { notifySpeechFinished(id) } override fun onStop(id: String?, interrupted: Boolean) { notifySpeechFinished(id) } }); val speakResult = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId); if (speakResult == TextToSpeech.ERROR) notifySpeechFinished(utteranceId)
 }
 fun speak(text: String) { if (ready) speakNow(text) else { pending = text; pendingNormalMale = false } }; fun speakInfo(text: String) { if (ready) speakNow(text, true) else { pending = text; pendingNormalMale = true } }
 private fun selectSpanishMaleVoice() { runCatching { val spanish = tts.voices.orEmpty().filter { it.locale?.language.equals("es", ignoreCase = true) }; val male = spanish.firstOrNull { v -> val n = (v.name + " " + v.features.joinToString(" ")).lowercase(Locale.ROOT); !n.contains("female") && !n.contains("woman") && !n.contains("mujer") && !n.contains("femenin") && listOf("male", "man", "hombre", "masculin").any { n.contains(it) } }; if (male != null) tts.voice = male } }; fun stop() { pending = null; activeUtteranceId = null; runCatching { tts.stop() }; onSpeechFinished?.invoke() }
 private fun notifySpeechFinished(id: String?) { if (id == null || id != activeUtteranceId) return; mainHandler.post { if (id == activeUtteranceId) { activeUtteranceId = null; onSpeechFinished?.invoke() } } }; fun shutdown() { activeUtteranceId = null; pending = null; onSpeechFinished = null; runCatching { tts.stop(); tts.shutdown() } }
}

@Composable fun rememberDjVoice(): DjVoice {
 val ctx = LocalContext.current
 val v = remember { DjVoice(ctx) }
 DisposableEffect(v) { onDispose { v.shutdown() } }
 return v
}

fun isMusicPlaying(c: Context): Boolean {
 val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
 return am.isMusicActive
}

@Composable private fun rememberPhase(isPlaying: Boolean): Float {
 var phase by remember { mutableFloatStateOf(0f) }
 LaunchedEffect(isPlaying) {
  if (!isPlaying) return@LaunchedEffect
  var last = -1L
  while (true) { withFrameMillis { f -> if (last >= 0L) phase += (f - last) / 1000f; last = f } }
 }
 return phase
}

fun djFlagColors(code: String?): List<Color> = when (code?.uppercase()) {
 "MX" -> listOf(Color(0xFF006847), Color.White, Color(0xFFCE1126))
 "US" -> listOf(Color(0xFFB22234), Color.White, Color(0xFF3C3B6E))
 "ES" -> listOf(Color(0xFFAA151B), Color(0xFFF1BF00))
 "AR" -> listOf(Color(0xFF74ACDF), Color.White, Color(0xFFF6B40E))
 "CO" -> listOf(Color(0xFFFCD116), Color(0xFF003893), Color(0xFFCE1126))
 "CL" -> listOf(Color(0xFF0039A6), Color.White, Color(0xFFD52B1E))
 "PE" -> listOf(Color(0xFFD91023), Color.White)
 "VE" -> listOf(Color(0xFFFFCC00), Color(0xFF00247D), Color(0xFFCF142B))
 "BR" -> listOf(Color(0xFF009739), Color(0xFFFEDD00), Color(0xFF012169))
 "GB", "UK" -> listOf(Color(0xFF012169), Color.White, Color(0xFFC8102E))
 "CA" -> listOf(Color(0xFFFF0000), Color.White)
 "FR" -> listOf(Color(0xFF0055A4), Color.White, Color(0xFFEF4135))
 "DE" -> listOf(Color.Black, Color(0xFFDD0000), Color(0xFFFFCC00))
 "IT" -> listOf(Color(0xFF009246), Color.White, Color(0xFFCE2B37))
 "JP" -> listOf(Color.White, Color(0xFFBC002D))
 "KR" -> listOf(Color.White, Color(0xFFCD2E3A), Color(0xFF0047A0))
 "PR" -> listOf(Color(0xFFED0000), Color.White, Color(0xFF0050F0))
 "DO" -> listOf(Color(0xFF002D62), Color.White, Color(0xFFCE1126))
 "CU" -> listOf(Color(0xFF002A8F), Color.White, Color(0xFFCF142B))
 "GT" -> listOf(Color(0xFF4997D0), Color.White)
 "EC" -> listOf(Color(0xFFFFDD00), Color(0xFF034EA2), Color(0xFFED1C24))
 "BO" -> listOf(Color(0xFFD52B1E), Color(0xFFF9E300), Color(0xFF007934))
 "UY" -> listOf(Color.White, Color(0xFF0038A8), Color(0xFFFCD116))
 "PY" -> listOf(Color(0xFFD52B1E), Color.White, Color(0xFF0038A8))
 else -> listOf(Color(0xFF00E5FF), Color(0xFFD500F9), Color(0xFF76FF03), Color(0xFFFFEA00))
}

@Composable fun DjPartyLights(countryCode: String?, isPlaying: Boolean, modifier: Modifier = Modifier) {
 val phase = rememberPhase(isPlaying)
 val colors = remember(countryCode) { djFlagColors(countryCode) }
 Canvas(modifier.fillMaxSize()) {
  for (i in 0 until 7) {
   val color = colors[i % colors.size]
   val sway = sin((phase * 1.7f + i * 0.9f) * PI.toFloat())
   val cx = size.width * (i + 0.5f) / 7f + sway * size.width * 0.06f
   val pulse = 0.16f + 0.13f * (0.5f + 0.5f * sin((phase * 4.2f + i * 1.3f) * PI.toFloat()))
   drawCircle(color.copy(alpha = pulse), size.height * 0.55f, Offset(cx, size.height * 0.15f))
   drawCircle(color.copy(alpha = pulse * 0.8f), size.height * 0.34f, Offset(size.width - cx, size.height * 0.9f))
  }
 }
}

@Composable fun DjFlagConfetti(flagEmoji: String?, isPlaying: Boolean, modifier: Modifier = Modifier) {
 if (flagEmoji.isNullOrBlank() || !isPlaying) return
 val phase = rememberPhase(true)
 BoxWithConstraints(modifier.fillMaxSize()) {
  val w = maxWidth.value; val h = maxHeight.value
  for (i in 0 until 14) {
   val speed = 0.10f + (i % 5) * 0.025f
   val progress = ((phase * speed + i * 0.173f) % 1.25f) - 0.12f
   val x = ((i * 37) % 100) / 100f * w + sin((phase * 2f + i) * PI.toFloat()) * 6f
   Text(flagEmoji, fontSize = (11 + (i % 3) * 3).sp, modifier = Modifier.offset(x = x.dp, y = (progress * h).dp))
  }
 }
}

@Composable fun DjChip(label: String, active: Boolean, onClick: () -> Unit) {
 Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(if (active) Color(0xCC7B1FA2) else Color(0x99000000), RoundedCornerShape(50)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable fun SpaceBrickGraph(isPlaying: Boolean, positionMs: Long, modifier: Modifier = Modifier, countryCode: String? = null, flagEmoji: String? = null, songTitle: String? = null, artistName: String? = null, biography: String? = null, onToggleLyrics: (() -> Unit)? = null, lyricsActive: Boolean = false) {
 val ctx = LocalContext.current
 var party by remember { androidx.compose.runtime.mutableStateOf(DjPrefs.get(ctx, DjPrefs.PARTY, false)) }
 var speaking by remember { androidx.compose.runtime.mutableStateOf(false) }
 val voice = rememberDjVoice()
 var infoDucking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    voice.onSpeechStarted = { infoDucking = true }
    voice.onSpeechFinished = { speaking = false; infoDucking = false }
    // Ducking: mientras la voz da la información, la canción queda de fondo al 20%.
    val playerConnection = echo.music.iad1tya.LocalPlayerConnection.current
    var volumeBeforeInfo by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Float?>(null) }
    androidx.compose.runtime.LaunchedEffect(infoDucking, playerConnection) {
        val player = playerConnection?.player ?: return@LaunchedEffect
        if (infoDucking) {
            if (volumeBeforeInfo == null) {
                val normalVolume = player.volume
                volumeBeforeInfo = normalVolume
                player.volume = normalVolume * 0.2f
            }
        } else {
            volumeBeforeInfo?.let { player.volume = it }
            volumeBeforeInfo = null
        }
    }
    androidx.compose.runtime.DisposableEffect(playerConnection) {
        onDispose {
            val player = playerConnection?.player
            val normalVolume = volumeBeforeInfo
            if (player != null && normalVolume != null) player.volume = normalVolume
            voice.stop()
        }
    }
    androidx.compose.foundation.layout.Box(modifier) {
  SpaceBrickGraphInner(isPlaying = isPlaying, positionMs = positionMs, modifier = Modifier, countryCode = countryCode, flagEmoji = flagEmoji)
  if (party) DjPartyLights(countryCode, isPlaying)
  DjFlagConfetti(flagEmoji, isPlaying)
  androidx.compose.foundation.layout.Row(modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
   DjChip(if (party) "🎉 Fiesta: sí" else "🎉 Fiesta", party) { party = !party; DjPrefs.set(ctx, DjPrefs.PARTY, party) }
   DjChip("🎤 Letra", lyricsActive) { onToggleLyrics?.invoke() }; DjChip(if (speaking) "⏹ Detener" else "ℹ️ Info", speaking) {
    if (speaking) { voice.stop(); speaking = false } else {
     val country = countryCode?.takeIf { it.isNotBlank() }?.let { java.util.Locale("", it).getDisplayCountry(java.util.Locale("es", "MX")) }
     val bio = biography?.replace(Regex("\\s+"), " ")?.trim()?.take(420)
     val text = buildString {
      append("¡Guau! Esta canción es "); append(songTitle ?: "una canción genial"); append(". ")
      if (!artistName.isNullOrBlank()) { append("Del artista o grupo "); append(artistName); append(". ") }
      if (!country.isNullOrBlank()) { append("Su país es "); append(country); append(". ") }
      if (!bio.isNullOrBlank()) append(bio) else append("Todavía no tengo una biografía corta de este artista.")
     }
     speaking = true; voice.speakInfo(text)
    }
   }
  }
 }
}

private object DjGreetingState { var greeted = false }

@Composable fun DjGreetingOverlay() {
 val ctx = LocalContext.current
 var visible by remember { androidx.compose.runtime.mutableStateOf(false) }
 val voice = rememberDjVoice()
 LaunchedEffect(Unit) {
  if (DjGreetingState.greeted) return@LaunchedEffect
  DjGreetingState.greeted = true
  if (!DjPrefs.get(ctx, DjPrefs.GREETING, true)) return@LaunchedEffect
  visible = true
  if (!isMusicPlaying(ctx)) voice.speak("¡Guau! Bienvenido a DJ Capuchino Music, guau guau")
  kotlinx.coroutines.delay(5200)
  visible = false
 }
 if (!visible) return
 androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0xE6000000)).clickable { visible = false; voice.stop() }, contentAlignment = androidx.compose.ui.Alignment.Center) {
  androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
   androidx.compose.foundation.Image(painter = androidx.compose.ui.res.painterResource(echo.music.iad1tya.R.drawable.dj_capuchino_dog), contentDescription = "DJ Capuchino", modifier = Modifier.padding(16.dp).size(300.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
   Text("¡Guau! Bienvenido a DJ Capuchino Music, guau guau", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp))
  }
 }
}

@Composable fun DjGreetingSetting() {
 val ctx = LocalContext.current
 var enabled by remember { androidx.compose.runtime.mutableStateOf(DjPrefs.get(ctx, DjPrefs.GREETING, true)) }
 androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
  androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
   Text("🐶 Saludo de DJ Capuchino", fontSize = 16.sp, fontWeight = FontWeight.Bold)
   Text("El perrito de la tornamesa te saluda al abrir la app", fontSize = 13.sp)
  }
  androidx.compose.material3.Switch(checked = enabled, onCheckedChange = { enabled = it; DjPrefs.set(ctx, DjPrefs.GREETING, it) })
 }
}

@Composable fun DjOpinionesSetting() {
    val ctx = LocalContext.current
    var showDialog by remember { androidx.compose.runtime.mutableStateOf(false) }
    var opinion by remember { androidx.compose.runtime.mutableStateOf("") }
    var savedCount by remember { androidx.compose.runtime.mutableStateOf(0) }
    fun prefs() = ctx.getSharedPreferences("dj_capuchino_opiniones", android.content.Context.MODE_PRIVATE)
    androidx.compose.runtime.LaunchedEffect(Unit) { savedCount = prefs().getStringSet("opiniones", emptySet())?.size ?: 0 }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text("💬 Opiniones", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(if (savedCount > 0) "Cuéntanos qué te gusta o qué mejorar. Guardadas en la app: $savedCount" else "Cuéntanos qué te gusta o qué mejorar", fontSize = 13.sp)
        }
        androidx.compose.material3.Button(onClick = { showDialog = true }) { Text("Opiniones") }
    }
    if (showDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Opiniones") },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text("Escribe tu opinión sobre DJ Capuchino Music. Al enviarla se guardará en la app y se abrirá tu correo para mandarla.")
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp))
                    androidx.compose.material3.OutlinedTextField(value = opinion, onValueChange = { opinion = it }, placeholder = { Text("Escribe tu opinión…") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(enabled = opinion.isNotBlank(), onClick = {
                    val text = opinion.trim()
                    val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                    val all = (prefs().getStringSet("opiniones", emptySet()) ?: emptySet()).toMutableSet()
                    all.add("$stamp\n$text")
                    prefs().edit().putStringSet("opiniones", all).putString("ultima_opinion", text).apply()
                    savedCount = all.size
                    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
                        data = android.net.Uri.parse("mailto:jershonben@gmail.com")
                        putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf("jershonben@gmail.com"))
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "Opinión DJ Capuchino Music")
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    try { ctx.startActivity(intent) } catch (e: Exception) { android.widget.Toast.makeText(ctx, "Opinión guardada en la app. No se encontró una app de correo.", android.widget.Toast.LENGTH_LONG).show() }
                    opinion = ""; showDialog = false
                }) { Text("Enviar") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showDialog = false }) { Text("Cancelar") } }
        )
    }
}
