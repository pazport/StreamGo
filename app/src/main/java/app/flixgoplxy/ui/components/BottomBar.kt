package app.flixgoplxy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flixgoplxy.ui.theme.Flix

data class BarItem(val label: String, val icon: ImageVector, val selected: Boolean, val onClick: () -> Unit)

/** Height of [CompactBottomBar], about 45% less than Material's 80dp bar. */
val CompactBarHeight = 44.dp

/**
 * Slim bottom navigation: small icon over a small label, with a compact highlight pill
 * behind the selected icon. Focusable for TV remotes.
 */
@Composable
fun CompactBottomBar(items: List<BarItem>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Flix.Surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .height(CompactBarHeight),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val color = if (item.selected) Flix.Cyan else Flix.TextSecondary
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = item.selected,
                        interactionSource = interaction,
                        indication = androidx.compose.material3.ripple(bounded = false, radius = 36.dp),
                        role = Role.Tab,
                        onClick = item.onClick,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (item.selected) Flix.SurfaceHigh else Flix.Surface)
                        .then(if (focused) Modifier.border(1.5.dp, Flix.Accent, RoundedCornerShape(50)) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                ) {
                    Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                }
                Text(
                    item.label,
                    color = color,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}
