package moe.megurine.music.ui.screens
import moe.megurine.music.ui.actions.LocalAppActions
import android.app.Activity
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import moe.megurine.music.music.store.LocalIsWideScreen
import moe.megurine.music.music.lyrics.LyricoPlugins
import moe.megurine.music.music.MusicSettings
import moe.megurine.music.ui.basic.OverlayDropdownMenu
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.utils.ThemeModeDark
import moe.megurine.music.ui.utils.ThemeModeKey
import moe.megurine.music.ui.utils.ThemeModeLight
import moe.megurine.music.ui.utils.ThemeModeSystem
import moe.megurine.music.ui.utils.applyThemeAwareSystemBars
import moe.megurine.music.ui.utils.resolveDarkTheme
import moe.megurine.music.ui.utils.savedThemeMode
import moe.megurine.music.ui.utils.themePreferences
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.megurine.music.ui.theme.AppColors

@Composable
fun PlayerSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val appActions = LocalAppActions.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settings by appActions.library.settings.collectAsStateWithLifecycle()

    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val dropdownBackdrop = if (advancedMaterial) backdrop else null
    val cardShape = RoundedCornerShape(20.dp)

    val themePrefs = remember { context.themePreferences() }
    var themeMode by remember {
        mutableStateOf(themePrefs.savedThemeMode())
    }
    fun normalizeThemeColor(value: String?): String =
        if (value in setOf("default", "miku", "luka", "kagamine", "red")) value!! else "default"
    var themeColor by remember {
        mutableStateOf(normalizeThemeColor(themePrefs.getString("theme_color", "default")))
    }
    DisposableEffect(themePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                ThemeModeKey -> themeMode = themePrefs.savedThemeMode()
                "theme_color" -> themeColor = normalizeThemeColor(themePrefs.getString("theme_color", "default"))
            }
        }
        themePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { themePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun pickTheme(mode: String) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        themeMode = mode
        themePrefs.edit().putString(ThemeModeKey, mode).apply()
        (context as? Activity)?.applyThemeAwareSystemBars()
    }
    fun pickThemeColor(color: String) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        themeColor = color
        themePrefs.edit().putString("theme_color", color).apply()
    }

    val systemDark = isSystemInDarkTheme()
    val effectiveDark = resolveDarkTheme(themeMode, systemDark)

    SettingsPage(
        title = "Tema e personalizzazione",
        onBack = onBack,
        backdrop = backdrop,
    ) {
                ThemeModeSelector(
                    darkSelected = effectiveDark,
                    onPick = { pickTheme(if (it) ThemeModeDark else ThemeModeLight) },
                )
                Card(
                    cornerRadius = 20.dp,
                    modifier = Modifier.fillMaxWidth().cardGlass(cardShape),
                    insideMargin = PaddingValues(0.dp),
                    colors = cardGlassColors(),
                ) {
                    SwitchPreference(
                        title = "Segui il sistema",
                        checked = themeMode == ThemeModeSystem,
                        onCheckedChange = { checked ->
                            pickTheme(if (checked) ThemeModeSystem else if (systemDark) ThemeModeDark else ThemeModeLight)
                        },
                    )
                }

                SettingsSection(title = "Colori e materiali") {
                    OverlayDropdownMenu(
                        title = "Colore del tema",

                        enabled = !settings.dynamicColor,
                        entry = remember(themeColor) {
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                    text = "Blu HyperOS",
                                    selected = themeColor == "default",
                                    onClick = { pickThemeColor("default") },
                                ),
                                DropdownItem(
                                    text = "Verde Miku",
                                    selected = themeColor == "miku",
                                    onClick = { pickThemeColor("miku") },
                                ),
                                DropdownItem(
                                    text = "Rosa Luka",
                                    selected = themeColor == "luka",
                                    onClick = { pickThemeColor("luka") },
                                ),
                                DropdownItem(
                                    text = "Arancione Kagamine",
                                    selected = themeColor == "kagamine",
                                    onClick = { pickThemeColor("kagamine") },
                                ),
                                DropdownItem(
                                    text = "Rosso Teto",
                                    selected = themeColor == "red",
                                    onClick = { pickThemeColor("red") },
                                ),
                                ),
                            )
                        },
                        backdrop = dropdownBackdrop,
                    )
                    SwitchPreference(
                        title = "Colori dinamici",
                        summary = "Adatta i colori dell'app alla fonte",
                        checked = settings.dynamicColor,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setDynamicColor(it)
                        },
                    )
                    AnimatedVisibility(
                        visible = settings.dynamicColor,
                        modifier = Modifier.fillMaxWidth(),
                        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
                    ) {
                        OverlayDropdownMenu(
                            title = "Fonte del colore",
                            entry = remember(settings.dynamicColorSource) {
                                DropdownEntry(
                                    items = MusicSettings.DYNAMIC_COLOR_SOURCES.mapIndexed { index, source ->
                                        DropdownItem(
                                            text = MusicSettings.DYNAMIC_COLOR_SOURCE_LABELS[index],
                                            selected = settings.dynamicColorSource == source,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                                appActions.library.setDynamicColorSource(source)
                                            },
                                        )
                                    },
                                )
                            },
                            backdrop = dropdownBackdrop,
                        )
                    }
                    SwitchPreference(
                        title = "Materiali avanzati",
                        summary = "Attiva anche la sfocatura del testo",
                        checked = settings.advancedMaterial,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setAdvancedMaterial(it)
                        },
                    )
                }

                SettingsSection(title = "Schermata principale") {
                    SwitchPreference(
                        title = "Nascondi la durata negli elenchi",
                        checked = settings.hideSongDuration,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setHideSongDuration(it)
                        },
                    )
                    SwitchPreference(
                        title = "Avanzamento nella barra del player",
                        checked = settings.playBarProgress,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setPlayBarProgress(it)
                        },
                    )
                    SwitchPreference(
                        title = "Gesto indietro predittivo",
                        checked = settings.predictiveBack,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setPredictiveBack(it)
                        },
                    )
                }

                SettingsSection(title = "Schermata di riproduzione") {
                    PlayInterfaceThemeRows(
                        settings = settings,
                        dropdownBackdrop = dropdownBackdrop,
                    )
                }

    }
}

