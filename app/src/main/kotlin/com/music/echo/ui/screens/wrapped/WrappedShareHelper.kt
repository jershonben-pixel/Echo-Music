package com.music.echo.ui.screens.wrapped

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import echo.music.iad1tya.db.entities.Song
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Song?.artistsText: String
  get() = this?.artists?.joinToString(", ") { it.name }?.ifBlank { null } ?: "Various Artists"

enum class WrappedPosterTheme(
  val displayName: String,
  val composeBg: Color,
  val composeBg2: Color,
  val composeAccent: Color,
  val composeHeadline: Color,
  val composeSecondary: Color,
) {
  VIOLET_MINT(
    "Neon Violet",
    Color(0xFF2810C0),
    Color(0xFF8B5CF6),
    Color(0xFF00F5D4),
    Color.White,
    Color(0xFFD8CCFF),
  ),
  OBSIDIAN(
    "Obsidian",
    Color(0xFF0D0D10),
    Color(0xFF3F3F46),
    Color(0xFFC6F432),
    Color.White,
    Color(0xFFA1A1AA),
  ),
  FIRE_RED(
    "Crimson Gold",
    Color(0xFFB3122E),
    Color(0xFFF97316),
    Color(0xFFFFDF00),
    Color.White,
    Color(0xFFFFD0D6),
  ),
  COBALT_BLUE(
    "Electric Cobalt",
    Color(0xFF1B2F7A),
    Color(0xFF0EA5E9),
    Color(0xFF7DD3FC),
    Color.White,
    Color(0xFFC7D7FB),
  ),
  SUNSET_ORANGE(
    "Sunset",
    Color(0xFFC2410C),
    Color(0xFFF59E0B),
    Color(0xFFFFF4D6),
    Color.White,
    Color(0xFFFFD9B8),
  ),
  BUBBLEGUM(
    "Bubblegum",
    Color(0xFFD0246F),
    Color(0xFFF472B6),
    Color(0xFFFFF0A3),
    Color.White,
    Color(0xFFFFD6E8),
  ),
  FOREST(
    "Forest",
    Color(0xFF053D2F),
    Color(0xFF10B981),
    Color(0xFFD9F99D),
    Color.White,
    Color(0xFFB4E6D2),
  ),
  PAPER(
    "Paper",
    Color(0xFFF3EEE4),
    Color(0xFFE4D6BE),
    Color(0xFFE4572E),
    Color(0xFF15120F),
    Color(0xFF5E5850),
  ),
}

object WrappedShareHelper {

  private const val INSTAGRAM_PACKAGE = "com.instagram.android"

  private fun Color.hex(): String = String.format("#%06X", 0xFFFFFF and toArgb())

  private fun cacheUri(context: Context, bitmap: Bitmap, name: String): Uri {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File(dir, "$name.png")
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
  }

  suspend fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Boolean =
    withContext(Dispatchers.IO) {
      val width = 1080
      val height = 1920

      val bitmap = createBitmap(width, height)
      val canvas = Canvas(bitmap)

      // 1. Full-Bleed Saturated Spotify Poster Canvas (Zero bento boxes)
      val bgPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.bgInt
        }
      canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

      // Margin Insets (Safe Story margins: 80px left/right, starts at Y=110px)
      val marginX = 80f
      val contentWidth = width - (marginX * 2f) // 920f
      val colWidth = 430f
      val colLeftX = marginX
      val colRightX = marginX + contentWidth - colWidth // 570f

      // Common Paints
      val headlinePaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val accentPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val secondaryPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.secondaryInt
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

      val dividerPaint =
        Paint().apply {
          isAntiAlias = true
          strokeWidth = 1.5f
          color = 0x24FFFFFF.toInt()
        }

