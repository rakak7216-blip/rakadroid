package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val label: String, val subtitle: String) {
    AMOLED_DARK("AMOLED Dark", "True pitch-black OLED surfaces"),
    LIGHT("Light Mode", "Crisp high-contrast daylight UI"),
}

enum class AppAccentColor(
    val label: String,
    val darkPreview: Color,
    val lightPreview: Color,
) {
    PIXEL_BLUE("Pixel Blue", PixelBlueDarkPrimary, PixelBlueLightPrimary),
    EMERALD_GREEN("Emerald Green", EmeraldDarkPrimary, EmeraldLightPrimary),
    CYBERPUNK_PURPLE("Cyberpunk Purple", CyberPurpleDarkPrimary, CyberPurpleLightPrimary),
}

data class ThemeSettings(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED_DARK,
    val accentColor: AppAccentColor = AppAccentColor.EMERALD_GREEN,
    val useDynamicColor: Boolean = false,
)

@Immutable
data class StatusColorPalette(
    val rooted: Color,
    val unrooted: Color,
    val warning: Color,
    val info: Color,
    val codeBackground: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val isAmoledDark: Boolean,
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColorPalette(
        rooted = EmeraldStatusDark,
        unrooted = AmberStatusDark,
        warning = CoralStatusDark,
        info = InfoStatusDark,
        codeBackground = AmoledSurface,
        glassSurface = AmoledSurfaceContainer.copy(alpha = 0.88f),
        glassBorder = Color.White.copy(alpha = 0.14f),
        isAmoledDark = true,
    )
}

val RootWikiShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RootWikiTheme(
    themeSettings: ThemeSettings = ThemeSettings(),
    content: @Composable () -> Unit,
) {
    val isDark = themeSettings.themeMode == AppThemeMode.AMOLED_DARK
    val context = LocalContext.current

    val targetScheme = if (themeSettings.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (isDark) {
            // Keep AMOLED pitch-black surfaces and strict Color.White / 0xFFB0BEC5 high-contrast text
            dynamic.copy(
                background = AmoledBlackBackground,
                onBackground = DarkOnBackground,
                surface = AmoledSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = AmoledSurfaceContainer,
                onSurfaceVariant = DarkOnSurfaceVariant,
                surfaceContainerLow = AmoledSurface,
                surfaceContainer = AmoledSurfaceContainer,
                surfaceContainerHigh = AmoledSurfaceContainerHigh,
                onPrimaryContainer = Color.White,
                onSecondaryContainer = Color.White,
                outline = AmoledOutline,
                outlineVariant = AmoledOutline.copy(alpha = 0.85f),
            )
        } else {
            dynamic
        }
    } else {
        buildColorScheme(isDark = isDark, accent = themeSettings.accentColor)
    }

    val animSpec = tween<Color>(durationMillis = 260)
    val primary by animateColorAsState(targetScheme.primary, animSpec, label = "primary")
    val onPrimary by animateColorAsState(targetScheme.onPrimary, animSpec, label = "onPrimary")
    val primaryContainer by animateColorAsState(targetScheme.primaryContainer, animSpec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(targetScheme.onPrimaryContainer, animSpec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(targetScheme.secondary, animSpec, label = "secondary")
    val background by animateColorAsState(targetScheme.background, animSpec, label = "background")
    val surface by animateColorAsState(targetScheme.surface, animSpec, label = "surface")
    val surfaceContainer by animateColorAsState(targetScheme.surfaceContainer, animSpec, label = "surfaceContainer")
    val surfaceContainerHigh by animateColorAsState(targetScheme.surfaceContainerHigh, animSpec, label = "surfaceContainerHigh")
    val onBackground by animateColorAsState(targetScheme.onBackground, animSpec, label = "onBackground")
    val onSurface by animateColorAsState(targetScheme.onSurface, animSpec, label = "onSurface")
    val onSurfaceVariant by animateColorAsState(targetScheme.onSurfaceVariant, animSpec, label = "onSurfaceVariant")
    val outlineVariant by animateColorAsState(targetScheme.outlineVariant, animSpec, label = "outlineVariant")

    val animatedScheme = targetScheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        background = background,
        surface = surface,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        onBackground = onBackground,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        outlineVariant = outlineVariant,
    )

    val statusColors = if (isDark) {
        StatusColorPalette(
            rooted = EmeraldStatusDark,
            unrooted = AmberStatusDark,
            warning = CoralStatusDark,
            info = InfoStatusDark,
            codeBackground = AmoledSurface,
            glassSurface = AmoledSurfaceContainer.copy(alpha = 0.88f),
            glassBorder = primary.copy(alpha = 0.28f),
            isAmoledDark = true,
        )
    } else {
        StatusColorPalette(
            rooted = EmeraldStatusLight,
            unrooted = AmberStatusLight,
            warning = CoralStatusLight,
            info = InfoStatusLight,
            codeBackground = LightSurfaceContainerHigh,
            glassSurface = LightSurface.copy(alpha = 0.90f),
            glassBorder = primary.copy(alpha = 0.22f),
            isAmoledDark = false,
        )
    }

    CompositionLocalProvider(LocalStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = RootWikiTypography,
            shapes = RootWikiShapes,
            content = content,
        )
    }
}

