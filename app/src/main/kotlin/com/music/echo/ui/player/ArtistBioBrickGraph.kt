package echo.music.iad1tya.ui.player
import echo.music.iad1tya.R
import android.graphics.Movie
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.Image

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.music.innertube.YouTube
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Small artist biography plus nationality flag for the song (player) screen. */
data class ArtistBioInfo(val biography: String?, val flagEmoji: String?, val countryCode: String? = null)

private val bioCache = mutableMapOf<String, ArtistBioInfo>()
// Short timeouts: the flag lookup must never hang around competing with playback.
private val httpClient =
  OkHttpClient.Builder()
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(5, TimeUnit.SECONDS)
    .callTimeout(8, TimeUnit.SECONDS)
    .build()

@Composable
fun rememberArtistBioInfo(artistId: String?, artistName: String?): ArtistBioInfo {
  var info by remember(artistId, artistName) {
    mutableStateOf(bioCache[artistId ?: artistName] ?: ArtistBioInfo(null, null, null))
  }
  LaunchedEffect(artistId, artistName) {
    val key = artistId ?: artistName ?: return@LaunchedEffect
    if (bioCache.containsKey(key)) {
      info = bioCache.getValue(key)
      return@LaunchedEffect
    }
    // Playback first: original-artist tracks resolve their stream through the
    // same InnerTube client right when the song starts, and firing the artist
    // browse request at that exact moment competes with (and can crowd out /
    // rate-limit) stream resolution, so those songs failed to start while
    // covers/mixes played. Wait until playback is underway, then fetch the
    // biography/flag off the main thread with a hard timeout. If the user
    // skips before the delay ends, LaunchedEffect cancels and nothing is sent.
    delay(6_000)
    // Biography + nationality: Wikipedia first (more reliable), fallbacks below.
    var wikiBio: String? = null
    var wikiCountry: String? = null
    if (!artistName.isNullOrBlank()) {
      val wiki = withTimeoutOrNull(15_000) {
        withContext(Dispatchers.IO) { fetchWikipedia(artistName) }
      }
      wikiBio = wiki?.first
      wikiCountry = wiki?.second
    }
    var biography: String? = wikiBio?.let { it + "\nFuente: Wikipedia" }
    if (biography == null && !artistId.isNullOrBlank() && !artistId.startsWith("LOCAL_ARTIST_")) {
      biography =
        withTimeoutOrNull(10_000) {
          withContext(Dispatchers.IO) {
            runCatching { YouTube.artist(artistId) }
              .getOrNull()
              ?.getOrNull()
              ?.description
              ?.replace(Regex("\\s+"), " ")
              ?.trim()
              ?.takeIf { it.isNotBlank() }
              ?.let { if (it.length > 300) it.take(300).trimEnd() + "…" else it }
          }
        }
    }
    // Nationality flag: real country from MusicBrainz for an exact, high-score
    // artist match. If there is no reliable match, no flag is shown.
    var country: String? = wikiCountry
    if (country == null && !artistName.isNullOrBlank()) {
      country =
        withTimeoutOrNull(30_000) {
          withContext(Dispatchers.IO) { fetchCountryCode(artistName) }
        }
    }
    val result = ArtistBioInfo(biography, country?.let { flagEmoji(it) }, country)
    // Only cache hits: a busy/failed MusicBrainz lookup (The Beatles photo,
    // 2026-12-14: biography shown, no flag) must be retried next time instead
    // of being remembered as "no country" for the whole session.
    if (biography != null || country != null) bioCache[key] = result
    info = result
  }
  return info
}

