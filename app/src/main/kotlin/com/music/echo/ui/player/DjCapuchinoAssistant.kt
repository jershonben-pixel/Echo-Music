package echo.music.iad1tya.ui.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.playback.queues.YouTubeQueue
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun djNormalize(text: String): String {
    val lower = text.lowercase(Locale("es", "MX"))
    val map = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'ñ' to 'n')
    return lower.map { map[it] ?: it }.joinToString("")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()
}

@Composable
fun DjCapuchinoAssistantButton(
    playerConnection: PlayerConnection,
    mediaMetadata: MediaMetadata?,
    artistBioInfo: ArtistBioInfo?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voice = rememberDjVoice()
    var open by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Dime: pon una canción, o pregúntame quién canta.") }
    var listening by remember { mutableStateOf(false) }
    var savedVolume by remember { mutableStateOf<Float?>(null) }
    val currentMetadata by rememberUpdatedState(mediaMetadata)
    val currentBio by rememberUpdatedState(artistBioInfo)

    fun restoreVolume() {
        val saved = savedVolume ?: return
        savedVolume = null
        runCatching { playerConnection.player.volume = saved }
    }

    fun speak(text: String) {
        status = text
        voice.onSpeechStarted = {
            if (savedVolume == null) {
                val current = runCatching { playerConnection.player.volume }.getOrDefault(1f)
                savedVolume = current
                runCatching { playerConnection.player.volume = (current * 0.16f).coerceIn(0.02f, 1f) }
            }
        }
        voice.onSpeechFinished = { restoreVolume() }
        voice.speakInfo(text)
        scope.launch {
            delay((text.length * 95L + 5000L).coerceAtMost(90000L))
            restoreVolume()
        }
    }

    fun artistName(): String =
        currentMetadata?.artists?.joinToString(", ") { it.name }?.takeIf { it.isNotBlank() } ?: "un artista desconocido"

    fun infoText(): String {
        val meta = currentMetadata ?: return "Todavía no hay ninguna canción sonando. Dime, por ejemplo: pon una canción de Luis Miguel."
        val bio = currentBio?.description?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val countryCode = currentBio?.countryCode
        val country = if (!countryCode.isNullOrBlank()) Locale("", countryCode).getDisplayCountry(Locale("es", "MX")) else ""
        val base = StringBuilder("Estás escuchando ${meta.title}, de ${artistName()}.")
        meta.album?.title?.takeIf { it.isNotBlank() }?.let { base.append(" Del álbum $it.") }
        if (country.isNotBlank()) base.append(" El artista es de $country.")
        if (bio.isNotBlank()) base.append(" ").append(bio.take(650))
        return base.toString()
    }

    fun playQuery(query: String) {
        if (query.isBlank()) { speak("Claro, ¿qué canción o artista quieres que ponga?"); return }
        status = "Buscando: $query"
        scope.launch {
            runCatching {
                val result = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow()
                val songs = result.items.filterIsInstance<SongItem>()
                val words = djNormalize(query).split(" ").filter { it.length > 2 }
                val song = songs.firstOrNull { item ->
                    val hay = djNormalize(item.title + " " + item.artists.joinToString(" ") { it.name })
                    words.isNotEmpty() && words.all { hay.contains(it) }
                } ?: songs.firstOrNull()
                if (song == null) {
                    speak("Perdón, no encontré $query. ¿Me lo repites de otra forma, por favor?")
                } else {
                    playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                    val by = song.artists.joinToString(", ") { it.name }
                    speak(if (by.isBlank()) "Claro, pongo ${song.title}." else "Claro, pongo ${song.title}, de $by.")
                }
            }.onFailure {
                speak("Perdón, no pude buscar eso ahorita. Revisa tu conexión e inténtalo otra vez, por favor.")
            }
        }
    }

    fun handle(raw: String) {
        val text = djNormalize(raw)
        if (text.isBlank()) { speak("Perdón, no te entendí. Dime, por ejemplo: pon una canción, o pregúntame quién canta."); return }
        val player = playerConnection.player
        when {
            text.contains("quien canta") || text.contains("quien es el artista") || text.contains("que cancion es") || text.contains("como se llama") || text.contains("que esta sonando") -> {
                val meta = currentMetadata
                if (meta == null) speak("Todavía no hay ninguna canción sonando.")
                else speak("Esta canción es ${meta.title}, y la canta ${artistName()}.")
            }
            text.contains("de que pais") || text.contains("de donde es") || text.contains("pais es el artista") -> {
                val code = currentBio?.countryCode
                val country = if (!code.isNullOrBlank()) Locale("", code).getDisplayCountry(Locale("es", "MX")) else ""
                if (country.isNotBlank()) speak("${artistName()} es de $country.")
                else if (!currentBio?.description.isNullOrBlank()) speak("No tengo registrado el país, pero te cuento: " + currentBio!!.description!!.replace(Regex("\\s+"), " ").take(450))
                else speak("Perdón, la app no tiene registrado el país de ${artistName()} en este momento.")
            }
            text.contains("informacion") || text.contains("biografia") || text.contains("hablame del artista") || text.contains("cuentame del artista") || text.contains("dime de la cancion") -> speak(infoText())
            text == "pausa" || text.startsWith("pausa ") || text == "para" || text == "deten" || text.contains("pausa la") -> { player.pause(); speak("Listo, pausé la canción.") }
            text == "sigue" || text == "continua" || text == "reanuda" || text.contains("sigue la") || text.contains("continua la") -> { player.play(); speak("Claro, sigue la música.") }
            text.contains("siguiente") -> { player.seekToNextMediaItem(); speak("Va, la siguiente.") }
            text.contains("anterior") -> { player.seekToPreviousMediaItem(); speak("Va, la anterior.") }
            text.contains("sube") && text.contains("volumen") -> { player.volume = (player.volume + 0.2f).coerceIn(0f, 1f); speak("Listo, subí el volumen.") }
            text.contains("baja") && text.contains("volumen") -> { player.volume = (player.volume - 0.2f).coerceIn(0f, 1f); speak("Listo, bajé el volumen.") }
            text == "hola" || text.startsWith("hola ") -> speak("¡Hola! Soy el asistente de DJ Capuchino. Dime qué canción pongo, o pregúntame quién canta.")
            text.contains("gracias") -> speak("Con gusto. Aquí sigo en la tornamesa para lo que necesites.")
            else -> {
                val prefixes = listOf("ponme la cancion", "pon la cancion", "ponme el tema", "pon el tema", "quiero escuchar", "reproduce la cancion", "reproduce", "reproducir", "busca la cancion", "buscar", "busca", "ponme", "pon", "toca", "escucha")
                val prefix = prefixes.firstOrNull { text == it || text.startsWith(it + " ") }
                when {
                    prefix != null -> playQuery(text.removePrefix(prefix).trim().removePrefix("de ").trim())
                    text.startsWith("que ") || text.startsWith("como ") || text.startsWith("cuando ") || text.startsWith("donde ") || text.startsWith("por que ") -> speak("Perdón, eso no te lo entendí bien. Puedes pedirme una canción o preguntarme quién canta, de qué país es el artista, o pedirme la información.")
                    text.split(" ").size >= 2 -> playQuery(raw.trim())
                    else -> speak("Perdón, no te entendí. Dime, por ejemplo: pon una canción, o pregúntame quién canta.")
                }
            }
        }
    }

    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true; status = "Te escucho… habla ahora 🎤" }
            override fun onBeginningOfSpeech() { status = "Te escucho…" }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    speak("Perdón, no te entendí. Toca Hablar e inténtalo otra vez, o escríbelo aquí.")
                } else {
                    status = "No pude escuchar ahorita. Puedes escribir tu pedido aquí abajo."
                }
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isBlank()) speak("Perdón, no te entendí. ¿Me lo repites, por favor?")
                else { input = heard; handle(heard) }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!heard.isNullOrBlank()) input = heard
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { runCatching { recognizer?.destroy() } }
    }

    fun startListening() {
        val rec = recognizer
        if (rec == null) { status = "Este teléfono no tiene reconocimiento de voz disponible. Escríbeme tu pedido aquí abajo."; return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-MX")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { rec.startListening(intent) }.onFailure { status = "No pude abrir el micrófono. Puedes escribir tu pedido aquí abajo." }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening()
        else status = "Sin permiso de micrófono no te puedo escuchar, pero puedes escribir tu pedido aquí abajo."
    }

    fun listenWithPermission() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening()
        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    Button(onClick = { open = true; listenWithPermission() }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text("🎤🐶 Asistente")
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("🐶 Asistente DJ Capuchino") },
            text = {
                Column {
                    Text(status)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("Escribe tu pedido") }, placeholder = { Text("pon … / ¿quién canta?") }, modifier = Modifier.fillMaxWidth(), singleLine = false)
                    Spacer(Modifier.height(8.dp))
                    Text("Ejemplos: pon Despacito, pausa, siguiente, sube el volumen, ¿de qué país es el artista?, dime la información.")
                }
            },
            confirmButton = {
                Row {
                    OutlinedButton(onClick = { listenWithPermission() }) { Text(if (listening) "Escuchando…" else "🎤 Hablar") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { if (input.isNotBlank()) handle(input) }) { Text("Enviar") }
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cerrar") } },
        )
    }
}
