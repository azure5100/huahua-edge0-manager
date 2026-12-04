package com.dsh.edge0mgr

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** iOS 深色系统色板（Apple HIG Dark）。 */
object Edge0 {
    val Bg = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val Card2 = Color(0xFF2C2C2E)
    val Card3 = Color(0xFF3A3A3C)
    val Separator = Color(0x99545458)
    val Label = Color(0xFFFFFFFF)
    val Label2 = Color(0x99EBEBF5)
    val Label3 = Color(0x52EBEBF5)
    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF30D158)
    val Red = Color(0xFFFF453A)
    val OnGreen = Color(0xFF00330F)
}

/** iOS 字阶：34 / 22 / 17 / 15 / 13 / 12。 */
object Type {
    val LargeTitle = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    val Title2 = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    val Headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    val Subhead = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val Footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val Caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val Mono = Body.copy(fontFamily = FontFamily.Monospace)
    val MonoSmall = Caption.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp)
}

@Composable
fun Edge0Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Edge0.Blue,
            background = Edge0.Bg,
            surface = Edge0.Card,
            onSurface = Edge0.Label,
            onBackground = Edge0.Label,
            error = Edge0.Red
        ),
        typography = Typography(
            bodyLarge = Type.Body,
            bodyMedium = Type.Subhead,
            labelLarge = Type.Headline
        ),
        content = content
    )
}