private fun normalizeArtistName(name: String): String {
  var n =
    java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
      .replace(Regex("\\p{Mn}+"), "")
      .lowercase()
      .replace("&", " and ")
      .replace(Regex("[^a-z0-9 ]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  // MusicBrainz sort-names flip the article: "Beatles, The" -> "the beatles".
  if (n.endsWith(" the")) n = "the " + n.removeSuffix(" the").trim()
  return n
}

/** Unambiguous iconic artists, used only when MusicBrainz cannot answer. */
private val knownArtistCountries =
  mapOf(
    "the beatles" to "GB", "the rolling stones" to "GB", "queen" to "GB",
    "led zeppelin" to "GB", "pink floyd" to "GB", "the who" to "GB",
    "black sabbath" to "GB", "deep purple" to "GB", "david bowie" to "GB",
    "elton john" to "GB", "adele" to "GB", "ed sheeran" to "GB",
    "coldplay" to "GB", "oasis" to "GB", "blur" to "GB", "radiohead" to "GB",
    "abba" to "SE", "bts" to "KR", "blackpink" to "KR",
    "shakira" to "CO", "j balvin" to "CO", "karol g" to "CO",
    "bad bunny" to "PR", "daddy yankee" to "PR",
    "vicente fernandez" to "MX", "juan gabriel" to "MX", "luis miguel" to "MX",
    "maná" to "MX", "mana" to "MX", "caifanes" to "MX", "cafe tacvba" to "MX",
    "michael jackson" to "US", "madonna" to "US", "metallica" to "US",
    "nirvana" to "US", "the doors" to "US", "bob dylan" to "US",
    "rammstein" to "DE", "daft punk" to "FR", "ac dc" to "AU",
    "soda stereo" to "AR", "gustavo cerati" to "AR",
    "los prisioneros" to "CL", "héroes del silencio" to "ES",
    "heroes del silencio" to "ES", "mecano" to "ES", "rosalia" to "ES",
    "enrique iglesias" to "ES", "ricky martin" to "PR",
    "celia cruz" to "CU", "buena vista social club" to "CU",
    "bob marley" to "JM", "u2" to "IE", "the cranberries" to "IE",
    "a ha" to "NO", "roxette" to "SE", "ace of base" to "SE",
    "official hige dandism" to "JP", "yoasobi" to "JP", "lisa" to "JP",
  )

/** Country/area names (and a few birth cities) -> ISO code. */
private fun isoForAreaName(name: String?): String? =
  when (normalizeArtistName(name ?: "")) {
    "united kingdom", "england", "scotland", "wales", "northern ireland",
    "london", "liverpool", "manchester", "birmingham", "leeds", "glasgow" -> "GB"
    "united states", "usa", "new york", "los angeles", "nashville", "chicago" -> "US"
    "mexico", "mexico city", "guadalajara", "monterrey" -> "MX"
    "spain", "madrid", "barcelona" -> "ES"
    "colombia", "bogota", "medellin" -> "CO"
    "argentina", "buenos aires" -> "AR"
    "chile", "santiago" -> "CL"
    "peru", "lima" -> "PE"
    "venezuela", "caracas" -> "VE"
    "ecuador", "quito" -> "EC"
    "bolivia" -> "BO"
    "paraguay" -> "PY"
    "uruguay", "montevideo" -> "UY"
    "brazil", "brasil", "sao paulo", "rio de janeiro" -> "BR"
    "guatemala" -> "GT"
    "honduras" -> "HN"
    "el salvador" -> "SV"
    "nicaragua" -> "NI"
    "costa rica" -> "CR"
    "panama" -> "PA"
    "cuba", "havana", "la habana" -> "CU"
    "dominican republic" -> "DO"
    "puerto rico", "san juan" -> "PR"
    "canada", "toronto" -> "CA"
    "france", "paris" -> "FR"
    "italy", "italia", "rome", "roma", "milan" -> "IT"
    "germany", "deutschland", "berlin", "hamburg", "munich" -> "DE"
    "portugal", "lisbon", "lisboa" -> "PT"
    "netherlands", "amsterdam" -> "NL"
    "belgium" -> "BE"
    "switzerland" -> "CH"
    "austria", "vienna", "wien" -> "AT"
    "sweden", "stockholm" -> "SE"
    "norway", "oslo" -> "NO"
    "denmark" -> "DK"
    "finland" -> "FI"
    "ireland", "dublin" -> "IE"
    "poland" -> "PL"
    "ukraine" -> "UA"
    "russia" -> "RU"
    "turkey", "turkiye" -> "TR"
    "japan", "tokyo", "osaka" -> "JP"
    "south korea", "korea", "seoul" -> "KR"
    "china", "beijing" -> "CN"
    "india", "mumbai" -> "IN"
    "australia", "sydney", "melbourne" -> "AU"
    "new zealand" -> "NZ"
    "south africa" -> "ZA"
    "nigeria" -> "NG"
    "egypt" -> "EG"
    "morocco" -> "MA"
    "israel" -> "IL"
    "saudi arabia" -> "SA"
    "jamaica", "kingston" -> "JM"
    "haiti" -> "HT"
    "philippines", "manila" -> "PH"
    "indonesia", "jakarta" -> "ID"
    "thailand", "bangkok" -> "TH"
    "vietnam" -> "VN"
    else -> null
  }

private fun countryFromArtistJson(artist: JSONObject): String? {
  val direct = artist.optString("country")
  if (direct.length == 2) return direct.uppercase()
  for (field in listOf("area", "begin-area", "end-area")) {
    val area = artist.optJSONObject(field) ?: continue
    val codes = area.optJSONArray("iso-3166-1-codes")
    if (codes != null && codes.length() > 0) {
      val code = codes.optString(0)
      if (code.length == 2) return code.uppercase()
    }
    isoForAreaName(area.optString("name"))?.let { return it }
  }
  // Area relations (born/formed in ...) from an MBID lookup.
  val relations = artist.optJSONArray("relations")
  if (relations != null) {
    for (i in 0 until relations.length()) {
      val rel = relations.optJSONObject(i) ?: continue
      if (rel.optString("target-type") != "area") continue
      val area = rel.optJSONObject("area") ?: continue
      val codes = area.optJSONArray("iso-3166-1-codes")
      if (codes != null && codes.length() > 0 && codes.optString(0).length == 2) {
        return codes.optString(0).uppercase()
      }
      isoForAreaName(area.optString("name"))?.let { return it }
    }
  }
  return null
}

private fun musicBrainzGet(url: String): JSONObject? =
  runCatching {
      val request =
        Request.Builder()
          .url(url)
          .header(
            "User-Agent",
            "DJCapuchinoMusic/1.4.11.5 ( https://github.com/Jershonben-pixel/Echo-Music )",
          )
          .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@runCatching null
        val json = JSONObject(response.body?.string() ?: return@runCatching null)
        // MusicBrainz answers 200 with {"error": "...busy..."} when overloaded.
        if (json.has("error")) null else json
      }
    }
    .getOrNull()

private suspend fun fetchCountryCode(artistName: String): String? {
  val wanted = normalizeArtistName(artistName)
  val wantedNoThe = wanted.removePrefix("the ").trim()
  // Iconic unambiguous artists never depend on MusicBrainz being up
  // (The Beatles = GB even while the search server is busy).
  (knownArtistCountries[wanted] ?: knownArtistCountries[wantedNoThe]
    ?: knownArtistCountries["the $wantedNoThe"])?.let { return it }
  // Query variants, retried: MusicBrainz search is often busy/rate-limited,
  // which previously left even The Beatles without a flag.
  val queries =
    listOf(
      "artist:\"$artistName\"",
      "artist:$artistName",
      artistName,
      "alias:\"$artistName\"",
    )
  var bestCountry: String? = null
  var bestScore = -1
  var ambiguous = false
  for ((attempt, rawQuery) in queries.withIndex()) {
    if (attempt > 0) delay(1_200)
    val query = URLEncoder.encode(rawQuery, "UTF-8")
    val json =
      musicBrainzGet(
        "https://musicbrainz.org/ws/2/artist/?query=$query&fmt=json&limit=10"
      ) ?: continue
    val artists = json.optJSONArray("artists") ?: continue
    for (i in 0 until artists.length()) {
      val artist = artists.optJSONObject(i) ?: continue
      val score = artist.optInt("score", 0)
      val names = mutableListOf(artist.optString("name"), artist.optString("sort-name"))
      val aliases = artist.optJSONArray("aliases")
      if (aliases != null) {
        for (j in 0 until aliases.length()) {
          val alias = aliases.optJSONObject(j) ?: continue
          names += alias.optString("name")
          names += alias.optString("sort-name")
        }
      }
      val exact =
        names.any {
          val n = normalizeArtistName(it)
          n == wanted || n.removePrefix("the ").trim() == wantedNoThe
        }
      // Exact name/alias match is safe well below the old score>=90 bar;
      // non-exact matches still need a very high score.
      if (!exact && score < 95) continue
      if (exact && score < 50) continue
      var country = countryFromArtistJson(artist)
      if (country == null && exact) {
        // Search rows can lack area data: look the artist up by MBID with
        // aliases and area relations (begin-area Liverpool -> GB, etc.).
        val mbid = artist.optString("id")
        if (mbid.isNotBlank()) {
          delay(600)
          musicBrainzGet(
            "https://musicbrainz.org/ws/2/artist/$mbid?inc=aliases+area-rels&fmt=json"
          )?.let { country = countryFromArtistJson(it) }
        }
      }
      if (country == null) continue
      when {
        score > bestScore -> {
          bestScore = score
          bestCountry = country
          ambiguous = false
        }
        score == bestScore && country != bestCountry -> ambiguous = true
      }
    }
    if (bestCountry != null && bestScore >= 90) break
  }
  if (bestCountry != null && !ambiguous) return bestCountry
  // Last resort for iconic, unambiguous artists when MusicBrainz is busy.
  return knownArtistCountries[wanted] ?: knownArtistCountries[wantedNoThe]
    ?: knownArtistCountries["the $wantedNoThe"]
}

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
fun SpaceBrickGraphInner(isPlaying: Boolean, positionMs: Long = 0L, modifier: Modifier = Modifier, countryCode: String? = null, flagEmoji: String? = null) {
  val columns = 28
  val rows = 6
  var phase by remember { mutableFloatStateOf(0f) }
    var dancePhase by remember { mutableFloatStateOf(0f) }
  var danceAmp by remember { mutableFloatStateOf(0f) }
  val levels = remember { FloatArray(columns) { 0.2f } }
  // Latest position without restarting the frame loop on every tick.
  // Written in SideEffect, never during composition.
  val latestPosition = remember { mutableStateOf(positionMs) }
  androidx.compose.runtime.SideEffect { latestPosition.value = positionMs }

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
                    danceAmp += (1f - danceAmp) * 0.04f
                    dancePhase += dt * 0.009f * danceAmp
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
          // Dance settles smoothly to rest instead of freezing mid-move.
          danceAmp *= 0.94f
          if (danceAmp > 0.01f) dancePhase += dt * 0.009f * danceAmp
          // Advance phase so the draw-phase read redraws the decay.
          phase += dt * 0.001f
          for (col in 0 until columns) {
            levels[col] += (0.2f - levels[col]) * 0.08f * (dt / 16f).coerceAtMost(2.5f)
          }
        }
      }
      // Stop the loop once paused and settled to save battery.
      if (!isPlaying && danceAmp <= 0.01f && levels.all { abs(it - 0.2f) < 0.01f }) break
    }
  }

  // Brick colors = colors of the artist country's flag (same country as the
  // flag next to the name). Fallback: level gradient cyan..red.
  val fallbackColors = listOf(
    Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFF00E676),
    Color(0xFFFFEA00), Color(0xFFFF9100), Color(0xFFFF1744),
  )
  val palette = flagPalette(countryCode)
  val levelColors = if (palette == null) fallbackColors
    else List(rows) { i -> palette[i * palette.size / rows] }
  Box(modifier = modifier.fillMaxWidth().height(88.dp).padding(horizontal = 16.dp, vertical = 4.dp),
      contentAlignment = Alignment.Center) {
    // Complete flag (with coat of arms when the flag carries one) as a soft,
    // undistorted backdrop behind the bricks. Symbols are never altered.
        val flagCode = countryCode?.trim()?.lowercase()?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
        if (flagCode != null) {
            AsyncImage(
                model = "https://flagcdn.com/w640/" + flagCode + ".png",
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).graphicsLayer(alpha = 0.58f),
            )
            Box(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.20f)))
        } else {
            Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(
                    Brush.verticalGradient(listOf(Color(0xFF0B1035), Color(0xFF2A1458), Color(0xFF050510))),
                ),
            )
            Text(text = "✦  ·  ✧   ·   ✦", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.align(Alignment.TopCenter))
        }
        // Perrito bailando por partes: misma imagen en 3 franjas (cabeza,
        // hombros, cintura) con movimientos desfasados y naturales.
                // DJ Capuchino bailando: GIF en bucle solo mientras suena la cancion.
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(82.dp)
                .height(84.dp)
                .clip(RoundedCornerShape(16.dp))
        ) {
            DjCapuchinoDancingGif(isPlaying = isPlaying, modifier = Modifier.fillMaxSize())
        }

  Canvas(modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(end = 88.dp).height(72.dp)) {
    // Read phase in the draw phase only, so each frame redraws the bricks
    // without recomposing the player screen on the main thread.
    val redrawTick = phase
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
}