@Composable
private fun ThemeModeSelector(
    darkSelected: Boolean,
    onPick: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ThemeModePreview(
                dark = false,
                isSelected = !darkSelected,
                onClick = { onPick(false) },
                modifier = Modifier.weight(1f),
            )
            ThemeModePreview(
                dark = true,
                isSelected = darkSelected,
                onClick = { onPick(true) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ThemeModePreview(
    dark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = isSelected
        },
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = AppColors.Transparent),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleBorder(
                    width = 3.dp,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else AppColors.Transparent,
                    cornerRadius = 26.dp,
                )
                .padding(6.dp),
        ) {
            ThemeModeIllustration(dark = dark)
        }
        Text(
            text = if (dark) "Tema scuro" else "Tema chiaro",
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = if (isSelected) MiuixTheme.colorScheme.primary
            else MiuixTheme.colorScheme.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThemeModeIllustration(
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = MiuixTheme.colorScheme.primary

    val wide = LocalIsWideScreen.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (wide) 2f else 1f)
            .squircleClip(20.dp),
    ) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(primary, lerp(primary, AppColors.White, 0.45f)),
            ),
        )
        val illustrationWidth = size.width * if (wide) 0.7f else 1f
        val start = (size.width - illustrationWidth) / 2f
        val unitX = illustrationWidth / 680f
        val unitY = size.height / 680f
        val cornerUnit = minOf(unitX, unitY)
        val panelColor = if (dark) AppColors.Black.copy(alpha = 0.2f) else AppColors.White.copy(alpha = 0.2f)
        val lineColor = if (dark) AppColors.White.copy(alpha = 0.35f)
        else lerp(primary, AppColors.Black, 0.48f).copy(alpha = 0.6f)
        for (top in listOf(148f, 356f)) {
            drawRoundRect(
                color = panelColor,
                topLeft = Offset(start + 48f * unitX, top * unitY),
                size = Size(584f * unitX, 176f * unitY),
                cornerRadius = CornerRadius(44f * cornerUnit),
            )
            for ((offset, width) in listOf(52f to 460f, 100f to 312f)) {
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(start + 112f * unitX, (top + offset) * unitY),
                    size = Size(width * unitX, 24f * unitY),
                    cornerRadius = CornerRadius(12f * cornerUnit),
                )
            }
        }
    }
}

