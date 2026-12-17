package com.alek.dynamicbar.island

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.core.content.res.ResourcesCompat
import com.alek.dynamicbar.R

/**
 * Google Sans, the font of Pixel's status bar and Settings, and the one Alek Weather uses.
 * It ships with the app (res/font, from Google Fonts under the SIL Open Font License; the license
 * is in assets/licenses). The files only hold Latin letters, numbers and common symbols to keep
 * the app small; anything else, like other alphabets or emoji, falls back to the phone's fonts.
 */
object AppFonts {

    val sans = FontFamily(
        Font(R.font.google_sans_regular, FontWeight.Normal),
        Font(R.font.google_sans_medium, FontWeight.Medium),
        Font(R.font.google_sans_semibold, FontWeight.SemiBold),
        Font(R.font.google_sans_bold, FontWeight.Bold),
    )

    private var shiftEm: Float? = null

    /**
     * How far to move a line of text down, as a fraction of its font size, so its capital letters
     * sit in the middle of the line. Text is centered by its whole line box, and Google Sans has
     * more room above the letters than below, so without this it looks too high.
     */
    fun centerShiftEm(context: Context): Float = shiftEm ?: run {
        val paint = Paint().apply {
            typeface = runCatching { ResourcesCompat.getFont(context, R.font.google_sans_regular) }.getOrNull()
            textSize = 100f
        }
        val fm = paint.fontMetrics
        val bounds = Rect().also { paint.getTextBounds("H", 0, 1, it) }
        val capHeight = -bounds.top.toFloat()
        // Line box runs from ascent (negative) to descent; capitals run from -capHeight to 0.
        (((fm.descent + fm.ascent + capHeight) / 2f) / 100f).also { shiftEm = it }
    }

    /** Nudges one line of [fontSize] text down so it looks centered. */
    @Composable
    fun centered(fontSize: TextUnit): Modifier {
        val em = centerShiftEm(LocalContext.current)
        val shift = with(LocalDensity.current) { (fontSize.toPx() * em).toDp() }
        return Modifier.offset(y = shift)
    }

    fun TextStyle.withSans(): TextStyle = copy(fontFamily = sans)

    /** Material's type scale, all in Google Sans. */
    fun typography(): Typography = Typography().run {
        Typography(
            displayLarge = displayLarge.withSans(),
            displayMedium = displayMedium.withSans(),
            displaySmall = displaySmall.withSans(),
            headlineLarge = headlineLarge.withSans(),
            headlineMedium = headlineMedium.withSans(),
            headlineSmall = headlineSmall.withSans(),
            titleLarge = titleLarge.withSans(),
            titleMedium = titleMedium.withSans(),
            titleSmall = titleSmall.withSans(),
            bodyLarge = bodyLarge.withSans(),
            bodyMedium = bodyMedium.withSans(),
            bodySmall = bodySmall.withSans(),
            labelLarge = labelLarge.withSans(),
            labelMedium = labelMedium.withSans(),
            labelSmall = labelSmall.withSans(),
        )
    }
}