      // 2. Header: DJ Capuchino Music Logo + Wordmark + 2026 WRAPPED
      try {
        val logoDrawable =
          androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_launcher_nobg)
        if (logoDrawable != null) {
          val logoSize = 56
          val logoBmp = Bitmap.createBitmap(logoSize, logoSize, Bitmap.Config.ARGB_8888)
          val logoCanvas = Canvas(logoBmp)
          logoDrawable.setBounds(0, 0, logoSize, logoSize)
          logoDrawable.setTint(posterTheme.headlineInt)
          logoDrawable.draw(logoCanvas)
          canvas.drawBitmap(logoBmp, marginX, 115f, null)
        }
      } catch (_: Exception) {}

      val wordmarkPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 38f
          letterSpacing = -0.04f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("DJ Capuchino Music", marginX + 70f, 156f, wordmarkPaint)

      val yearPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 28f
          textAlign = Paint.Align.RIGHT
          letterSpacing = 0.14f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("${data.yearLabel} WRAPPED", width - marginX, 156f, yearPaint)

      // 3. Editorial Section Headline
      val tagPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 22f
          letterSpacing = 0.18f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("YOUR YEAR IN SOUND", marginX, 230f, tagPaint)

      val titlePaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 54f
          letterSpacing = -0.04f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("MY TOP TRACKS & ARTISTS", marginX, 292f, titlePaint)

      // 4. Hero Split: Top Track (Left) & Top Artist (Right)
      val heroY = 340f
      val heroArtSize = 145f

      // Load artwork bitmaps (robust Coil loading with cache policy fallback)
      suspend fun loadArtworkBitmap(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return try {
          val req =
            ImageRequest.Builder(context).data(url).size(400, 400).allowHardware(false).build()
          var result = context.imageLoader.execute(req)
          if (result is ErrorResult) {
            result =
              context.imageLoader.execute(
                req.newBuilder().networkCachePolicy(CachePolicy.READ_ONLY).build(),
              )
          }
          if (result is SuccessResult) {
            result.image.toBitmap()
          } else null
        } catch (_: Exception) {
          null
        }
      }

      val trackBitmap = loadArtworkBitmap(data.topSong?.thumbnailUrl)
      val artistBitmap = loadArtworkBitmap(data.topArtist?.thumbnailUrl)

      val heroLabelPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 19f
          letterSpacing = 0.12f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val heroTitlePaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 32f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val heroSubPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.secondaryInt
          textSize = 23f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

      // Left Hero: Top Track
      val trackRect = RectF(colLeftX, heroY, colLeftX + heroArtSize, heroY + heroArtSize)
      if (trackBitmap != null) {
        drawRoundedBitmap(canvas, trackBitmap, trackRect, 14f)
      } else {
        val fallbackPaint =
          Paint().apply {
            isAntiAlias = true
            color = 0x22FFFFFF.toInt()
          }
        canvas.drawRoundRect(trackRect, 14f, 14f, fallbackPaint)
        try {
          val musicDrawable =
            androidx.core.content.ContextCompat.getDrawable(context, R.drawable.music_note)
          if (musicDrawable != null) {
            val iconSize = 64
            val iconLeft = (trackRect.left + (heroArtSize - iconSize) / 2f).toInt()
            val iconTop = (trackRect.top + (heroArtSize - iconSize) / 2f).toInt()
            musicDrawable.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            musicDrawable.setTint(posterTheme.headlineInt)
            musicDrawable.draw(canvas)
          }
        } catch (_: Exception) {}
      }

      val trackInfoX = colLeftX + heroArtSize + 20f
      val trackTextWidth = colWidth - heroArtSize - 20f
      canvas.drawText("TOP TRACK", trackInfoX, heroY + 28f, heroLabelPaint)
      val sTitle = heroTitlePaint.truncate(data.topSong?.title ?: "Various", trackTextWidth)
      canvas.drawText(sTitle, trackInfoX, heroY + 66f, heroTitlePaint)
      val sArtists =
        heroSubPaint.truncate(data.topSong?.artistsText ?: "Various Artists", trackTextWidth)
      canvas.drawText(sArtists, trackInfoX, heroY + 98f, heroSubPaint)
      val playCount = data.topSongStats?.songCountListened ?: 12
      canvas.drawText("Played $playCount times", trackInfoX, heroY + 126f, heroSubPaint)

      // Right Hero: Top Artist
      val artistRect = RectF(colRightX, heroY, colRightX + heroArtSize, heroY + heroArtSize)
      if (artistBitmap != null) {
        drawRoundedBitmap(canvas, artistBitmap, artistRect, 14f)
      } else {
        val fallbackPaint =
          Paint().apply {
            isAntiAlias = true
            color = 0x22FFFFFF.toInt()
          }
        canvas.drawRoundRect(artistRect, 14f, 14f, fallbackPaint)
        try {
          val personDrawable =
            androidx.core.content.ContextCompat.getDrawable(context, R.drawable.person)
          if (personDrawable != null) {
            val iconSize = 64
            val iconLeft = (artistRect.left + (heroArtSize - iconSize) / 2f).toInt()
            val iconTop = (artistRect.top + (heroArtSize - iconSize) / 2f).toInt()
            personDrawable.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            personDrawable.setTint(posterTheme.headlineInt)
            personDrawable.draw(canvas)
          }
        } catch (_: Exception) {}
      }

      val artistInfoX = colRightX + heroArtSize + 20f
      val artistTextWidth = colWidth - heroArtSize - 20f
      canvas.drawText("TOP ARTIST", artistInfoX, heroY + 28f, heroLabelPaint)
      val aTitle = heroTitlePaint.truncate(data.topArtist?.title ?: "Various", artistTextWidth)
      canvas.drawText(aTitle, artistInfoX, heroY + 66f, heroTitlePaint)
      canvas.drawText("#1 In Heavy Rotation", artistInfoX, heroY + 98f, heroSubPaint)
      canvas.drawText(
        "${data.uniqueArtistsCount} artists explored",
        artistInfoX,
        heroY + 126f,
        heroSubPaint,
      )

      // Divider Line
      canvas.drawLine(marginX, 505f, width - marginX, 505f, dividerPaint)

      // 5. Two-Column Countdown: Top 5 Songs (Left) & Top 5 Artists (Right)
      val colHeaderPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 24f
          letterSpacing = 0.16f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("MY TOP SONGS", colLeftX, 555f, colHeaderPaint)
      canvas.drawText("MY TOP ARTISTS", colRightX, 555f, colHeaderPaint)

      val rowStartOY = 620f
      val rowStep = 115f
      val colContentWidth = colWidth - 55f

      val rank01Paint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 34f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      val rankOtherPaint =
        Paint().apply {
          isAntiAlias = true
          color = 0x88FFFFFF.toInt()
          textSize = 34f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val rowTitlePaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 31f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

      val rowSubPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.secondaryInt
          textSize = 22f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

      // Render 5 Songs
      data.top5Songs.take(5).forEachIndexed { i, song ->
        val itemY = rowStartOY + i * rowStep
        val rank = "0${i + 1}"
        val rPaint = if (i == 0) rank01Paint else rankOtherPaint
        canvas.drawText(rank, colLeftX, itemY + 12f, rPaint)

        val sName = rowTitlePaint.truncate(song.title, colContentWidth)
        canvas.drawText(sName, colLeftX + 55f, itemY - 6f, rowTitlePaint)

        val sArtist = rowSubPaint.truncate(song.artistsText ?: "Various Artists", colContentWidth)
        canvas.drawText(sArtist, colLeftX + 55f, itemY + 28f, rowSubPaint)
      }

      // Render 5 Artists
      data.top5Artists.take(5).forEachIndexed { i, artist ->
        val itemY = rowStartOY + i * rowStep
        val rank = "0${i + 1}"
        val rPaint = if (i == 0) rank01Paint else rankOtherPaint
        canvas.drawText(rank, colRightX, itemY + 12f, rPaint)

        val aName = rowTitlePaint.truncate(artist.title, colContentWidth)
        canvas.drawText(aName, colRightX + 55f, itemY - 6f, rowTitlePaint)

        val sub = if (i == 0) "Top Rotation Artist" else "Featured Creator"
        canvas.drawText(sub, colRightX + 55f, itemY + 28f, rowSubPaint)
      }

      // Divider Line
      canvas.drawLine(marginX, 1220f, width - marginX, 1220f, dividerPaint)

      // 6. Typographic Stats Dual Showcase (Minutes & Sonic Persona)
      val statsY = 1270f

      // Left: Total Minutes
      canvas.drawText("TOTAL MINUTES", colLeftX, statsY, colHeaderPaint)
      val statNumberPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 92f
          letterSpacing = -0.04f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("${data.totalMinutes}", colLeftX, statsY + 90f, statNumberPaint)
      val hoursVal = String.format(java.util.Locale.US, "%.1f", data.totalMinutes / 60f)
      canvas.drawText(
        "$hoursVal hours of uninterrupted soundtrack",
        colLeftX,
        statsY + 138f,
        rowSubPaint,
      )

      // Right: Sonic Persona
      canvas.drawText("SONIC PERSONA", colRightX, statsY, colHeaderPaint)
      val personaTitlePaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 46f
          letterSpacing = -0.02f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText(data.dominantVibe.uppercase(), colRightX, statsY + 74f, personaTitlePaint)

      val quote =
        when (data.dominantVibe) {
          "Musical Nomad" -> "Your taste spans worlds, moods, and eras."
          "Certified Audiophile" -> "Music listened with pure intent."
          "Infinite Playlist Curator" -> "Uncovering diamonds before the crowd."
          else -> "Deeply connected to the frequency."
        }
      canvas.drawText(quote, colRightX, statsY + 126f, rowSubPaint)

      // Divider Line
      canvas.drawLine(marginX, 1450f, width - marginX, 1450f, dividerPaint)

      // 7. Trio Secondary Stats
      val trioY = 1515f
      val statTrioPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.headlineInt
          textSize = 24f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      val statTrioAccentPaint =
        Paint().apply {
          isAntiAlias = true
          color = posterTheme.accentInt
          textSize = 24f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText("${data.uniqueSongsCount} SONGS PLAYED", marginX, trioY, statTrioPaint)
      canvas.drawText(
        "${data.uniqueArtistsCount} ARTISTS DISCOVERED",
        marginX + 330f,
        trioY,
        statTrioPaint,
      )
      canvas.drawText("DJ CAPUCHINO MUSIC", marginX + 710f, trioY, statTrioAccentPaint)

      // 8. Watermark Footer
      val footerPaint =
        Paint().apply {
          isAntiAlias = true
          color = 0x88FFFFFF.toInt()
          textSize = 21f
          textAlign = Paint.Align.CENTER
          letterSpacing = 0.16f
          typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
      canvas.drawText(
        "CRAFTED WITH DJ CAPUCHINO MUSIC • ${data.yearLabel} REPLAY",
        width / 2f,
        1750f,
        footerPaint,
      )

      // Save Bitmap & Launch Share Intent
      try {
        val uri =
          try {
            ComposeToImage.saveBitmapAsFile(
              context = context,
              bitmap = bitmap,
              fileName = "DJ_Capuchino_Wrapped_${data.yearLabel}_${System.currentTimeMillis()}",
            )
          } catch (_: Exception) {
            val cachePath = java.io.File(context.cacheDir, "images").apply { mkdirs() }
            val imageFile =
              java.io.File(cachePath, "DJ_Capuchino_Wrapped_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(imageFile).use { out ->
              bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            androidx.core.content.FileProvider.getUriForFile(
              context,
              "${context.packageName}.FileProvider",
              imageFile,
            )
          }

        val intent =
          Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
              Intent.EXTRA_TEXT,
              "Here is my ${data.yearLabel} Wrapped on DJ Capuchino Music! 🎵\nTop Song: ${data.topSong?.title ?: "Various"}\nTop Artist: ${data.topArtist?.title ?: "Various"}\nPersona: ${data.dominantVibe}",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        val chooser =
          Intent.createChooser(intent, "Share DJ Capuchino Wrapped").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        context.startActivity(chooser)
      } catch (e: Exception) {
        e.printStackTrace()
      }
    }
}
