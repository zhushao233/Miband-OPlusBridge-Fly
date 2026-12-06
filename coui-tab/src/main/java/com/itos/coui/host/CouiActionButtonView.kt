package com.itos.coui.host

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiActionButton
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

/**
 * Java-friendly host for the COUI action button used by ordinary pages.
 *
 * The host starts with the light COUI theme. Pages that switch to a dark
 * surface call [setDarkTheme] before the button is shown.
 */
class CouiActionButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val composeView = ComposeView(context)
    private var labelState by mutableStateOf("")
    private var primaryState by mutableStateOf(false)
    private var buttonEnabled by mutableStateOf(true)
    private var accentState by mutableStateOf(DEFAULT_ACCENT)
    private var minHeightState by mutableStateOf(52f)
    private var textSizeState by mutableStateOf<Float?>(null)
    private var contourState by mutableStateOf(true)
    private var darkThemeState by mutableStateOf(false)
    private var action: Runnable? = null
    private var ready = false

    init {
        clipChildren = false
        clipToPadding = false
        minimumHeight = dp(DEFAULT_MIN_HEIGHT_DP + OVERSCAN_VERTICAL_DP * 2f)
        composeView.clipChildren = false
        composeView.clipToPadding = false
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        )
        val composeParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        composeParams.leftMargin = -dp(OVERSCAN_HORIZONTAL_DP)
        composeParams.rightMargin = -dp(OVERSCAN_HORIZONTAL_DP)
        addView(composeView, composeParams)
        composeView.setContent {
            CouiTheme(
                darkTheme = darkThemeState,
                typography = CouiHostFont.typography(),
            ) {
                CouiActionButton(
                    text = labelState,
                    onClick = { if (buttonEnabled) action?.run() },
                    primary = primaryState,
                    dark = darkThemeState,
                    accentColor = Color(accentState),
                    enabled = buttonEnabled,
                    minHeight = minHeightState.dp,
                    textSizeSp = textSizeState,
                    contourGlowEnabled = contourState,
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = OVERSCAN_HORIZONTAL_DP.dp,
                        vertical = OVERSCAN_VERTICAL_DP.dp,
                    ),
                )
            }
        }
        ready = true
    }

    fun setText(value: String) {
        labelState = value
    }

    fun getText(): String = labelState

    fun setPrimary(value: Boolean) {
        primaryState = value
    }

    fun isPrimary(): Boolean = primaryState

    fun setAccentColor(value: Int) {
        accentState = value
    }

    fun setMinHeightDp(value: Float) {
        minHeightState = value
        minimumHeight = dp(value + OVERSCAN_VERTICAL_DP * 2f)
    }

    fun setTextSizeSp(value: Float) {
        textSizeState = value
    }

    fun setContourGlowEnabled(value: Boolean) {
        contourState = value
    }

    fun setDarkTheme(value: Boolean) {
        darkThemeState = value
    }

    fun setOnAction(listener: Runnable?) {
        action = listener
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        if (ready) buttonEnabled = enabled
    }

    override fun setOnClickListener(listener: View.OnClickListener?) {
        action = listener?.let { click -> Runnable { click.onClick(this) } }
    }

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val DEFAULT_ACCENT = 0xFF1A7F37.toInt()
        const val DEFAULT_MIN_HEIGHT_DP = 52f
        // The COUI touch deformation can scale the surface and follow the finger. The host is
        // wider than its visual button so those frames are not cut off by the ComposeView or
        // the surrounding page column.
        const val OVERSCAN_HORIZONTAL_DP = 16f
        const val OVERSCAN_VERTICAL_DP = 6f
    }
}