/** Nationality words (es/en) -> ISO code, for Wikipedia summaries. */
private fun isoForNationality(text: String): String? {
  val t = " " + normalizeArtistName(text) + " "
  val map = listOf(
    listOf("mexicano", "mexicana", "mexican", "mexico") to "MX",
    listOf("estadounidense", "american", "united states") to "US",
    listOf("britanico", "britanica", "british", "ingles", "inglesa", "english", "escoces", "gales") to "GB",
    listOf("espanol", "espanola", "spanish", "espana") to "ES",
    listOf("colombiano", "colombiana", "colombian") to "CO",
    listOf("argentino", "argentina", "argentine", "argentinian") to "AR",
    listOf("chileno", "chilena", "chilean") to "CL",
    listOf("peruano", "peruana", "peruvian") to "PE",
    listOf("venezolano", "venezolana", "venezuelan") to "VE",
    listOf("ecuatoriano", "ecuatoriana", "ecuadorian") to "EC",
    listOf("boliviano", "boliviana", "bolivian") to "BO",
    listOf("paraguayo", "paraguaya", "paraguayan") to "PY",
    listOf("uruguayo", "uruguaya", "uruguayan") to "UY",
    listOf("brasileno", "brasilena", "brazilian", "brasil") to "BR",
    listOf("guatemalteco", "guatemalteca", "guatemalan") to "GT",
    listOf("hondureno", "hondurena", "honduran") to "HN",
    listOf("salvadoreno", "salvadorena", "salvadoran") to "SV",
    listOf("nicaraguense", "nicaraguan") to "NI",
    listOf("costarricense", "costa rican") to "CR",
    listOf("panameno", "panamena", "panamanian") to "PA",
    listOf("cubano", "cubana", "cuban") to "CU",
    listOf("dominicano", "dominicana", "dominican") to "DO",
    listOf("puertorriqueno", "puertorriquena", "puerto rican", "puerto rico") to "PR",
    listOf("canadiense", "canadian") to "CA",
    listOf("frances", "francesa", "french") to "FR",
    listOf("italiano", "italiana", "italian") to "IT",
    listOf("aleman", "alemana", "german") to "DE",
    listOf("portugues", "portuguesa", "portuguese") to "PT",
    listOf("neerlandes", "holandes", "dutch") to "NL",
    listOf("belga", "belgian") to "BE",
    listOf("suizo", "suiza", "swiss") to "CH",
    listOf("austriaco", "austriaca", "austrian") to "AT",
    listOf("sueco", "sueca", "swedish") to "SE",
    listOf("noruego", "noruega", "norwegian") to "NO",
    listOf("danes", "danesa", "danish") to "DK",
    listOf("finlandes", "finlandesa", "finnish") to "FI",
    listOf("irlandes", "irlandesa", "irish") to "IE",
    listOf("polaco", "polaca", "polish") to "PL",
    listOf("ucraniano", "ucraniana", "ukrainian") to "UA",
    listOf("ruso", "rusa", "russian") to "RU",
    listOf("turco", "turca", "turkish") to "TR",
    listOf("japones", "japonesa", "japanese") to "JP",
    listOf("surcoreano", "surcoreana", "south korean", "coreano", "coreana", "korean") to "KR",
    listOf("chino", "china", "chinese") to "CN",
    listOf("indio", "india", "indian") to "IN",
    listOf("australiano", "australiana", "australian") to "AU",
    listOf("neozelandes", "neozelandesa", "new zealand") to "NZ",
    listOf("sudafricano", "sudafricana", "south african") to "ZA",
    listOf("nigeriano", "nigeriana", "nigerian") to "NG",
    listOf("egipcio", "egipcia", "egyptian") to "EG",
    listOf("marroqui", "moroccan") to "MA",
    listOf("israeli", "israeli") to "IL",
    listOf("saudi", "saudi arabian") to "SA",
    listOf("jamaicano", "jamaicana", "jamaican") to "JM",
    listOf("haitiano", "haitiana", "haitian") to "HT",
    listOf("filipino", "filipina", "filipino") to "PH",
    listOf("indonesio", "indonesia", "indonesian") to "ID",
    listOf("tailandes", "tailandesa", "thai") to "TH",
    listOf("vietnamita", "vietnamese") to "VN",
  )
  // Earliest mention in the text wins (nationality usually comes first).
  var best: Pair<Int, String>? = null
  for ((words, code) in map) for (w in words) {
    val i = t.indexOf(" $w ")
    if (i >= 0 && (best == null || i < best.first)) best = i to code
  }
  return best?.second
}

