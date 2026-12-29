package echo.music.iad1tya.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.BarcodeFormat
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.echo.utils.hapticScrollEdge
import com.music.innertube.YouTube
import echo.music.iad1tya.ui.player.drawSpaceStars
import echo.music.iad1tya.voice.VoiceListenPrefs
import echo.music.iad1tya.voice.HourlyAnnouncer
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.utils.completed
import com.music.innertube.utils.parseCookieString
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.GridItemSize
import echo.music.iad1tya.constants.GridItemsSizeKey
import echo.music.iad1tya.constants.GridThumbnailHeight
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.ListItemHeight
import echo.music.iad1tya.constants.ListThumbnailSize
import echo.music.iad1tya.constants.RandomizeHomeOrderKey
import echo.music.iad1tya.constants.ShowHomeCommunityKey
import echo.music.iad1tya.constants.ShowHomeHeroCarouselKey
import echo.music.iad1tya.constants.ShowHomeMoodAndGenresKey
import echo.music.iad1tya.constants.ShowSpeedDialKey
import echo.music.iad1tya.constants.SmallGridThumbnailHeight
import echo.music.iad1tya.constants.ThumbnailCornerRadius
import echo.music.iad1tya.db.entities.Album
import echo.music.iad1tya.db.entities.Artist
import echo.music.iad1tya.db.entities.LocalItem
import echo.music.iad1tya.db.entities.Playlist
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.AlbumGridItem
import echo.music.iad1tya.ui.component.ArtistGridItem
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.echomusic.updater.checkForUpdate
import echo.music.iad1tya.echomusic.updater.downloadmanager.UpdateDownloadWorker
import echo.music.iad1tya.ui.component.ChipsRow
import echo.music.iad1tya.ui.component.HomeShortcutTile
import echo.music.iad1tya.ui.component.LocalBottomSheetPageState
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.NavigationTitle
import echo.music.iad1tya.ui.component.NothingStatusPill
import echo.music.iad1tya.ui.component.PlaylistGridItem
import echo.music.iad1tya.ui.component.SongGridItem
import echo.music.iad1tya.ui.component.SongListItem
import echo.music.iad1tya.ui.component.YouTubeGridItem
import echo.music.iad1tya.ui.component.YouTubeListItem
import echo.music.iad1tya.ui.component.podcastHome
import echo.music.iad1tya.ui.component.rememberEpisodesInProgress
import echo.music.iad1tya.ui.component.shimmer.GridItemPlaceHolder
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.ui.component.shimmer.TextPlaceholder
import echo.music.iad1tya.ui.menu.AlbumMenu
import echo.music.iad1tya.ui.menu.ArtistMenu
import echo.music.iad1tya.ui.menu.SongMenu
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.ui.menu.YouTubeArtistMenu
import echo.music.iad1tya.ui.menu.YouTubePlaylistMenu
import echo.music.iad1tya.ui.menu.YouTubeSongMenu
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.SnapLayoutInfoProvider
import echo.music.iad1tya.ui.utils.resize
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.CommunityPlaylistItem
import echo.music.iad1tya.viewmodels.HomeViewModel
import echo.music.iad1tya.viewmodels.PodcastsViewModel
import kotlin.math.min
import kotlin.random.Random
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun NavController.navigateToPlaylistItem(playlist: PlaylistItem) {
  when (val playlistId = playlist.id.removePrefix("VL")) {
    "LM" -> navigate("auto_playlist/liked")
    "SE" -> navigate("auto_playlist/downloaded")
    else -> navigate("online_playlist/$playlistId")
  }
}

private const val HomeShortcutCount = 8
private const val HomeSimilarSectionLimit = 2
/** Songs from which a section of songs shows as a list rather than covers. */
private const val HomeSongListMinSongs = 4

/** YouTube Music sections shown before the personal ones, as at the top of its own Home. */
private const val HomeLeadingYouTubeSections = 3

sealed class HomeSection(val id: String, val baseWeight: Int) {
  data object Shortcuts : HomeSection("shortcuts", 100)

  data object HeroCarousel : HomeSection("hero_carousel", 90)

  data object MadeForYou : HomeSection("made_for_you", 80)

  data object AccountPlaylists : HomeSection("account_playlists", 40)

  data object ForgottenFavorites : HomeSection("forgotten_favorites", 30)

  data object FromTheCommunity : HomeSection("from_the_community", 20)

  data class SimilarRecommendation(val index: Int) :
    HomeSection("similar_recommendation_$index", 10)

  data class HomePageSection(val index: Int) : HomeSection("home_page_section_$index", 10)

  data object MoodAndGenres : HomeSection("mood_and_genres", 5)
}

@Composable
fun CommunityPlaylistCard(
  item: CommunityPlaylistItem,
  onClick: () -> Unit,
  onSongClick: (SongItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  val database = LocalDatabase.current
  val playerConnection = LocalPlayerConnection.current
  val scope = rememberCoroutineScope()
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isDark = if (isNothing) tokens.isDark else isSystemInDarkTheme()
  val containerColor =
    when {
      isNothing -> tokens.surface1
      isDark -> MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
      else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }

  val dbPlaylist by database.playlistByBrowseId(item.playlist.id).collectAsState(initial = null)
  val isBookmarked = dbPlaylist?.playlist?.bookmarkedAt != null

  Card(
    modifier = modifier.width(320.dp).height(420.dp),
    colors = CardDefaults.cardColors(containerColor = containerColor),
    shape = RoundedCornerShape(if (isNothing) tokens.cardRadius else 28.dp),
    border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    onClick = onClick,
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Box(modifier = Modifier.size(100.dp).clip(RoundedCornerShape(12.dp))) {
          Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f)) {
              AsyncImage(
                model = item.songs.getOrNull(0)?.thumbnail?.resize(544, 544),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxSize(),
              )
              AsyncImage(
                model = item.songs.getOrNull(1)?.thumbnail?.resize(544, 544),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxSize(),
              )
            }
            Row(modifier = Modifier.weight(1f)) {
              AsyncImage(
                model = item.songs.getOrNull(2)?.thumbnail?.resize(544, 544),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxSize(),
              )
              AsyncImage(
                model = item.songs.getOrNull(3)?.thumbnail?.resize(544, 544),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxSize(),
              )
            }
          }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
          Text(
            text = item.playlist.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = item.playlist.author?.name ?: "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 1,
          )
        }
      }

      Column(modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
        item.songs.take(3).forEach { song ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = { onSongClick(song) }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            AsyncImage(
              model = song.thumbnail.resize(544, 544),
              contentDescription = null,
              modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
              contentScale = ContentScale.Crop,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
              )
              Text(
                text = song.artists.joinToString(", ") { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
      ) {
        IconButton(
          onClick = {
            item.playlist.playEndpoint?.let { playerConnection?.playQueue(YouTubeQueue(it)) }
          },
          modifier =
            Modifier.size(48.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_widget_play),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(24.dp),
          )
        }

        IconButton(
          onClick = {
            item.playlist.radioEndpoint?.let { playerConnection?.playQueue(YouTubeQueue(it)) }
          },
          modifier =
            Modifier.size(48.dp)
              .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                CircleShape,
              ),
        ) {
          Icon(
            painter = painterResource(R.drawable.radio),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
          )
        }

        IconButton(
          onClick = {
            scope.launch(Dispatchers.IO) {
              if (dbPlaylist?.playlist == null) {
                database.transaction {
                  val playlistEntity =
                    PlaylistEntity(
                        name = item.playlist.title,
                        browseId = item.playlist.id,
                        thumbnailUrl = item.playlist.thumbnail,
                        remoteSongCount =
                          item.playlist.songCountText?.split(" ")?.firstOrNull()?.toIntOrNull(),
                        playEndpointParams = item.playlist.playEndpoint?.params,
                        shuffleEndpointParams = item.playlist.shuffleEndpoint?.params,
                        radioEndpointParams = item.playlist.radioEndpoint?.params,
                      )
                      .toggleLike()
                  insert(playlistEntity)
                  scope.launch(Dispatchers.IO) {
                    item.songs
                      .ifEmpty {
                        YouTube.playlist(item.playlist.id).completed().getOrNull()?.songs.orEmpty()
                      }
                      .map { it.toMediaMetadata() }
                      .onEach(::insert)
                      .mapIndexed { index, song ->
                        PlaylistSongMap(
                          songId = song.id,
                          playlistId = playlistEntity.id,
                          position = index,
                          setVideoId = song.setVideoId,
                        )
                      }
                      .forEach(::insert)
                  }
                }
              } else {
                database.transaction {
                  val currentPlaylist = dbPlaylist!!.playlist
                  update(currentPlaylist.toggleLike())
                }
              }
            }
          },
          modifier =
            Modifier.size(48.dp)
              .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                CircleShape,
              ),
        ) {
          Icon(
            painter =
              painterResource(
                if (isBookmarked) R.drawable.library_add_check else R.drawable.library_add,
              ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
          )
        }
      }
    }
  }
}

