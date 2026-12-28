package moe.megurine.music.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

data class SelectionAction(
    val label: String,
    val icon: ImageVector,
    val tint: Color = Color.Unspecified,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

data class SelectionBarState(
    val count: Int,
    val actions: List<SelectionAction>,
    val singleAction: SelectionAction? = null,
    val selectAllAction: SelectionAction? = null,
    val onExit: () -> Unit,
)