@Composable
fun LyricsSettingsScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val appActions3 = LocalAppActions.current
    val settings by appActions3.library.settings.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val advancedMaterial = LocalAdvancedMaterialEnabled.current
    val dropdownBackdrop = if (advancedMaterial) backdrop else null
    val scope = rememberCoroutineScope()
    val lyricPlugins by LyricoPlugins.state.collectAsStateWithLifecycle()
    var showRemoveLyricPlugins by remember { mutableStateOf(false) }
    val pluginSummary = when {
        lyricPlugins.busy -> "Recupero plugin..."
        lyricPlugins.failed -> "Download del plugin non riuscito, riprova più tardi"
        lyricPlugins.installed -> {
            val version = lyricPlugins.versionName.trim().trimStart('v', 'V')
            val date = lyricDateText(lyricPlugins.updatedAt)
            when {
                version.isBlank() -> "Aggiornato il $date"
                date.isBlank() -> "Versione v$version"
                else -> "Versione v$version | aggiornato il $date"
            }
        }
        else -> "Tocca per scaricare il plugin"
    }
    SettingsPage(
        title = "Impostazioni testo",
        onBack = onBack,
        backdrop = backdrop,
        topPadding = 0.dp,
    ) {
                SettingsSection(title = "Interfaccia") {
                    OverlayDropdownMenu(
                        title = "Posizione del titolo",
                        entry = remember(settings.titleCentered) {
                            DropdownEntry(
                                items = listOf(
                                    DropdownItem(
                                        text = "Centrato",
                                        selected = settings.titleCentered,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions3.library.setTitleCentered(true)
                                        },
                                    ),
                                    DropdownItem(
                                        text = "A sinistra",
                                        selected = !settings.titleCentered,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                            appActions3.library.setTitleCentered(false)
                                        },
                                    ),
                                ),
                            )
                        },
                        backdrop = dropdownBackdrop,
                    )
                    LyricsPositionRows(backdrop = dropdownBackdrop)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    LyricsFontRows(dropEmptyTitle = "Rimuovi righe vuote")
                    SwitchPreference(
                        title = "Testo nella barra del player",
                        checked = settings.playBarLyrics,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions3.library.setPlayBarLyrics(it)
                        },
                    )
                    AnimatedVisibility(
                        visible = settings.playBarLyrics,
                        modifier = Modifier.fillMaxWidth(),
                        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
                    ) {
                        SwitchPreference(
                            title = "Traduzione nella barra del player",
                            checked = settings.playBarLyricsTranslation,
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions3.library.setPlayBarLyricsTranslation(it)
                            },
                        )
                    }
                }
                SettingsSection(title = "Traduzione del testo") {
                    LyricsTranslationRows(
                        translationTitle = "Attiva traduzione",
                        includeRomanMode = true,
                        backdrop = dropdownBackdrop,
                    )
                }
                SettingsSection(title = "Ottimizzazione testi") {
                    ArrowPreference(
                        title = "Scarica il plugin testi di Lyrico",
                        summary = pluginSummary,
                        enabled = !lyricPlugins.busy,
                        onClick = {
                            if (lyricPlugins.busy) return@ArrowPreference
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            scope.launch { LyricoPlugins.downloadAll() }
                        },
                    )
                    ArrowPreference(
                        title = "Rimuovi plugin testi",
                        titleColor = lyricErrorTitleColors(),
                        enabled = lyricPlugins.installed,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            showRemoveLyricPlugins = true
                        },
                    )
                }
    }

    ConfirmDialog(
        show = showRemoveLyricPlugins,
        title = "Rimuovi plugin testi",
        summary = "Rimuovere il plugin Lyrico? L'ottimizzazione dei testi non sarà più disponibile",
        confirmText = "Rimuovi",
        onConfirm = {
            showRemoveLyricPlugins = false
            LyricoPlugins.clear()
        },
        onDismiss = { showRemoveLyricPlugins = false },
        backdrop = backdrop,
    )
}

