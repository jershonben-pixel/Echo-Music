package echo.music.iad1tya.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.music.innertube.YouTube
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Small artist biography plus nationality flag for the song (player) screen. */
data class ArtistBioInfo(val biography: String?, val flagEmoji: String?)

private val bioCache = mutableMapOf<String, ArtistBioInfo>()
private val httpClient = OkHttpClient()

@Composable
fun rememberArtistBioInfo(artistId: String?, artistName: String?): ArtistBioInfo {
  var info by remember(artistId, artistName) {
    mutableStateOf(bioCache[artistId ?: artistName] ?: ArtistBioInfo(null, null))
  }
  LaunchedEffect(artistId, artistName) {
    val key = artistId ?: artistName ?: return@LaunchedEffect
    if (bioCache.containsKey(key)) {
      info = bioCache.getValue(key)
      return@LaunchedEffect
    }
    // Biography: real description from the YouTube Music artist page, when present.
    var biography: String? = null
    if (!artistId.isNullOrBlank() && !artistId.startsWith("LOCAL_ARTIST_")) {
      runCatching { YouTube.artist(artistId) }
        .getOrNull()
        ?.getOrNull()
        ?.description
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.let { biography = if (it.length > 300) it.take(300).trimEnd() + "…" else it }
    }
    // Nationality flag: real country from MusicBrainz for an exact, high-score
    // artist match. If there is no reliable match, no flag is shown.
    var flag: String? = null
    if (!artistName.isNullOrBlank()) {
      flag = withContext(Dispatchers.IO) { fetchFlagEmoji(artistName) }
    }
    val result = ArtistBioInfo(biography, flag)
    bioCache[key] = result
    info = result
  }
  return info
}

private fun fetchFlagEmoji(artistName: String): String? =
  runCatching {
      val query = URLEncoder.encode("artist:\"$artistName\"", "UTF-8")
      val request =
        Request.Builder()
          .url("https://musicbrainz.org/ws/2/artist/?query=$query&fmt=json&limit=5")
          .header("User-Agent", "DJCapuchinoMusic/1.4.11.5 (Android)")
          .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@runCatching null
        val artists = JSONObject(response.body?.string() ?: return@runCatching null)
          .optJSONArray("artists") ?: return@runCatching null
        for (i in 0 until artists.length()) {
          val artist = artists.optJSONObject(i) ?: continue
          val score = artist.optInt("score", 0)
          val name = artist.optString("name")
          val country = artist.optString("country")
          if (
            score >= 90 &&
              name.equals(artistName, ignoreCase = true) &&
              country.length == 2
          ) {
            return@runCatching flagEmoji(country)
          }
        }
        null
      }
    }
    .getOrNull()

private fun flagEmoji(countryCode: String): String {
  val code = countryCode.uppercase()
  if (code.length != 2 || code.any { it !in 'A'..'Z' }) return ""
  return code.map { Character.toChars(0x1F1E6 + (it - 'A')).concatToString() }.joinToString("")
}

/**
 * DJ Capuchino space background: near-black deep-space blue gradient with soft
 * deterministic stars. Decorative only.
 */
@Composable
fun SpaceBackground(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    drawRect(
      brush =
        Brush.verticalGradient(
          listOf(Color(0xFF02030A), Color(0xFF04102E), Color(0xFF071A3D), Color(0xFF02030A))
        )
    )
    drawSpaceStars(seed = 7)
  }
}

/** Soft stars drawn inside the current canvas (used over the logo's yellow zone). */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSpaceStars(seed: Int, count: Int = 90) {
  var state = seed * 1103515245 + 12345
  fun next(): Float {
    state = state * 1103515245 + 12345
    return ((state ushr 16) and 0x7FFF) / 32767f
  }
  repeat(count) {
    val x = next() * size.width
    val y = next() * size.height
    val r = 0.6f + next() * 1.7f
    val a = 0.25f + next() * 0.65f
    drawCircle(color = Color.White.copy(alpha = a), radius = r, center = Offset(x, y))
  }
}

/**
 * Small brick-style graph (stacked blocks like a brick equalizer) in space neon
 * colors, shown below the play button.
 *
 * It is coupled to playback: the beat pulse and the per-column pattern are
 * derived from the real playback position, so seeking moves the pattern and
 * pausing lets the bricks decay to rest. Real audio levels would need the
 * Visualizer API (RECORD_AUDIO runtime grant + MODIFY_AUDIO_SETTINGS), which
 * the app does not request, so no new permission is asked for here. Purely
 * decorative; it never touches playback.
 */
