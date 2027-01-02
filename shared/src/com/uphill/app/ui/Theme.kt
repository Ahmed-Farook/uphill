package com.uphill.app.ui

import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.ThemeMode
import com.uphill.app.scene.Frame
import com.uphill.app.scene.SceneAnimator
import com.uphill.app.scene.SceneModel
import com.uphill.app.scene.SceneRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- tokens

/**
 * Everything takes its colour from the scene: the brown of the hill, the amber of the sun, and paper.
 * The page is tinted and what lies on it is lighter, so nothing needs a border.
 */
@Immutable
data class Palette(
    val bg: Color,
    /** A card on the page. */
    val surface: Color,
    /** A button or a field on a card. */
    val surfaceStrong: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val divider: Color,
    val primary: Color,
    val onPrimary: Color,
    /** The one dark card of a screen, for what matters now. */
    val hero: Color,
    val onHero: Color,
    val heroSoft: Color,
    val heroTrack: Color,
    val accent: Color = Color(0xFFF2A33A),
    /** The accent where it has to be read. */
    val accentText: Color,
    val dark: Boolean,
    /** For what can't be taken back. */
    val danger: Color = if (dark) Color(0xFFFFB4A6) else Color(0xFFB3261E),
    val dangerSoft: Color = if (dark) Color(0xFF552019) else Color(0xFFFBDDD6),
) {
    /** The part of a progress bar still to go, on the page. */
    val track get() = lerp(bg, textSecondary, 0.2f)

    /** A button that should stand out from the choices around it, without being the main one. */
    val warm get() = lerp(surface, accent, if (dark) 0.24f else 0.32f)
}

private val Light = Palette(
    bg = Color(0xFFF2E6D8), surface = Color(0xFFFFFBF5), surfaceStrong = Color(0xFFF2E6D8),
    text = Color(0xFF2A160C), textSecondary = Color(0xFF735C4B), textTertiary = Color(0xFFA48D7B),
    divider = Color(0xFFEFE3D5), primary = Color(0xFF3A1C0E), onPrimary = Color(0xFFFFF6EA),
    hero = Color(0xFF3A1C0E), onHero = Color(0xFFFFF6EA), heroSoft = Color(0xFFCDB29C), heroTrack = Color(0xFF6A4633),
    accentText = Color(0xFF9A5208), dark = false,
)

private val Dark = Palette(
    bg = Color(0xFF150D08), surface = Color(0xFF251912), surfaceStrong = Color(0xFF38281E),
    text = Color(0xFFF7EBDD), textSecondary = Color(0xFFB39C89), textTertiary = Color(0xFF87705F),
    divider = Color(0xFF35261C), primary = Color(0xFFF2A33A), onPrimary = Color(0xFF2A160C),
    hero = Color(0xFF4B2A17), onHero = Color(0xFFFFF6EA), heroSoft = Color(0xFFD3B9A4), heroTrack = Color(0xFF77533D),
    accentText = Color(0xFFF2A33A), dark = true,
)

val LocalPalette = staticCompositionLocalOf { Light }

val P: Palette @Composable get() = LocalPalette.current

@Immutable
data class TypeScale(
    val display: TextStyle, val title: TextStyle, val body: TextStyle,
    val caption: TextStyle, val small: TextStyle, val label: TextStyle,
)

private val PhoneType = TypeScale(
    display = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.7).sp, lineHeight = 38.sp),
    title = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal),
    caption = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    label = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
)

private val DesktopType = TypeScale(
    display = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.6).sp, lineHeight = 34.sp),
    title = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    body = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
    caption = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
)

/** Sizes that depend on whether a finger or a pointer is doing the pressing. */
@Immutable
data class Metrics(
    val desktop: Boolean,
    val button: Dp, val segment: Dp, val field: Dp, val fieldButton: Dp,
    val check: Dp, val hit: Dp, val rowPadding: Dp, val corner: Dp,
) {
    /** Where a task's text starts within its card. */
    val textStart: Dp get() = 18.dp + check + 14.dp
}

private val PhoneMetrics = Metrics(
    desktop = false, button = 52.dp, segment = 40.dp, field = 56.dp, fieldButton = 40.dp,
    check = 24.dp, hit = 44.dp, rowPadding = 11.dp, corner = 14.dp,
)

private val DesktopMetrics = Metrics(
    desktop = true, button = 40.dp, segment = 32.dp, field = 46.dp, fieldButton = 32.dp,
    check = 21.dp, hit = 34.dp, rowPadding = 9.dp, corner = 12.dp,
)

