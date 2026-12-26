package com.plainbee.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bends what lies behind a rounded shape the way a thick glass edge does: not at all in the middle, strongly at
 * the rim, with a trace of colour separation and light falling from the top left.
 */
private const val LENS = """
    uniform shader content;
    uniform float2 size;
    uniform float radius;
    uniform float rim;
    uniform float strength;
    uniform float shine;

    half4 main(float2 at) {
        float2 from = at - size / 2.0;
        float2 q = abs(from) - (size / 2.0 - radius);
        float reach = length(max(q, 0.0));
        float inside = radius - reach - min(max(q.x, q.y), 0.0);
        // The shortest way out: radial in the corners, straight along the sides.
        float2 way = reach > 0.001 ? max(q, 0.0) / reach : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
        float2 normal = way * sign(from);
        float edge = clamp(1.0 - inside / rim, 0.0, 1.0);
        float bend = 1.0 - sqrt(max(0.0, 1.0 - edge * edge));
        float2 shift = normal * bend * strength;
        half4 colour = half4(
            content.eval(at - shift * 1.12).r, content.eval(at - shift).g, content.eval(at - shift * 0.88).b, 1.0);
        float light = abs(dot(normal, normalize(float2(-0.6, -0.8))));
        return half4(colour.rgb + half3(pow(edge, 4.0) * light * shine), 1.0);
    }
"""

/** A live drawing of the content that glass lies on. */
class Backdrop(val layer: GraphicsLayer) {
    var coordinates by mutableStateOf<LayoutCoordinates?>(null)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** What the glass elements in this part of the screen lie on. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop> { error("No backdrop") }

/** Keeps a drawing of this content for the glass in front of it. That glass must not be part of the content. */
fun Modifier.recordedIn(backdrop: Backdrop, background: Color) = onGloballyPositioned { backdrop.coordinates = it }.drawWithContent {
    backdrop.layer.record {
        drawRect(background)
        this@drawWithContent.drawContent()
    }
    drawLayer(backdrop.layer)
}

/** A piece of glass over `LocalBackdrop`. Android has no such material of its own. */
@Composable
fun Glass(modifier: Modifier = Modifier, shape: CornerBasedShape = CircleShape, alignment: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit) {
    val backdrop = LocalBackdrop.current
    val isDark = isSystemInDarkTheme()
    val lens = remember { RuntimeShader(LENS) }
    var position by remember { mutableStateOf(Offset.Zero) }
    // Enough of a tint to keep labels readable over any row that passes below.
    val tint = if (isDark) Color(0xFF1B1E23).copy(alpha = 0.42f) else Color(0xFFF7F9FF).copy(alpha = 0.34f)
    val glint = Color.White.copy(alpha = if (isDark) 0.35f else 0.95f)
    val rimLight = Brush.linearGradient(listOf(glint, glint.copy(alpha = 0.08f), glint.copy(alpha = glint.alpha * 0.6f)))
    // White glass on a white row needs an outline of its own.
    val outline = Color.Black.copy(alpha = if (isDark) 0.4f else 0.1f)
    val shade = Color.Black.copy(alpha = 0.45f)
    Box(modifier.shadow(10.dp, shape, clip = false, ambientColor = shade, spotColor = shade), alignment) {
        // Only the glass is clipped: what lies on it may swell over its edge.
        Box(
            Modifier.matchParentSize().clip(shape).onGloballyPositioned { own ->
                backdrop.coordinates?.takeIf { it.isAttached }?.let { position = it.localPositionOf(own, Offset.Zero) }
            }.graphicsLayer {
                val rim = min(22.dp.toPx(), size.minDimension * 0.36f)
                lens.setFloatUniform("size", size.width, size.height)
                lens.setFloatUniform("radius", min(shape.topStart.toPx(size, this), size.minDimension / 2))
                lens.setFloatUniform("rim", rim)
                lens.setFloatUniform("strength", rim * 1.55f)
                lens.setFloatUniform("shine", if (isDark) 0.22f else 0.4f)
                val blur = RenderEffect.createBlurEffect(4.dp.toPx(), 4.dp.toPx(), Shader.TileMode.CLAMP)
                val vivid = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.9f) }), blur)
                renderEffect = RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"), vivid).asComposeRenderEffect()
                clip = true
            }.drawBehind { translate(-position.x, -position.y) { drawLayer(backdrop.layer) } },
        )
        Box(Modifier.matchParentSize().background(tint, shape).border(0.5.dp, outline, shape).padding(0.5.dp).border(1.dp, rimLight, shape))
        content()
    }
}

