package org.reilennux.swipefotos

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SwipeColorScheme = darkColorScheme(
    primary = Color(0xFF7CF0A7),
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF0B5B33),
    onPrimaryContainer = Color(0xFFB4F5CE),
    inversePrimary = Color(0xFF146C3F),
    secondary = Color(0xFFFFD166),
    onSecondary = Color(0xFF3E2E00),
    secondaryContainer = Color(0xFF584400),
    onSecondaryContainer = Color(0xFFFFE2A0),
    tertiary = Color(0xFFFFB1C8),
    onTertiary = Color(0xFF5E1133),
    tertiaryContainer = Color(0xFF7C2748),
    onTertiaryContainer = Color(0xFFFFD9E3),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3B0909),
    errorContainer = Color(0xFF8C1D24),
    onErrorContainer = Color(0xFFFFDAD9),
    background = Color(0xFF0B0C10),
    onBackground = Color(0xFFF5F1E8),
    surface = Color(0xFF12141A),
    onSurface = Color(0xFFF5F1E8),
    surfaceVariant = Color(0xFF1D2029),
    onSurfaceVariant = Color(0xFFC9C5BC),
    surfaceTint = Color(0xFF7CF0A7),
    inverseSurface = Color(0xFFF5F1E8),
    inverseOnSurface = Color(0xFF1A1C22),
    outline = Color(0xFF8E8A84),
    outlineVariant = Color(0xFF3A3D46),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2D36),
    surfaceDim = Color(0xFF0B0C10),
    surfaceContainerLowest = Color(0xFF07080B),
    surfaceContainerLow = Color(0xFF101218),
    surfaceContainer = Color(0xFF151820),
    surfaceContainerHigh = Color(0xFF1C1F28),
    surfaceContainerHighest = Color(0xFF242833),
)

internal val SwipeShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(38.dp),
)

private val SwipeTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.8).sp,
        ),
        headlineLarge = base.headlineLarge.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.6).sp,
        ),
        headlineMedium = base.headlineMedium.copy(
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.4).sp,
        ),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(lineHeight = 24.sp),
        bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    )
}

internal val AppBackgroundBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF0E1B15),
        Color(0xFF0B0C10),
        Color(0xFF16121C),
    )
)

@Composable
internal fun SwipeFotosTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = SwipeColorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = SwipeShapes,
        typography = SwipeTypography,
        content = content,
    )
}