@Composable
fun SpaceBrickGraph(isPlaying: Boolean, positionMs: Long = 0L, modifier: Modifier = Modifier) {
  val columns = 28
  val rows = 6
  var phase by remember { mutableFloatStateOf(0f) }
  val levels = remember { FloatArray(columns) { 0.2f } }
  // Latest position without restarting the frame loop on every tick.
  val latestPosition = remember { mutableStateOf(positionMs) }
  latestPosition.value = positionMs

  LaunchedEffect(isPlaying) {
    var lastFrame = -1L
    while (true) {
      withFrameMillis { frame ->
        val dt = if (lastFrame < 0L) 16f else (frame - lastFrame).coerceIn(1L, 64L).toFloat()
        lastFrame = frame
        if (isPlaying) {
          // ~126 BPM beat derived from the real playback position.
          val beatMs = 476f
          val pos = latestPosition.value.toFloat()
          val beatIndex = (pos / beatMs).toInt()
          val beatPhase = (pos % beatMs) / beatMs
          val pulse = exp(-3.2f * beatPhase) // strong on the beat, decays after
          phase += dt * 0.006f * (0.75f + 0.6f * pulse)
          for (col in 0 until columns) {
            // Deterministic pseudo-random target per column and beat.
            var h = (beatIndex * 374761393 + col * 668265263)
            h = (h xor (h ushr 13)) * 1274126177
            val rnd = ((h ushr 16) and 0x7FFF) / 32767f
            val wave = abs(sin(phase + col * 0.55f)) * 0.55f +
              abs(sin(phase * 1.7f + col * 0.23f)) * 0.30f
            val bassBoost = if (col < columns / 3) pulse * 0.45f else pulse * 0.18f
            val target = (0.18f + wave * 0.55f + rnd * 0.22f * pulse + bassBoost)
              .coerceIn(0.12f, 1f)
            // Fast attack, slower decay: musical, not jittery.
            val rate = if (target > levels[col]) 0.55f else 0.16f
            levels[col] += (target - levels[col]) * rate * (dt / 16f).coerceAtMost(2.5f)
          }
        } else {
          for (col in 0 until columns) {
            levels[col] += (0.2f - levels[col]) * 0.08f * (dt / 16f).coerceAtMost(2.5f)
          }
        }
      }
      // Stop the loop once paused and settled to save battery.
      if (!isPlaying && levels.all { abs(it - 0.2f) < 0.01f }) break
    }
  }

  // Level gradient by row (bottom -> top): cyan, blue, green, yellow,
  // orange, red. No purple/pink in the graph.
  val levelColors =
    listOf(
      Color(0xFF00E5FF), // cian
      Color(0xFF2979FF), // azul
      Color(0xFF00E676), // verde
      Color(0xFFFFEA00), // amarillo
      Color(0xFFFF9100), // naranja
      Color(0xFFFF1744), // rojo
    )
  // Read phase so the canvas redraws every frame while playing.
  val redrawTick = phase
  Canvas(
    modifier = modifier.fillMaxWidth().height(38.dp).padding(horizontal = 24.dp, vertical = 2.dp)
  ) {
    val gap = 3.dp.toPx()
    val brickW = (size.width - gap * (columns - 1)) / columns
    val brickH = (size.height - gap * (rows - 1)) / rows
    for (col in 0 until columns) {
      val litRows = (levels[col] * rows + 0.35f).toInt().coerceIn(1, rows)
      for (row in 0 until rows) {
        val fromBottom = rows - 1 - row
        val lit = fromBottom < litRows
        val base = levelColors[fromBottom.coerceIn(0, levelColors.lastIndex)]
        val color =
          if (lit) base.copy(alpha = 0.55f + 0.45f * (fromBottom + 1) / rows)
          else base.copy(alpha = 0.10f)
        drawRoundRect(
          brush = Brush.verticalGradient(listOf(color, color.copy(alpha = color.alpha * 0.6f))),
          topLeft = Offset(col * (brickW + gap), row * (brickH + gap)),
          size = Size(brickW, brickH),
          cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
      }
    }
    if (redrawTick == Float.NaN) drawCircle(Color.Transparent, 0f)
  }
}
