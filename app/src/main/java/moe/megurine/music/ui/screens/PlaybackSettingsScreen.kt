package moe.megurine.music.ui.screens
import moe.megurine.music.ui.actions.LocalAppActions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun PlaybackSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onOpenEqualizer: () -> Unit = {},
) {
    val appActions = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val musicSettings by appActions.library.settings.collectAsStateWithLifecycle()
    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val dropdownBackdrop = if (advancedMaterial) backdrop else null

    SettingsPage(
        title = "Riproduzione e audio",
        onBack = onBack,
        backdrop = backdrop,
    ) {
        SettingsSection {
            SliderPreference(
                title = "Volume dell'app",
                value = musicSettings.volume,
                onValueChange = { v ->
                    appActions.library.setVolume(v)
                    appActions.playback.setVolume(v)
                },
                valueText = "${(musicSettings.volume * 100).toInt()}%",
                valueRange = 0f..1f,
                steps = 99,
            )
        }

        SettingsSection(title = "Uscita audio") {
            ArrowPreference(
                title = "Equalizzatore",
                onClick = onOpenEqualizer,
            )
            SwitchPreference(
                title = "Uscita ad alta precisione",
                checked = musicSettings.highPrecisionOutput,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setHighPrecisionOutput(it)
                },
            )
            SwitchPreference(
                title = "Modalità karaoke",
                checked = musicSettings.karaokeEnabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setKaraokeEnabled(it)
                },
            )
            AnimatedVisibility(
                visible = musicSettings.karaokeEnabled,
                modifier = Modifier.fillMaxWidth(),
                enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
            ) {
                SliderPreference(
                    title = "Intensità rimozione voce",
                    value = musicSettings.karaokeStrength,
                    onValueChange = { appActions.library.setKaraokeStrength(it) },
                    valueText = "${(musicSettings.karaokeStrength * 100).roundToInt()}%",
                    valueRange = 0f..1f,
                    steps = 0,
                )
            }
        }

        SettingsSection(title = "Controlli multimediali") {
            SwitchPreference(
                title = "Testo in tempo reale",
                summary = "Invia il testo ai controlli di sistema, ai dispositivi indossabili e all'auto via Bluetooth",
                checked = musicSettings.liveLyric,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setLiveLyric(it)
                    appActions.playback.refreshLiveLyric()
                },
            )
            SwitchPreference(
                title = "Nascondi icone dei controlli",
                checked = musicSettings.hideControllerIcons,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setHideControllerIcons(it)
                },
            )
            OverlayDropdownMenu(
                title = "Icona a destra",
                enabled = !musicSettings.hideControllerIcons,
                entry = remember(musicSettings.controllerRightIcon) {
                    DropdownEntry(
                        items = listOf(
                            DropdownItem(
                                text = "Preferiti",
                                selected = musicSettings.controllerRightIcon == MusicSettings.CONTROLLER_ICON_FAVORITE,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    appActions.library.setControllerRightIcon(MusicSettings.CONTROLLER_ICON_FAVORITE)
                                },
                            ),
                            DropdownItem(
                                text = "Chiudi app",
                                selected = musicSettings.controllerRightIcon == MusicSettings.CONTROLLER_ICON_CLOSE,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    appActions.library.setControllerRightIcon(MusicSettings.CONTROLLER_ICON_CLOSE)
                                },
                            ),
                        ),
                    )
                },
                backdrop = dropdownBackdrop,
            )
        }

        SettingsSection(title = "Comportamento") {
            val speedOptions = MusicSettings.PLAYBACK_SPEEDS
            SliderPreference(
                title = "Velocità di riproduzione",
                value = speedOptions.indexOf(musicSettings.playbackSpeed)
                    .coerceAtLeast(0)
                    .toFloat(),
                onValueChange = { index ->
                    val target = speedOptions[index.toInt().coerceIn(speedOptions.indices)]
                    if (target != musicSettings.playbackSpeed) {
                        appActions.library.setPlaybackSpeed(target)
                        appActions.playback.setPlaybackSpeed(target)
                    }
                },
                valueText = MusicSettings.PLAYBACK_SPEED_LABELS[
                    speedOptions.indexOf(musicSettings.playbackSpeed).coerceAtLeast(0)
                ],
                valueRange = 0f..speedOptions.lastIndex.toFloat(),
                steps = (speedOptions.size - 2).coerceAtLeast(0),
                keyPoints = speedOptions.indices.map { it.toFloat() },
                showKeyPoints = true,
            )
            OverlayDropdownMenu(
                title = "Qualità audio",
                summary = "La qualità reale dipende dalla sorgente",
                entry = qualityDropdownEntry(musicSettings, isDownload = false),
                backdrop = dropdownBackdrop,
            )
            SwitchPreference(
                title = "Cambio brano nativo",
                summary = "Dopo 3 secondi, «precedente» riavvia il brano invece di tornare a quello prima",
                checked = musicSettings.nativePreviousSwitch,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setNativePreviousSwitch(it)
                },
            )
            SwitchPreference(
                title = "Riprendi all'avvio dell'app",
                checked = musicSettings.autoResume,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setAutoResume(it)
                },
            )
            SwitchPreference(
                title = "Dissolvenza in play e pausa",
                checked = musicSettings.audioFade,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setAudioFade(it)
                },
            )
            SwitchPreference(
                title = "Riproduci insieme ad altre app",
                checked = musicSettings.allowPlayWithOthers,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setAllowPlayWithOthers(it)
                    appActions.playback.applyAudioFocus()
                },
            )
        }
    }
}
