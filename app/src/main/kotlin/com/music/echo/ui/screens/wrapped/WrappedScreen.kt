package com.music.echo.ui.screens.wrapped

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.WatchEndpoint
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private const val SLIDE_COUNT = 9
private const val SLIDE_DURATION_MS = 8500L
private const val LAST_SLIDE = SLIDE_COUNT - 1

private val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun WrappedScreen(navController: NavController, viewModel: EchoWrappedViewModel = hiltViewModel()) {
  val uiState by viewModel.uiState.collectAsState()

  when (val state = uiState) {
    is WrappedUiState.Loading -> WrappedLoading()
    is WrappedUiState.InsufficientData ->
      InsufficientDataView(state = state, onBack = { navController.navigateUp() })
    is WrappedUiState.Ready -> WrappedStory(state.data, viewModel, navController)
  }
}

@Composable
private fun WrappedStory(
  data: WrappedData,
  viewModel: EchoWrappedViewModel,
  navController: NavController,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val playerConnection = LocalPlayerConnection.current
  val selectedRange by viewModel.selectedRange.collectAsState()
  val isSavingPlaylist by viewModel.isPlaylistSaving.collectAsState()
  val playlistSaved by viewModel.playlistSaved.collectAsState()
  val isPlaying by (playerConnection?.isPlaying ?: MutableStateFlow(false)).collectAsState()

  var currentSlide by remember { mutableIntStateOf(0) }
  var held by remember { mutableStateOf(false) }
  var editorOpen by remember { mutableStateOf(false) }
  var slideProgress by remember { mutableFloatStateOf(0f) }
  var posterTheme by remember { mutableStateOf(WrappedPosterTheme.VIOLET_MINT) }
  val dragX = remember { Animatable(0f) }

  fun goTo(index: Int) {
    val target = index.coerceIn(0, LAST_SLIDE)
    if (target == currentSlide) return
    currentSlide = target
    slideProgress = 0f
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
  }

  BackHandler {
    if (editorOpen) editorOpen = false else navController.navigateUp()
  }

      val isPlaybackPlaying by
        (playerConnection?.isPlaying ?: MutableStateFlow(false)).collectAsState()

      // Auto-play top song in the background when going through Wrapped
      LaunchedEffect(data.topSong) {
        val topSong = data.topSong
        if (topSong != null && playerConnection != null) {
          val currentId = playerConnection.mediaMetadata.value?.id
          if (currentId != topSong.id) {
            playerConnection.playQueue(
              YouTubeQueue(
                endpoint = WatchEndpoint(topSong.id),
                preloadItem = topSong.toMediaMetadata(),
              ),
            )
          } else if (!playerConnection.isPlaying.value) {
            playerConnection.play()
          }
        }
      }

      // Pause playback when leaving Wrapped
      DisposableEffect(Unit) {
        onDispose {
          playerConnection?.pause()
        }
      }

      // 60fps Smooth Slide Progress with accurate elapsed timer
      LaunchedEffect(currentSlide, isPaused) {
        if (isPaused) return@LaunchedEffect
        slideProgress = 0f
        val startTime = System.currentTimeMillis()

        while (!isPaused) {
          val elapsed = System.currentTimeMillis() - startTime
          val p = (elapsed.toFloat() / SLIDE_DURATION_MS).coerceIn(0f, 1f)
          slideProgress = p
          if (p >= 1f) {
            if (currentSlide < SLIDE_COUNT - 1) {
              currentSlide++
              slideProgress = 0f
            } else {
              isPaused = true
            }
            break
          }
          delay(16)
        }
      }

      // Authentic Spotify Wrapped Distinct Color Themes per slide
      val currentTheme =
        when (currentSlide) {
          0 ->
            SpotifySlideTheme(
              background = Color(0xFF5925DC), // Electric Violet (John Mayer vibe)
              headline = Color(0xFFFFFFFF),
              label = Color(0xFF00F5D4), // Neon Mint
              bodyText = Color(0xFFE9D5FF),
              logoTint = Color(0xFFFFFFFF),
              cardSurface = Color(0xFF4318B0),
              progressColor = Color(0xFF00F5D4),
            )
          1 ->
            SpotifySlideTheme(
              background = Color(0xFFFFC700), // Punchy Sunny Yellow (Anne-Marie)
              headline = Color(0xFF0A0A0A), // Deep Black
              label = Color(0xFF1E293B),
              bodyText = Color(0xFF1E293B),
              logoTint = Color(0xFF0A0A0A),
              cardSurface = Color(0xFFE5B300),
              progressColor = Color(0xFF0A0A0A),
            )
          2 ->
            SpotifySlideTheme(
              background = Color(0xFF025940), // Forest Emerald Green
              headline = Color(0xFF34D399), // Electric Mint
              label = Color(0xFFA7F3D0),
              bodyText = Color(0xFFE6FFFA),
              logoTint = Color(0xFFFFFFFF),
              cardSurface = Color(0xFF034431),
              progressColor = Color(0xFF34D399),
            )
          3 ->
            SpotifySlideTheme(
              background = Color(0xFFE02424), // Fire Red / Crimson (Charlie Puth)
              headline = Color(0xFFFFDF00), // Canary Yellow
              label = Color(0xFFFFDF00),
              bodyText = Color(0xFFFFFFFF),
              logoTint = Color(0xFFFFDF00),
              cardSurface = Color(0xFFB91C1C),
              progressColor = Color(0xFFFFDF00),
            )
          4 ->
            SpotifySlideTheme(
              background = Color(0xFF1E40AF), // Royal Cobalt Blue
              headline = Color(0xFFFFFFFF),
              label = Color(0xFF38BDF8), // Sky Blue
              bodyText = Color(0xFFDBEAFE),
              logoTint = Color(0xFFFFFFFF),
              cardSurface = Color(0xFF1E3A8A),
              progressColor = Color(0xFF38BDF8),
            )
          5 ->
            SpotifySlideTheme(
              background = Color(0xFF4C1D95), // Deep Violet / Indigo (John Mayer)
              headline = Color(0xFF00F5D4), // Neon Mint / Cyan
              label = Color(0xFF00F5D4),
              bodyText = Color(0xFFF3E8FF),
              logoTint = Color(0xFF00F5D4),
              cardSurface = Color(0xFF3B0764),
              progressColor = Color(0xFF00F5D4),
            )
          6 ->
            SpotifySlideTheme(
              background = Color(0xFFEA580C), // Warm Sunset Tangerine (Kehlani)
              headline = Color(0xFFFFFBEB), // Warm Cream
              label = Color(0xFFFEF3C7),
              bodyText = Color(0xFFFFEDD5),
              logoTint = Color(0xFFFFFBEB),
              cardSurface = Color(0xFFC2410C),
              progressColor = Color(0xFFFFFBEB),
            )
          7 ->
            SpotifySlideTheme(
              background = Color(0xFF701A75), // Deep Plum Magenta
              headline = Color(0xFFA3E635), // Acid Lime
              label = Color(0xFFA3E635),
              bodyText = Color(0xFFFDF4FF),
              logoTint = Color(0xFFA3E635),
              cardSurface = Color(0xFF4A044E),
              progressColor = Color(0xFFA3E635),
            )
          else ->
            SpotifySlideTheme(
              background = selectedPosterTheme.composeBg,
              headline = selectedPosterTheme.composeHeadline,
              label = selectedPosterTheme.composeAccent,
              bodyText = selectedPosterTheme.composeSecondary,
              logoTint = selectedPosterTheme.composeHeadline,
              cardSurface = selectedPosterTheme.composeBg,
              progressColor = selectedPosterTheme.composeAccent,
            )
        }

      val animatedBgColor by
        animateColorAsState(
          targetValue = currentTheme.background,
          animationSpec = tween(500, easing = FastOutSlowInEasing),
          label = "SpotifyBgAnim",
        )

      Box(
        modifier =
          Modifier.fillMaxSize().background(animatedBgColor).pointerInput(Unit) {
            detectTapGestures(
              onPress = {
                isPaused = true
                tryAwaitRelease()
                isPaused = false
              },
              onTap = { offset ->
                val screenWidth = size.width
                if (offset.x < screenWidth * 0.35f) {
                  if (currentSlideUpdated > 0) {
                    currentSlide = currentSlideUpdated - 1
                    slideProgress = 0f
                    isPaused = false
                  }
                } else {
                  if (currentSlideUpdated < SLIDE_COUNT - 1) {
                    currentSlide = currentSlideUpdated + 1
                    slideProgress = 0f
                    isPaused = false
                  }
                }
              },
            )
          },
      ) {
        Column(
          modifier = Modifier.fillMaxSize().systemBarsPadding(),
        ) {
          // Top Segmented Progress Bar (Spotify Story style)
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            for (i in 0 until SLIDE_COUNT) {
              val progress =
                when {
                  i < currentSlide -> 1f
                  i == currentSlide -> slideProgress
                  else -> 0f
                }
              Box(
                modifier =
                  Modifier.weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(currentTheme.headline.copy(alpha = 0.25f)),
              ) {
                Box(
                  modifier =
                    Modifier.fillMaxHeight()
                      .fillMaxWidth(progress)
                      .background(currentTheme.progressColor),
                )
              }
            }
          }

          // Top Header: DJ Capuchino Music Logo + Wordmark + Year Selector + Controls
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            // Brand Logo & Wordmark (Authentic Spotify placement)
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Image(
                painter = painterResource(R.drawable.ic_launcher_nobg),
                contentDescription = "DJ Capuchino Music Logo",
                colorFilter = ColorFilter.tint(currentTheme.logoTint),
                modifier = Modifier.size(24.dp),
              )
              Text(
                "DJ Capuchino Music",
                style = MaterialTheme.typography.titleMedium.copy(
                  fontWeight = FontWeight.Black,
                  letterSpacing = (-0.5).sp,
                  fontSize = 17.sp
                ),
                color = currentTheme.logoTint
              )

              // Clickable Year Selector Pill
              Box(
                modifier =
                  Modifier.clip(RoundedCornerShape(12.dp))
                    .background(currentTheme.headline.copy(alpha = 0.16f))
                    .clickable {
                      val nextRange =
                        when (selectedRange) {
                          WrappedTimeRange.THIS_YEAR -> WrappedTimeRange.LAST_YEAR
                          WrappedTimeRange.LAST_YEAR -> WrappedTimeRange.ALL_TIME
                          WrappedTimeRange.ALL_TIME -> WrappedTimeRange.THIS_YEAR
                        }
                      viewModel.setTimeRange(nextRange)
                      currentSlide = 0
                      slideProgress = 0f
                    }
                    .padding(horizontal = 9.dp, vertical = 3.dp),
              ) {
                Text(
                  data.yearLabel,
                  style =
                    MaterialTheme.typography.labelSmall.copy(
                      fontWeight = FontWeight.Black,
                      fontSize = 10.sp,
                    ),
                  color = currentTheme.headline,
                )
              }
            }

            // Right Actions: Audio Toggle & Close Button
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              // Sound / Mute Toggle
              Box(
                modifier =
                  Modifier.size(34.dp)
                    .clip(CircleShape)
                    .background(currentTheme.headline.copy(alpha = 0.16f))
                    .clickable {
                      if (isPlaybackPlaying) {
                        playerConnection?.pause()
                      } else {
                        playerConnection?.play()
                      }
                    },
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  painter =
                    painterResource(
                      if (isPlaybackPlaying) R.drawable.volume_up else R.drawable.volume_off,
                    ),
                  contentDescription =
                    if (isPlaybackPlaying) "Mute Background Music" else "Play Background Music",
                  tint = currentTheme.headline,
                  modifier = Modifier.size(16.dp),
                )
              }

              // Close Button
              Box(
                modifier =
                  Modifier.size(34.dp)
                    .clip(CircleShape)
                    .background(currentTheme.headline.copy(alpha = 0.16f))
                    .clickable { navController.navigateUp() },
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  painter = painterResource(R.drawable.close),
                  contentDescription = stringResource(R.string.close),
                  tint = currentTheme.headline,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }

          // Main Interactive Slide Stage
          Box(
            modifier =
              Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            AnimatedContent(
              targetState = currentSlide,
              transitionSpec = {
                if (targetState > initialState) {
                  (slideInVertically(
                      animationSpec =
                        spring(
                          stiffness = Spring.StiffnessMediumLow,
                          dampingRatio = Spring.DampingRatioLowBouncy,
                        ),
                    ) {
                      it / 3
                    } + fadeIn(tween(350)))
                    .togetherWith(
                      slideOutVertically { -it / 4 } + fadeOut(tween(250)),
                    )
                } else {
                  (slideInVertically(
                      animationSpec =
                        spring(
                          stiffness = Spring.StiffnessMediumLow,
                          dampingRatio = Spring.DampingRatioLowBouncy,
                        ),
                    ) {
                      -it / 3
                    } + fadeIn(tween(350)))
                    .togetherWith(
                      slideOutVertically { it / 4 } + fadeOut(tween(250)),
                    )
                }
              },
              label = "SpotifySlideTransition",
            ) { slideIndex ->
              when (slideIndex) {
                0 ->
                  IntroSlideSpotify(data, currentTheme) {
                    currentSlide = 1
                    slideProgress = 0f
                  }
                1 -> MinutesSlideSpotify(data, currentTheme)
                2 -> ExplorationSlideSpotify(data, currentTheme)
                3 ->
                  TopSongSlideSpotify(
                    song = data.topSong,
                    data = data,
                    theme = currentTheme,
                    isPlaybackPlaying = isPlaybackPlaying,
                    onTogglePlay = {
                      if (isPlaybackPlaying) {
                        playerConnection?.pause()
                      } else {
                        playerConnection?.play()
                      }
                    },
                  )
                4 -> Top5SongsSlideSpotify(data, currentTheme)
                5 -> TopArtistSlideSpotify(data, currentTheme)
                6 -> Top5ArtistsSlideSpotify(data, currentTheme)
                7 -> MusicalPersonaSlideSpotify(data, currentTheme)
                8 ->
                  RecapSlideSpotify(
                    data = data,
                    theme = currentTheme,
                    selectedPosterTheme = selectedPosterTheme,
                    onSelectPosterTheme = { selectedPosterTheme = it },
                    isSaving = isSavingPlaylist,
                    isSaved = playlistSaved,
                    onSavePlaylist = {
                      viewModel.createWrappedPlaylist(data) { success ->
                        Toast.makeText(
                            context,
                            if (success) "Saved 'Your ${data.yearLabel} Wrapped' to library!"
                            else "Failed to create playlist",
                            Toast.LENGTH_SHORT,
                          )
                          .show()
                      }
                    },
                    onShare = {
                      coroutineScope.launch {
                        WrappedShareHelper.shareWrappedSummary(
                          context,
                          data,
                          posterTheme = selectedPosterTheme,
                        )
                      }
                    },
                    onReplay = {
                      currentSlide = 0
                      slideProgress = 0f
                      isPaused = false
                    },
                  )
              }
            }
          }
        }
      }
    }
  }
}