private val LocalType = staticCompositionLocalOf { PhoneType }
private val LocalMetrics = staticCompositionLocalOf { PhoneMetrics }

val Type: TypeScale @Composable get() = LocalType.current
val M: Metrics @Composable get() = LocalMetrics.current

/** [desktop] swaps in pointer-sized controls, smaller type, and hover shading instead of ripples. */
@Composable
fun UphillTheme(mode: ThemeMode = ThemeMode.SYSTEM, desktop: Boolean = false, content: @Composable () -> Unit) {
    val dark = if (mode == ThemeMode.SYSTEM) isSystemInDarkTheme() else mode == ThemeMode.DARK
    val palette = if (dark) Dark else Light
    val scheme = if (palette.dark) {
        darkColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    } else {
        lightColorScheme(primary = palette.primary, onPrimary = palette.onPrimary, background = palette.bg, surface = palette.bg, onSurface = palette.text)
    }
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalType provides if (desktop) DesktopType else PhoneType,
        LocalMetrics provides if (desktop) DesktopMetrics else PhoneMetrics,
    ) {
        MaterialTheme(colorScheme = scheme) {
            if (desktop) CompositionLocalProvider(LocalIndication provides HoverShade, content = content) else content()
        }
    }
}

/** Shades a control lightly under the pointer and a little more while pressed. */
private object HoverShade : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
        private val alpha = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                var hovers = 0
                var presses = 0
                var focuses = 0
                source.interactions.collect { i ->
                    when (i) {
                        is HoverInteraction.Enter -> hovers++
                        is HoverInteraction.Exit -> hovers--
                        is PressInteraction.Press -> presses++
                        is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                        is FocusInteraction.Focus -> focuses++
                        is FocusInteraction.Unfocus -> focuses--
                    }
                    val to = if (presses > 0) 0.18f else if (focuses > 0) 0.14f else if (hovers > 0) 0.08f else 0f
                    launch { alpha.animateTo(to, tween(120)) }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            // Mid-grey shows on black, white and every grey in between.
            if (alpha.value > 0f) drawRect(Color(0xFF808080), alpha = alpha.value)
        }
    }
}

// ---------------------------------------------------------------- icons (Material Symbols paths, Apache 2.0)

private fun icon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
        .build()