private fun buildColorScheme(
    isDark: Boolean,
    accent: AppAccentColor,
): ColorScheme {
    return if (isDark) {
        val (p, op, pc, opc) = when (accent) {
            AppAccentColor.PIXEL_BLUE -> listOf(
                PixelBlueDarkPrimary,
                PixelBlueDarkOnPrimary,
                PixelBlueDarkContainer,
                PixelBlueDarkOnContainer,
            )
            AppAccentColor.EMERALD_GREEN -> listOf(
                EmeraldDarkPrimary,
                EmeraldDarkOnPrimary,
                EmeraldDarkContainer,
                EmeraldDarkOnContainer,
            )
            AppAccentColor.CYBERPUNK_PURPLE -> listOf(
                CyberPurpleDarkPrimary,
                CyberPurpleDarkOnPrimary,
                CyberPurpleDarkContainer,
                CyberPurpleDarkOnContainer,
            )
        }
        darkColorScheme(
            primary = p,
            onPrimary = op,
            primaryContainer = pc,
            onPrimaryContainer = opc,
            secondary = if (accent == AppAccentColor.PIXEL_BLUE) EmeraldDarkPrimary else CyanSecondaryDark,
            onSecondary = AmoledBlackBackground,
            secondaryContainer = Color(0xFF0B354A),
            onSecondaryContainer = Color.White,
            tertiary = AmberTertiaryDark,
            onTertiary = Color(0xFF472A00),
            tertiaryContainer = Color(0xFF5A3700),
            onTertiaryContainer = Color.White,
            background = AmoledBlackBackground,
            onBackground = DarkOnBackground,
            surface = AmoledSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = AmoledSurfaceContainer,
            onSurfaceVariant = DarkOnSurfaceVariant,
            surfaceContainerLow = AmoledSurface,
            surfaceContainer = AmoledSurfaceContainer,
            surfaceContainerHigh = AmoledSurfaceContainerHigh,
            outline = AmoledOutline,
            outlineVariant = AmoledOutline.copy(alpha = 0.82f),
            error = CoralStatusDark,
        )
    } else {
        val (p, op, pc, opc) = when (accent) {
            AppAccentColor.PIXEL_BLUE -> listOf(
                PixelBlueLightPrimary,
                PixelBlueLightOnPrimary,
                PixelBlueLightContainer,
                PixelBlueLightOnContainer,
            )
            AppAccentColor.EMERALD_GREEN -> listOf(
                EmeraldLightPrimary,
                EmeraldLightOnPrimary,
                EmeraldLightContainer,
                EmeraldLightOnContainer,
            )
            AppAccentColor.CYBERPUNK_PURPLE -> listOf(
                CyberPurpleLightPrimary,
                CyberPurpleLightOnPrimary,
                CyberPurpleLightContainer,
                CyberPurpleLightOnContainer,
            )
        }
        lightColorScheme(
            primary = p,
            onPrimary = op,
            primaryContainer = pc,
            onPrimaryContainer = opc,
            secondary = CyanSecondaryLight,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFCDEEFF),
            onSecondaryContainer = Color(0xFF001F2E),
            tertiary = AmberTertiaryLight,
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFDCBA),
            onTertiaryContainer = Color(0xFF2D1600),
            background = LightBackground,
            onBackground = LightOnBackground,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceContainer,
            onSurfaceVariant = LightOnSurfaceVariant,
            surfaceContainerLow = LightSurface,
            surfaceContainer = LightSurfaceContainer,
            surfaceContainerHigh = LightSurfaceContainerHigh,
            outline = LightOutline,
            outlineVariant = LightOutline.copy(alpha = 0.75f),
            error = CoralStatusLight,
        )
    }
}
