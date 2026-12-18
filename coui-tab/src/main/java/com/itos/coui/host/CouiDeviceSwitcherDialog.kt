package com.itos.coui.host

import android.app.Activity
import android.content.res.Configuration
import android.graphics.RenderNode
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.util.function.IntConsumer

/**
 * Java-friendly COUI dialog with a device list and one action.
 *
 * The action callback does not dismiss. The activity can keep the switcher open while a
 * COUI loading dialog searches for a new band.
 */
class CouiDeviceSwitcherDialog private constructor(
    private val activity: Activity,
    private val title: String,
    private val message: String,
    private val actionText: String,
    private val actionPrimary: Boolean,
    private val labels: Array<String>,
    private val macs: Array<String>,
    private val currentIndex: Int,
    private val accentColor: Int,
    private val contourGlowEnabled: Boolean,
    private val onSelected: IntConsumer,
    private val onAction: Runnable,
    private val onDismiss: Runnable,
) {
    private val composeView = ComposeView(activity)
    private val backdropNode = RenderNode("coui-device-switcher-backdrop")
    private var visible by mutableStateOf(true)
    private var finished = false
    private var backdropSource: View? = null
    private var backdropObserver: ViewTreeObserver? = null
    private var lastBackdropCaptureAt = 0L
    private val backdropPreDraw = ViewTreeObserver.OnPreDrawListener {
        captureBackdrop()
        true
    }
    private val backdropAttachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            backdropObserver = view.viewTreeObserver.also {
                it.addOnPreDrawListener(backdropPreDraw)
            }
        }

        override fun onViewDetachedFromWindow(view: View) {
            backdropObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(backdropPreDraw)
            backdropObserver = null
            backdropNode.discardDisplayList()
        }
    }

    fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        backdropSource = content.getChildAt(0) ?: content
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        )
        composeView.addOnAttachStateChangeListener(backdropAttachListener)
        composeView.setContent {
            val dark = (
                activity.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK
                ) == Configuration.UI_MODE_NIGHT_YES
            val backdrop = rememberCouiBackdrop(drawSource = {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRenderNode(backdropNode)
                }
            })
            val material = remember(dark) {
                if (CouiDialogDefaults.isMaterialSupported()) {
                    CouiDialogDefaults.material(dark)
                } else {
                    null
                }
            }
            CompositionLocalProvider(
                LocalCouiContourGlowEnabled provides contourGlowEnabled,
            ) {
                CouiTheme(
                    darkTheme = dark,
                    typography = CouiHostFont.typography(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = 0f }
                                .couiBackdrop(backdrop),
                        )
                        Dialog(
                            onDismissRequest = { close(notify = true) },
                            title = title,
                            message = message,
                            confirmAction = CouiDialogAction(
                                text = actionText,
                                onClick = { onAction.run() },
                                style = if (actionPrimary) CouiDialogActionStyle.Primary
                                    else CouiDialogActionStyle.Secondary,
                                colors = if (actionPrimary) {
                                    CouiDialogDefaults.primaryActionColors(Color(accentColor))
                                } else {
                                    null
                                },
                            ),
                            dark = dark,
                            colors = CouiDialogDefaults.themeColors(dark),
                            placement = CouiDialogPlacement.Bottom,
                            material = material,
                            backdrop = backdrop,
                            visible = visible,
                            content = {
                                DeviceList(labels, macs, currentIndex, onSelected)
                            },
                        )
                    }
                }
            }
        }
        content.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    fun dismiss() {
        close(notify = false)
    }

    private fun close(notify: Boolean) {
        if (finished) return
        finished = true
        visible = false
        composeView.postDelayed({
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            if (notify) onDismiss.run()
        }, 190L)
    }

    private fun captureBackdrop() {
        val source = backdropSource ?: return
        if (!composeView.isAttachedToWindow || !source.isAttachedToWindow) return
        val width = composeView.width
        val height = composeView.height
        if (width <= 0 || height <= 0) return
        val now = SystemClock.uptimeMillis()
        if (now - lastBackdropCaptureAt < 16L) return
        lastBackdropCaptureAt = now
        try {
            val recording = backdropNode.beginRecording(width, height)
            try {
                val hostLocation = IntArray(2)
                val sourceLocation = IntArray(2)
                composeView.getLocationInWindow(hostLocation)
                source.getLocationInWindow(sourceLocation)
                recording.save()
                recording.translate(
                    (sourceLocation[0] - hostLocation[0]).toFloat(),
                    (sourceLocation[1] - hostLocation[1]).toFloat(),
                )
                source.draw(recording)
                recording.restore()
            } finally {
                backdropNode.endRecording()
            }
        } catch (_: RuntimeException) {
            backdropNode.discardDisplayList()
        }
    }

    companion object {
        @JvmStatic
        fun show(
            activity: Activity,
            title: String,
            message: String,
            actionText: String,
            actionPrimary: Boolean,
            labels: Array<String>,
            macs: Array<String>,
            currentIndex: Int,
            accentColor: Int,
            contourGlowEnabled: Boolean,
            onSelected: IntConsumer,
            onAction: Runnable,
            onDismiss: Runnable,
        ): CouiDeviceSwitcherDialog {
            val dialog = CouiDeviceSwitcherDialog(
                activity = activity,
                title = title,
                message = message,
                actionText = actionText,
                actionPrimary = actionPrimary,
                labels = labels,
                macs = macs,
                currentIndex = currentIndex,
                accentColor = accentColor,
                contourGlowEnabled = contourGlowEnabled,
                onSelected = onSelected,
                onAction = onAction,
                onDismiss = onDismiss,
            )
            dialog.show()
            return dialog
        }
    }
}

@Composable
private fun DeviceList(
    labels: Array<String>,
    macs: Array<String>,
    currentIndex: Int,
    onSelected: IntConsumer,
) {
    val colors = CouiTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = CouiDialogDefaults.contentPadding)
            .padding(bottom = 8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp)),
        ) {
            labels.forEachIndexed { index, label ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { onSelected.accept(index) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    if (index == currentIndex) {
                        CouiText(
                            text = "当前设备",
                            kind = CouiTextKind.GroupTitle,
                            color = colors.accent,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    CouiText(
                        text = label,
                        kind = CouiTextKind.ItemTitle,
                        color = colors.onSurface,
                    )
                    CouiText(
                        text = "MAC ${macs.getOrElse(index) { "" }}",
                        kind = CouiTextKind.ItemSummary,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (index != labels.lastIndex) {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(1.dp)
                            .background(colors.outlineVariant),
                    )
                }
            }
        }
    }
}