private fun line(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

object Icons {
    val Repeat = line("repeat", "M16.5,3.5l3,3 -3,3M19.2,6.5H8a3.5,3.5 0 0,0 -3.5,3.5v1.2M7.5,20.5l-3,-3 3,-3M4.8,17.5H16a3.5,3.5 0 0,0 3.5,-3.5v-1.2")
    val Later = line("later", "M4.5,12h14.5M13.2,6.2l5.8,5.8 -5.8,5.8")
    val Sooner = line("sooner", "M19.5,12H5M10.8,6.2L5,12l5.8,5.8")
    val Skip = line("skip", "M6,6.2l8,5.8 -8,5.8zM18,6.2v11.6")
    val Bin = line("bin", "M4.8,6.8h14.4M9.3,6.6V5a1.2,1.2 0 0,1 1.2,-1.2h3a1.2,1.2 0 0,1 1.2,1.2v1.6M6.6,7l0.7,11.6a1.6,1.6 0 0,0 1.6,1.5h6.2a1.6,1.6 0 0,0 1.6,-1.5L17.4,7M10.3,10.8v5.4M13.7,10.8v5.4")
    val Home = icon("home", "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z")
    val Timer = icon(
        "timer",
        "M15,1H9v2h6V1zM11,14h2V8h-2v6zM19.03,7.39l1.42,-1.42c-0.43,-0.51 -0.9,-0.99 -1.41,-1.41l-1.42,1.42C16.07,4.74 14.12,4 12,4c-4.97,0 -9,4.03 -9,9s4.02,9 9,9 9,-4.03 9,-9c0,-2.12 -0.74,-4.07 -1.97,-5.61zM12,20c-3.87,0 -7,-3.13 -7,-7s3.13,-7 7,-7 7,3.13 7,7 -3.13,7 -7,7z",
    )
    val Tune = icon(
        "tune",
        "M3,17v2h6v-2L3,17zM3,5v2h10L13,5L3,5zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2L3,11v2h4v2h2L9,9L7,9zM21,13v-2L11,11v2h10zM15,9h2L17,7h4L21,5h-4L17,3h-2v6z",
    )
    val HomeLine = line("home_line", "M4,11.2L12,4.5l8,6.7V19a1.5,1.5 0 0,1 -1.5,1.5h-13A1.5,1.5 0 0,1 4,19z")
    val TimerLine = line("timer_line", "M4.4,13.2a7.6,7.6 0 1,0 15.2,0a7.6,7.6 0 1,0 -15.2,0M12,9v4.2M9.6,2.8h4.8")
    val FlagLine = line("flag_line", "M6,21V4M6,4.6h11.6l-2.3,4 2.3,4H6")
    val HomeFull = icon("home_full", "M3.3,10.6a1,1 0 0,1 0.36,-0.77l7.7,-6.4a1,1 0 0,1 1.28,0l7.7,6.4a1,1 0 0,1 0.36,0.77V19a2.2,2.2 0 0,1 -2.2,2.2h-13A2.2,2.2 0 0,1 3.3,19z")
    val FlagFull = icon("flag_full", "M6,3.1c0.5,0 0.9,0.3 0.9,0.75h10.9c0.7,0 1.1,0.7 0.77,1.3L16.5,8.6l2.07,3.5c0.34,0.6 -0.08,1.3 -0.77,1.3H6.9V21a0.9,0.9 0 0,1 -1.8,0V4c0,-0.5 0.4,-0.9 0.9,-0.9z")
    val TimerFull = ImageVector.Builder("timer_full", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString("M9.6,2h4.8a0.85,0.85 0 0,1 0,1.7H9.6a0.85,0.85 0 0,1 0,-1.7zM12,4.8a8.4,8.4 0 1,1 0,16.8 8.4,8.4 0 0,1 0,-16.8zM12,8.1a0.9,0.9 0 0,0 -0.9,0.9v4.2a0.9,0.9 0 0,0 1.8,0V9a0.9,0.9 0 0,0 -0.9,-0.9z").toNodes(),
        pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black),
    ).build()
    val Options = line("options", "M4,7.5h8.9M17.5,7.5H20M4,16.5h2.5M11.1,16.5H20M12.9,7.5a2.3,2.3 0 1,0 4.6,0a2.3,2.3 0 1,0 -4.6,0M6.5,16.5a2.3,2.3 0 1,0 4.6,0a2.3,2.3 0 1,0 -4.6,0")
    val Cup = line("cup", "M5,8.6h11v6.1a4.6,4.6 0 0,1 -4.6,4.6H9.6A4.6,4.6 0 0,1 5,14.7zM16,10.3h1.3a2.5,2.5 0 0,1 0,5H16M8.4,3.2v2.3M12.6,3.2v2.3")
    val Check = icon("check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val Close = icon("close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
    val Add = icon("add", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val More = icon("more", "M6,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM18,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z")
    val Back = icon("back", "M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z")
    val Forward = icon("forward", "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z")
    val Flag = icon("flag", "M14.4,6L14,4H5v17h2v-7h5.6l0.4,2h7V6z")
    val Play = icon("play", "M8,5v14l11,-7z")
}

// ---------------------------------------------------------------- scene

/**
 * The live scene, filling whatever space it is given. It animates on its own: when a task is checked
 * off the boulder is pushed to its new place; then it rests and only refreshes the light.
 */
@Composable
fun SceneView(state: AppState, modifier: Modifier = Modifier, hour: Float? = null) {
    // A given hour shows the scene in that light, whatever the clock says.
    fun target() = SceneModel.target(state).let { if (hour == null) it else it.copy(hour = hour, lamp = false) }
    val renderer = remember { SceneRenderer() }
    val animator = remember { SceneAnimator() }
    // Draw the first frame straight away rather than waiting for the animation loop.
    var frame by remember { mutableStateOf<Frame?>(animator.step(target(), 0f).first) }
    LaunchedEffect(state, hour) {
        var last = 0L
        while (true) {
            val t = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
            last = t
            val target = target()
            val (f, animating) = animator.step(target, dt)
            val moved = f.progress != frame?.progress
            frame = f
            if (!animating) {
                delay(30_000)
                last = 0L
            } else if (target.focusing && !moved) {
                delay(33)
            }
        }
    }
    Canvas(modifier.background(Color(0xFF140803)).clipToBounds()) {
        val f = frame ?: return@Canvas
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, f) }
    }
}

/** The scene as a rounded hero card. */
@Composable
fun SceneCard(state: AppState, modifier: Modifier = Modifier, hour: Float? = null, overlay: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.clip(RoundedCornerShape(CARD_CORNER))) {
        SceneView(state, Modifier.matchParentSize(), hour)
        overlay()
    }
}

// ---------------------------------------------------------------- what things lie on