private fun lyricDateText(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(millis))
}

@Composable
private fun lyricErrorTitleColors() = BasicComponentColors(
    color = MiuixTheme.colorScheme.error,
    disabledColor = MiuixTheme.colorScheme.error.copy(alpha = 0.5f),
)

@Composable
private fun PlayInterfaceThemeRows(
    settings: MusicSettings,
    dropdownBackdrop: LayerBackdrop?,
) {
    val appActions4 = LocalAppActions.current
    val haptic = LocalHapticFeedback.current
    OverlayDropdownMenu(
        title = "Stile dello sfondo",
        entry = remember(settings.playerBackground) {
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = "Copertina sfocata",
                        selected = settings.playerBackground == "blur",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions4.library.setPlayerBackground("blur")
                        },
                    ),
                    DropdownItem(
                        text = "Luce dinamica",
                        selected = settings.playerBackground == "flow",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions4.library.setPlayerBackground("flow")
                        },
                    ),
                ),
            )
        },
        backdrop = dropdownBackdrop,
    )
    AnimatedVisibility(
        visible = settings.playerBackground == "flow",
        modifier = Modifier.fillMaxWidth(),
        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
    ) {
        OverlayDropdownMenu(
            title = "Stile della luce",
            entry = remember(settings.flowStyle) {
                DropdownEntry(
                    items = listOf(
                        DropdownItem(
                            text = "Come l'app",
                            selected = settings.flowStyle == "system",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions4.library.setFlowStyle("system")
                            },
                        ),
                        DropdownItem(
                            text = "Scura",
                            selected = settings.flowStyle == "dark",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions4.library.setFlowStyle("dark")
                            },
                        ),
                        DropdownItem(
                            text = "Chiara",
                            selected = settings.flowStyle == "light",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                appActions4.library.setFlowStyle("light")
                            },
                        ),
                    ),
                )
            },
            backdrop = dropdownBackdrop,
        )
    }
    OverlayDropdownMenu(
        title = "Forma della copertina",
        entry = remember(settings.coverCircular, settings.immersiveCover) {
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = "Rettangolare",
                        selected = !settings.coverCircular && !settings.immersiveCover,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions4.library.setCoverCircular(false)
                            appActions4.library.setImmersiveCover(false)
                        },
                    ),
                    DropdownItem(
                        text = "Rotonda",
                        selected = settings.coverCircular && !settings.immersiveCover,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions4.library.setCoverCircular(true)
                            appActions4.library.setImmersiveCover(false)
                        },
                    ),
                    DropdownItem(
                        text = "Immersiva",
                        selected = settings.immersiveCover,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions4.library.setCoverCircular(false)
                            appActions4.library.setImmersiveCover(true)
                        },
                    ),
                ),
            )
        },
        backdrop = dropdownBackdrop,
    )
    AnimatedVisibility(
        visible = settings.coverCircular && !settings.immersiveCover,
        modifier = Modifier.fillMaxWidth(),
        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
    ) {
        SwitchPreference(
            title = "Rotazione copertina",
            checked = settings.coverRotate,
            enabled = !settings.immersiveCover,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                appActions4.library.setCoverRotate(it)
            },
        )
    }
}