// -------------------------------------------------------------
// SLIDE 0: INTRO POSTER (Electric Violet & Neon Mint)
// -------------------------------------------------------------
@Composable
private fun IntroSlideSpotify(
  data: WrappedData,
  theme: SpotifySlideTheme,
  onStartClick: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Column {
      Text(
        text = stringResource(R.string.your_wrapped, data.yearLabel.uppercase()),
        style =
          MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            fontSize = 13.sp,
          ),
        color = theme.label,
      )

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = stringResource(R.string.the_music_nthat_defined_nyour_year),
        style =
          MaterialTheme.typography.displayMedium.copy(
            fontWeight = FontWeight.Black,
            fontSize = 46.sp,
            lineHeight = 48.sp,
            letterSpacing = (-2).sp,
          ),
        color = theme.headline,
      )
    }

    // Hero Geometric Album Art Stack
    Box(
      modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      // Background Accent Offset Card
      Box(
        modifier =
          Modifier.size(240.dp)
            .offset(x = 12.dp, y = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(theme.label),
      )

      // Main Artwork Card
      Box(
        modifier =
          Modifier.size(240.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(theme.cardSurface)
            .shadow(16.dp, RoundedCornerShape(16.dp)),
      ) {
        if (!data.topSong?.thumbnailUrl.isNullOrBlank()) {
          AsyncImage(
            model = data.topSong.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier = Modifier.fillMaxSize().background(theme.cardSurface),
            contentAlignment = Alignment.Center,
          ) {
            Image(
              painter = painterResource(R.drawable.ic_launcher_nobg),
              contentDescription = null,
              colorFilter = ColorFilter.tint(theme.headline),
              modifier = Modifier.size(72.dp),
            )
          }
        }
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Text(
        text = stringResource(R.string.every_beat_replay_and_late_night_obsession),
        style = MaterialTheme.typography.bodyLarge.copy(
          fontSize = 16.sp,
          fontWeight = FontWeight.Medium,
          lineHeight = 22.sp
        ),
        color = theme.bodyText
      )

      // Stat Chips
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SpotifyStatPill("${data.totalMinutes} MINS", theme)
        SpotifyStatPill("${data.uniqueSongsCount} SONGS", theme)
        SpotifyStatPill("${data.uniqueArtistsCount} ARTISTS", theme)
      }

      // Punchy Primary Button
      Button(
        onClick = onStartClick,
        shape = RoundedCornerShape(28.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = theme.label,
            contentColor = theme.background,
          ),
        modifier = Modifier.fillMaxWidth().height(52.dp),
      ) {
        Text(
          "START YOUR REPLAY",
          style =
            MaterialTheme.typography.labelLarge.copy(
              fontWeight = FontWeight.Black,
              letterSpacing = 1.2.sp,
              fontSize = 13.sp,
            ),
        )
      }
    }
  }
}

