package com.pardeepshyoran.vimusic.ui.styling

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

private val mainHandler = Handler(Looper.getMainLooper())

@Stable
class GlassBackdropState(
    val layer: GraphicsLayer,
    val isSupported: Boolean
) {
    var sourcePositionInRoot by mutableStateOf(Offset.Zero)
        internal set

    @Volatile
    internal var hasRecordedContent: Boolean = false

    @Volatile
    internal var isRecording: Boolean = false

    @Volatile
    private var initialNotifyPosted: Boolean = false

    private val invalidationListeners = CopyOnWriteArraySet<() -> Unit>()

    internal fun addInvalidationListener(listener: () -> Unit) {
        invalidationListeners.add(listener)
    }

    internal fun removeInvalidationListener(listener: () -> Unit) {
        invalidationListeners.remove(listener)
    }

    /**
     * Posts a single deferred invalidation outside the draw phase when the source records
     * content for the very first time, so sibling overlays that drew before the source
     * catch up without creating continuous draw-loop invalidation.
     */
    internal fun notifyFirstRecordDeferred() {
        if (initialNotifyPosted || invalidationListeners.isEmpty()) return
        initialNotifyPosted = true
        mainHandler.post {
            for (listener in invalidationListeners) {
                listener()
            }
        }
    }
}

@Composable
fun rememberGlassBackdropState(): GlassBackdropState {
    val layer = rememberGraphicsLayer()
    val isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return remember(layer, isSupported) {
        GlassBackdropState(layer = layer, isSupported = isSupported)
    }
}

fun Modifier.glassBackdropSource(state: GlassBackdropState): Modifier {
    if (!state.isSupported) return this
    return this
        .onGloballyPositioned { coordinates ->
            if (coordinates.isAttached) {
                val pos = coordinates.positionInRoot()
                if (state.sourcePositionInRoot != pos) {
                    state.sourcePositionInRoot = pos
                }
            }
        }
        .then(GlassBackdropSourceElement(state))
}

@Composable
fun rememberGlassBackdropProvider(state: GlassBackdropState): GlassBackdropProvider? {
    if (!state.isSupported) return null
    return remember(state) {
        GlassBackdropProvider { _: Shape, radiusDp: Dp ->
            this.then(GlassBackdropOverlayElement(state = state, radiusDp = radiusDp))
        }
    }
}

private data class GlassBackdropSourceElement(
    private val state: GlassBackdropState
) : ModifierNodeElement<GlassBackdropSourceNode>() {
    override fun create(): GlassBackdropSourceNode = GlassBackdropSourceNode(state)

    override fun update(node: GlassBackdropSourceNode) {
        if (node.state !== state) {
            node.state = state
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassBackdropSource"
    }
}

private class GlassBackdropSourceNode(
    var state: GlassBackdropState
) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        val currentState = state
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()

        if (!currentState.isSupported ||
            currentState.isRecording ||
            currentState.layer.isReleased ||
            width <= 0 ||
            height <= 0
        ) {
            drawContent()
            return
        }

        val wasRecorded = currentState.hasRecordedContent
        currentState.isRecording = true
        try {
            currentState.layer.record(
                density = this,
                layoutDirection = layoutDirection,
                size = IntSize(width, height)
            ) {
                this@draw.drawContent()
            }
            currentState.hasRecordedContent = true
        } finally {
            currentState.isRecording = false
        }

        drawLayer(currentState.layer)
        if (!wasRecorded && currentState.hasRecordedContent) {
            currentState.notifyFirstRecordDeferred()
        }
    }
}

private data class GlassBackdropOverlayElement(
    private val state: GlassBackdropState,
    private val radiusDp: Dp
) : ModifierNodeElement<GlassBackdropOverlayNode>() {
    override fun create(): GlassBackdropOverlayNode =
        GlassBackdropOverlayNode(state = state, radiusDp = radiusDp)

    override fun update(node: GlassBackdropOverlayNode) {
        val previousState = node.state
        val changed = previousState !== state || node.radiusDp != radiusDp
        node.state = state
        node.radiusDp = radiusDp
        if (previousState !== state) {
            node.onStateChanged(previousState)
        }
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassBackdropOverlay"
        properties["radiusDp"] = radiusDp
    }
}

private class GlassBackdropOverlayNode(
    var state: GlassBackdropState,
    var radiusDp: Dp
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var graphicsContext: GraphicsContext? = null
    private var overlayLayer: GraphicsLayer? = null
    private var overlayPositionInRoot: Offset = Offset.Zero
    private var lastRadiusPx: Float = -1f
    private val sourceInvalidationListener: () -> Unit = {
        if (isAttached) {
            invalidateDraw()
        }
    }

    override fun onAttach() {
        if (!state.isSupported) return
        state.addInvalidationListener(sourceInvalidationListener)
        lastRadiusPx = -1f
    }

    override fun onDetach() {
        state.removeInvalidationListener(sourceInvalidationListener)
        val layer = overlayLayer
        overlayLayer = null
        if (layer != null) {
            graphicsContext?.releaseGraphicsLayer(layer)
        }
        graphicsContext = null
        lastRadiusPx = -1f
    }

    fun onStateChanged(previousState: GlassBackdropState) {
        if (isAttached) {
            previousState.removeInvalidationListener(sourceInvalidationListener)
            state.addInvalidationListener(sourceInvalidationListener)
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val pos = coordinates.positionInRoot()
        if (overlayPositionInRoot != pos) {
            overlayPositionInRoot = pos
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val currentState = state
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !currentState.isSupported ||
            currentState.layer.isReleased ||
            currentState.isRecording ||
            !currentState.hasRecordedContent ||
            currentState.layer.size.width <= 0 ||
            currentState.layer.size.height <= 0 ||
            width <= 0 ||
            height <= 0
        ) {
            drawContent()
            return
        }

        val context = currentValueOf(LocalGraphicsContext)
        val layer = if (context !== graphicsContext || overlayLayer == null || overlayLayer?.isReleased == true) {
            overlayLayer?.let { old -> graphicsContext?.releaseGraphicsLayer(old) }
            graphicsContext = context
            lastRadiusPx = -1f
            context.createGraphicsLayer().apply {
                clip = true
            }.also { overlayLayer = it }
        } else {
            overlayLayer!!
        }

        val radiusPx = radiusDp.toPx().coerceIn(0f, 150f)
        if (radiusPx != lastRadiusPx) {
            lastRadiusPx = radiusPx
            layer.renderEffect = if (radiusPx > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                createBlurRenderEffect(radiusPx)
            } else {
                null
            }
        }

        val sourcePos = currentState.sourcePositionInRoot
        val dx = sourcePos.x - overlayPositionInRoot.x
        val dy = sourcePos.y - overlayPositionInRoot.y

        layer.record(
            density = this,
            layoutDirection = layoutDirection,
            size = IntSize(width, height)
        ) {
            translate(left = dx, top = dy) {
                drawLayer(currentState.layer)
            }
        }

        drawLayer(layer)
        drawContent()
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createBlurRenderEffect(radiusPx: Float) =
    AndroidRenderEffect.createBlurEffect(
        radiusPx,
        radiusPx,
        Shader.TileMode.CLAMP
    ).asComposeRenderEffect()