/** A glass button that swells under the finger. */
@Composable
fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.onSurface, content: @Composable () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val swell by animateFloatAsState(if (isPressed) 1.14f else 1f, spring(0.45f, Spring.StiffnessMediumLow), label = "swell")
    Glass(
        modifier.minimumInteractiveComponentSize().graphicsLayer {
            scaleX = swell
            scaleY = swell
        }.clickable(touches, indication = null, enabled = enabled, role = Role.Button, onClick = onClick).defaultMinSize(44.dp, 44.dp),
        alignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) tint else tint.copy(alpha = 0.38f), content = content)
    }
}

/** The text of a glass button. */
@Composable
fun ButtonLabel(text: String) = Text(text, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)

/**
 * Choices on one strip of glass. A tap chooses, and the marker can also be dragged: it follows the finger with a
 * little lag, stretches with its speed, magnifies what it passes, and pulls the strip along at the ends.
 */
@Composable
fun GlassChoice(
    count: Int, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, role: Role = Role.RadioButton,
    item: @Composable (index: Int, color: Color) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    val marker = remember { Animatable(selected.toFloat()) }
    var finger by remember { mutableFloatStateOf(selected.toFloat()) }
    var isDragged by remember { mutableStateOf(false) }
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val held by animateFloatAsState(if (isPressed || isDragged) 1f else 0f, spring(0.5f, Spring.StiffnessMediumLow), label = "held")
    val settle = spring<Float>(0.62f, 380f)
    LaunchedEffect(selected) { if (!isDragged) marker.animateTo(selected.toFloat(), settle) }

    Glass(modifier.graphicsLayer {
        val last = count - 1f
        val pull = marker.value - marker.value.coerceIn(0f, last)
        translationX = pull * 40.dp.toPx()
        scaleX = 1f + held * 0.02f + abs(pull) * 0.12f
        scaleY = 1f + held * 0.03f - abs(pull) * 0.1f
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val width = maxWidth / count
            val step = constraints.maxWidth.toFloat() / count
            val drag = rememberDraggableState { delta ->
                finger += delta / step
                // Beyond the ends it gives way less and less.
                val inside = finger.coerceIn(0f, count - 1f)
                val target = inside + (finger - inside).let { it / (1f + 2.5f * abs(it)) }
                scope.launch { marker.animateTo(target, spring(0.8f, 1200f)) }
            }
            Box(
                Modifier.width(width).fillMaxHeight().graphicsLayer {
                    val stretch = min(abs(marker.velocity) * 0.022f, 0.3f)
                    translationX = marker.value * step
                    scaleX = 1f + held * 0.1f + stretch
                    scaleY = 1f + held * 0.16f - stretch * 0.45f
                }.background(colors.primary.copy(alpha = if (isDark) 0.26f else 0.13f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = (if (isDark) 0.12f else 0.5f) + held * 0.3f), CircleShape),
            )
            Row(
                Modifier.fillMaxSize().selectableGroup().draggable(
                    drag, Orientation.Horizontal,
                    onDragStarted = {
                        isDragged = true
                        finger = marker.value
                    },
                    onDragStopped = { velocity ->
                        isDragged = false
                        // A flick carries it a little further.
                        val chosen = (finger + velocity / step * 0.08f).roundToInt().coerceIn(0, count - 1)
                        if (chosen != current) select(chosen)
                        scope.launch { marker.animateTo(chosen.toFloat(), settle) }
                    },
                ),
            ) {
                repeat(count) { index ->
                    val nearness = (1f - abs(marker.value - index)).coerceIn(0f, 1f)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(index == selected, touches, indication = null, role = role) { select(index) }
                            .graphicsLayer {
                                scaleX = 1f + nearness * held * 0.14f
                                scaleY = scaleX
                            },
                        Alignment.Center,
                    ) { item(index, lerp(colors.onSurface, colors.primary, nearness)) }
                }
            }
        }
    }
}
