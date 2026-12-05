package com.itos.coui.dialog

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.LocalCouiContourGlowEnabled

/**
 * Public COUI action button for non-dialog hosts.
 *
 * The dialog button already owns the ColorOS capsule shape, press motion,
 * contour edge and spotlight feedback. This wrapper only exposes the parts a
 * normal page needs to control, without copying that rendering pipeline.
 */
@Composable
fun CouiActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = false,
    minHeight: Dp = CouiDialogDefaults.buttonHeight,
    textSizeSp: Float? = null,
    contourGlowEnabled: Boolean = true,
) {
    val colors = if (primary) {
        DialogButtonDefaults.primaryColors(accentColor)
    } else {
        DialogButtonDefaults.secondaryColors(dark)
    }
    CompositionLocalProvider(
        LocalCouiContourGlowEnabled provides contourGlowEnabled,
    ) {
        DialogButton(
            modifier = modifier.heightIn(min = minHeight),
            text = text,
            onClick = onClick,
            dark = dark,
            enabled = enabled,
            style = if (primary) CouiDialogActionStyle.Primary else CouiDialogActionStyle.Secondary,
            colors = colors,
            textSizeSp = textSizeSp,
        )
    }
}
