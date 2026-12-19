package com.itos.coui.host

import android.app.Activity
import android.content.res.Configuration
import android.graphics.RenderNode
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.function.IntConsumer
import kotlin.math.ceil

/**
 * Java-friendly full-width bottom drawer for switching between paired bands.
 *
 * The layout follows the legacy drawer while the blurred backdrop uses a one-shot
 * RenderNode snapshot and a cached, half-resolution GPU RenderEffect blur instead of
 * per-frame capture or CPU blurring.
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
    private val surfaceColor: Int,
    private val onSurfaceColor: Int,
    private val onSurfaceVariantColor: Int,
    private val outlineColor: Int,
    private val outlineVariantColor: Int,
    private val accentColor: Int,
    private val accentSoftColor: Int,
    private val onSelected: IntConsumer,
    private val onAction: Runnable,
    private val onDismiss: Runnable,
) {
    private val composeView = ComposeView(activity)
    private val backdropNode = RenderNode("coui-device-switcher-backdrop")
    private var visible by mutableStateOf(true)
    private var backdropReady by mutableStateOf(false)
    private var finished = false
    private var backdropSource: View? = null
    private var backdropObserver: ViewTreeObserver? = null

    private val backdropPreDraw = ViewTreeObserver.OnPreDrawListener {
        tryCaptureBackdrop()
        true
    }

    private val backdropAttachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            if (backdropReady) return
            view.post {
                if (!tryCaptureBackdrop() && backdropObserver == null) {
                    val observer = view.viewTreeObserver
                    if (observer.isAlive) {
                        backdropObserver = observer.also {
                            it.addOnPreDrawListener(backdropPreDraw)
                        }
                    }
                }
            }
        }

        override fun onViewDetachedFromWindow(view: View) {
            backdropObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(backdropPreDraw)
            backdropObserver = null
            backdropNode.discardDisplayList()
            backdropReady = false
        }
    }

    fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        backdropSource = activity.window?.decorView ?: content.getChildAt(0) ?: content
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindow,
        )
        composeView.addOnAttachStateChangeListener(backdropAttachListener)
        // Capture before the host ComposeView is added so the snapshot is pure Activity content.
        tryCaptureBackdrop()
        composeView.setContent {
            val dark = (
                activity.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK
                ) == Configuration.UI_MODE_NIGHT_YES
            DeviceSwitcherDrawer(
                visible = visible,
                backdropReady = backdropReady,
                backdropNode = backdropNode,
                title = title,
                message = message,
                actionText = actionText,
                actionPrimary = actionPrimary,
                labels = labels,
                macs = macs,
                currentIndex = currentIndex,
                surfaceColor = Color(surfaceColor),
                onSurfaceColor = Color(onSurfaceColor),
                onSurfaceVariantColor = Color(onSurfaceVariantColor),
                outlineColor = Color(outlineColor),
                outlineVariantColor = Color(outlineVariantColor),
                accentColor = Color(accentColor),
                accentSoftColor = Color(accentSoftColor),
                dark = dark,
                onSelected = onSelected,
                onAction = onAction,
                onDismissRequest = { close(notify = true) },
            )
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
        }, 200L)
    }

    private fun tryCaptureBackdrop(): Boolean {
        val source = backdropSource ?: return false
        if (!source.isAttachedToWindow) return false
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return false
        try {
            backdropNode.setPosition(0, 0, width, height)
            val recording = backdropNode.beginRecording(width, height)
            try {
                if (source !== activity.window?.decorView) {
                    val location = IntArray(2)
                    source.getLocationInWindow(location)
                    recording.save()
                    recording.translate(location[0].toFloat(), location[1].toFloat())
                    source.draw(recording)
                    recording.restore()
                } else {
                    source.draw(recording)
                }
            } finally {
                backdropNode.endRecording()
            }
            backdropObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(backdropPreDraw)
            backdropObserver = null
            backdropReady = true
            return true
        } catch (_: RuntimeException) {
            backdropNode.discardDisplayList()
            return false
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
            surfaceColor: Int,
            onSurfaceColor: Int,
            onSurfaceVariantColor: Int,
            outlineColor: Int,
            outlineVariantColor: Int,
            accentColor: Int,
            accentSoftColor: Int,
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
                surfaceColor = surfaceColor,
                onSurfaceColor = onSurfaceColor,
                onSurfaceVariantColor = onSurfaceVariantColor,
                outlineColor = outlineColor,
                outlineVariantColor = outlineVariantColor,
                accentColor = accentColor,
                accentSoftColor = accentSoftColor,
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
private fun DeviceSwitcherDrawer(
    visible: Boolean,
    backdropReady: Boolean,
    backdropNode: RenderNode,
    title: String,
    message: String,
    actionText: String,
    actionPrimary: Boolean,
    labels: Array<String>,
    macs: Array<String>,
    currentIndex: Int,
    surfaceColor: Color,
    onSurfaceColor: Color,
    onSurfaceVariantColor: Color,
    outlineColor: Color,
    outlineVariantColor: Color,
    accentColor: Color,
    accentSoftColor: Color,
    dark: Boolean,
    onSelected: IntConsumer,
    onAction: Runnable,
    onDismissRequest: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (visible) onDismissRequest() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window != null) configureDrawerWindow(window, dark)
        }
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val blurLayer = rememberGraphicsLayer()
        val layerScale = 0.5f
        val blurRadiusPx = with(density) { 28.dp.toPx() }
        val topBorderFadePx = with(density) { 56.dp.toPx() }
        val cardShape = remember { RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) }
        val listShape = remember { RoundedCornerShape(16.dp) }
        val actionShape = remember { RoundedCornerShape(16.dp) }
        val enterEasing = remember { CubicBezierEasing(0.3f, 0f, 0.1f, 1f) }
        val exitEasing = remember { CubicBezierEasing(0.3f, 0f, 1f, 1f) }
        val dismissThresholdPx = with(density) { 120.dp.toPx() }
        val scrimAlpha = if (dark) 0.5f else 0.2f
        val scope = rememberCoroutineScope()
        val listScroll = rememberScrollState()

        var viewportSize by remember { mutableStateOf(IntSize.Zero) }
        val cardHeightPx = viewportSize.height * 0.75f
        val cardHeight = with(density) { cardHeightPx.toDp() }
        var entered by remember { mutableStateOf(false) }
        var offsetPx by remember { mutableFloatStateOf(0f) }
        var scrimProgress by remember { mutableFloatStateOf(0f) }
        var animationJob by remember { mutableStateOf<Job?>(null) }
        var backdropRecorded by remember { mutableStateOf(false) }

        LaunchedEffect(backdropReady, viewportSize, blurRadiusPx) {
            if (!backdropReady || viewportSize.width <= 0 || viewportSize.height <= 0) {
                return@LaunchedEffect
            }
            val layerSize = IntSize(
                ceil(viewportSize.width * layerScale).toInt().coerceAtLeast(1),
                ceil(viewportSize.height * layerScale).toInt().coerceAtLeast(1),
            )
            blurLayer.renderEffect = BlurEffect(
                renderEffect = null,
                radiusX = blurRadiusPx * layerScale,
                radiusY = blurRadiusPx * layerScale,
                edgeTreatment = TileMode.Clamp,
            )
            blurLayer.record(density, layoutDirection, layerSize) {
                scale(layerScale, layerScale, pivot = Offset.Zero) {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRenderNode(backdropNode)
                    }
                }
            }
            backdropRecorded = true
        }

        LaunchedEffect(Unit) {
            while (viewportSize.height <= 0) {
                withFrameNanos { }
            }
            val enterHeight = viewportSize.height * 0.75f
            if (visible && !entered) {
                entered = true
                offsetPx = enterHeight
                scrimProgress = 0f
                withFrameNanos { }
                animationJob?.cancel()
                animationJob = launch {
                    coroutineScope {
                        launch {
                            animate(
                                initialValue = enterHeight,
                                targetValue = 0f,
                                animationSpec = tween(240, easing = enterEasing),
                            ) { value, _ -> offsetPx = value }
                        }
                        launch {
                            animate(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = tween(240, easing = enterEasing),
                            ) { value, _ -> scrimProgress = value }
                        }
                    }
                }
            }
        }

        LaunchedEffect(visible) {
            if (!visible && entered) {
                val exitHeight = viewportSize.height * 0.75f
                animationJob?.cancel()
                animationJob = launch {
                    coroutineScope {
                        launch {
                            animate(
                                initialValue = offsetPx,
                                targetValue = exitHeight,
                                animationSpec = tween(180, easing = exitEasing),
                            ) { value, _ -> offsetPx = value }
                        }
                        launch {
                            animate(
                                initialValue = scrimProgress,
                                targetValue = 0f,
                                animationSpec = tween(180, easing = exitEasing),
                            ) { value, _ -> scrimProgress = value }
                        }
                    }
                }
            }
        }

        fun settleDrag() {
            if (!visible || !entered) return
            if (offsetPx > dismissThresholdPx) {
                onDismissRequest()
            } else if (offsetPx > 0f) {
                animationJob?.cancel()
                animationJob = scope.launch {
                    animate(
                        initialValue = offsetPx,
                        targetValue = 0f,
                        animationSpec = tween(180, easing = enterEasing),
                    ) { value, _ -> offsetPx = value }
                }
            }
        }

        val dragState = rememberDraggableState { delta ->
            if (visible && entered) {
                animationJob?.cancel()
                offsetPx = (offsetPx + delta).coerceIn(0f, cardHeightPx)
            }
        }

        val nestedScrollConnection = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!visible || !entered || available.y == 0f) return Offset.Zero
                if (available.y > 0f || offsetPx > 0f) {
                    animationJob?.cancel()
                    val next = (offsetPx + available.y).coerceIn(0f, cardHeightPx)
                    val consumedY = next - offsetPx
                    offsetPx = next
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!visible || !entered || offsetPx <= 0f) return Velocity.Zero
                settleDrag()
                return available
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .pointerInput(viewportSize.height) {
                    detectTapGestures { position ->
                        val cardTop = viewportSize.height - cardHeightPx + offsetPx
                        if (visible && entered && position.y < cardTop) {
                            onDismissRequest()
                        }
                    }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val fade = (1f - offsetPx / cardHeightPx.coerceAtLeast(1f))
                            .coerceIn(0f, 1f)
                        alpha = scrimAlpha * scrimProgress * fade
                    }
                    .background(Color.Black),
            )
            if (entered && cardHeightPx > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cardHeight)
                        .graphicsLayer { translationY = offsetPx }
                        .draggable(
                            state = dragState,
                            enabled = visible,
                            orientation = Orientation.Vertical,
                            onDragStopped = { settleDrag() },
                        )
                        .nestedScroll(nestedScrollConnection)
                        .clip(cardShape)
                        .drawBehind {
                            if (backdropRecorded) {
                                val cardTop = viewportSize.height - cardHeightPx + offsetPx
                                translate(left = 0f, top = -cardTop) {
                                    scale(1f / layerScale, 1f / layerScale, pivot = Offset.Zero) {
                                        drawLayer(blurLayer)
                                    }
                                }
                            }
                            drawRect(surfaceColor.copy(alpha = 0.86f))
                        }
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    outlineVariantColor,
                                    outlineVariantColor.copy(alpha = 0f),
                                ),
                                startY = 0f,
                                endY = topBorderFadePx,
                            ),
                            shape = cardShape,
                        ),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 48.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 5.dp)
                                .align(Alignment.CenterHorizontally)
                                .clip(CircleShape)
                                .background(outlineColor.copy(alpha = 0.55f)),
                        )
                        Spacer(Modifier.height(12.dp))
                        BasicText(
                            text = title,
                            modifier = Modifier.padding(end = 48.dp),
                            style = TextStyle(
                                color = onSurfaceColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        if (message.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            BasicText(
                                text = message,
                                modifier = Modifier.padding(end = 48.dp),
                                style = TextStyle(
                                    color = onSurfaceVariantColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                ),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .clip(listShape)
                                .border(1.dp, outlineVariantColor, listShape),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(listScroll),
                            ) {
                                DeviceRows(
                                    labels = labels,
                                    macs = macs,
                                    currentIndex = currentIndex,
                                    onSurfaceColor = onSurfaceColor,
                                    onSurfaceVariantColor = onSurfaceVariantColor,
                                    outlineVariantColor = outlineVariantColor,
                                    accentColor = accentColor,
                                    onSelected = onSelected,
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(actionShape)
                                .then(
                                    if (actionPrimary) {
                                        Modifier.background(accentSoftColor)
                                    } else {
                                        Modifier.border(1.dp, outlineVariantColor, actionShape)
                                    },
                                )
                                .clickable(role = Role.Button) { onAction.run() },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = actionText,
                                style = TextStyle(
                                    color = if (actionPrimary) accentColor else onSurfaceColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 12.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onDismissRequest() }
                            .clearAndSetSemantics { contentDescription = "关闭" },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = "×",
                            style = TextStyle(
                                color = onSurfaceVariantColor,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRows(
    labels: Array<String>,
    macs: Array<String>,
    currentIndex: Int,
    onSurfaceColor: Color,
    onSurfaceVariantColor: Color,
    outlineVariantColor: Color,
    accentColor: Color,
    onSelected: IntConsumer,
) {
    labels.forEachIndexed { index, label ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onSelected.accept(index) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (index == currentIndex) {
                BasicText(
                    text = "当前设备",
                    style = TextStyle(
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Spacer(Modifier.height(3.dp))
            }
            BasicText(
                text = label,
                style = TextStyle(
                    color = onSurfaceColor,
                    fontSize = 16.sp,
                    fontWeight = if (index == currentIndex) FontWeight.Medium
                        else FontWeight.Normal,
                ),
            )
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = "MAC ${macs.getOrElse(index) { "" }}",
                style = TextStyle(
                    color = onSurfaceVariantColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                ),
            )
        }
        if (index != labels.lastIndex) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(1.dp)
                    .background(outlineVariantColor),
            )
        }
    }
}

private fun configureDrawerWindow(window: Window, dark: Boolean) {
    window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    window.setDimAmount(0f)
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
    window.setBackgroundBlurRadius(0)
    window.setWindowAnimations(0)
    window.setGravity(Gravity.FILL)
    window.setDecorFitsSystemWindows(false)
    window.setLayout(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    window.statusBarColor = android.graphics.Color.TRANSPARENT
    window.navigationBarColor = android.graphics.Color.TRANSPARENT
    window.isNavigationBarContrastEnforced = false
    val appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
    window.insetsController?.setSystemBarsAppearance(
        if (dark) 0 else appearance,
        appearance,
    )
}
