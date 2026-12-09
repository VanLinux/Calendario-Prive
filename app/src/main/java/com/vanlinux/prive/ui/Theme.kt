package com.vanlinux.prive.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vanlinux.prive.data.Appearance
import com.vanlinux.prive.data.Options

val paletteNames = listOf("Lavanda", "Salvia", "Rosa", "Ámbar", "Azul")
private val saturated = listOf(0xff634287, 0xff365e46, 0xff843a5b, 0xff75501c, 0xff36578e)
private val pastel = listOf(0xffdec9fa, 0xffc5ead2, 0xffffcadd, 0xfff7d6a4, 0xffc3d7ff)

@Composable
fun profileColor(index: Int): Color {
    val dark = MaterialTheme.colorScheme.background.red < 0.5f
    val tones = if (dark) pastel else saturated
    return Color(tones[index.coerceIn(0, 4)])
}

@Composable
fun PriveTheme(options: Options?, content: @Composable () -> Unit) {
    val appearance = options?.appearance ?: Appearance.SYSTEM
    val dark = isSystemInDarkTheme()
    val index = (options?.accent ?: 0).coerceIn(0, 4)
    val amoled = appearance == Appearance.AMOLED
    val colorScheme = when {
        amoled || appearance == Appearance.DARK || (appearance == Appearance.SYSTEM && dark) -> darkColorScheme(
            primary = Color(pastel[index]),
            onPrimary = Color(0xff2b1c37),
            primaryContainer = Color(0xff372945),
            onPrimaryContainer = Color(0xfff5eafa),
            secondary = Color(0xffded0e5),
            secondaryContainer = Color(0xff352d42),
            onSecondaryContainer = Color(0xfff1e7f5),
            background = Color(if (amoled) 0xff000000 else 0xff15121a),
            onBackground = Color(0xfff2ecf4),
            surface = Color(if (amoled) 0xff09080b else 0xff1d1924),
            onSurface = Color(0xffeee7f1),
            surfaceVariant = Color(0xff2d2634),
            onSurfaceVariant = Color(0xffc9becf),
            outline = Color(0xff85798d),
            outlineVariant = Color(0xff40374a),
            surfaceContainer = Color(if (amoled) 0xff100f13 else 0xff221d2b),
            surfaceContainerLow = Color(if (amoled) 0xff070709 else 0xff19161f)
        )
        else -> lightColorScheme(
            primary = Color(saturated[index]),
            onPrimary = Color.White,
            primaryContainer = Color(pastel[index]),
            onPrimaryContainer = Color(0xff291737),
            secondary = Color(0xff67556f),
            secondaryContainer = Color(0xffeee4f2),
            onSecondaryContainer = Color(0xff2b2032),
            background = Color(0xfffaf7fb),
            onBackground = Color(0xff241d2a),
            surface = Color(0xfffffcff),
            onSurface = Color(0xff241d2a),
            surfaceVariant = Color(0xffeee7f0),
            onSurfaceVariant = Color(0xff5b5062),
            outline = Color(0xff786b7f),
            outlineVariant = Color(0xffdbd0df),
            surfaceContainer = Color(0xfff2ecf5),
            surfaceContainerLow = Color(0xfff7f1f8)
        )
    }
    val typography = Typography(
        displayLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 62.sp, lineHeight = 66.sp),
        headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 35.sp, lineHeight = 39.sp),
        headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 34.sp),
        titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
        labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp)
    )
    MaterialTheme(colorScheme, typography = typography, content = content)
}