// -------------------------------------------------------------
// SLIDE 1: TOTAL MINUTES (Anne-Marie Sunny Yellow Aesthetic)
// -------------------------------------------------------------
@Composable
private fun StoryProgress(current: Int, progress: Float, tint: Color) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    for (i in 0 until SLIDE_COUNT) {
      val fill =
        when {
          i < current -> 1f
          i == current -> if (current == LAST_SLIDE) 1f else progress
          else -> 0f
        }
      Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(tint.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fill).clip(CircleShape).background(tint))
      }
    }
  }
}

@Composable
private fun StoryHeader(
  data: WrappedData,
  selectedRange: WrappedTimeRange,
  isPlaying: Boolean,
  tint: Color,
  onCycleRange: () -> Unit,
  onToggleSound: () -> Unit,
  onClose: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Image(
      painter = painterResource(R.drawable.ic_launcher_nobg),
      contentDescription = "DJ Capuchino Music",
      colorFilter = ColorFilter.tint(tint),
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(8.dp))
    Text("DJ Capuchino Music", style = displayStyle(18.sp, 700, -0.02f), color = tint)
    Spacer(Modifier.width(10.dp))
    Row(
      Modifier.clip(CircleShape)
        .background(tint.copy(alpha = 0.14f))
        .clickable(onClick = onCycleRange)
        .padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AnimatedContent(
        targetState = selectedRange to data.yearLabel,
        transitionSpec = {
          (fadeIn() + slideInVertically { it }) togetherWith
            (fadeOut() + slideOutVertically { -it })
        },
        label = "range",
      ) { (_, label) ->
        Text(label, style = labelStyle(10.sp, 800), color = tint)
      }
    }
    Spacer(Modifier.weight(1f))
    RoundIconButton(
      if (isPlaying) R.drawable.volume_up else R.drawable.volume_off,
      if (isPlaying) "Mute" else "Play music",
      onToggleSound,
      tint,
    )
    Spacer(Modifier.width(8.dp))
    RoundIconButton(R.drawable.close, "Close", onClose, tint)
  }
}

