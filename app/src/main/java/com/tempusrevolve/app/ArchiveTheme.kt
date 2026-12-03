package com.tempusrevolve.app

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SurfacePaper = Color(0xFFFFFAF1)
internal val ArchivePositive = Color(0xFF3E614C)
internal val ArchiveCamera = Color(0xFF201C19)
private val ActionShape = RoundedCornerShape(12.dp)

private val ArchiveColors = lightColorScheme(
    primary = Color(0xFF963E2E),
    onPrimary = SurfacePaper,
    primaryContainer = Color(0xFFF9E6DA),
    onPrimaryContainer = Color(0xFF7C3024),
    secondaryContainer = Color(0xFFF9E6DA),
    onSecondaryContainer = Color(0xFF7C3024),
    background = Color(0xFFF4EBDD),
    onBackground = Color(0xFF29241E),
    surface = SurfacePaper,
    onSurface = Color(0xFF29241E),
    onSurfaceVariant = Color(0xFF6A5646),
    outline = Color(0xFF8F7663),
    outlineVariant = Color(0xFFD7C8B5),
    errorContainer = Color(0xFFF9E6DA),
    onErrorContainer = Color(0xFF7C3024)
)

private val ArchiveTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
)

@Composable
internal fun ArchiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ArchiveColors,
        typography = ArchiveTypography,
        shapes = Shapes(small = ActionShape, medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content
    )
}

@Composable
internal fun ArchiveAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    secondary: Boolean = false
) {
    val target = modifier.heightIn(min = 48.dp)
    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    if (secondary) {
        OutlinedButton(onClick, target, enabled = enabled, shape = ActionShape, contentPadding = padding) { Text(label) }
    } else {
        Button(onClick, target, enabled = enabled, shape = ActionShape, contentPadding = padding) { Text(label) }
    }
}
