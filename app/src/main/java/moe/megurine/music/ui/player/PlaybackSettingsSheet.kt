package moe.megurine.music.ui.player
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.music.Song
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.components.AppSheet
import moe.megurine.music.ui.components.SheetCardAlpha
import moe.megurine.music.ui.screens.qualityDropdownEntry
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PlaybackSettingsSheet(
    visible: Boolean,
    song: Song?,
    onDismiss: () -> Unit,
) {
    val appActions = LocalAppActions.current
    val settings by appActions.library.settings.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    val showQuality = song != null && !song.isLocal && !song.isCloud

    AppSheet(
        visible = visible,
        onDismiss = onDismiss,
        title = "Riproduzione",
        progressiveBlur = true,
        bodyScroll = true,
    ) {
        Spacer(Modifier.height(4.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlaybackSettingsCard {
                SliderPreference(
                    title = "Volume dell'app",
                    value = settings.volume,
                    onValueChange = { v ->
                        appActions.library.setVolume(v)
                        appActions.playback.setVolume(v)
                    },
                    valueText = "${(settings.volume * 100).toInt()}%",
                    valueRange = 0f..1f,
                    steps = 99,
                )
            }

            val speedOptions = MusicSettings.PLAYBACK_SPEEDS
            PlaybackSettingsCard {
                SliderPreference(
                    title = "Velocità di riproduzione",
                    value = speedOptions.indexOf(settings.playbackSpeed)
                        .coerceAtLeast(0)
                        .toFloat(),
                    onValueChange = { index ->
                        val target = speedOptions[index.toInt().coerceIn(speedOptions.indices)]
                        if (target != settings.playbackSpeed) {
                            appActions.library.setPlaybackSpeed(target)
                            appActions.playback.setPlaybackSpeed(target)
                        }
                    },
                    valueText = MusicSettings.PLAYBACK_SPEED_LABELS[
                        speedOptions.indexOf(settings.playbackSpeed).coerceAtLeast(0)
                    ],
                    valueRange = 0f..speedOptions.lastIndex.toFloat(),
                    steps = (speedOptions.size - 2).coerceAtLeast(0),
                    keyPoints = speedOptions.indices.map { it.toFloat() },
                    showKeyPoints = true,
                )
                if (showQuality) {
                    OverlayDropdownMenu(
                        title = "Qualità audio",
                        summary = "La qualità reale dipende dalla sorgente",
                        entry = qualityDropdownEntry(settings, isDownload = false),
                    )
                }
            }

            PlaybackSettingsCard {
                SwitchPreference(
                    title = "Uscita ad alta precisione",
                    checked = settings.highPrecisionOutput,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        appActions.library.setHighPrecisionOutput(it)
                    },
                )
                SwitchPreference(
                    title = "Modalità karaoke",
                    checked = settings.karaokeEnabled,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        appActions.library.setKaraokeEnabled(it)
                    },
                )
                SliderPreference(
                    title = "Intensità rimozione voce",
                    value = settings.karaokeStrength,
                    onValueChange = { appActions.library.setKaraokeStrength(it) },
                    valueText = "${(settings.karaokeStrength * 100).roundToInt()}%",
                    valueRange = 0f..1f,
                    steps = 0,
                    enabled = settings.karaokeEnabled,
                )
            }
        }
    }
}

@Composable
private fun PlaybackSettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = SheetCardAlpha)),
    ) {
        content()
    }
}