@Composable
private fun WrappedLoading() {
  val palette = SlidePalettes[0]
  val t = rememberInfiniteTransition(label = "loading")
  val phase by
    t.animateFloat(
      0f,
      (2 * Math.PI).toFloat(),
      infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
      label = "p",
    )
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    AuroraBackground(palette, energy = 0.8f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Row(
        Modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        repeat(5) { i ->
          val h = 0.35f + 0.65f * ((sin(phase + i * 0.9f) + 1f) / 2f)
          Box(Modifier.width(6.dp).fillMaxHeight(h).clip(CircleShape).background(palette.accent))
        }
      }
      Spacer(Modifier.height(22.dp))
      Text("Tuning up", style = displayStyle(26.sp, 800), color = Color.White)
      Text("your year in music", style = accentStyle(22.sp), color = palette.accent)
    }
  }
}

@Composable
private fun InsufficientDataView(
  state: WrappedUiState.InsufficientData,
  onBack: () -> Unit,
) {
  val palette = SlidePalettes[0]
  Box(Modifier.fillMaxSize()) {
    AuroraBackground(palette, energy = 0.7f)
    Column(
      Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Image(
        painter = painterResource(R.drawable.ic_launcher_nobg),
        contentDescription = "DJ Capuchino Music",
        colorFilter = ColorFilter.tint(palette.accent),
        modifier = Modifier.size(64.dp),
      )
      Spacer(Modifier.height(22.dp))
      Text("MORE MUSIC NEEDED", style = labelStyle(12.sp), color = palette.accent)
      Spacer(Modifier.height(8.dp))
      Text("Keep", style = displayStyle(40.sp, 800), color = Color.White)
      Text("listening", style = accentStyle(40.sp), color = palette.accent)
      Spacer(Modifier.height(14.dp))
      Text(
        text = stringResource(R.string.more_music_needed),
        style =
          MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            fontSize = 14.sp,
          ),
        color = Color(0xFF00F5D4),
      )

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = stringResource(R.string.keep_listening_2),
        style =
          MaterialTheme.typography.headlineLarge.copy(
            fontWeight = FontWeight.Black,
            fontSize = 32.sp,
          ),
        color = Color.White,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = stringResource(R.string.unlock_wrapped_story_progress, state.songsPlayed, state.minSongsRequired),
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
        color = Color.White.copy(alpha = 0.7f),
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(28.dp))
      Box(
        Modifier.fillMaxWidth()
          .height(52.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
      ) {
        Text("Go back and listen", style = bodyStyle(15.sp, 800), color = palette.base)
      }
    }
  }
}
