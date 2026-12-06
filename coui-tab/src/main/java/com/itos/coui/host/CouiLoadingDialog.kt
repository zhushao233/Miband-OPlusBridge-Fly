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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.itos.coui.backdrop.couiBackdropSource
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.LoadingDialog
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.theme.CouiTheme

/**
 * Java-friendly host for the unmodified COUI loading dialog.
 *
 * The dialog has no actions and ignores back presses and outside taps. The host keeps the
 * composition attached until its exit animation has finished.
 */
class CouiLoadingDialog private constructor(
    private val activity: Activity,
    private val message: String,
    private val contourGlowEnabled: Boolean,
) {
    private val composeView = ComposeView(activity)
    private val backdropNode = RenderNode("coui-loading-dialog-backdrop")
    private var visible by mutableStateOf(true)
    private var dismissing = false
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
                                .couiBackdropSource(backdrop),
                        )
                        LoadingDialog(
                            visible = visible,
                            message = message,
                            dark = dark,
                            colors = CouiDialogDefaults.themeColors(dark),
                            material = material,
                            backdrop = backdrop,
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
        if (dismissing) return
        dismissing = true
        composeView.post {
            visible = false
            composeView.postDelayed({
                (composeView.parent as? ViewGroup)?.removeView(composeView)
            }, 190L)
        }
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
            message: String,
            contourGlowEnabled: Boolean,
        ): CouiLoadingDialog {
            val dialog = CouiLoadingDialog(activity, message, contourGlowEnabled)
            dialog.show()
            return dialog
        }
    }
}
