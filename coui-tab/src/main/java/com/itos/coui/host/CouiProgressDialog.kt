package com.itos.coui.host

import android.app.Activity
import android.content.res.Configuration
import android.graphics.RenderNode
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.theme.CouiTheme

/**
 * Java-friendly host for a COUI progress dialog with one cancel action.
 *
 * The dialog ignores back presses and outside taps. The caller supplies the progress indicator
 * view and updates it directly; this host keeps the composition attached until the exit animation
 * has finished.
 */
class CouiProgressDialog private constructor(
    private val activity: Activity,
    private val title: String,
    initialMessage: String,
    private val progressView: View,
    private val cancelText: String,
    private val contourGlowEnabled: Boolean,
    private val onCancel: Runnable?,
) {
    private val composeView = ComposeView(activity)
    private val backdropNode = RenderNode("coui-progress-dialog-backdrop")
    private var visible by mutableStateOf(true)
    private var messageText by mutableStateOf(initialMessage)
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

    fun setMessage(value: String) {
        if (value.isNotEmpty()) messageText = value
    }

    fun dismiss() {
        finish(cancel = false)
    }

    private fun show() {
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
                    val colors = CouiDialogDefaults.themeColors(dark)
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = 0f }
                                .couiBackdrop(backdrop),
                        )
                        Dialog(
                            onDismissRequest = {},
                            title = title,
                            message = messageText,
                            messageTextAlign = TextAlign.Start,
                            confirmAction = CouiDialogAction(
                                text = cancelText,
                                onClick = { finish(cancel = true) },
                            ),
                            dark = dark,
                            colors = colors,
                            placement = CouiDialogPlacement.Center,
                            material = material,
                            backdrop = backdrop,
                            visible = visible,
                        ) {
                            AndroidView(
                                factory = { progressView },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = CouiDialogDefaults.contentPadding,
                                        end = CouiDialogDefaults.contentPadding,
                                        bottom = CouiDialogDefaults.messageBottom,
                                    ),
                            )
                        }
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

    private fun finish(cancel: Boolean) {
        if (finished) return
        finished = true
        visible = false
        composeView.postDelayed({
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            if (cancel) onCancel?.run()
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
            progressView: View,
            cancelText: String,
            contourGlowEnabled: Boolean,
            onCancel: Runnable?,
        ): CouiProgressDialog {
            val dialog = CouiProgressDialog(
                activity = activity,
                title = title,
                initialMessage = message,
                progressView = progressView,
                cancelText = cancelText,
                contourGlowEnabled = contourGlowEnabled,
                onCancel = onCancel,
            )
            dialog.show()
            return dialog
        }
    }
}
