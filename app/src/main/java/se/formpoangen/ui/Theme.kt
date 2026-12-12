package se.formpoangen.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Positive = Color(0xFF2E7D32)
val Negative = Color(0xFFC62828)
val Neutral = Color(0xFF757575)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF81C784), secondary = Color(0xFFFFD54F))
    } else {
        lightColorScheme(primary = Color(0xFF1B5E20), secondary = Color(0xFFF9A825))
    }
    MaterialTheme(colorScheme = colors, content = content)
}

fun scoreColor(score: Double?): Color = when {
    score == null -> Neutral
    score > 0.0001 -> Positive
    score < -0.0001 -> Negative
    else -> Neutral
}

fun formatScore(score: Double?): String = when {
    score == null -> "–"
    score > 0.0001 -> "+" + String.format(java.util.Locale("sv", "SE"), "%.1f", score)
    else -> String.format(java.util.Locale("sv", "SE"), "%.1f", score)
}
