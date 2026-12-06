package com.itos.coui.host

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.itos.coui.theme.CouiTypography

/** Process-wide optional Latin face shared by the Java View hosts. */
object CouiHostFont {
    @Volatile
    private var selected: Typeface? = null

    @JvmStatic
    fun set(typeface: Typeface?) {
        selected = typeface
    }

    internal fun typography(): CouiTypography {
        val face = selected ?: return CouiTypography()
        val family = FontFamily(face)
        val base = CouiTypography()
        return base.copy(
            body = base.body.copy(fontFamily = family),
            label = base.label.copy(fontFamily = family),
            menuItem = base.menuItem.copy(fontFamily = family),
            chipLabelFontFamily = family,
            dialogTitleFontFamily = family,
            dialogMessageFontFamily = family,
            dialogButtonFontFamily = family,
            dialogInputFontFamily = family,
            dialogCounterFontFamily = family,
        )
    }
}
