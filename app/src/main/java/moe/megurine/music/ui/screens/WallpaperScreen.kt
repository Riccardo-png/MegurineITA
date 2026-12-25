package moe.megurine.music.ui.screens
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.megurine.music.music.store.WallpaperManager
import moe.megurine.music.ui.components.ConfirmDialog
import moe.megurine.music.ui.effects.miuix.LocalAdvancedMaterialEnabled
import moe.megurine.music.ui.effects.miuix.cardGlass
import moe.megurine.music.ui.effects.miuix.cardGlassColors
import moe.megurine.music.ui.effects.miuix.rememberPopupBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun WallpaperScreen(
    onBack: () -> Unit,
    backdrop: LayerBackdrop,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by WallpaperManager.state.collectAsStateWithLifecycle()
    val cardShape = RoundedCornerShape(20.dp)
    val scheme = MiuixTheme.colorScheme
    var showDeleteDialog by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = WallpaperManager.setImage(context, uri)
            Toast.makeText(
                context,
                if (ok) "Sfondo impostato" else "Impossibile leggere l'immagine",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    DetailPage(
        title = "Cambia sfondo",
        subtitle = "Regola anche la modalità di visualizzazione per un effetto migliore",
        onBack = onBack,
        backdrop = backdrop,
        header = {},
    ) {
        item {
            Column(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    cornerRadius = 20.dp,
                    modifier = Modifier.fillMaxWidth().cardGlass(cardShape),
                    insideMargin = PaddingValues(0.dp),
                    colors = cardGlassColors(),
                ) {
                    ArrowPreference(
                        title = if (state.hasImage) "Cambia sfondo" else "Scegli sfondo",
                        onClick = { picker.launch("image/*") },
                    )
                    if (state.hasImage) {
                        SwitchPreference(
                            title = "Disattiva sfondo",
                            checked = !state.enabled,
                            onCheckedChange = { WallpaperManager.setEnabled(!it) },
                        )
                        BasicComponent(
                            title = "Rimuovi sfondo",
                            titleColor = BasicComponentDefaults.titleColor(color = scheme.primary),
                            onClick = { showDeleteDialog = true },
                        )
                    }
                }
            }
        }
        if (state.hasImage) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Card(
                        cornerRadius = 20.dp,
                        modifier = Modifier.fillMaxWidth().cardGlass(cardShape),
                        insideMargin = PaddingValues(0.dp),
                        colors = cardGlassColors(),
                    ) {
                        SliderPreference(
                            value = state.blur,
                            onValueChange = { WallpaperManager.setBlur(it) },
                            title = "Sfocatura sfondo",
                            valueText = "%.1f".format(state.blur) + "dp",
                            valueRange = 0f..WallpaperManager.MAX_BLUR,
                            steps = 0,
                        )
                        SliderPreference(
                            value = state.dim,
                            onValueChange = { WallpaperManager.setDim(it) },
                            title = "Oscuramento sfondo",
                            valueText = "${(state.dim * 100).toInt()}%",
                            valueRange = 0f..WallpaperManager.MAX_DIM,
                            steps = 16,
                        )
                        SliderPreference(
                            value = state.cardOpacity,
                            onValueChange = { WallpaperManager.setCardOpacity(it) },
                            title = "Opacità delle schede",
                            valueText = "${(state.cardOpacity * 100).toInt()}%",
                            valueRange = WallpaperManager.MIN_CARD_OPACITY..1f,
                            steps = 0,
                        )
                        SliderPreference(
                            value = state.cardBlur,
                            onValueChange = { WallpaperManager.setCardBlur(it) },
                            title = "Sfocatura delle schede",
                            valueText = "${state.cardBlur.toInt()}dp",
                            valueRange = 0f..WallpaperManager.MAX_CARD_BLUR,
                            steps = 29,
                            enabled = LocalAdvancedMaterialEnabled.current,
                        )
                    }
                }
            }
        }
    }

    ConfirmDialog(
        show = showDeleteDialog,
        title = "Rimuovi sfondo",
        summary = "Rimuovere lo sfondo?",
        confirmText = "Rimuovi",
        onConfirm = {
            showDeleteDialog = false
            WallpaperManager.clear()
            Toast.makeText(context, "Sfondo eliminato", Toast.LENGTH_SHORT).show()
        },
        onDismiss = { showDeleteDialog = false },
        backdrop = rememberPopupBackdrop(),
    )
}
