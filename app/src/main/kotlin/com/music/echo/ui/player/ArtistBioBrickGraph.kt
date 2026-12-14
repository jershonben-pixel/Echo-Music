package echo.music.iad1tya.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
 * Small brick-style graph (stacked blocks like a brick equalizer) in space neon
 * colors, shown below the play button. It animates while music is playing and
 * rests low when paused. Purely decorative; it never touches playback.
 */
@Composable
fun SpaceBrickGraph(isPlaying: Boolean, modifier: Modifier = Modifier) {
  val transition = rememberInfiniteTransition(label = "spaceBricks")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (2 * Math.PI).toFloat(),
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1400, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "spaceBricksPhase",
    )
  val spaceColors =
    listOf(
      Color(0xFF00E5FF), // cyan espacial
      Color(0xFF7C4DFF), // morado espacial
      Color(0xFFFF40A0), // rosa neón
      Color(0xFF00FFA3), // verde neón
    )
  Canvas(
    modifier = modifier.fillMaxWidth().height(34.dp).padding(horizontal = 24.dp, vertical = 2.dp)
  ) {
    val columns = 28
    val rows = 5
    val gap = 3.dp.toPx()
    val brickW = (size.width - gap * (columns - 1)) / columns
    val brickH = (size.height - gap * (rows - 1)) / rows
    for (col in 0 until columns) {
      val wave =
        if (isPlaying) {
          val a = abs(sin(phase + col * 0.55f))
          val b = abs(sin(phase * 1.7f + col * 0.23f))
          (0.25f + 0.75f * (a * 0.65f + b * 0.35f))
        } else {
          0.2f
        }
      val litRows = (wave * rows).toInt().coerceIn(1, rows)
      for (row in 0 until rows) {
        val fromBottom = rows - 1 - row
        val lit = fromBottom < litRows
        val base = spaceColors[(col + fromBottom) % spaceColors.size]
        val color = if (lit) base.copy(alpha = 0.55f + 0.45f * (fromBottom + 1) / rows)
        else base.copy(alpha = 0.10f)
        drawRoundRect(
          brush = Brush.verticalGradient(listOf(color, color.copy(alpha = color.alpha * 0.6f))),
          topLeft = Offset(col * (brickW + gap), row * (brickH + gap)),
          size = Size(brickW, brickH),
          cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
      }
    }
  }
}
