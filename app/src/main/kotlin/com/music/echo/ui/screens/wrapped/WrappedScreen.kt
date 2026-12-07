package com.music.echo.ui.screens.wrapped

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.WatchEndpoint
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

private const val SLIDE_COUNT = 9
private const val SLIDE_DURATION_MS = 8500L
private const val LAST_SLIDE = SLIDE_COUNT - 1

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
  val playerConnection = LocalPlayerConnection.current
  val selectedRange by viewModel.selectedRange.collectAsState()
  val isSavingPlaylist by viewModel.isPlaylistSaving.collectAsState()
  val playlistSaved by viewModel.playlistSaved.collectAsState()
  val isPlaying by (playerConnection?.isPlaying ?: MutableStateFlow(false)).collectAsState()

  var currentSlide by remember { mutableIntStateOf(0) }
  var isPaused by remember { mutableStateOf(false) }
  var editorOpen by remember { mutableStateOf(false) }
  var slideProgress by remember { mutableFloatStateOf(0f) }
  var selectedPosterTheme by remember { mutableStateOf(WrappedPosterTheme.VIOLET_MINT) }

  fun goTo(index: Int) {
    val target = index.coerceIn(0, LAST_SLIDE)
    if (target != currentSlide) {
      currentSlide = target
      slideProgress = 0f
    }
    isPaused = false
  }

  fun closeEditor() {
    editorOpen = false
    isPaused = false
  }

  BackHandler {
    if (editorOpen) closeEditor() else navController.navigateUp()
  }

  LaunchedEffect(data.topSong, playerConnection) {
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

  DisposableEffect(playerConnection) {
    onDispose { playerConnection?.pause() }
  }

  LaunchedEffect(currentSlide, isPaused) {
    if (isPaused) return@LaunchedEffect
    val startTime = System.currentTimeMillis() - (slideProgress * SLIDE_DURATION_MS).toLong()
    while (!isPaused) {
      val elapsed = System.currentTimeMillis() - startTime
      slideProgress = (elapsed.toFloat() / SLIDE_DURATION_MS).coerceIn(0f, 1f)
      if (slideProgress >= 1f) {
        if (currentSlide < LAST_SLIDE) {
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

  val palette =
    if (currentSlide == LAST_SLIDE) selectedPosterTheme.stagePalette()
    else SlidePalettes[currentSlide]

  Box(Modifier.fillMaxSize().background(palette.base)) {
    if (editorOpen) {
      WrappedShareEditor(
        data = data,
        theme = selectedPosterTheme,
        onThemeChange = { selectedPosterTheme = it },
        onClose = ::closeEditor,
      )
    } else {
      Column(Modifier.fillMaxSize().systemBarsPadding()) {
        StoryProgress(currentSlide, slideProgress, palette.ink)
        StoryHeader(
          data = data,
          selectedRange = selectedRange,
          isPlaying = isPlaying,
          tint = palette.ink,
          onCycleRange = {
            val nextRange =
              when (selectedRange) {
                WrappedTimeRange.THIS_YEAR -> WrappedTimeRange.LAST_YEAR
                WrappedTimeRange.LAST_YEAR -> WrappedTimeRange.ALL_TIME
                WrappedTimeRange.ALL_TIME -> WrappedTimeRange.THIS_YEAR
              }
            viewModel.setTimeRange(nextRange)
            goTo(0)
          },
          onToggleSound = {
            if (isPlaying) playerConnection?.pause() else playerConnection?.play()
          },
          onClose = { navController.navigateUp() },
        )

        Box(
          Modifier.weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .pointerInput(currentSlide) {
              detectTapGestures(
                onPress = {
                  isPaused = true
                  tryAwaitRelease()
                  isPaused = false
                },
                onTap = { offset ->
                  if (offset.x < size.width * 0.35f) goTo(currentSlide - 1)
                  else goTo(currentSlide + 1)
                },
              )
            },
          contentAlignment = Alignment.Center,
        ) {
          AnimatedContent(
            targetState = currentSlide,
            transitionSpec = {
              val direction = if (targetState > initialState) 1 else -1
              (slideInVertically(tween(350, easing = FastOutSlowInEasing)) { it * direction / 3 } +
                fadeIn(tween(350))) togetherWith
                (slideOutVertically { -it * direction / 4 } + fadeOut(tween(250)))
            },
            label = "WrappedSlideTransition",
          ) { slide ->
            when (slide) {
              0 -> IntroSlide(data, palette) { goTo(1) }
              1 -> MinutesSlide(data, palette)
              2 -> ExplorationSlide(data, palette)
              3 ->
                TopSongSlide(
                  data = data,
                  palette = palette,
                  isPlaying = isPlaying,
                  onTogglePlay = {
                    if (isPlaying) playerConnection?.pause() else playerConnection?.play()
                  },
                )
              4 -> TopSongsSlide(data, palette)
              5 -> TopArtistSlide(data, palette)
              6 -> TopArtistsSlide(data, palette)
              7 -> PersonaSlide(data, palette)
              LAST_SLIDE ->
                RecapSlide(
                  data = data,
                  palette = palette,
                  posterTheme = selectedPosterTheme,
                  isSaving = isSavingPlaylist,
                  isSaved = playlistSaved,
                  onOpenEditor = {
                    isPaused = true
                    editorOpen = true
                  },
                  onSavePlaylist = {
                    viewModel.createWrappedPlaylist(data) { success ->
                      Toast.makeText(
                          context,
                          if (success) "Playlist saved" else "Couldn't create playlist",
                          Toast.LENGTH_SHORT,
                        )
                        .show()
                    }
                  },
                  onReplay = { goTo(0) },
                )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StoryProgress(current: Int, progress: Float, tint: Color) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    for (index in 0 until SLIDE_COUNT) {
      val fill =
        when {
          index < current -> 1f
          index == current -> progress
          else -> 0f
        }
      Box(
        Modifier.weight(1f)
          .height(3.dp)
          .clip(CircleShape)
          .background(tint.copy(alpha = 0.22f)),
      ) {
        Box(
          Modifier.fillMaxHeight()
            .fillMaxWidth(fill)
            .clip(CircleShape)
            .background(tint),
        )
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
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Image(
        painter = painterResource(R.drawable.ic_launcher_nobg),
        contentDescription = "DJ Capuchino Music",
        colorFilter = ColorFilter.tint(tint),
        modifier = Modifier.size(24.dp),
      )
      Text(
        "DJ Capuchino Music",
        style =
          MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
            fontSize = 17.sp,
          ),
        color = tint,
      )
      Box(
        Modifier.clip(RoundedCornerShape(12.dp))
          .background(tint.copy(alpha = 0.16f))
          .clickable(onClick = onCycleRange)
          .padding(horizontal = 9.dp, vertical = 3.dp),
      ) {
        AnimatedContent(
          targetState = selectedRange to data.yearLabel,
          transitionSpec = {
            (fadeIn() + slideInVertically { it }) togetherWith
              (fadeOut() + slideOutVertically { -it })
          },
          label = "WrappedYear",
        ) { (_, yearLabel) ->
          Text(
            yearLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
            color = tint,
          )
        }
      }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      HeaderIcon(
        icon = if (isPlaying) R.drawable.volume_up else R.drawable.volume_off,
        description = if (isPlaying) "Pause music" else "Play music",
        tint = tint,
        onClick = onToggleSound,
      )
      HeaderIcon(
        icon = R.drawable.close,
        description = stringResource(R.string.close),
        tint = tint,
        onClick = onClose,
      )
    }
  }
}

@Composable
private fun HeaderIcon(icon: Int, description: String, tint: Color, onClick: () -> Unit) {
  Box(
    Modifier.size(34.dp)
      .clip(CircleShape)
      .background(tint.copy(alpha = 0.16f))
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = description,
      tint = tint,
      modifier = Modifier.size(16.dp),
    )
  }
}

@Composable
private fun WrappedLoading() {
  val palette = SlidePalettes[0]
  val transition = rememberInfiniteTransition(label = "loading")
  val phase by
    transition.animateFloat(
      0f,
      (2 * Math.PI).toFloat(),
      infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
      label = "phase",
    )
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    AuroraBackground(palette, energy = 0.8f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Row(
        Modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        repeat(5) { index ->
          val height = 0.35f + 0.65f * ((sin(phase + index * 0.9f) + 1f) / 2f)
          Box(Modifier.size(width = 6.dp, height = 40.dp * height).clip(CircleShape).background(palette.accent))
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
      Text(
        text = stringResource(R.string.more_music_needed),
        style =
          MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            fontSize = 14.sp,
          ),
        color = palette.accent,
      )
      Spacer(Modifier.height(10.dp))
      Text(
        text = stringResource(R.string.keep_listening_2),
        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black),
        color = Color.White,
      )
      Spacer(Modifier.height(12.dp))
      Text(
        text = stringResource(R.string.unlock_wrapped_story_progress, state.songsPlayed, state.minSongsRequired),
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
        color = Color.White.copy(alpha = 0.7f),
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(28.dp))
      Row(
        Modifier.fillMaxWidth()
          .height(52.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(onClick = onBack),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Go back and listen", style = bodyStyle(15.sp, 800), color = palette.base)
      }
    }
  }
}
