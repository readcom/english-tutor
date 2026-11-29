package eu.readcom.englishtutor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object TutorColors {
    val BgDeep = Color(0xFF070B14)
    val SurfaceCard = Color(0xFF111827)
    val SurfaceElevated = Color(0xFF161F33)
    val BorderSubtle = Color(0xFF1E293B)
    val Sky = Color(0xFF38BDF8)
    val Teal = Color(0xFF2DD4BF)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val UserBubble = Color(0xFF132D4E)
    val TutorBubble = Color(0xFF161F30)
}

private val AppColorScheme = darkColorScheme(
    primary = TutorColors.Sky,
    secondary = TutorColors.Teal,
    tertiary = TutorColors.Emerald,
    background = TutorColors.BgDeep,
    surface = TutorColors.SurfaceCard,
    surfaceVariant = TutorColors.SurfaceElevated,
    outline = TutorColors.BorderSubtle,
    onPrimary = TutorColors.BgDeep,
    onSecondary = TutorColors.BgDeep,
    onBackground = TutorColors.TextPrimary,
    onSurface = TutorColors.TextPrimary,
    onSurfaceVariant = TutorColors.TextSecondary
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        letterSpacing = (-0.5).sp,
        color = TutorColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp,
        color = TutorColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        color = TutorColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = TutorColors.TextPrimary
    )
)

@Composable
fun EnglishTutorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = AppTypography,
        content = content
    )
}
