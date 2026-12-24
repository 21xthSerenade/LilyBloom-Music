package com.lilybloom.music.ui.components.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.Choreographer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * LilyBloom's own liquid glass engine.
 *
 * A source records its content once into a [GraphicsLayer]. Each glass
 * surface crops only its own neighbourhood from that recording, at a
 * governor-chosen fraction of full resolution, and runs one AGSL stage over
 * the crop: blur taps, convex edge lensing, chromatic edge split and
 * vibrancy all read the same input shader. Nothing here samples the screen,
 * and no surface ever records the whole page for itself.
 */
@Stable
interface GlassBackdrop {
    val contentVersion: Long
    fun DrawScope.drawInto(coordinates: LayoutCoordinates?)
}

@Stable
class LayerGlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
    internal var onDraw: ContentDrawScope.() -> Unit,
) : GlassBackdrop {
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null)
    private var version by mutableLongStateOf(0L)
    override val contentVersion: Long get() = version

    internal fun recorded() {
        version++
    }

    override fun DrawScope.drawInto(coordinates: LayoutCoordinates?) {
        val source = this@LayerGlassBackdrop.coordinates?.takeIf { it.isAttached } ?: return
        val target = coordinates ?: return
        val offset = runCatching { source.localPositionOf(target) }
            .getOrElse { target.positionInWindow() - source.positionInWindow() }
        translate(-offset.x, -offset.y) { drawLayer(layer) }
    }
}

@Composable
fun rememberLayerGlassBackdrop(
    onDraw: ContentDrawScope.() -> Unit = { drawContent() },
): LayerGlassBackdrop {
    val layer = rememberGraphicsLayer()
    val backdrop = remember(layer) { LayerGlassBackdrop(layer, onDraw) }
    androidx.compose.runtime.SideEffect { backdrop.onDraw = onDraw }
    return backdrop
}

/** Records this content as what [backdrop] surfaces sample. */
fun Modifier.glassSource(backdrop: LayerGlassBackdrop): Modifier = this
    .onGloballyPositioned { if (it.isAttached) backdrop.coordinates = it }
    .drawWithContent {
        if (size.width < 1f || size.height < 1f) {
            drawContent()
            return@drawWithContent
        }
        backdrop.layer.record(density = this, layoutDirection = layoutDirection, size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
            backdrop.onDraw(this@drawWithContent)
        }
        backdrop.recorded()
        drawLayer(backdrop.layer)
    }

/** A still of its source, for panels that open over a settled page. */
@Stable
class SnapshotGlassBackdrop internal constructor() : GlassBackdrop {
    internal var image: ImageBitmap? by mutableStateOf(null)
    internal var sourceCoordinates: LayoutCoordinates? = null
    internal var requests by mutableIntStateOf(0)
    internal var handled = 0
    internal var generation = 0
    private var version by mutableLongStateOf(0L)
    override val contentVersion: Long get() = version
    val hasStill: Boolean get() = image != null

    fun capture() {
        requests++
    }

    fun release() {
        image = null
        generation++
        version++
    }

    internal fun landed(still: ImageBitmap) {
        image = still
        version++
    }

    override fun DrawScope.drawInto(coordinates: LayoutCoordinates?) {
        val still = image ?: return
        val source = sourceCoordinates?.takeIf { it.isAttached } ?: return
        val target = coordinates ?: return
        val offset = runCatching { source.localPositionOf(target) }
            .getOrElse { target.positionInWindow() - source.positionInWindow() }
        withTransform({
            translate(-offset.x, -offset.y)
            scale(1f / SNAPSHOT_SCALE, pivot = Offset.Zero)
        }) {
            drawImage(still)
        }
    }

    private companion object {
        const val SNAPSHOT_SCALE = 0.25f
    }
}

@Composable
fun rememberSnapshotGlassBackdrop(): SnapshotGlassBackdrop = remember { SnapshotGlassBackdrop() }

