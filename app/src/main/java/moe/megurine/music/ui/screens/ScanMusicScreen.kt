package moe.megurine.music.ui.screens
import moe.megurine.music.ui.actions.LocalAppActions
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import moe.megurine.music.ui.components.AppTooltipIconButton
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ScanMusicScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
    onOpenHiddenSongs: () -> Unit = {},
    onOpenHiddenFolders: () -> Unit = {},
) {
    val appActions = LocalAppActions.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settings by appActions.library.settings.collectAsStateWithLifecycle()
    val scanning by appActions.local.scanning.collectAsStateWithLifecycle()
    val scannedCount by appActions.local.scannedCount.collectAsStateWithLifecycle()
    val songs by appActions.local.songs.collectAsStateWithLifecycle()
    val lastScanAt by appActions.local.lastScanAt.collectAsStateWithLifecycle()

    var scanRequest by remember { mutableIntStateOf(0) }
    var pendingRemoval by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            scanRequest++
        } else {
            Toast.makeText(context, "Senza il permesso di leggere l'audio non posso cercare la musica locale", Toast.LENGTH_SHORT).show()
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }.let {}
        val raw = uri.toString()
        if (raw !in settings.scanFolders) {
            appActions.library.setScanFolders(settings.scanFolders + raw)
        }
    }

    LaunchedEffect(scanRequest) {
        if (scanRequest <= 0) return@LaunchedEffect

        val customFolders = (settings.scanFolders + settings.downloadTreeUri)
            .filter { it.isNotBlank() }
            .distinct()
        val total = appActions.local.scan(
            context = context,
            skipShortAudio = settings.skipShortAudio,
            customFolders = customFolders,
            shortAudioMinSeconds = settings.shortAudioMinSeconds,
        )
        Toast.makeText(context, "Scansione completata, brani locali: ${total}", Toast.LENGTH_SHORT).show()
    }

    fun startScan() {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) scanRequest++ else permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
    }

    SettingsPage(
        title = "Libreria locale",
        onBack = onBack,
        backdrop = backdrop,
        endAction = {
            AppTooltipIconButton(
                lines = listOf("I formati ad altissimo bitrate (RAW, Opus, ecc.) non sono supportati: i brani trovati potrebbero essere meno di quelli reali"),
            )
        },
    ) {
                SettingsSection {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                    ) {
                        Text(
                            text = when {
                                scanning -> "Trovati: ${scannedCount}"
                            songs.isNotEmpty() -> "Brani locali: ${songs.size}"
                            else -> "Musica locale non ancora scansionata"
                        },
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                    )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = scanSummary(songs.size, lastScanAt),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { startScan() },
                            enabled = !scanning,
                            minHeight = 44.dp,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = if (scanning) "Scansione…" else "Avvia scansione",
                                fontSize = 16.sp,
                            )
                        }
                    }
                }

                SettingsSection(title = "Cartelle personalizzate") {
                    ArrowPreference(
                        title = "Aggiungi cartella",
                        onClick = { folderLauncher.launch(null) },
                    )
                    settings.scanFolders.forEach { raw ->
                        ScanFolderRow(
                            path = customFolderDisplayPath(raw),
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                pendingRemoval = raw
                            },
                        )
                    }
                }

                SettingsSection(title = "Opzioni di scansione") {
                    SwitchPreference(
                        title = "Ignora audio brevi",
                        checked = settings.skipShortAudio,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            appActions.library.setSkipShortAudio(enabled)
                        },
                    )

                    AnimatedVisibility(
                        visible = settings.skipShortAudio,
                        modifier = Modifier.fillMaxWidth(),
                        enter = fadeIn(tween(200)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
                    ) {
                        val options = appActions.library.SHORT_AUDIO_OPTIONS
                        val selectedIndex = options.indexOf(settings.shortAudioMinSeconds)
                            .coerceAtLeast(0).toFloat()
                        SliderPreference(
                            value = selectedIndex,
                            onValueChange = { value ->
                                val index = value.toInt().coerceIn(options.indices)
                                appActions.library.setShortAudioMinSeconds(options[index])
                            },
                            title = "Durata minima",
                            valueText = "${settings.shortAudioMinSeconds} s",
                            valueRange = 0f..(options.lastIndex.toFloat()),
                            steps = options.size - 2,
                            showKeyPoints = true,
                            keyPoints = options.indices.map { it.toFloat() },
                        )
                    }
                }

                SettingsSection(title = "Nascondi") {
                    ArrowPreference(
                        title = "Brani nascosti",
                        onClick = onOpenHiddenSongs,
                    )
                    ArrowPreference(
                        title = "Cartelle nascoste",
                        onClick = onOpenHiddenFolders,
                    )
                }
    }

    ConfirmDialog(
        show = pendingRemoval != null,
        title = "Rimuovi cartella",
        summary = "Rimuovere la cartella? I brani spariranno dopo l'aggiornamento",
        confirmText = "Rimuovi",
        onConfirm = {
            val raw = pendingRemoval
            pendingRemoval = null
            if (raw != null) {
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        Uri.parse(raw),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }.let {}
                appActions.library.setScanFolders(settings.scanFolders - raw)
            }
        },
        onDismiss = { pendingRemoval = null },
        backdrop = rememberPopupBackdrop(),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScanFolderRow(
    path: String,
    onLongClick: () -> Unit,
) {
    val name = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
    BasicComponent(
        modifier = Modifier.combinedClickable(
            onClick = {},
            onLongClick = onLongClick,
        ),
        startAction = {
            Box(modifier = Modifier.padding(end = 8.dp)) {
                Image(
                    imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
                )
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = path,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun scanSummary(count: Int, lastScanAt: Long): String {
    if (lastScanAt <= 0L) return "Al primo utilizzo, avvia la scansione per aggiornare la libreria"
    val minutes = (System.currentTimeMillis() - lastScanAt) / 60_000L
    val whenText = when {
        minutes < 1 -> "Adesso"
        minutes < 60 -> "${minutes} min fa"
        minutes < 60 * 24 -> "${minutes / 60} h fa"
        else -> "${minutes / (60 * 24)} g fa"
    }
    return if (count > 0) "Ultima scansione: $whenText" else "Ultima scansione: $whenText, nessun brano trovato"
}

internal fun customFolderDisplayPath(uriString: String): String {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return uriString
    val documentId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        ?: return uriString
    val separator = documentId.indexOf(':')
    if (separator <= 0) return uriString
    val volume = documentId.substring(0, separator)
    val path = Uri.decode(documentId.substring(separator + 1)).trim('/')
    return when {
        volume.equals("primary", ignoreCase = true) && path.isEmpty() ->
            "/storage/emulated/0/"
        volume.equals("primary", ignoreCase = true) ->
            "/storage/emulated/0/$path"
        else -> "/storage/$volume/${path}".trimEnd('/')
    }
}
