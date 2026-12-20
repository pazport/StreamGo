package app.flixgoplxy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.flixgoplxy.ui.theme.Flix

/**
 * The main call-to-action (Play, Resume, Sign in, Install): the theme's accent gradient,
 * with gloss and a coloured glow on the themes that have them.
 */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val p = Flix.palette
    val shape = RoundedCornerShape(p.buttonRadius)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = shape,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = p.onPrimary,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Flix.TextSecondary,
        ),
        modifier = modifier
            .then(if (p.glow && enabled) Modifier.shadow(if (focused) 16.dp else 10.dp, shape, ambientColor = p.secondary, spotColor = p.secondary) else Modifier)
            .clip(shape)
            .then(if (enabled) Modifier.background(Flix.Accent) else Modifier.background(Flix.SurfaceHigh))
            .drawWithContent {
                if (p.glossy && enabled) drawRect(Flix.gloss())
                drawContent()
            }
            .then(if (focused) Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), shape) else Modifier),
        content = content,
    )
}

/** Hairline edge and shine for artwork tiles, per theme. */
fun Modifier.cardFinish(focused: Boolean): Modifier {
    val p = Flix.palette
    val shape = RoundedCornerShape(p.cardRadius)
    return this
        .then(if (focused && p.glow && !Flix.lowEnd) Modifier.shadow(14.dp, shape, ambientColor = p.primary, spotColor = p.primary) else Modifier)
        .clip(shape)
        .drawWithContent {
            drawContent()
            if (p.glossy) drawRect(Flix.cardGloss())
        }
        .then(
            when {
                focused -> Modifier.border(2.5.dp, Flix.Accent, shape)
                p.edge.alpha > 0f -> Modifier.border(1.dp, p.edge, shape)
                else -> Modifier
            }
        )
}