val CARD_CORNER = 26.dp

/** What a control lies on decides its colours: the tinted page, a light card, or the dark one. */
enum class Ground { PAGE, CARD, HERO }

val LocalGround = staticCompositionLocalOf { Ground.PAGE }

/** The fill of buttons and fields that don't stand out. */
val well: Color @Composable get() = when (LocalGround.current) { Ground.PAGE -> P.surface; Ground.CARD -> P.surfaceStrong; Ground.HERO -> P.onHero.copy(alpha = 0.1f) }
val ink: Color @Composable get() = if (LocalGround.current == Ground.HERO) P.onHero else P.text
val softInk: Color @Composable get() = if (LocalGround.current == Ground.HERO) P.heroSoft else P.textSecondary
private val strong: Color @Composable get() = if (LocalGround.current == Ground.HERO) P.onHero else P.primary
private val onStrong: Color @Composable get() = if (LocalGround.current == Ground.HERO) P.hero else P.onPrimary

@Composable
fun On(ground: Ground, content: @Composable () -> Unit) = CompositionLocalProvider(LocalGround provides ground, content = content)

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(18.dp), content: @Composable ColumnScope.() -> Unit) = On(Ground.CARD) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(CARD_CORNER)).background(P.surface).padding(padding), content = content)
}

/** The one dark card of a screen. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = On(Ground.HERO) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(CARD_CORNER)).background(P.hero), content = content)
}

/** Several rows in one card, each with a thin line above it; the first one's is out of sight. */
@Composable
fun Rows(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(modifier, PaddingValues(0.dp)) {
    Column(Modifier.offset(y = (-1).dp), content = content)
}

@Composable
fun Modifier.lineAbove(): Modifier {
    val color = P.divider
    return drawBehind { drawRect(color, Offset(18.dp.toPx(), 0f), Size(size.width - 36.dp.toPx(), 1.dp.toPx())) }
}

/** One row of [Rows]. */
@Composable
fun LineRow(title: String, modifier: Modifier = Modifier, note: String? = null, trailing: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().lineAbove().then(modifier).heightIn(min = if (M.desktop) 46.dp else 56.dp).padding(horizontal = 18.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.body, color = P.text)
        if (note != null) Text(note, style = Type.caption, color = P.textSecondary)
    }
    trailing()
}

@Composable
fun ValueRow(title: String, value: String) = LineRow(title) { Text(value, style = Type.body, color = P.textSecondary) }

/** A row with what is chosen now, which unfolds to change it. [about] explains it, only there. */
@Composable
fun Fold(title: String, value: String = "", about: String? = null, note: String? = null, startOpen: Boolean = false, edges: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    LaunchedEffect(startOpen) { if (startOpen) open = true }
    Column {
        LineRow(title, Modifier.clickable(role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "Open" else "Closed" }, note) {
            if (value.isNotEmpty()) Text(value, style = Type.body, color = P.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 190.dp))
            Icon(Icons.Forward, null, tint = P.textTertiary, modifier = Modifier.size(20.dp).rotate(animateFloatAsState(if (open) 90f else 0f, tween(160)).value))
        }
        AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(horizontal = if (edges) 18.dp else 0.dp).padding(top = 4.dp, bottom = 18.dp)) {
                content()
                if (about != null) Text(about, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = if (edges) 0.dp else 18.dp).padding(top = 12.dp))
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) = LineRow(title, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
    val place by animateFloatAsState(if (on) 1f else 0f, tween(160))
    Box(Modifier.size(46.dp, 28.dp).clip(CircleShape).background(if (on) P.primary else P.textTertiary).padding(3.dp)) {
        Box(Modifier.offset(x = 18.dp * place).size(22.dp).clip(CircleShape).background(if (on) P.onPrimary else P.surface))
    }
}

/** A round button on the page, for what belongs to the whole screen. */
@Composable
fun RoundButton(icon: ImageVector, label: String, filled: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(if (M.desktop) 40.dp else 46.dp).clip(CircleShape).background(if (filled) P.primary else P.surface).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(icon, label, tint = if (filled) P.onPrimary else P.text, modifier = Modifier.size(if (M.desktop) 19.dp else 22.dp)) }

// ---------------------------------------------------------------- components