/**
 * Wikipedia (system language es/en) summary for the artist: biography text
 * plus nationality country code parsed from the summary. Null when there is
 * no matching article; callers fall back to YouTube/MusicBrainz.
 */
private fun fetchWikipedia(artistName: String): Pair<String, String?>? {
  val lang = if (java.util.Locale.getDefault().language == "es") "es" else "en"
  val title = URLEncoder.encode(artistName.trim().replace(" ", "_"), "UTF-8")
  val req = Request.Builder()
    .url("https://$lang.wikipedia.org/api/rest_v1/page/summary/$title")
    .header("User-Agent", "DJCapuchinoMusic/1.4 (Android)")
    .build()
  return runCatching {
    httpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return@use null
      val json = JSONObject(resp.body?.string() ?: return@use null)
      if (json.optString("type") == "disambiguation") return@use null
      val extract = json.optString("extract").replace(Regex("\\s+"), " ").trim()
      if (extract.isBlank()) return@use null
      val description = json.optString("description")
      val country = isoForNationality(description + ". " + extract.take(400))
      val bio = if (extract.length > 300) extract.take(300).trimEnd() + "…" else extract
      bio to country
    }
  }.getOrNull()
}

/** Flag colors by ISO country code (common countries). Null = fallback. */
private fun flagPalette(code: String?): List<Color>? {
  val w = Color(0xFFFFFFFF); val r = Color(0xFFD32F2F); val g = Color(0xFF1B8A4B)
  val b = Color(0xFF1565C0); val y = Color(0xFFFFD600); val k = Color(0xFF212121)
  val sky = Color(0xFF4FC3F7); val o = Color(0xFFF57C00)
  return when (code?.uppercase()) {
    "MX" -> listOf(g, w, r)
    "US" -> listOf(r, w, b)
    "ES" -> listOf(r, y, r)
    "CO" -> listOf(y, b, r)
    "AR" -> listOf(sky, w, sky)
    "CL" -> listOf(b, w, r)
    "PE" -> listOf(r, w, r)
    "VE" -> listOf(y, b, r)
    "EC" -> listOf(y, b, r)
    "BO" -> listOf(r, y, g)
    "PY" -> listOf(r, w, b)
    "UY" -> listOf(w, b, y)
    "BR" -> listOf(g, y, b)
    "GT" -> listOf(sky, w, sky)
    "HN" -> listOf(sky, w, sky)
    "SV" -> listOf(b, w, b)
    "NI" -> listOf(b, w, b)
    "CR" -> listOf(b, w, r)
    "PA" -> listOf(w, r, b)
    "CU" -> listOf(b, w, r)
    "DO" -> listOf(b, w, r)
    "PR" -> listOf(r, w, b)
    "CA" -> listOf(r, w, r)
    "GB" -> listOf(b, w, r)
    "FR" -> listOf(b, w, r)
    "IT" -> listOf(g, w, r)
    "DE" -> listOf(k, r, y)
    "PT" -> listOf(g, r, y)
    "NL" -> listOf(r, w, b)
    "BE" -> listOf(k, y, r)
    "CH" -> listOf(r, w)
    "AT" -> listOf(r, w, r)
    "SE" -> listOf(b, y)
    "NO" -> listOf(r, w, b)
    "DK" -> listOf(r, w)
    "FI" -> listOf(w, b)
    "IE" -> listOf(g, w, o)
    "PL" -> listOf(w, r)
    "UA" -> listOf(b, y)
    "RU" -> listOf(w, b, r)
    "TR" -> listOf(r, w)
    "JP" -> listOf(w, r)
    "KR" -> listOf(w, r, b, k)
    "CN" -> listOf(r, y)
    "IN" -> listOf(o, w, g, b)
    "AU" -> listOf(b, w, r)
    "NZ" -> listOf(b, w, r)
    "ZA" -> listOf(g, y, k, b, r, w)
    "NG" -> listOf(g, w, g)
    "EG" -> listOf(r, w, k)
    "MA" -> listOf(r, g)
    "IL" -> listOf(b, w, b)
    "SA" -> listOf(g, w)
    "AE" -> listOf(g, w, k, r)
    "JM" -> listOf(g, y, k)
    "HT" -> listOf(b, r, w)
    "PH" -> listOf(b, r, w, y)
    "ID" -> listOf(r, w)
    "TH" -> listOf(r, w, b)
    "VN" -> listOf(r, y)
    else -> null
  }
}


