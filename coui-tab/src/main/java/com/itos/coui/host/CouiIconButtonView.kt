package com.itos.coui.host

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.theme.CouiTheme

/** COUI circular navigation button for Java guide pages. */
class CouiIconButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    private val composeView = ComposeView(context)
    private val interactionSource = MutableInteractionSource()
    private var darkThemeState by mutableStateOf(false)
    private var action: Runnable? = null

    init {
        clipChildren = false
        clipToPadding = false
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        )
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        composeView.setContent {
            val dark = darkThemeState
            val press = rememberCouiPressMotion()
            CouiTheme(darkTheme = dark) {
                val colors = CouiTheme.colorScheme
                val backIcon = ImageVector.vectorResource(R.drawable.coui_back_outlined)
                Box(
                    Modifier.fillMaxSize()
                        .clip(CircleShape)
                        .background(colors.container)
                        .couiPressMotion(press)
                        .couiButtonFeedback(
                            dark = dark,
                            interactionSource = interactionSource,
                            pressFeedback = false,
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = { action?.run() },
                        )
                        .semantics { contentDescription = "返回" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = rememberVectorPainter(backIcon),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        colorFilter = ColorFilter.tint(colors.onSurface),
                    )
                }
            }
        }
    }

    fun setDarkTheme(value: Boolean) {
        darkThemeState = value
    }

    fun setOnAction(listener: Runnable?) {
        action = listener
    }

    override fun setOnClickListener(listener: View.OnClickListener?) {
        action = listener?.let { click -> Runnable { click.onClick(this) } }
    }
}
