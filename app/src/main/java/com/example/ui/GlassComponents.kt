package com.example.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalStatusColors

@Composable
fun GlassSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    accentBorder: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val borderBrush = if (accentBorder != null) {
        Brush.linearGradient(
            colors = listOf(
                accentBorder.copy(alpha = 0.65f),
                statusColors.glassBorder.copy(alpha = 0.35f),
            ),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (statusColors.isAmoledDark) 0.16f else 0.70f),
                statusColors.glassBorder,
            ),
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = statusColors.glassSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, borderBrush),
        content = content,
    )
}

@Composable
fun AmbientThemeGlowBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val background = MaterialTheme.colorScheme.background
    val isDark = LocalStatusColors.current.isAmoledDark

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    primary.copy(alpha = if (isDark) 0.09f else 0.06f),
                    background,
                    secondary.copy(alpha = if (isDark) 0.05f else 0.04f),
                ),
            ),
        ),
    ) {
        content()
    }
}

@Composable
fun RootRequiredBadge(
    isRooted: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isRooted) return
    val statusColors = LocalStatusColors.current
    Surface(
        color = statusColors.warning.copy(alpha = 0.18f),
        shape = CircleShape,
        border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.85f)),
        modifier = modifier.testTag("root_required_badge"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Root Required",
                tint = statusColors.warning,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "ROOT REQUIRED",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = statusColors.warning,
            )
        }
    }
}

@Composable
fun highContrastTextFieldColors(
    focusedBorder: Color = MaterialTheme.colorScheme.primary,
): TextFieldColors {
    val statusColors = LocalStatusColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedContainerColor = statusColors.codeBackground,
        unfocusedContainerColor = statusColors.codeBackground,
        disabledContainerColor = statusColors.codeBackground,
        focusedBorderColor = focusedBorder,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        cursorColor = focusedBorder,
    )
}