@Composable
fun Modifier.snapshotGlassSource(
    backdrop: SnapshotGlassBackdrop,
    floor: Color = Color.Transparent,
): Modifier {
    val graphicsContext = LocalGraphicsContext.current
    val scope = rememberCoroutineScope()
    return this
        .onGloballyPositioned { backdrop.sourceCoordinates = it }
        .drawWithContent {
            drawContent()
            val request = backdrop.requests
            if (request == backdrop.handled || size.width < 1f || size.height < 1f) {
                return@drawWithContent
            }
            backdrop.handled = request
            val scale = 0.25f
            val layer = graphicsContext.createGraphicsLayer()
            layer.record(
                density = this,
                layoutDirection = layoutDirection,
                size = IntSize(
                    (size.width * scale).roundToInt().coerceAtLeast(1),
                    (size.height * scale).roundToInt().coerceAtLeast(1),
                ),
            ) {
                drawRect(floor)
                scale(scale, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
            }
            val generation = backdrop.generation
            scope.launch {
                try {
                    val still = layer.toImageBitmap()
                    if (backdrop.handled == request && backdrop.generation == generation) {
                        backdrop.landed(still)
                    }
                } finally {
                    graphicsContext.releaseGraphicsLayer(layer)
                }
            }
        }
}

/** Several recordings read as one backdrop, bottom first, with an optional fill between. */
@Stable
class CombinedGlassBackdrop(
    private val layers: List<GlassBackdrop>,
    private val fillAfterFirst: (() -> Color)? = null,
    private val fillAfterIndex: Int = 1,
) : GlassBackdrop {
    override val contentVersion: Long get() = layers.sumOf { it.contentVersion }

    override fun DrawScope.drawInto(coordinates: LayoutCoordinates?) {
        layers.forEachIndexed { index, layer ->
            with(layer) { drawInto(coordinates) }
            if (index == fillAfterIndex) {
                val fill = fillAfterFirst?.invoke()
                if (fill != null && fill.alpha > 0f) {
                    drawRect(
                        color = fill,
                        topLeft = Offset(-size.width, -size.height),
                        size = Size(size.width * 3f, size.height * 3f),
                    )
                }
            }
        }
    }
}

/**
 * Frame-driven quality governor. While any glass surface is composed it
 * watches vsync intervals: sustained long frames step the crop resolution
 * and blur down, sustained clean frames step back up. It never turns glass
 * off; a heavy phone simply gets lighter glass.
 */
object GlassGovernor {
    /** 0 lightest, 2 fullest. */
    private val _quality = MutableStateFlow(1)
    val quality: StateFlow<Int> = _quality.asStateFlow()

    private var surfaces = 0
    private var lastFrameNanos = 0L
    private var slowFrames = 0
    private var cleanFrames = 0
    private var scrollUntilNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (surfaces <= 0) {
                lastFrameNanos = 0L
                return
            }
            val previous = lastFrameNanos
            lastFrameNanos = frameTimeNanos
            if (previous > 0L) {
                val intervalMs = (frameTimeNanos - previous) / 1_000_000f
                val scrolling = frameTimeNanos < scrollUntilNanos
                when {
                    intervalMs > 26f -> {
                        slowFrames++
                        cleanFrames = 0
                        if (slowFrames >= 8 && _quality.value > 0) {
                            _quality.value--
                            slowFrames = 0
                        }
                    }
                    intervalMs < 18f && !scrolling -> {
                        cleanFrames++
                        slowFrames = 0
                        if (cleanFrames >= 240 && _quality.value < 2) {
                            _quality.value++
                            cleanFrames = 0
                        }
                    }
                    else -> {
                        slowFrames = 0
                        cleanFrames = 0
                    }
                }
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun surfaceEntered() {
        surfaces++
        if (surfaces == 1) {
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    fun surfaceLeft() {
        surfaces = (surfaces - 1).coerceAtLeast(0)
    }

    /** Scrolling holds quality where it is instead of chasing it upward. */
    fun reportScroll() {
        scrollUntilNanos = System.nanoTime() + 350_000_000L
    }

    internal fun cropScale(weakTier: Boolean, frost: Boolean): Float = when {
        frost && weakTier -> 0.07f
        frost -> 0.10f
        weakTier -> when (_quality.value) {
            0 -> 0.06f
            1 -> 0.08f
            else -> 0.10f
        }
        else -> when (_quality.value) {
            0 -> 0.08f
            1 -> 0.12f
            else -> 0.16f
        }
    }

    internal fun blurDp(weakTier: Boolean, frost: Boolean): Float = when {
        frost && weakTier -> 12f
        frost -> 16f
        weakTier -> when (_quality.value) {
            0 -> 4f
            1 -> 6f
            else -> 8f
        }
        else -> when (_quality.value) {
            0 -> 5f
            1 -> 8f
            else -> 10f
        }
    }
}

@Composable
internal fun rememberGlassGovernorSurface() {
    DisposableEffect(Unit) {
        GlassGovernor.surfaceEntered()
        onDispose { GlassGovernor.surfaceLeft() }
    }
}

private const val GLASS_AGSL = """
uniform shader content;
uniform float2 surfaceSize;
uniform float cornerRadius;
uniform float blurRadius;
uniform float lensAmount;
uniform float lensDepth;
uniform float chromatic;
uniform float saturation;
uniform float rimStrength;

float roundedBoxSdf(float2 p, float2 halfSize, float radius) {
    float2 q = abs(p) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

half4 sampleBlur(float2 coord) {
    float r = blurRadius;
    half4 sum = content.eval(coord) * 0.24;
    sum += content.eval(coord + float2(r, 0.0)) * 0.12;
    sum += content.eval(coord - float2(r, 0.0)) * 0.12;
    sum += content.eval(coord + float2(0.0, r)) * 0.12;
    sum += content.eval(coord - float2(0.0, r)) * 0.12;
    float d = r * 0.7071;
    sum += content.eval(coord + float2(d, d)) * 0.07;
    sum += content.eval(coord + float2(-d, d)) * 0.07;
    sum += content.eval(coord + float2(d, -d)) * 0.07;
    sum += content.eval(coord + float2(-d, -d)) * 0.07;
    return sum;
}

half4 main(float2 coord) {
    float2 halfSize = surfaceSize * 0.5;
    float2 p = coord - halfSize;
    float radius = min(cornerRadius, min(halfSize.x, halfSize.y));
    float sdf = roundedBoxSdf(p, halfSize, radius);
    float edge = smoothstep(-lensDepth, 0.0, sdf);
    float2 grad = float2(
        roundedBoxSdf(p + float2(1.0, 0.0), halfSize, radius) -
            roundedBoxSdf(p - float2(1.0, 0.0), halfSize, radius),
        roundedBoxSdf(p + float2(0.0, 1.0), halfSize, radius) -
            roundedBoxSdf(p - float2(0.0, 1.0), halfSize, radius));
    float2 normal = grad / max(length(grad), 0.001);
    float bend = edge * edge * lensAmount;
    float2 bent = coord - normal * bend;
    float split = edge * chromatic;
    half4 blurred = sampleBlur(bent);
    half r = sampleBlur(bent + normal * split).r;
    half b = sampleBlur(bent - normal * split).b;
    half4 color = half4(r, blurred.g, b, blurred.a);
    half luma = dot(color.rgb, half3(0.299, 0.587, 0.114));
    color.rgb = mix(half3(luma), color.rgb, half(saturation));
    float rim = smoothstep(-2.5, -0.5, sdf) * (1.0 - smoothstep(-0.5, 0.5, sdf));
    float sheen = clamp(0.5 - normal.y * 0.5, 0.0, 1.0);
    color.rgb += half3(rim * rimStrength * (0.35 + 0.65 * sheen));
    return color;
}
"""

/**
 * Draws [backdrop] through the one-stage glass shader inside [shape], then
 * [surfaceTint] over it, then the content. Below Android 13 the same surface
 * is a clean flat tint with a rim; the feature is never gated away.
 */
@Composable
fun Modifier.lilyGlass(
    backdrop: GlassBackdrop,
    shape: Shape,
    surfaceTint: Color,
    weakTier: Boolean,
    frost: Boolean = false,
    lensScale: Float = 1f,
    exported: LayerGlassBackdrop? = null,
): Modifier {
    rememberGlassGovernorSurface()
    val quality by GlassGovernor.quality.collectAsState()
    val cropLayer = rememberGraphicsLayer()
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(GLASS_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    return this
        .onGloballyPositioned { coordinates = it }
        .drawWithContent {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply {
                when (outline) {
                    is Outline.Rounded -> addRoundRect(outline.roundRect)
                    is Outline.Rectangle -> addRect(outline.rect)
                    is Outline.Generic -> addPath(outline.path)
                }
            }
            val cornerPx = when (outline) {
                is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                else -> size.minDimension / 2f
            }
            clipPath(path) {
                if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val scale = GlassGovernor.cropScale(weakTier, frost)
                    val margin = with(density) { 28.dp.toPx() }
                    val cropWidth = ((size.width + margin * 2f) * scale).roundToInt().coerceAtLeast(1)
                    val cropHeight = ((size.height + margin * 2f) * scale).roundToInt().coerceAtLeast(1)
                    cropLayer.record(density = this, layoutDirection = layoutDirection, size = IntSize(cropWidth, cropHeight)) {
                        scale(scale, pivot = Offset.Zero) {
                            translate(margin, margin) {
                                with(backdrop) { drawInto(coordinates) }
                            }
                        }
                    }
                    val blurPx = with(density) {
                        GlassGovernor.blurDp(weakTier, frost).dp.toPx()
                    } * scale
                    shader.setFloatUniform("surfaceSize", cropWidth.toFloat(), cropHeight.toFloat())
                    shader.setFloatUniform("cornerRadius", (cornerPx + margin) * scale)
                    shader.setFloatUniform("blurRadius", blurPx)
                    shader.setFloatUniform(
                        "lensAmount",
                        if (frost) 0f else with(density) { 14.dp.toPx() } * scale * lensScale,
                    )
                    shader.setFloatUniform(
                        "lensDepth",
                        with(density) { 22.dp.toPx() } * scale,
                    )
                    shader.setFloatUniform(
                        "chromatic",
                        if (frost) 0f else with(density) { 2.2.dp.toPx() } * scale * lensScale,
                    )
                    shader.setFloatUniform("saturation", if (frost) 1.8f else 1.45f)
                    shader.setFloatUniform("rimStrength", 0.10f)
                    cropLayer.renderEffect = RenderEffect
                        .createRuntimeShaderEffect(shader, "content")
                        .asComposeRenderEffect()
                    translate(-margin, -margin) {
                        scale(1f / scale, pivot = Offset.Zero) {
                            drawLayer(cropLayer)
                        }
                    }
                    cropLayer.renderEffect = null
                } else {
                    drawRect(surfaceTint.copy(alpha = 1f))
                }
                drawRect(surfaceTint)
                drawRainbowRim(path, alpha = if (shader != null) 0.20f else 0.10f)
            }
            if (exported != null && size.width >= 1f && size.height >= 1f) {
                exported.layer.record(
                    density = this,
                    layoutDirection = layoutDirection,
                    size = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                ) {
                    clipPath(path) {
                        with(backdrop) { drawInto(coordinates) }
                        drawRect(surfaceTint)
                    }
                }
                exported.coordinates = coordinates
                exported.recorded()
            }
            drawContent()
            // Quality is read so a governor step redraws live surfaces.
            @Suppress("UNUSED_EXPRESSION")
            quality
        }
}

/** The chromatic edge that follows a held bubble, drawn as a spectral rim. */
fun DrawScope.drawRainbowRim(path: Path, alpha: Float, widthPx: Float = 1.4f) {
    if (alpha <= 0f) return
    drawPath(
        path = path,
        brush = Brush.sweepGradient(
            colors = listOf(
                Color(0xFFFF5F6D).copy(alpha = alpha),
                Color(0xFFFFC371).copy(alpha = alpha),
                Color(0xFF7CFFB2).copy(alpha = alpha),
                Color(0xFF4FC3F7).copy(alpha = alpha),
                Color(0xFFB388FF).copy(alpha = alpha),
                Color(0xFFFF5F6D).copy(alpha = alpha),
            ),
            center = Offset(size.width / 2f, size.height / 2f),
        ),
        style = Stroke(width = widthPx),
    )
}


/** Spectral rim brush for held bubbles and slider thumbs. */
fun rainbowRimBrush(alpha: Float): Brush = Brush.sweepGradient(
    colors = listOf(
        Color(0xFFFF5F6D).copy(alpha = alpha),
        Color(0xFFFFC371).copy(alpha = alpha),
        Color(0xFF7CFFB2).copy(alpha = alpha),
        Color(0xFF4FC3F7).copy(alpha = alpha),
        Color(0xFFB388FF).copy(alpha = alpha),
        Color(0xFFFF5F6D).copy(alpha = alpha),
    ),
)
