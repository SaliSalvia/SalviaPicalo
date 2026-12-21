package com.salviapicalo.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.salviapicalo.core.model.AppLanguage
import com.salviapicalo.core.model.AppThemeMode

private val SalviaDarkColorScheme = darkColorScheme(
    primary = SalviaMint,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF0D3D38),
    onPrimaryContainer = Color(0xFF99F6E4),
    secondary = ChampagneGold,
    onSecondary = Color(0xFF2D1F08),
    secondaryContainer = Color(0xFF3A2C16),
    onSecondaryContainer = ChampagneGold,
    tertiary = SalviaEmerald,
    onTertiary = Color(0xFF022C22),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineStrong,
    error = CoralError,
    onError = Color(0xFF3B0909)
)

private val SalviaLightColorScheme = lightColorScheme(
    primary = SalviaTealLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF115E59),
    secondary = Color(0xFF92692B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFDF3DF),
    onSecondaryContainer = Color(0xFF5A3F13),
    tertiary = SalviaEmeraldDark,
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = TextPrimaryLight,
    surface = AlabasterSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = AlabasterSurfaceHigh,
    onSurfaceVariant = TextSecondaryLight,
    outline = AlabasterOutline,
    outlineVariant = Color(0xFFBCCCDC),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val SalviaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SalviaPicaloTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK_STUDIO,
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK_STUDIO -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) SalviaDarkColorScheme else SalviaLightColorScheme
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = salviaTypography(isPersian = language == AppLanguage.PERSIAN),
            shapes = SalviaShapes,
            content = content
        )
    }
}