/** The name of a screen, and in the same size but softer the one thing to know about it. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, beside: String? = null, trailing: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = if (M.desktop) 18.dp else 14.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Row(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = Type.display, color = P.text, modifier = Modifier.alignByBaseline())
                if (beside != null) {
                    // Half a date would be wrong, so large letters on a small phone leave it out.
                    var cut by remember(beside) { mutableStateOf(false) }
                    Text(
                        beside, style = Type.body, color = P.textSecondary, maxLines = 1, onTextLayout = { cut = it.hasVisualOverflow },
                        modifier = Modifier.padding(start = 10.dp).alignByBaseline().alpha(if (cut) 0f else 1f),
                    )
                }
            }
            trailing()
        }
        // Under the buttons, where it has the whole width.
        if (subtitle != null) Text(subtitle, style = Type.display.copy(fontWeight = FontWeight.Light), color = P.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The small heading of a card. */
@Composable
fun SectionTitle(title: String, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = P.text, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary)
    }
}

/** Full-width primary button. */
@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(M.button)
            .clip(CircleShape)
            .background(if (enabled) strong else well)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = if (enabled) onStrong else softInk)
    }
}

@Composable
fun SecondaryButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(M.button).clip(CircleShape).background(well).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** A small pill button, for actions inside rows and banners. */
@Composable
fun PillButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = Type.label.copy(fontWeight = FontWeight.SemiBold),
        color = if (primary) onStrong else ink,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (primary) strong else well)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (M.desktop) 7.dp else 10.dp),
    )
}

/** Buttons side by side over the whole width, each at least as wide as its words; those that don't fit go on a line of their own. */
@Composable
fun FilledRows(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Layout(content, modifier.fillMaxWidth()) { buttons, limits ->
    val gap = 8.dp.roundToPx()
    val width = limits.maxWidth
    val needs = buttons.map { it.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width) }
    val lines = mutableListOf<MutableList<Int>>()
    buttons.indices.forEach { i ->
        val line = lines.lastOrNull()
        if (line != null && line.sumOf { needs[it] + gap } + needs[i] <= width) line += i else lines += mutableListOf(i)
    }
    val placed = lines.map { line ->
        val spare = (width - line.sumOf { needs[it] } - gap * (line.size - 1)) / line.size
        line.map { i -> buttons[i].measure(Constraints.fixedWidth(needs[i] + spare)) }
    }
    layout(width, placed.sumOf { line -> line.maxOf { it.height } } + gap * (placed.size - 1).coerceAtLeast(0)) {
        var y = 0
        placed.forEach { line ->
            var x = 0
            line.forEach { it.placeRelative(x, y); x += it.width + gap }
            y += line.maxOf { it.height } + gap
        }
    }
}

/** What can be done with a task as a whole: wider than the choices above it, and in a color of its own. */
@Composable
fun ActionButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.height(if (M.desktop) 38.dp else 50.dp).clip(CircleShape).background(P.warm).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
) {
    Icon(icon, null, tint = P.text, modifier = Modifier.size(18.dp))
    Text(label, style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = P.text, maxLines = 1)
}

/** Like [PillButton], for deleting: red, so it is found at a glance. */
@Composable
fun DangerButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.height(if (M.desktop) 38.dp else 50.dp).clip(CircleShape).background(P.dangerSoft).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
) {
    Icon(Icons.Bin, null, tint = P.danger, modifier = Modifier.size(17.dp))
    Text(label, style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = P.danger, maxLines = 1)
}

/** The foot of a picture turns into [color], what it lies on. Later in light colors, where it would look like fog. */
@Composable
fun Modifier.meltInto(color: Color): Modifier {
    val from = if (color.luminance() > 0.5f) 0.8f else 0.66f
    return drawWithContent {
        drawContent()
        // In small steps and slow at both ends, so that no line shows where it begins.
        val stops = (0..10).map { i -> val t = i / 10f; from + (1 - from) * t to color.copy(alpha = t * t * (3 - 2 * t)) }
        drawRect(Brush.verticalGradient(*stops.toTypedArray()))
        drawRect(color, Offset(0f, size.height - 1f), Size(size.width, 2f))
    }
}

/** A few choices side by side, each a pill; longer words get more of the room. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(label(o).length + 4f)
                    .height(M.segment)
                    .clip(CircleShape)
                    .background(animateColorAsState(if (on) strong else well, tween(140)).value)
                    .selectable(on, role = Role.RadioButton) { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = Type.label.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) onStrong else ink, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun IconBadge(icon: ImageVector, filled: Boolean, size: Dp = 40.dp, description: String? = null, onClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) strong else well)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (filled) onStrong else ink, modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/** For labels that share one line with others: very large text stops growing at [most], or the last would be cut off. */
@Composable
fun AtMost(most: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(most)), content = content)
}
