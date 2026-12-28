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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.InputDialog
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.theme.CouiTheme
import java.util.function.Consumer

/**
 * Java-friendly host for the unmodified COUI centered single-input dialog.
 *
 * The Compose window owns dismissal and animation; this small host only keeps the
 * composition attached until its exit animation has finished.
 */
class CouiInputDialog private constructor(
    private val activity: Activity,
    private val title: String?,
    private val message: String?,
    private val placeholder: String?,
    private val initialValue: String,
    private val dismissText: String?,
    private val confirmText: String,
    private val accentColor: Int,
    private val contourGlowEnabled: Boolean,
    private val onDismiss: Runnable?,
    private val onConfirm: Consumer<String>?,
) {
    private val composeView = ComposeView(activity)
    private val backdropNode = RenderNode("coui-input-dialog-backdrop")
    private var visible by mutableStateOf(true)
    private var finished = false
    private var enteredText = initialValue
    private var allowedEmptyConfirm = initialValue.isNotEmpty()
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
            val accent = Color(accentColor)
            var value by remember {
                mutableStateOf(TextFieldValue(initialValue, TextRange(initialValue.length)))
            }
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
            val canConfirm = value.text.isNotBlank() || allowedEmptyConfirm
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
                        InputDialog(
                            value = value,
                            onValueChange = {
                                value = it
                                enteredText = it.text
                            },
                            onDismissRequest = { finish(false) },
                            confirmAction = CouiDialogAction(
                                text = confirmText,
                                onClick = { finish(true) },
                                enabled = canConfirm,
                                style = CouiDialogActionStyle.Primary,
                                colors = CouiDialogDefaults.primaryActionColors(accent),
                            ),
                            dark = dark,
                            accent = accent,
                            clearContentDescription = "清除输入",
                            title = title,
                            message = message,
                            placeholder = placeholder,
                            dismissAction = dismissText?.let { text ->
                                CouiDialogAction(
                                    text = text,
                                    onClick = { finish(false) },
                                )
                            },
                            placement = CouiDialogPlacement.Center,
                            colors = CouiDialogDefaults.themeColors(dark),
                            material = material,
                            backdrop = backdrop,
                            visible = visible,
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

    private fun finish(confirmed: Boolean) {
        if (finished) return
        val text = enteredText
        if (confirmed) {
            // Keep the submitted value stable for the whole exit animation.
            allowedEmptyConfirm = text.isNotEmpty()
        }
        finished = true
        visible = false
        composeView.postDelayed({
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            if (confirmed) onConfirm?.accept(text) else onDismiss?.run()
        }, 190L)
    }

    companion object {
        @JvmStatic
        fun show(
            activity: Activity,
            title: String?,
            message: String?,
            placeholder: String?,
            initialValue: String,
            dismissText: String?,
            confirmText: String,
            accentColor: Int,
            contourGlowEnabled: Boolean,
            onDismiss: Runnable?,
            onConfirm: Consumer<String>?,
        ) {
            CouiInputDialog(
                activity = activity,
                title = title,
                message = message,
                placeholder = placeholder,
                initialValue = initialValue,
                dismissText = dismissText,
                confirmText = confirmText,
                accentColor = accentColor,
                contourGlowEnabled = contourGlowEnabled,
                onDismiss = onDismiss,
                onConfirm = onConfirm,
            ).show()
        }
    }
}