@Composable
private fun DjCapuchinoDancingGif(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val movie = remember(context) {
        runCatching {
            context.resources.openRawResource(R.raw.dj_capuchino_dancing).use { Movie.decodeStream(it) }
        }.getOrNull()
    }
    var gifTimeMs by remember { mutableStateOf(0L) }
    LaunchedEffect(isPlaying, movie) {
        if (!isPlaying || movie == null) return@LaunchedEffect
        var lastFrameMs = withFrameMillis { it }
        while (true) {
            val frameMs = withFrameMillis { it }
            gifTimeMs += (frameMs - lastFrameMs).coerceIn(0L, 100L)
            lastFrameMs = frameMs
        }
    }
    Canvas(modifier = modifier) {
        val gif = movie ?: return@Canvas
        val duration = gif.duration().takeIf { it > 0 } ?: 1400
        gif.setTime((gifTimeMs % duration).toInt())
        val scale = maxOf(size.width / gif.width().coerceAtLeast(1), size.height / gif.height().coerceAtLeast(1))
        val dx = (size.width - gif.width() * scale) / 2f
        val dy = (size.height - gif.height() * scale) / 2f
        with(drawContext.canvas.nativeCanvas) {
            save()
            translate(dx, dy)
            scale(scale, scale)
            gif.draw(this, 0f, 0f)
            restore()
                val beat = sin(gifTimeMs / 190f)
                val hop = kotlin.math.abs(sin(gifTimeMs / 260f))
                val catR = size.minDimension * 0.16f
                val cx = size.width - catR * 1.25f + beat * catR * 0.18f
                val cy = size.height - catR * 1.55f - hop * catR * 0.45f
                drawLine(Color(0xFFFFB74D), Offset(cx - catR * 0.7f, cy + catR * 0.55f), Offset(cx - catR * 1.45f, cy + catR * (0.1f + beat * 0.35f)), catR * 0.22f)
                drawOval(Color(0xFFFFCC80), Offset(cx - catR * 0.75f, cy + catR * 0.25f), Size(catR * 1.5f, catR * 1.15f))
                drawCircle(Color(0xFFFFE0B2), catR * 0.78f, Offset(cx, cy))
                drawPath(Path().apply { moveTo(cx - catR * 0.65f, cy - catR * 0.45f); lineTo(cx - catR * 0.5f, cy - catR * 1.15f); lineTo(cx - catR * 0.05f, cy - catR * 0.65f); close() }, Color(0xFFFFB74D))
                drawPath(Path().apply { moveTo(cx + catR * 0.65f, cy - catR * 0.45f); lineTo(cx + catR * 0.5f, cy - catR * 1.15f); lineTo(cx + catR * 0.05f, cy - catR * 0.65f); close() }, Color(0xFFFFB74D))
                drawCircle(Color.White, catR * 0.28f, Offset(cx - catR * 0.95f, cy + catR * (0.55f + beat * 0.45f)))
                drawCircle(Color.White, catR * 0.28f, Offset(cx + catR * 0.95f, cy + catR * (0.55f - beat * 0.45f)))
                drawCircle(Color.Black, catR * 0.09f, Offset(cx - catR * 0.28f, cy - catR * 0.1f))
                drawCircle(Color.Black, catR * 0.09f, Offset(cx + catR * 0.28f, cy - catR * 0.1f))
                drawCircle(Color(0xFFFF2BD6), catR * 0.11f, Offset(cx, cy + catR * 0.18f))
        }
    }
}