@OptIn(
  ExperimentalFoundationApi::class,
  ExperimentalMaterial3Api::class,
  ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun HomeScreen(
  navController: NavController,
  snackbarHostState: SnackbarHostState,
  viewModel: HomeViewModel = hiltViewModel(),
) {
  val menuState = LocalMenuState.current
  val bottomSheetPageState = LocalBottomSheetPageState.current
  val database = LocalDatabase.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val haptic = LocalHapticFeedback.current
  val uriHandler = LocalUriHandler.current
  val context = LocalContext.current

  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

  val quickPicks by viewModel.quickPicks.collectAsState()
  val heroSongs by viewModel.heroSongs.collectAsState()
  val aiRecommendedPlaylist by viewModel.aiRecommendedPlaylist.collectAsState()
  val forgottenFavorites by viewModel.forgottenFavorites.collectAsState()
  val similarRecommendations by viewModel.similarRecommendations.collectAsState()
  val accountPlaylists by viewModel.accountPlaylists.collectAsState()
  val homePage by viewModel.homePage.collectAsState()
  val explorePage by viewModel.explorePage.collectAsState()
  val dailyDiscover by viewModel.dailyDiscover.collectAsState()
  val communityPlaylists by viewModel.communityPlaylists.collectAsState()

  val allLocalItems by viewModel.allLocalItems.collectAsState()
  val allYtItems by viewModel.allYtItems.collectAsState()
  val speedDialItems by viewModel.speedDialItems.collectAsState()
  val selectedChip by viewModel.selectedChip.collectAsState()

  val isLoading: Boolean by viewModel.isLoading.collectAsState()
  val isMoodAndGenresLoading = isLoading && explorePage?.moodAndGenres == null
  val isRefreshing by viewModel.isRefreshing.collectAsState()
  val isRandomizing by viewModel.isRandomizing.collectAsState()
  val pullRefreshState = rememberPullToRefreshState()

  val quickPicksLazyGridState = rememberLazyGridState()
  val forgottenFavoritesLazyGridState = rememberLazyGridState()

  val accountName by viewModel.accountName.collectAsState()
  val accountImageUrl by viewModel.accountImageUrl.collectAsState()
  val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
  val (randomizeHomeOrder) = rememberPreference(RandomizeHomeOrderKey, false)
  val (showSpeedDial) = rememberPreference(ShowSpeedDialKey, true)
  val (showHeroCarousel) = rememberPreference(ShowHomeHeroCarouselKey, true)
  val (showCommunity) = rememberPreference(ShowHomeCommunityKey, false)
  val (showMoodAndGenres) = rememberPreference(ShowHomeMoodAndGenresKey, false)

  val isLoggedIn = remember(innerTubeCookie) { "SAPISID" in parseCookieString(innerTubeCookie) }
  val url = if (isLoggedIn) accountImageUrl else null

  val scope = rememberCoroutineScope()

  var randomizeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  var showChatMenu by remember { mutableStateOf(false) }
  var lastShareAppAt by remember { mutableStateOf(0L) }
  var showTvMenu by remember { mutableStateOf(false) }
  var showUpdateConfirmDialog by remember { mutableStateOf(false) }
  var pendingUpdateTag by remember { mutableStateOf("") }
  var pendingUpdateApkUrl by remember { mutableStateOf("") }
  var pendingUpdateSize by remember { mutableStateOf("") }
  var isUpdateDownloading by remember { mutableStateOf(false) }
  var updateDownloadProgress by remember { mutableStateOf(0f) }

  val lazylistState = rememberLazyListState()
  val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
  val currentGridHeight =
    if (gridItemSize == GridItemSize.BIG) GridThumbnailHeight else SmallGridThumbnailHeight
  val backStackEntry by navController.currentBackStackEntryAsState()
  val scrollToTop =
    backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

  var randomSeed by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }

  LaunchedEffect(isRefreshing) {
    if (isRefreshing) {
      randomSeed = System.currentTimeMillis()
    }
  }

  // Opens the Android installer for a downloaded update APK. If installs from
  // unknown sources are not allowed yet, opens that system setting once.
  fun installUpdateApk(file: File) {
    if (!file.exists()) return
    // 1.4.13.17: revalidar justo antes de instalar. Si el archivo se
    // dano o quedo parcial, no abrir el instalador (eso mostraba
    // "error durante el analisis del paquete"): borrarlo y pedir un
    // reintento limpio con el boton rojo.
    val archiveInfo = runCatching {
      context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
    }.getOrNull()
    val archiveVersion = archiveInfo?.let {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
      else @Suppress("DEPRECATION") it.versionCode.toLong()
    } ?: -1L
    val installedVersion = runCatching {
      val info = context.packageManager.getPackageInfo(context.packageName, 0)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
      else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)
    if (archiveInfo == null || archiveInfo.packageName != context.packageName ||
      archiveVersion <= installedVersion || file.length() < 10L * 1024 * 1024
    ) {
      runCatching { file.delete() }
      Toast.makeText(
        context,
        "La descarga se dano. Toca Actualizar otra vez para bajarla limpia.",
        Toast.LENGTH_LONG,
      ).show()
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      if (!context.packageManager.canRequestPackageInstalls()) {
        val intent =
          Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
          }
        context.startActivity(intent)
        return
      }
    }
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.FileProvider",
        file,
      )
    val installIntent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    ContextCompat.startActivity(context, installIntent, null)
  }

  // When an update download finishes, install it right away without asking.
  LaunchedEffect(Unit) {
    // A stale tap-to-install notification must never survive a launch
    // where no newer update is pending.
    echo.music.iad1tya.echomusic.updater.cancelUpdateNotifications(context)
    if (
      echo.music.iad1tya.echomusic.updater.isUpdateAlreadyInstalled(
        echo.music.iad1tya.echomusic.updater.savedUpdateTargetVersion(context)
      )
    ) {
      echo.music.iad1tya.echomusic.updater.discardInstalledUpdate(context)
    }
    WorkManager.getInstance(context)
      .getWorkInfosForUniqueWorkLiveData("update_download")
      .observeForever { workInfos ->
        val workInfo = workInfos?.firstOrNull() ?: return@observeForever
        // Only a download enqueued in this session may toast or install.
        // A finished job found on launch is leftover from an earlier
        // session (maybe without a saved target version): discard it and
        // its APK silently instead of reopening the installer.
        if (
          !echo.music.iad1tya.echomusic.updater.isSessionUpdateWork(workInfo.id)
        ) {
          if (workInfo.state.isFinished) {
            echo.music.iad1tya.echomusic.updater.discardInstalledUpdate(
              context,
              workInfo.outputData.getString("file_path"),
            )
            isUpdateDownloading = false
            updateDownloadProgress = 0f
          }
          return@observeForever
        }
        when (workInfo.state) {
          WorkInfo.State.RUNNING -> {
            isUpdateDownloading = true
            updateDownloadProgress = workInfo.progress.getFloat("progress", 0f)
          }
          WorkInfo.State.SUCCEEDED -> {
            isUpdateDownloading = false
            updateDownloadProgress = 0f
            val filePath = workInfo.outputData.getString("file_path")
            val targetVersion =
              workInfo.outputData.getString("version")
                ?: echo.music.iad1tya.echomusic.updater.savedUpdateTargetVersion(context)
            if (
              echo.music.iad1tya.echomusic.updater.isUpdateAlreadyInstalled(targetVersion)
            ) {
              // This version is already installed: discard the download
              // instead of reopening the installer on every launch.
              echo.music.iad1tya.echomusic.updater.discardInstalledUpdate(context, filePath)
            } else {
              // Clear first so this installer opens only once per download.
              echo.music.iad1tya.echomusic.updater.clearUpdateWork(context)
              if (filePath != null) {
                installUpdateApk(File(filePath))
              }
            }
          }
          WorkInfo.State.FAILED -> {
            isUpdateDownloading = false
            updateDownloadProgress = 0f
            val fallbackUrl =
              workInfo.outputData.getString("apk_url")
                ?: echo.music.iad1tya.echomusic.updater.savedUpdateApkUrl(context)
            echo.music.iad1tya.echomusic.updater.clearUpdateWork(context)
            Toast.makeText(
              context,
              context.getString(R.string.download_failed),
              Toast.LENGTH_SHORT,
            ).show()
            // DJ Capuchino: updates stay inside the app. A browser download
            // can end up partial and Android then shows a package-parse
            // error, so on failure the user simply retries the red button.
          }
          WorkInfo.State.CANCELLED -> {
            isUpdateDownloading = false
            updateDownloadProgress = 0f
            echo.music.iad1tya.echomusic.updater.clearUpdateWork(context)
          }
          else -> {}
        }
      }
  }

  val foundInSettings = stringResource(R.string.found_in_settings_content)

  LaunchedEffect(scrollToTop?.value) {
    if (scrollToTop?.value == true) {
      lazylistState.animateScrollToItem(0)
      backStackEntry?.savedStateHandle?.set("scrollToTop", false)
    }
  }

  LaunchedEffect(Unit) {
    snapshotFlow { lazylistState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
      .collect { lastVisibleIndex ->
        val len = lazylistState.layoutInfo.totalItemsCount
        if (lastVisibleIndex != null && lastVisibleIndex >= len - 3) {
          viewModel.loadMoreYouTubeItems(homePage?.continuation)
        }
      }
  }

  NetworkReload(onReload = viewModel::refresh)

  if (selectedChip != null) {
    BackHandler { viewModel.toggleChip(selectedChip) }
  }

  val localGridItem: @Composable (LocalItem) -> Unit = {
    when (it) {
      is Song ->
        SongGridItem(
          song = it,
          modifier =
            Modifier.fillMaxWidth()
              .combinedClickable(
                onClick = {
                  if (it.id == mediaMetadata?.id) {
                    playerConnection.togglePlayPause()
                  } else {
                    playerConnection.playQueue(
                      YouTubeQueue.radio(it.toMediaMetadata()),
                    )
                  }
                },
                onLongClick = {
                  haptic.performHapticFeedback(
                    HapticFeedbackType.LongPress,
                  )
                  menuState.show {
                    SongMenu(
                      originalSong = it,
                      navController = navController,
                      onDismiss = menuState::dismiss,
                    )
                  }
                },
              ),
          isActive = it.id == mediaMetadata?.id,
          isPlaying = isPlaying,
        )
      is Album ->
        AlbumGridItem(
          album = it,
          isActive = it.id == mediaMetadata?.album?.id,
          isPlaying = isPlaying,
          coroutineScope = scope,
          modifier =
            Modifier.fillMaxWidth()
              .combinedClickable(
                onClick = { navController.navigate("album/${it.id}") },
                onLongClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  menuState.show {
                    AlbumMenu(
                      originalAlbum = it,
                      navController = navController,
                      onDismiss = menuState::dismiss,
                    )
                  }
                },
              ),
        )
      is Artist ->
        ArtistGridItem(
          artist = it,
          modifier =
            Modifier.fillMaxWidth()
              .combinedClickable(
                onClick = { navController.navigate("artist/${it.id}") },
                onLongClick = {
                  haptic.performHapticFeedback(
                    HapticFeedbackType.LongPress,
                  )
                  menuState.show {
                    ArtistMenu(
                      originalArtist = it,
                      coroutineScope = scope,
                      onDismiss = menuState::dismiss,
                    )
                  }
                },
              ),
        )
      is Playlist -> {}
    }
  }

  val openYtItem: (YTItem) -> Unit = { item ->
    when (item) {
      is SongItem ->
        playerConnection.playQueue(
          YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
        )
      is AlbumItem -> navController.navigate("album/${item.id}")
      is ArtistItem -> navController.navigate("artist/${item.id}")
      is PlaylistItem -> navController.navigateToPlaylistItem(item)
    }
  }

  val showYtItemMenu: (YTItem) -> Unit = { item ->
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    menuState.show {
      when (item) {
        is SongItem ->
          YouTubeSongMenu(
            song = item,
            navController = navController,
            onDismiss = menuState::dismiss,
          )
        is AlbumItem ->
          YouTubeAlbumMenu(
            albumItem = item,
            navController = navController,
            onDismiss = menuState::dismiss,
          )
        is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
        is PlaylistItem ->
          YouTubePlaylistMenu(
            playlist = item,
            coroutineScope = scope,
            onDismiss = menuState::dismiss,
          )
      }
    }
  }

  val surpriseMe: () -> Unit = {
    if (isRandomizing) {
      randomizeJob?.cancel()
    } else {
      randomizeJob = scope.launch { viewModel.getRandomItem()?.let(openYtItem) }
    }
  }

  val ytGridItem: @Composable (YTItem) -> Unit = { item ->
    YouTubeGridItem(
      item = item,
      isActive = item.id in listOf(mediaMetadata?.album?.id, mediaMetadata?.id),
      isPlaying = isPlaying,
      coroutineScope = scope,
      thumbnailRatio = 1f,
      forceCrop = true,
      modifier =
        Modifier.combinedClickable(
          onClick = { openYtItem(item) },
          onLongClick = { showYtItemMenu(item) },
        ),
    )
  }

  val isPodcastPage =
    selectedChip != null &&
      (selectedChip?.title?.contains("podcast", ignoreCase = true) == true ||
        homePage?.sections?.any { section ->
          section.items.any {
            (it is SongItem && it.isPodcastEpisode) || (it is PlaylistItem && it.isPodcast)
          }
        } == true)

  val homeSections =
    remember(
      randomizeHomeOrder,
      randomSeed,
      showSpeedDial,
      showHeroCarousel,
      showCommunity,
      showMoodAndGenres,
      speedDialItems,
      heroSongs,
      dailyDiscover,
      accountPlaylists,
      forgottenFavorites,
      communityPlaylists,
      similarRecommendations,
      homePage?.sections,
      explorePage?.moodAndGenres,
      aiRecommendedPlaylist,
      isPodcastPage,
      selectedChip,
    ) {
      val list = mutableListOf<HomeSection>()

      if (isPodcastPage) {
        // Exclude hero carousel banner, speed dial, keep listening, and all music sections.
        // Only keep home page sections that contain podcast items.
        homePage?.sections?.indices?.forEach { i ->
          val section = homePage?.sections?.getOrNull(i)
          val hasPodcastItems =
            section?.items?.any {
              (it is SongItem && it.isPodcastEpisode) || (it is PlaylistItem && it.isPodcast)
            } == true
          if (hasPodcastItems) {
            list.add(HomeSection.HomePageSection(i))
          }
        }
        return@remember list
      }

      // A selected chip shows only that chip's content; the personal sections live on the main
      // Home.
      if (selectedChip == null) {
        if (showHeroCarousel && heroSongs.isNotEmpty()) list.add(HomeSection.HeroCarousel)
        if (
          dailyDiscover?.isNotEmpty() == true || aiRecommendedPlaylist?.second?.isNotEmpty() == true
        )
          list.add(HomeSection.MadeForYou)
        if (accountPlaylists?.isNotEmpty() == true) list.add(HomeSection.AccountPlaylists)
        if (showCommunity && communityPlaylists?.isNotEmpty() == true)
          list.add(HomeSection.FromTheCommunity)
        if (forgottenFavorites?.isNotEmpty() == true) list.add(HomeSection.ForgottenFavorites)

        similarRecommendations?.indices?.take(HomeSimilarSectionLimit)?.forEach { i ->
          list.add(HomeSection.SimilarRecommendation(i))
        }

        if (showMoodAndGenres && explorePage?.moodAndGenres != null)
          list.add(HomeSection.MoodAndGenres)
      }

      homePage?.sections?.indices?.forEach { i ->
        val section = homePage?.sections?.getOrNull(i)
        if (section != null && !section.isStationListenTogether) {
          list.add(HomeSection.HomePageSection(i))
        }
      }

      // Shortcuts and the carousel stay on top, and the YouTube Music sections stay last because
      // they keep loading more as you scroll; only the personal sections in between are ordered.
      val middleOrder =
        if (randomizeHomeOrder) {
          list.associateWith { section ->
            Random(randomSeed + section.id.hashCode()).nextInt(0, 1000)
          }
        } else {
          list.associateWith { section ->
            when (section) {
              HomeSection.MadeForYou -> 900
              HomeSection.AccountPlaylists -> 800
              HomeSection.FromTheCommunity -> 700
              is HomeSection.SimilarRecommendation -> 600 - section.index
              HomeSection.ForgottenFavorites -> 500
              HomeSection.MoodAndGenres -> 400
              else -> 0
            }
          }
        }

      // As on YouTube Music, its first sections ("Listen again", "Quick picks", ...) come right
      // after the shortcuts; the personal sections follow, then the rest of YouTube Music's, which
      // keep loading as you scroll.
      list.sortedByDescending { section ->
        when (section) {
          HomeSection.HeroCarousel -> 20000
          HomeSection.Shortcuts -> 19000
          is HomeSection.HomePageSection ->
            if (section.index < HomeLeadingYouTubeSections) 10000 - section.index
            else -section.index
          else -> 1000 + (middleOrder[section] ?: 0)
        }
      }
    }

  LaunchedEffect(quickPicks) { quickPicksLazyGridState.scrollToItem(0) }

  LaunchedEffect(forgottenFavorites) { forgottenFavoritesLazyGridState.scrollToItem(0) }

  PullToRefreshBox(
    state = pullRefreshState,
    isRefreshing = isRefreshing,
    onRefresh = viewModel::refresh,
    indicator = {
      PullToRefreshDefaults.LoadingIndicator(
        state = pullRefreshState,
        isRefreshing = isRefreshing,
        modifier =
          Modifier.align(Alignment.TopCenter)
            .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
      )
    },
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
      val horizontalLazyGridItemWidthFactor = if (maxWidth * 0.475f >= 320.dp) 0.475f else 0.9f
      val horizontalLazyGridItemWidth = maxWidth * horizontalLazyGridItemWidthFactor
      val quickPicksSnapLayoutInfoProvider =
        remember(quickPicksLazyGridState) {
          SnapLayoutInfoProvider(
            lazyGridState = quickPicksLazyGridState,
            positionInLayout = { layoutSize, itemSize ->
              (layoutSize * horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f)
            },
          )
        }
      val forgottenFavoritesSnapLayoutInfoProvider =
        remember(forgottenFavoritesLazyGridState) {
          SnapLayoutInfoProvider(
            lazyGridState = forgottenFavoritesLazyGridState,
            positionInLayout = { layoutSize, itemSize ->
              (layoutSize * horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f)
            },
          )
        }

      val episodesInProgress = rememberEpisodesInProgress(limit = 5)
      val podcastsViewModel: PodcastsViewModel = hiltViewModel()
      val followedPodcasts by podcastsViewModel.podcasts.collectAsState()
      val newEpisodes by podcastsViewModel.newEpisodes.collectAsState()
      LaunchedEffect(isPodcastPage, followedPodcasts) {
        if (isPodcastPage) podcastsViewModel.loadNewEpisodes()
      }

      LazyColumn(
        state = lazylistState,
        modifier =
          Modifier.hapticScrollEdge(lazylistState)
            // DJ Capuchino: black / deep-space blue background with soft stars.
            .background(
              Brush.verticalGradient(
                listOf(
                  Color(0xFF02030A),
                  Color(0xFF04102E),
                  Color(0xFF071A3D),
                  Color(0xFF02030A),
                )
              )
            )
            .drawBehind { drawSpaceStars(seed = 11, count = 140) },
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
      ) {
        // DJ Capuchino header: small turntable logo plus the app name, as on
        // the splash screen when the app starts.
        item(key = "dj_capuchino_header") {
            // Promo style: turntable logo in a neon ring, script name,
            // gradient "Music" and the "TU MÚSICA, TU VIBRA" tagline.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .border(
                            3.dp,
                            Brush.sweepGradient(
                                listOf(
                                    Color(0xFF00E5FF),
                                    Color(0xFF7C4DFF),
                                    Color(0xFFFF40A0),
                                    Color(0xFF00E5FF),
                                ),
                            ),
                            CircleShape,
                        )
                        .background(Color(0xFF0B0E1A), CircleShape)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    // The logo's yellow zone is masked with deep-space blue and
                    // stars; the dog inside the turntable stays untouched.
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .size(76.dp)
                            .clip(CircleShape)
                    ) {
                        val top = size.height * 0.66f
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFF04102E), Color(0xFF02030A)),
                                startY = top,
                                endY = size.height,
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                            size = androidx.compose.ui.geometry.Size(size.width, size.height - top),
                        )
                        // Stars only in the masked band.
                        var state = 424243
                        repeat(26) {
                            state = state * 1103515245 + 12345
                            val x = ((state ushr 16) and 0x7FFF) / 32767f * size.width
                            state = state * 1103515245 + 12345
                            val y = top + ((state ushr 16) and 0x7FFF) / 32767f * (size.height - top)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.75f),
                                radius = 1.4f,
                                center = androidx.compose.ui.geometry.Offset(x, y),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = "DJ Capuchino",
                        fontFamily = FontFamily.Cursive,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                    Text(
                        text = "Music",
                        fontFamily = FontFamily.Cursive,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            brush = Brush.horizontalGradient(
                                listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF), Color(0xFFFF40A0)),
                            ),
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = "TU MÚSICA, TU VIBRA",
                        fontSize = 11.sp,
                        letterSpacing = 2.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .height(2.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF00E5FF), Color(0xFFFF40A0)),
                                ),
                                RoundedCornerShape(1.dp),
                            ),
                    )
                }
            }
        }
        // Current date and time at the top of the home screen, in the phone's
        // language and time format, refreshed every 30 seconds.
        item(key = "dj_capuchino_datetime") {
            var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(30_000)
                    nowMillis = System.currentTimeMillis()
                }
            }
            val dateTimeText = remember(nowMillis) {
                val date = Date(nowMillis)
                val dateFormat =
                    java.text.DateFormat.getDateInstance(
                        java.text.DateFormat.FULL, Locale.getDefault())
                val timeFormat =
                    java.text.DateFormat.getTimeInstance(
                        java.text.DateFormat.SHORT, Locale.getDefault())
                "${dateFormat.format(date)} · ${timeFormat.format(date)}"
            }
            Text(
                text = dateTimeText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        // No greeting header: Home opens on its filters, as YouTube Music does, with "Surprise me"
        // as the first of them.
        item(key = "dj_capuchino_saved_youtube") {
            // Top row: wide gray Música guardada button for
            // downloaded songs (offline) plus a separate square YouTube
            // logo button opening the exact mobile YouTube URL externally.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { navController.navigate("auto_playlist/downloaded") },
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF3A4152)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2A2F3D),
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Música guardada",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Button(
                    onClick = {
                      // YouTube solo en Brave (videos gratis sin anuncios).
                      // Si Brave no está instalado, llevar a descargarlo
                      // de Play Store; nunca abrir en otro navegador.
                      val braveIntent =
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://m.youtube.com/feed/library"),
                          )
                          .apply {
                            setPackage("com.brave.browser")
                            // Open YouTube directly in Brave as a clean
                            // custom tab: no install/download prompt from
                            // this app, and a fresh task avoids resurfacing
                            // stale pending-download dialogs from an
                            // earlier Brave session.
                            addCategory(Intent.CATEGORY_DEFAULT)
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            )
                          }
                      try {
                        context.startActivity(braveIntent)
                      } catch (e: ActivityNotFoundException) {
                        try {
                          context.startActivity(
                            Intent(
                              Intent.ACTION_VIEW,
                              Uri.parse("market://details?id=com.brave.browser"),
                            ),
                          )
                        } catch (e2: ActivityNotFoundException) {
                          uriHandler.openUri(
                            "https://play.google.com/store/apps/details?id=com.brave.browser",
                          )
                        }
                      }
                    },
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, Color(0xFFFF1744)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.youtube_logo),
                        contentDescription = "YouTube",
                        tint = Color.Unspecified,
                        modifier = Modifier.size(width = 38.dp, height = 27.dp),
                    )
                }
            }
        }
        item(key = "dj_capuchino_main_grid") {
            // Orbital round glass buttons with neon rings and short labels,
            // preserving the existing actions.
            val glassColor = Color(0xE61A1F2B) // promo filled neon below
            val radioBlink = rememberInfiniteTransition(label = "radio_dj_capuchino_blink")
            val radioBlinkAlpha by radioBlink.animateFloat(
                initialValue = 1f,
                targetValue = 0.55f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 700),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "radio_dj_capuchino_alpha",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Button(
                        onClick = { uriHandler.openUri("https://radio.garden/") },
                        modifier = Modifier
                            .size(64.dp)
                            .alpha(radioBlinkAlpha),
                        shape = CircleShape,
                        border = BorderStroke(2.dp, Color(0xFF00E676)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00C853),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.radio),
                            contentDescription = "Radio DJ Capuchino",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Radio",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF69F0AE),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Button(
                        onClick = { showTvMenu = true },
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        border = BorderStroke(2.dp, Color(0xFFFF9100)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF9100),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.cast_tv),
                            contentDescription = "DJ Capuchino TV",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "TV",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFFB74D),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Button(
                        onClick = { showChatMenu = true },
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        border = BorderStroke(2.dp, Color(0xFF00E5FF)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00B8D4),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.chat_msg),
                            contentDescription = stringResource(R.string.dj_capuchino_chat),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Chat",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF84FFFF),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Button(
                        onClick = {
                            val mapsIntent =
                                context.packageManager.getLaunchIntentForPackage(
                                    "com.google.android.apps.maps",
                                )
                            if (mapsIntent != null) {
                                context.startActivity(mapsIntent)
                            } else {
                                val mapsWebIntent =
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://maps.google.com/"),
                                    )
                                context.startActivity(mapsWebIntent)
                            }
                        },
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        border = BorderStroke(2.dp, Color(0xFFD500F9)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFAA00FF),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.location_on),
                            contentDescription = "Google Maps",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Maps",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFEA80FC),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (showTvMenu) {
                AlertDialog(
                    onDismissRequest = { showTvMenu = false },
                    title = { Text("DJ CAPUCHINO TV") },
                    text = {
                        Column {
                            TextButton(
                                onClick = {
                                    showTvMenu = false
                                    val plexIntent =
                                        context.packageManager.getLaunchIntentForPackage(
                                            "com.plexapp.android",
                                        )
                                    if (plexIntent != null) {
                                        context.startActivity(plexIntent)
                                    } else {
                                        uriHandler.openUri("https://www.plex.tv/")
                                    }
                                },
                            ) {
                                Text("Plex")
                            }
                            TextButton(
                                onClick = {
                                    showTvMenu = false
                                    val plutoIntent =
                                        context.packageManager.getLaunchIntentForPackage(
                                            "tv.pluto.android",
                                        )
                                    if (plutoIntent != null) {
                                        context.startActivity(plutoIntent)
                                    } else {
                                        uriHandler.openUri("https://pluto.tv/")
                                    }
                                },
                            ) {
                                Text("Pluto")
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { showTvMenu = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
            if (showChatMenu) {
                AlertDialog(
                    onDismissRequest = { showChatMenu = false },
                    title = { Text(stringResource(R.string.dj_capuchino_chat)) },
                    text = {
                        Column {
                            TextButton(
                                onClick = {
                                    showChatMenu = false
                                    navController.navigate("listen_together")
                                },
                            ) {
                                Text(stringResource(R.string.dj_capuchino_chat_in_app))
                            }
                            TextButton(
                                onClick = {
                                    showChatMenu = false
                                    val whatsappIntent =
                                        context.packageManager.getLaunchIntentForPackage(
                                            "com.whatsapp",
                                        )
                                    if (whatsappIntent != null) {
                                        context.startActivity(whatsappIntent)
                                    } else {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.whatsapp_not_installed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            ) {
                                Text("WhatsApp")
                            }
                            TextButton(
                                onClick = {
                                    showChatMenu = false
                                    val mapsIntent =
                                        context.packageManager.getLaunchIntentForPackage(
                                            "com.google.android.apps.maps",
                                        )
                                    if (mapsIntent != null) {
                                        context.startActivity(mapsIntent)
                                    } else {
                                        val mapsWebIntent =
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://maps.google.com/"),
                                            )
                                        context.startActivity(mapsWebIntent)
                                    }
                                },
                            ) {
                                Text("Google Maps")
                            }
                            TextButton(
                                onClick = {
                                    // DJ Capuchino: one share only; ignore
                                    // repeated taps so WhatsApp never gets
                                    // several copies of the same link.
                                    val now = System.currentTimeMillis()
                                    if (now - lastShareAppAt < 3000L) {
                                        return@TextButton
                                    }
                                    lastShareAppAt = now
                                    showChatMenu = false
                                    // DJ Capuchino: "Compartir app" sends ONLY the
                                    // current direct APK link (1.4.11.4), never an
                                    // older version or a saved/dynamic old link.
                                    shareLatestCapuchinoApp(context)
},
                            ) {
                                Text(stringResource(R.string.share_app))
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { showChatMenu = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
        }
        item(key = "dj_capuchino_listen") {
            // Botón pequeño de escucha: debajo de Radio/TV/Chat/Maps y
            // arriba del botón rojo Actualizar, alineado a la derecha,
            // sin tapar el nombre de la app ni otros botones.
            var capuchinoListenOn by remember {
                mutableStateOf(
                    VoiceListenPrefs.isEnabled(context) &&
                        VoiceListenPrefs.hasMicPermission(context),
                )
            }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(1000L)
                    capuchinoListenOn =
                        VoiceListenPrefs.isEnabled(context) &&
                            VoiceListenPrefs.hasMicPermission(context)
                }
            }
                    var voiceStatus by remember { mutableStateOf(VoiceListenPrefs.status(context)) }
        LaunchedEffect(Unit) { while (true) { voiceStatus = VoiceListenPrefs.status(context); kotlinx.coroutines.delay(1000L) } }
        var showNameDialog by remember { mutableStateOf(!VoiceListenPrefs.nameAsked(context)) }
        var nameInput by remember { mutableStateOf(VoiceListenPrefs.userName(context)) }
        if (showNameDialog) {
            AlertDialog(
                onDismissRequest = { VoiceListenPrefs.setNameAsked(context); showNameDialog = false },
                title = { Text("¿Cómo te llamas?") },
                text = { Column { Text("Capuchino te responderá con tu nombre. Puedes cambiarlo luego en Ajustes."); androidx.compose.material3.OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Tu nombre") }, singleLine = true) } },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { VoiceListenPrefs.setUserName(context, nameInput); VoiceListenPrefs.setNameAsked(context); showNameDialog = false }) { Text("Guardar") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { VoiceListenPrefs.setNameAsked(context); showNameDialog = false }) { Text("Saltar") } },
            )
        }
        val capuchinoPermissionLauncher =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { result ->
                    if (result[Manifest.permission.RECORD_AUDIO] == true) {
                        VoiceListenPrefs.start(context, greet = false)
                        capuchinoListenOn = true
                    } else {
                        capuchinoListenOn = false
                        Toast.makeText(
                            context,
                            "Acepta el permiso de micrófono para que Capuchino te escuche.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            LaunchedEffect(Unit) {
                    if (VoiceListenPrefs.isEnabled(context) && !VoiceListenPrefs.hasMicPermission(context) && !VoiceListenPrefs.hasAskedFirstPermissions(context)) {
                        VoiceListenPrefs.markFirstPermissionsAsked(context)
                        capuchinoPermissionLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION))
                    }
                }
                val capuchinoPulse = rememberInfiniteTransition(label = "CapuchinoListenPulse")
            val capuchinoAlpha by capuchinoPulse.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(900),
                        repeatMode = RepeatMode.Reverse,
                    ),
                label = "capuchinoAlpha",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (capuchinoListenOn && voiceStatus.isNotBlank()) voiceStatus else "Escucha",
                maxLines = 3,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (capuchinoListenOn) Color(0xFF00B8A9) else Color(0xFF9A9A9A),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (capuchinoListenOn) {
                            VoiceListenPrefs.stop(context)
                            capuchinoListenOn = false
                            Toast.makeText(
                                context,
                                "Capuchino dejó de escuchar.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else if (VoiceListenPrefs.hasMicPermission(context)) {
                            VoiceListenPrefs.start(context, greet = false)
                            capuchinoListenOn = true
                        } else {
                            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            capuchinoPermissionLauncher.launch(permissions.toTypedArray())
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            color =
                                if (capuchinoListenOn) {
                                    Color(0xFF00B8A9).copy(alpha = capuchinoAlpha)
                                } else {
                                    Color(0xFF5A5A5A)
                                },
                            shape = CircleShape,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.mic),
                        contentDescription =
                            if (capuchinoListenOn) "Apagar escucha de Capuchino"
                            else "Prender escucha de Capuchino",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
                        item(key = "dj_capuchino_qr") {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val qrBitmap = remember { runCatching { val v = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.4.13.12"; val url = "https://jershonben-pixel.github.io/Echo-Music/descargar.html"; val m = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 512, 512); Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 512) for (y in 0 until 512) setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE) } }.getOrNull() }
    if (qrBitmap != null) Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "QR para descargar DJ Capuchino Music", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp))) else Image(painter = painterResource(R.drawable.qr_download), contentDescription = "QR para descargar DJ Capuchino Music", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.height(6.dp))
                Text("Escanea para descargar DJ Capuchino Music", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
item(key = "dj_capuchino_update") {
            // Actualizar: red button on the home screen. One tap checks GitHub
            // releases/latest; if a newer version exists it ASKS the user
            // first ("Actualizar" downloads the APK with
            // UpdateDownloadWorker and opens the installer when it finishes;
            // "Quedarme en esta versión" leaves the installed version as
            // is). The app never announces an update on its own — the user
            // only learns about one by tapping this button (or checking in
            // Settings) — and then decides. Otherwise it says you're up to
            // date.
            val startUpdateDownload: (String, String, String) -> Unit =
                { tag, apkUrl, size ->
                    val constraints =
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    val downloadRequest =
                        OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                            .setInputData(
                                workDataOf(
                                    "apk_url" to apkUrl,
                                    "version" to tag,
                                    "file_size" to size,
                                ),
                            )
                            .setConstraints(constraints)
                            .setBackoffCriteria(
                                BackoffPolicy.EXPONENTIAL,
                                10,
                                TimeUnit.SECONDS,
                            )
                            .addTag("update_download")
                            .build()
                    echo.music.iad1tya.echomusic.updater.rememberUpdateWork(
                        context,
                        downloadRequest.id,
                        apkUrl,
                        tag,
                    )
                    WorkManager.getInstance(context)
                        .enqueueUniqueWork(
                            "update_download",
                            ExistingWorkPolicy.REPLACE,
                            downloadRequest,
                        )
                    isUpdateDownloading = true
                }
            var avisoVersion by remember { mutableStateOf<String?>(null) }
LaunchedEffect(Unit) {
    checkForUpdate(context = context, onSuccess = { tag, isAvailable, _, _, _, _, _, _ ->
        if (isAvailable) {
            val prefs = context.getSharedPreferences("capuchino_update_notice", android.content.Context.MODE_PRIVATE)
            if (prefs.getString("shown_for", "") != tag) {
                prefs.edit().putString("shown_for", tag).apply()
                avisoVersion = tag
            }
        }
    }, onError = { })
}
if (avisoVersion != null) {
          AlertDialog(onDismissRequest = { avisoVersion = null }, title = { Text("Nueva versión") }, text = { Text("🐶 Ya puedes actualizar a la nueva versión desde el botón rojo Actualizar") }, confirmButton = { TextButton(onClick = { avisoVersion = null }) { Text("Entendido") } })
      }
      Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    var horaOn by remember { mutableStateOf(VoiceListenPrefs.isHourlyEnabled(context)) }
                    Button(onClick = { horaOn = !horaOn; VoiceListenPrefs.setHourlyEnabled(context, horaOn); if (horaOn) HourlyAnnouncer.scheduleIfEnabled(context) else HourlyAnnouncer.cancel(context) }, modifier = Modifier.weight(1f).height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = if (horaOn) Color(0xFF2E7D32) else Color(0xFF616161), contentColor = Color.White)) { Text(if (horaOn) "Hora: sí" else "Hora: no", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    Button(
                onClick = {
                    if (isUpdateDownloading) return@Button
                    scope.launch {
                        checkForUpdate(
                            context = context,
                            onSuccess = { tag, isAvailable, _, size, _, _, _, apkUrl ->
                                if (!isAvailable) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.on_latest_version),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    return@checkForUpdate
                                }
                                if (apkUrl.isNullOrBlank()) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.cant_check_updates),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    return@checkForUpdate
                                }
                                pendingUpdateTag = tag
                                pendingUpdateApkUrl = apkUrl
                                pendingUpdateSize = size
                                showUpdateConfirmDialog = true
                            },
                            onError = {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.cant_check_updates),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                    }
                },
                enabled = !isUpdateDownloading,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE53935),
                    contentColor = Color.White,
                ),
            ) {
                Text(
                    if (isUpdateDownloading) {
                        stringResource(
                            R.string.downloading_percent,
                            (updateDownloadProgress * 100).toInt(),
                        )
                    } else {
                        stringResource(R.string.update_available)
                    },
                )
            }
                }
            if (showUpdateConfirmDialog) {
                AlertDialog(
                    onDismissRequest = { showUpdateConfirmDialog = false },
                    title = { Text(stringResource(R.string.update_available_title)) },
                    text = {
                        Text(
                            stringResource(
                                R.string.version_available,
                                pendingUpdateTag,
                            ),
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showUpdateConfirmDialog = false
                                startUpdateDownload(
                                    pendingUpdateTag,
                                    pendingUpdateApkUrl,
                                    pendingUpdateSize,
                                )
                            },
                        ) {
                            Text(stringResource(R.string.update_available))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showUpdateConfirmDialog = false }) {
                            Text(stringResource(R.string.stay_on_this_version))
                        }
                    },
                )
            }
        }
    item(key = "home_chips") {
          ChipsRow(
            chips =
              homePage
                ?.chips
                ?.filter {
                  !it.title.equals("Uploaded", ignoreCase = true) &&
                    !it.title.contains("podcast", ignoreCase = true)
                }
                ?.map { it to it.title } ?: emptyList(),
            currentValue = selectedChip,
            onValueUpdate = { viewModel.toggleChip(it) },
            leading = {
              val isNothing = MaterialTheme.isNothingTheme
              val tokens = MaterialTheme.nothing
              Box(
                contentAlignment = Alignment.Center,
                modifier =
                  Modifier.size(32.dp)
                    .clip(CircleShape)
                    .background(
                      if (isNothing) tokens.surface1
                      else MaterialTheme.colorScheme.surfaceContainer,
                    )
                    .then(
                      if (isNothing) Modifier.border(1.dp, tokens.border, CircleShape)
                      else Modifier,
                    )
                    .clickable(enabled = !isRandomizing, onClick = surpriseMe),
              ) {
                if (isRandomizing) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                  Icon(
                    painter = painterResource(R.drawable.shuffle),
                    contentDescription = stringResource(R.string.home_surprise_me),
                    tint =
                      if (isNothing) tokens.textPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            },
          )
        }

        // The Podcast chip opens with the user's own podcasts; the music Home stays free of them.
        if (isPodcastPage) {
          podcastHome(
            followed = followedPodcasts,
            inProgress = episodesInProgress,
            newEpisodes = newEpisodes,
            navController = navController,
          )
        }

        if (isLoading && homePage?.chips.isNullOrEmpty()) {
          item(key = "chips_shimmer") {
            ShimmerHost {
              Row(
                modifier =
                  Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                repeat(5) {
                  TextPlaceholder(
                    height = 30.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(72.dp),
                  )
                }
              }
            }
          }
        }

        homeSections.forEach { section ->
          when (section) {
            HomeSection.Shortcuts -> {
              item(key = "shortcuts") {
                val columns = if (maxWidth >= 600.dp) 4 else 2
                Column(
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                  modifier =
                    Modifier.fillMaxWidth()
                      .windowInsetsPadding(
                        WindowInsets.systemBars.only(WindowInsetsSides.Horizontal),
                      )
                      .padding(horizontal = 12.dp, vertical = 8.dp)
                      .animateItem(),
                ) {
                  speedDialItems.take(HomeShortcutCount).chunked(columns).forEach { rowItems ->
                    Row(
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      modifier = Modifier.fillMaxWidth(),
                    ) {
                      rowItems.forEach { item ->
                        val isPinned by
                          database.speedDialDao.isPinned(item.id).collectAsState(initial = false)
                        HomeShortcutTile(
                          item = item,
                          isPinned = isPinned,
                          isActive = item.id in listOf(mediaMetadata?.album?.id, mediaMetadata?.id),
                          isPlaying = isPlaying,
                          modifier =
                            Modifier.weight(1f)
                              .clip(RoundedCornerShape(8.dp))
                              .combinedClickable(
                                onClick = { openYtItem(item) },
                                onLongClick = { showYtItemMenu(item) },
                              ),
                        )
                      }
                      repeat(columns - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                  }
                }
              }
            }
            HomeSection.MadeForYou -> {
              val discoverItems =
                dailyDiscover.orEmpty().map { it.recommendation }.distinctBy { it.id }
              val discoverSongs = discoverItems.filterIsInstance<SongItem>()
              val tastePlaylist = aiRecommendedPlaylist?.takeIf { it.second.isNotEmpty() }?.first
              item(key = "made_for_you_title") {
                val title = stringResource(R.string.home_made_for_you)
                NavigationTitle(
                  title = title,
                  onPlayAllClick =
                    if (discoverSongs.isNotEmpty()) {
                      {
                        playerConnection.playQueue(
                          ListQueue(
                            title = title,
                            items = discoverSongs.map { it.toMediaMetadata().toMediaItem() },
                          ),
                        )
                      }
                    } else null,
                  modifier = Modifier.animateItem(),
                )
              }
              item(key = "made_for_you_list") {
                LazyRow(
                  contentPadding =
                    WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
                  modifier = Modifier.animateItem(),
                ) {
                  tastePlaylist?.let { playlist ->
                    item(key = "taste_playlist_${playlist.id}") {
                      PlaylistGridItem(
                        playlist = playlist,
                        modifier =
                          Modifier.combinedClickable(
                            onClick = { navController.navigate("local_playlist/${playlist.id}") },
                          ),
                      )
                    }
                  }
                  items(discoverItems, key = { it.id }) { item -> ytGridItem(item) }
                }
              }
            }
            HomeSection.HeroCarousel -> {
              heroSongs
                .takeIf { it.isNotEmpty() }
                ?.let { songs ->
                  item(key = "hero_carousel") {
                    val configuration = LocalConfiguration.current
                    val heroWidth = configuration.screenWidthDp.dp - 32.dp

                    val currentSongs by rememberUpdatedState(songs)
                    val carouselState = rememberCarouselState { currentSongs.size }
                    val songIds = remember(songs) { songs.map { it.id } }
                    LaunchedEffect(carouselState, songIds) {
                      if (carouselState.currentItem >= currentSongs.size) {
                        carouselState.scrollToItem(0)
                      }
                      while (true) {
                        delay(5000)
                        val size = currentSongs.size
                        if (size > 1 && !carouselState.isScrollInProgress) {
                          val nextIndex = (carouselState.currentItem + 1) % size
                          carouselState.animateScrollToItem(nextIndex)
                        }
                      }
                    }

                    HorizontalCenteredHeroCarousel(
                      state = carouselState,
                      maxItemWidth = heroWidth,
                      itemSpacing = 8.dp,
                      contentPadding = PaddingValues(horizontal = 16.dp),
                      modifier = Modifier.fillMaxWidth().height(360.dp).animateItem(),
                    ) { index ->
                      val originalSong =
                        songs.getOrNull(index) ?: return@HorizontalCenteredHeroCarousel
                      val localSong by database.song(originalSong.id).collectAsState(initial = null)
                      val song = localSong?.toMediaMetadata() ?: originalSong.toMediaMetadata()
                      val isActive = song.id == mediaMetadata?.id

                      val isNothing = MaterialTheme.isNothingTheme
                      val tokens = MaterialTheme.nothing
                      val heroShape = RoundedCornerShape(if (isNothing) 22.dp else 28.dp)
                      Box(
                        modifier =
                          Modifier.fillMaxSize()
                            .maskClip(if (isNothing) heroShape else MaterialTheme.shapes.extraLarge)
                            .maskBorder(
                              BorderStroke(
                                1.dp,
                                if (isNothing) tokens.border
                                else MaterialTheme.colorScheme.outlineVariant,
                              ),
                              if (isNothing) heroShape else MaterialTheme.shapes.extraLarge,
                            )
                            .focusable()
                            .combinedClickable(
                              onClick = {
                                if (isActive) {
                                  playerConnection.togglePlayPause()
                                } else if (localSong?.song?.isLocal == true) {
                                  playerConnection.playQueue(
                                    ListQueue(
                                      title = song.title,
                                      items = listOf(song.toMediaItem()),
                                    ),
                                  )
                                } else {
                                  playerConnection.playQueue(
                                    YouTubeQueue.radio(song),
                                  )
                                }
                              },
                              onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.show {
                                  localSong?.let { savedSong ->
                                    SongMenu(
                                      originalSong = savedSong,
                                      navController = navController,
                                      onDismiss = menuState::dismiss,
                                    )
                                  }
                                    ?: YouTubeSongMenu(
                                      song = originalSong,
                                      navController = navController,
                                      onDismiss = menuState::dismiss,
                                    )
                                }
                              },
                            ),
                      ) {
                        AsyncImage(
                          model =
                            ImageRequest.Builder(LocalContext.current)
                              .data(localSong?.thumbnailUrl ?: song.thumbnailUrl)
                              .crossfade(true)
                              .build(),
                          contentDescription = null,
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize(),
                        )

                        Box(
                          modifier =
                            Modifier.fillMaxSize()
                              .background(
                                Brush.verticalGradient(
                                  colors =
                                    listOf(
                                      Color.Transparent,
                                      Color.Transparent,
                                      Color.Black.copy(alpha = 0.7f),
                                    ),
                                ),
                              ),
                        )

                        if (isActive && isPlaying) {
                          if (isNothing) {
                            NothingStatusPill(
                              text = "PLAYING",
                              showRedDot = true,
                              containerColor = Color.Black.copy(alpha = 0.85f),
                              borderColor = NothingRed,
                              contentColor = Color.White,
                              modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                            )
                          } else {
                            Box(
                              modifier =
                                Modifier.align(Alignment.TopEnd)
                                  .padding(12.dp)
                                  .size(32.dp)
                                  .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                              contentAlignment = Alignment.Center,
                            ) {
                              Icon(
                                painter = painterResource(R.drawable.volume_up),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                              )
                            }
                          }
                        }

                        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                          Text(
                            text = if (isNothing) song.title.uppercase() else song.title,
                            style =
                              if (isNothing) NothingTextStyles.screenTitle.copy(fontSize = 18.sp)
                              else
                                MaterialTheme.typography.titleLarge.copy(
                                  fontWeight = FontWeight.Bold,
                                ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                          Text(
                            text = song.artists.joinToString { it.name },
                            style =
                              if (isNothing) NothingTextStyles.body
                              else MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                    }
                  }
                }
            }
            HomeSection.FromTheCommunity -> {
              communityPlaylists
                ?.takeIf { it.isNotEmpty() }
                ?.let { playlists ->
                  item(key = "community_playlists_title") {
                    NavigationTitle(
                      title = stringResource(R.string.from_the_community),
                      modifier = Modifier.animateItem(),
                    )
                  }

                  item(key = "community_playlists_content") {
                    LazyRow(
                      contentPadding = PaddingValues(horizontal = 16.dp),
                      horizontalArrangement = Arrangement.spacedBy(16.dp),
                      modifier = Modifier.animateItem(),
                    ) {
                      items(playlists.distinctBy { it.playlist.id }, key = { it.playlist.id }) {
                        item ->
                        CommunityPlaylistCard(
                          item = item,
                          onClick = { navController.navigateToPlaylistItem(item.playlist) },
                          onSongClick = { song ->
                            playerConnection.playQueue(
                              YouTubeQueue(
                                song.endpoint ?: WatchEndpoint(videoId = song.id),
                                song.toMediaMetadata(),
                              ),
                            )
                          },
                        )
                      }
                    }
                  }
                }
            }
            HomeSection.AccountPlaylists -> {
              accountPlaylists
                ?.takeIf { it.isNotEmpty() }
                ?.let { accountPlaylists ->
                  item(key = "account_playlists_title") {
                    NavigationTitle(
                      label = stringResource(R.string.your_youtube_playlists),
                      title = accountName,
                      thumbnail = {
                        if (url != null) {
                          AsyncImage(
                            model =
                              ImageRequest.Builder(LocalContext.current)
                                .data(url)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .diskCacheKey(url)
                                .crossfade(false)
                                .build(),
                            placeholder = painterResource(id = R.drawable.person),
                            error = painterResource(id = R.drawable.person),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                              Modifier.size(ListThumbnailSize)
                                .clip(RoundedCornerShape(ThumbnailCornerRadius)),
                          )
                        } else {
                          Icon(
                            painter = painterResource(id = R.drawable.person),
                            contentDescription = null,
                            modifier = Modifier.size(ListThumbnailSize),
                          )
                        }
                      },
                      onClick = { navController.navigate("account") },
                      modifier = Modifier.animateItem(),
                    )
                  }

                  item(key = "account_playlists_list") {
                    LazyRow(
                      contentPadding =
                        WindowInsets.systemBars
                          .only(WindowInsetsSides.Horizontal)
                          .asPaddingValues(),
                      modifier = Modifier.animateItem(),
                    ) {
                      items(
                        items = accountPlaylists.distinctBy { it.id },
                        key = { it.id },
                      ) { item ->
                        ytGridItem(item)
                      }
                    }
                  }
                }
            }
            HomeSection.ForgottenFavorites -> {
              forgottenFavorites
                ?.takeIf { it.isNotEmpty() }
                ?.let { forgottenFavorites ->
                  item(key = "forgotten_favorites_title") {
                    val forgottenFavoritesTitle = stringResource(R.string.forgotten_favorites)
                    NavigationTitle(
                      title = forgottenFavoritesTitle,
                      modifier = Modifier.animateItem(),
                      onPlayAllClick = {
                        playerConnection.playQueue(
                          ListQueue(
                            title = forgottenFavoritesTitle,
                            items =
                              forgottenFavorites.distinctBy { it.id }.map { it.toMediaItem() },
                          ),
                        )
                      },
                    )
                  }

                  item(key = "forgotten_favorites_list") {
                    val rows = min(4, forgottenFavorites.size)
                    LazyHorizontalGrid(
                      state = forgottenFavoritesLazyGridState,
                      rows = GridCells.Fixed(rows),
                      contentPadding =
                        WindowInsets.systemBars
                          .only(WindowInsetsSides.Horizontal)
                          .asPaddingValues(),
                      flingBehavior =
                        rememberSnapFlingBehavior(forgottenFavoritesSnapLayoutInfoProvider),
                      modifier =
                        Modifier.fillMaxWidth().height(ListItemHeight * rows).animateItem(),
                    ) {
                      itemsIndexed(
                        items = forgottenFavorites.distinctBy { it.id },
                        key = { _, it -> it.id },
                      ) { index, originalSong ->
                        val song by
                          database.song(originalSong.id).collectAsState(initial = originalSong)

                        SongListItem(
                          song = song!!,
                          showInLibraryIcon = true,
                          isActive = song!!.id == mediaMetadata?.id,
                          isPlaying = isPlaying,
                          isSwipeable = false,
                          color = Color.Transparent,
                          shape = RoundedCornerShape(12.dp),
                          trailingContent = {
                            IconButton(
                              onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.show {
                                  SongMenu(
                                    originalSong = song!!,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                  )
                                }
                              },
                            ) {
                              Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                              )
                            }
                          },
                          modifier =
                            Modifier.width(horizontalLazyGridItemWidth)
                              .combinedClickable(
                                onClick = {
                                  if (song!!.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                  } else {
                                    playerConnection.playQueue(
                                      YouTubeQueue.radio(song!!.toMediaMetadata()),
                                    )
                                  }
                                },
                                onLongClick = {
                                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                  menuState.show {
                                    SongMenu(
                                      originalSong = song!!,
                                      navController = navController,
                                      onDismiss = menuState::dismiss,
                                    )
                                  }
                                },
                              ),
                        )
                      }
                    }
                  }
                }
            }
            is HomeSection.SimilarRecommendation -> {
              val recommendation = similarRecommendations?.getOrNull(section.index)
              recommendation?.let {
                item(key = "similar_to_title_${section.index}") {
                  NavigationTitle(
                    label = stringResource(R.string.similar_to),
                    title = recommendation.title.title,
                    thumbnail =
                      recommendation.title.thumbnailUrl?.let { thumbnailUrl ->
                        {
                          val shape = RoundedCornerShape(ThumbnailCornerRadius)
                          AsyncImage(
                            model = thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier.size(ListThumbnailSize).clip(shape),
                          )
                        }
                      },
                    onClick = {
                      val recTitle = recommendation.title
                      when (recTitle) {
                        is Song -> navController.navigate("album/${recTitle.album!!.id}")
                        is Album -> navController.navigate("album/${recTitle.id}")
                        is Artist -> navController.navigate("artist/${recTitle.id}")
                        is Playlist -> {}
                      }
                    },
                    modifier = Modifier.animateItem(),
                  )
                }

                item(key = "similar_to_list_${section.index}") {
                  LazyRow(
                    contentPadding =
                      WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
                    modifier = Modifier.animateItem(),
                  ) {
                    items(recommendation.items.distinctBy { it.id }, key = { it.id }) { item ->
                      ytGridItem(item)
                    }
                  }
                }
              }
            }
            is HomeSection.HomePageSection -> {
              val sectionData = homePage?.sections?.getOrNull(section.index)
              sectionData?.let {
                if (sectionData.isStationListenTogether) return@let
                val rawItems =
                  if (isPodcastPage) {
                    sectionData.items.filter {
                      (it is SongItem && it.isPodcastEpisode) ||
                        (it is PlaylistItem && it.isPodcast)
                    }
                  } else {
                    sectionData.items
                  }
                if (rawItems.isEmpty()) return@let

                val sectionSongs = rawItems.filterIsInstance<SongItem>()
                val hasPlayableSongs = sectionSongs.isNotEmpty()

                // A list, as YouTube Music's "Quick picks", only for a section with enough songs to
                // fill it: a single song took a whole row and looked out of place. Fewer songs
                // show as covers, like the other sections.
                val isSongsOnlySection =
                  rawItems.isNotEmpty() &&
                    rawItems.all { it is SongItem } &&
                    sectionSongs.distinctBy { it.id }.size >= HomeSongListMinSongs

                item(key = "home_section_title_${section.index}") {
                  NavigationTitle(
                    title = sectionData.title,
                    label = sectionData.label,
                    // A picture beside the title only for a section about someone ("Similar to",
                    // an artist's picks), named by the line above the title: otherwise it was a
                    // copy of the covers right below it.
                    thumbnail =
                      sectionData.thumbnail
                        ?.takeIf { sectionData.label != null }
                        ?.let { thumbnailUrl ->
                          {
                            val shape = RoundedCornerShape(ThumbnailCornerRadius)
                            AsyncImage(
                              model = thumbnailUrl,
                              contentDescription = null,
                              modifier = Modifier.size(ListThumbnailSize).clip(shape),
                            )
                          }
                        },
                    onClick =
                      sectionData.endpoint?.let { endpoint ->
                        {
                          when {
                            endpoint.browseId == "FEmusic_moods_and_genres" ->
                              navController.navigate("mood_and_genres")
                            endpoint.params != null ->
                              navController.navigate(
                                "youtube_browse/${endpoint.browseId}?params=${endpoint.params}",
                              )
                            else -> navController.navigate("browse/${endpoint.browseId}")
                          }
                        }
                      },
                    onPlayAllClick =
                      if (hasPlayableSongs) {
                        {
                          playerConnection.playQueue(
                            ListQueue(
                              title = sectionData.title,
                              items = sectionSongs.map { it.toMediaMetadata().toMediaItem() },
                            ),
                          )
                        }
                      } else null,
                    modifier = Modifier.animateItem(),
                  )
                }

                if (isSongsOnlySection) {

                  item(key = "home_section_list_${section.index}") {
                    val rowCount = min(4, sectionSongs.size).coerceAtLeast(1)
                    LazyHorizontalGrid(
                      state = rememberLazyGridState(),
                      rows = GridCells.Fixed(rowCount),
                      contentPadding =
                        WindowInsets.systemBars
                          .only(WindowInsetsSides.Horizontal)
                          .asPaddingValues(),
                      modifier =
                        Modifier.fillMaxWidth()
                          .height(ListItemHeight * rowCount)
                          .padding(bottom = 4.dp)
                          .animateItem(),
                    ) {
                      itemsIndexed(
                        items = sectionSongs.distinctBy { it.id },
                        key = { _, it -> it.id },
                      ) { index, song ->
                        YouTubeListItem(
                          item = song,
                          isActive = song.id == mediaMetadata?.id,
                          isPlaying = isPlaying,
                          isSwipeable = false,
                          // Rows on the background, as on YouTube Music: a filled block with
                          // dividers made the list heavier than the covers around it.
                          color = Color.Transparent,
                          shape = RoundedCornerShape(12.dp),
                          trailingContent = {
                            IconButton(
                              onClick = {
                                menuState.show {
                                  YouTubeSongMenu(
                                    song = song,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                  )
                                }
                              },
                            ) {
                              Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                              )
                            }
                          },
                          modifier =
                            Modifier.width(horizontalLazyGridItemWidth)
                              .combinedClickable(
                                onClick = {
                                  if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                  } else {
                                    playerConnection.playQueue(
                                      YouTubeQueue.radio(song.toMediaMetadata()),
                                    )
                                  }
                                },
                                onLongClick = {
                                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                  menuState.show {
                                    YouTubeSongMenu(
                                      song = song,
                                      navController = navController,
                                      onDismiss = menuState::dismiss,
                                    )
                                  }
                                },
                              ),
                        )
                      }
                    }
                  }
                } else {

                  item(key = "home_section_list_${section.index}") {
                    LazyRow(
                      contentPadding =
                        WindowInsets.systemBars
                          .only(WindowInsetsSides.Horizontal)
                          .asPaddingValues(),
                      modifier = Modifier.animateItem(),
                    ) {
                      items(rawItems.distinctBy { it.id }, key = { it.id }) { item ->
                        ytGridItem(item)
                      }
                    }
                  }
                }
              }
            }
            HomeSection.MoodAndGenres -> {
              explorePage?.moodAndGenres?.let { moodAndGenres ->
                item(key = "mood_and_genres_title") {
                  NavigationTitle(
                    title = stringResource(R.string.mood_and_genres),
                    onClick = { navController.navigate("mood_and_genres") },
                    modifier = Modifier.animateItem(),
                  )
                }
                item(key = "mood_and_genres_list") {
                  LazyHorizontalGrid(
                    rows = GridCells.Fixed(2),
                    contentPadding = PaddingValues(6.dp),
                    modifier =
                      Modifier.height((MoodAndGenresButtonHeight + 12.dp) * 2 + 12.dp)
                        .animateItem(),
                  ) {
                    items(moodAndGenres.distinctBy { it.title }, key = { it.title }) {
                      MoodAndGenresButton(
                        title = it.title,
                        onClick = {
                          navController.navigate(
                            "youtube_browse/${it.endpoint.browseId}?params=${it.endpoint.params}",
                          )
                        },
                        modifier = Modifier.padding(6.dp).width(180.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (
          isLoading || homePage?.continuation != null && homePage?.sections?.isNotEmpty() == true
        ) {
          item(key = "loading_shimmer") {
            ShimmerHost(modifier = Modifier.animateItem()) {
              // 1. Quick Picks Skeleton
              Row(
                modifier =
                  Modifier.horizontalScroll(rememberScrollState())
                    .padding(
                      WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
                    ),
              ) {
                repeat(3) {
                  Spacer(
                    modifier =
                      Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
                        .width(300.dp)
                        .height(360.dp)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                  )
                }
              }

              // 2. Speed Dial Skeleton
              TextPlaceholder(
                height = 36.dp,
                modifier = Modifier.padding(12.dp).width(200.dp),
              )
              Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                repeat(2) {
                  Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(3) {
                      GridItemPlaceHolder(modifier = Modifier.weight(1f), fillMaxWidth = true)
                    }
                  }
                }
              }

              // 3. Generic Row Skeleton
              TextPlaceholder(
                height = 36.dp,
                modifier = Modifier.padding(12.dp).width(250.dp),
              )
              Row(
                modifier =
                  Modifier.horizontalScroll(rememberScrollState())
                    .padding(
                      WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
                    ),
              ) {
                repeat(4) { GridItemPlaceHolder() }
              }
            }
          }
        }

        item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(30.dp)) }
      }
    }
  }
}

private fun shareLatestCapuchinoApp(context: android.content.Context) {
    Thread {
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.4.13.10"
        val fallback = "https://github.com/Jershonben-pixel/Echo-Music/releases/download/v" + installed + "/DJ-Capuchino-Music-" + installed + ".apk"
        val link = try {
            val conn = java.net.URL("https://api.github.com/repos/Jershonben-pixel/Echo-Music/releases/latest").openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val start = json.indexOf("https://github.com/Jershonben-pixel/Echo-Music/releases/download/")
            if (start >= 0) json.substring(start, json.indexOf(".apk", start) + 4) else fallback
        } catch (t: Throwable) { fallback }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, link)
                type = "text/plain"
            }
            sendIntent.setPackage("com.whatsapp"); if (sendIntent.resolveActivity(context.packageManager) != null) context.startActivity(sendIntent) else android.widget.Toast.makeText(context, R.string.whatsapp_not_installed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }.start()
}

