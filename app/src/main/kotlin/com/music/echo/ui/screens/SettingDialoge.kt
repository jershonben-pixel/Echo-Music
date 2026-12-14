package echo.music.iad1tya.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import coil3.compose.AsyncImage
import com.music.innertube.utils.parseCookieString
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AccountEmailKey
import echo.music.iad1tya.constants.AudioQuality
import echo.music.iad1tya.constants.AudioQualityKey
import echo.music.iad1tya.constants.DismissDesktopReleaseBannerKey
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.UseLoginForBrowse
import echo.music.iad1tya.constants.YtmSyncKey
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.NothingSectionHeader
import echo.music.iad1tya.ui.component.NothingStatusPill
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingDialoge(
  onDismissRequest: () -> Unit,
  onNavigate: (String) -> Unit,
  homeViewModel: HomeViewModel,
) {
  val uriHandler = LocalUriHandler.current
  val (audioQuality) = rememberEnumPreference(AudioQualityKey, defaultValue = AudioQuality.OPUS)
  val (innerTubeCookie, _) = rememberPreference(InnerTubeCookieKey, "")
  val isLoggedIn =
    remember(innerTubeCookie) {
      innerTubeCookie.isNotEmpty() && "SAPISID" in parseCookieString(innerTubeCookie)
    }

  val (accountEmail, _) = rememberPreference(AccountEmailKey, "")
  val accountName by homeViewModel.accountName.collectAsState()
  val accountImageUrl by homeViewModel.accountImageUrl.collectAsState()

  val (useLoginForBrowse, onUseLoginForBrowseChange) = rememberPreference(UseLoginForBrowse, true)
  val (ytmSync, onYtmSyncChange) = rememberPreference(YtmSyncKey, true)
  val (dismissDesktopBanner, onDismissDesktopBannerChange) =
    rememberPreference(DismissDesktopReleaseBannerKey, false)

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing

  ModalBottomSheet(
    onDismissRequest = onDismissRequest,
    sheetState = sheetState,
    shape =
      if (isNothing) RoundedCornerShape(topStart = tokens.sheetRadius, topEnd = tokens.sheetRadius)
      else BottomSheetDefaults.ExpandedShape,
    dragHandle = {
      if (isNothing) {
        Box(
          modifier =
            Modifier.padding(vertical = 12.dp)
              .size(width = 40.dp, height = 4.dp)
              .clip(CircleShape)
              .background(tokens.textMuted),
        )
      } else {
        BottomSheetDefaults.DragHandle()
      }
    },
    containerColor = if (isNothing) tokens.surface1 else MaterialTheme.colorScheme.surfaceContainer,
  ) {
    val primaryColor = if (isNothing) tokens.textPrimary else MaterialTheme.colorScheme.onSurface
    val onSecondaryColor =
      if (isNothing) tokens.textSecondary else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(bottom = 32.dp, start = 16.dp, end = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header
      // Removed DJ Capuchino Music text

      // Account Group
      Material3SettingsGroup(
        title = stringResource(R.string.account),
        compact = true,
        items =
          buildList {
            add(
              Material3SettingsItem(
                title = { Text(if (isLoggedIn) accountName else "Anonymous") },
                description = {
                  Text(if (isLoggedIn) accountEmail.ifEmpty { "Logged In" } else "Not Logged In")
                },
                icon = painterResource(R.drawable.account),
                trailingContent =
                  if (isLoggedIn && !accountImageUrl.isNullOrBlank()) {
                    {
                      AsyncImage(
                        model = accountImageUrl,
                        contentDescription = stringResource(R.string.profile_photo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(CircleShape),
                      )
                    }
                  } else null,
                onClick = {
                  onDismissRequest()
                  if (isLoggedIn) onNavigate("settings/account") else onNavigate("login")
                },
              ),
            )
            add(
              Material3SettingsItem(
                title = {
                  Text(androidx.compose.ui.res.stringResource(R.string.ai_lyrics_translation))
                },
                description = {
                  Text(androidx.compose.ui.res.stringResource(R.string.setting_desc_ai))
                },
                customIcon = {
                  Text(
                    text = stringResource(R.string.ai),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                  )
                },
                onClick = {
                  onDismissRequest()
                  onNavigate("settings/ai")
                },
              ),
            )
            add(
              Material3SettingsItem(
                title = { Text(stringResource(R.string.extensions)) },
                description = { Text(stringResource(R.string.manage_third_party_content_plugins)) },
                icon =
                  androidx.compose.ui.res.painterResource(echo.music.iad1tya.R.drawable.extension),
                onClick = {
                  onDismissRequest()
                  onNavigate("settings/extensions")
                },
              ),
            )
            add(
              Material3SettingsItem(
                title = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DJ Capuchino Wrapped")
                    Spacer(Modifier.width(8.dp))
                    Surface(
                      color = MaterialTheme.colorScheme.primaryContainer,
                      shape = RoundedCornerShape(6.dp),
                    ) {
                      Text(
                        text = "2026",
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style =
                          MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                          ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                    }
                  }
                },
                description = { Text(stringResource(R.string.your_year_in_sound_personal_music_recap)) },
                icon = painterResource(R.drawable.ic_echo_wrapped),
                onClick = {
                  onDismissRequest()
                  onNavigate("wrapped")
                },
              ),
            )
          },
      )

      if (isLoggedIn) {
        Material3SettingsGroup(
          title = stringResource(R.string.preferences),
          compact = true,
          items =
            listOf(
              Material3SettingsItem(
                title = { Text(stringResource(R.string.use_account_for_browsing)) },
                icon = painterResource(R.drawable.add_circle),
                trailingContent = {
                  EchoSwitch(
                    checked = useLoginForBrowse,
                    onCheckedChange = {
                      com.music.innertube.YouTube.useLoginForBrowse = it
                      onUseLoginForBrowseChange(it)
                    },
                  )
                },
                onClick = {
                  val newVal = !useLoginForBrowse
                  com.music.innertube.YouTube.useLoginForBrowse = newVal
                  onUseLoginForBrowseChange(newVal)
                },
              ),
              Material3SettingsItem(
                title = { Text("capuchicaja musical Music Sync") },
                icon = painterResource(R.drawable.cached),
                trailingContent = {
                  EchoSwitch(
                    checked = ytmSync,
                    onCheckedChange = onYtmSyncChange,
                  )
                },
                onClick = { onYtmSyncChange(!ytmSync) },
              ),
            ),
        )
      }

      Material3SettingsGroup(
        title = stringResource(R.string.app),
        compact = true,
        items =
          listOf(
            Material3SettingsItem(
              title = { Text(androidx.compose.ui.res.stringResource(R.string.settings)) },
              description = {
                Text(androidx.compose.ui.res.stringResource(R.string.setting_desc_settings_main))
              },
              icon = painterResource(R.drawable.settings),
              onClick = {
                onDismissRequest()
                onNavigate("settings")
              },
            ),
            Material3SettingsItem(
              title = { Text(stringResource(R.string.about)) },
              icon = painterResource(R.drawable.info),
              trailingContent = {
                Text(
                  BuildConfig.VERSION_NAME,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
              onClick = {
                onDismissRequest()
                onNavigate("settings/about")
              },
            ),
          ),
      )

      // Footer Links
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Text(
          text = stringResource(R.string.just_vibe_to_the_music_the_dev_s_got_the_rest_handled),
          style = MaterialTheme.typography.bodySmall,
          color = onSecondaryColor,
          modifier = Modifier.padding(4.dp),
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun DesktopReleaseBannerCard(
  onClick: () -> Unit,
  onDismiss: () -> Unit,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "DesktopReleaseShine")
  val shineProgress by
    infiniteTransition.animateFloat(
      initialValue = -0.6f,
      targetValue = 1.6f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2600, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "shineProgress",
    )
  val borderAlpha by
    infiniteTransition.animateFloat(
      initialValue = 0.25f,
      targetValue = 0.65f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1600, easing = LinearEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "borderAlpha",
    )

  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val primary = MaterialTheme.colorScheme.primary
  val containerBg =
    if (isNothing) tokens.surface2 else MaterialTheme.colorScheme.surfaceContainerHigh

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = containerBg,
    border =
      BorderStroke(
        1.dp,
        if (isNothing) tokens.border else primary.copy(alpha = borderAlpha),
      ),
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .then(
            if (isNothing) {
              Modifier
            } else {
              Modifier.drawWithContent {
                drawContent()
                val w = size.width
                val h = size.height
                val startX = w * shineProgress
                drawRect(
                  brush =
                    Brush.linearGradient(
                      colors =
                        listOf(
                          Color.Transparent,
                          primary.copy(alpha = 0.14f),
                          Color.White.copy(alpha = 0.14f),
                          primary.copy(alpha = 0.14f),
                          Color.Transparent,
                        ),
                      start = Offset(startX - w * 0.35f, 0f),
                      end = Offset(startX + w * 0.35f, h),
                    ),
                )
              }
            },
          ),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(CircleShape)
              .background(
                if (isNothing) tokens.surface1 else MaterialTheme.colorScheme.primaryContainer,
              )
              .then(
                if (isNothing) Modifier.border(1.dp, tokens.border, CircleShape) else Modifier,
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(R.drawable.new_release),
            contentDescription = null,
            tint =
              if (isNothing) tokens.textPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(22.dp),
          )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = stringResource(R.string.desktop_client_is_out),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Surface(
              color = MaterialTheme.colorScheme.primary,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = stringResource(R.string.new_badge),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                style =
                  MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                  ),
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = "NEW",
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  style =
                    MaterialTheme.typography.labelSmall.copy(
                      fontWeight = FontWeight.Bold,
                      fontSize = 10.sp,
                    ),
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              }
            }
          }
          Spacer(Modifier.height(2.dp))
          Text(
            text = stringResource(R.string.dj_capuchino_music_for_your_desktop),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(4.dp))
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.close),
            contentDescription = stringResource(R.string.dismiss),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}
