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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.megurine.music.music.ShizukuPermissionHelper
import moe.megurine.music.music.isXiaomi
import moe.megurine.music.music.superisland.SuperIslandLyricBridge
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun LabSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val appActions = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val settings by appActions.library.settings.collectAsStateWithLifecycle()

    val dropdownBackdrop = backdrop

    SettingsPage(
        title = "Laboratorio",
        onBack = onBack,
        backdrop = backdrop,
    ) {
        SettingsSection {
            SwitchPreference(
                title = "Modern Standby",
                summary = "Con il telefono in carica, l'app passa al player in orizzontale e tiene acceso lo schermo",
                checked = settings.modernStandby,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    appActions.library.setModernStandby(it)
                },
            )
        }

        SettingsSection {
            SwitchPreference(
                title = "Testi sulla Super Island Xiaomi",
                summary = "Con Shizuku blocca temporaneamente il framework Xiaomi per mostrare i testi in primo piano sui dispositivi Xiaomi; da HyperOS 3 anche nella barra di stato",
                checked = settings.xiaomiSuperIslandEnabled && isXiaomi,
                enabled = isXiaomi,
                onCheckedChange = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (!enabled) {
                        appActions.library.setXiaomiSuperIslandEnabled(false)
                        return@SwitchPreference
                    }
                    scope.launch {
                        val granted = ShizukuPermissionHelper.ensurePermission()
                        appActions.library.setXiaomiSuperIslandEnabled(granted)
                    }
                },
            )
            AnimatedVisibility(
                visible = settings.xiaomiSuperIslandEnabled && isXiaomi,
                modifier = Modifier.fillMaxWidth(),
                enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
            ) {
                Column {
                    OverlayDropdownMenu(
                        title = "Visualizzazione del testo",
                        backdrop = dropdownBackdrop,
                        entry = remember(settings.xiaomiSuperIslandMode) {
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "Solo originale",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_SPLIT,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_SPLIT)
                                        },
                                    ),
                                    DropdownItem(
                                        text = "Originale e traduzione affiancati",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_BILINGUAL,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_BILINGUAL)
                                        },
                                    ),
                                    DropdownItem(
                                        text = "Originale e traduzione a scorrimento",
                                        selected = settings.xiaomiSuperIslandMode == SuperIslandLyricBridge.MODE_SCROLL,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions.library.setXiaomiSuperIslandMode(SuperIslandLyricBridge.MODE_SCROLL)
                                        },
                                    ),
                                ),
                            )
                        },
                    )
                    SwitchPreference(
                        title = "Copertina nella Super Island",
                        checked = settings.xiaomiSuperIslandCover,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setXiaomiSuperIslandCover(it)
                        },
                    )
                    SwitchPreference(
                        title = "Colore del testo",
                        summary = "Adatta il colore del testo alla copertina",
                        checked = settings.xiaomiSuperIslandThemeColor,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setXiaomiSuperIslandThemeColor(it)
                        },
                    )
                }
            }
        }
    }
}
