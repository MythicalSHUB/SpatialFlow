package com.codetrio.spatialflow.ui.library.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 5-tone calibrated palette for SpatialFlow's Liquid Silk AGSL backdrop.
 * Keeps [deep] dark enough so white & light-tonal typography always exceeds 4.5:1 contrast.
 */
@Immutable
internal data class SpatialFluidPalette(
    val deep: Color,
    val mid: Color,
    val glow: Color,
    val secondary: Color,
    val highlight: Color
) {
    companion object {
        val Midnight = SpatialFluidPalette(
            deep = Color(0xFF0A0D14),
            mid = Color(0xFF1B2B44),
            glow = Color(0xFF4C6EF5),
            secondary = Color(0xFF281B3E),
            highlight = Color(0xFF91A7FF)
        )

        fun fromRecapTheme(theme: RecapSlideTheme): SpatialFluidPalette {
            val primaryHsl = FloatArray(3).apply { ColorUtils.colorToHSL(theme.primary.toArgb(), this) }
            val hue = primaryHsl[0]
            val sat = primaryHsl[1].coerceIn(0.45f, 0.90f)
            return SpatialFluidPalette(
                deep = Color(ColorUtils.HSLToColor(floatArrayOf(hue, (sat * 0.35f).coerceIn(0.10f, 0.30f), 0.07f))),
                mid = Color(ColorUtils.HSLToColor(floatArrayOf(hue, (sat * 0.65f).coerceIn(0.28f, 0.65f), 0.19f))),
                glow = Color(ColorUtils.HSLToColor(floatArrayOf((hue + 14f) % 360f, sat, 0.36f))),
                secondary = Color(ColorUtils.HSLToColor(floatArrayOf((hue + 322f) % 360f, (sat * 0.60f).coerceIn(0.25f, 0.60f), 0.17f))),
                highlight = theme.primary
            )
        }

        suspend fun extractFromUrl(context: Context, artworkUrl: String?, fallback: RecapSlideTheme): SpatialFluidPalette {
            if (artworkUrl.isNullOrBlank()) return fromRecapTheme(fallback)
            return withContext(Dispatchers.IO) {
                runCatching {
                    val req = ImageRequest.Builder(context)
                        .data(artworkUrl)
                        .size(160, 160)
                        .allowHardware(false)
                        .build()
                    val drawable = context.imageLoader.execute(req).drawable
                    val bmp: Bitmap = (drawable as? BitmapDrawable)?.bitmap ?: drawable?.toBitmap()
                        ?: return@withContext fromRecapTheme(fallback)
                    val palette = Palette.from(bmp).maximumColorCount(16).generate()
                    val dom = palette.getDominantColor(fallback.primary.toArgb())
                    val vib = palette.vibrantSwatch?.rgb ?: palette.getVibrantColor(dom)
                    val darkVib = palette.darkVibrantSwatch?.rgb ?: dom
                    val muted = palette.darkMutedSwatch?.rgb ?: darkVib

                    val vHsl = FloatArray(3).apply { ColorUtils.colorToHSL(vib, this) }
                    val mHsl = FloatArray(3).apply { ColorUtils.colorToHSL(muted, this) }
                    val hue = vHsl[0]
                    val sat = vHsl[1].coerceIn(0.45f, 0.92f)
                    SpatialFluidPalette(
                        deep = Color(ColorUtils.HSLToColor(floatArrayOf(hue, (sat * 0.35f).coerceIn(0.10f, 0.32f), 0.075f))),
                        mid = Color(ColorUtils.HSLToColor(floatArrayOf(hue, (sat * 0.78f).coerceIn(0.38f, 0.78f), 0.24f))),
                        glow = Color(ColorUtils.HSLToColor(floatArrayOf((hue + 22f) % 360f, sat.coerceAtLeast(0.65f), 0.48f))),
                        secondary = Color(ColorUtils.HSLToColor(floatArrayOf(mHsl[0], (mHsl[1] * 0.85f).coerceIn(0.32f, 0.72f), 0.22f))),
                        highlight = Color(ColorUtils.HSLToColor(floatArrayOf((hue + 340f) % 360f, sat.coerceAtLeast(0.75f), 0.72f)))
                    )
                }.getOrElse { fromRecapTheme(fallback) }
            }
        }
    }
}

internal fun lerp(a: SpatialFluidPalette, b: SpatialFluidPalette, t: Float): SpatialFluidPalette {
    val c = t.coerceIn(0f, 1f)
    if (c <= 0.001f) return a
    if (c >= 0.999f) return b
    return SpatialFluidPalette(
        deep = lerp(a.deep, b.deep, c),
        mid = lerp(a.mid, b.mid, c),
        glow = lerp(a.glow, b.glow, c),
        secondary = lerp(a.secondary, b.secondary, c),
        highlight = lerp(a.highlight, b.highlight, c)
    )
}

private const val LIQUID_SILK_AGSL = """
uniform float2 u_resolution;
uniform float u_time;
uniform float2 u_p0;
uniform float2 u_p1;
uniform float2 u_p2;
uniform float2 u_p3;
uniform float2 u_p4;
uniform float4 u_deep;
uniform float4 u_mid;
uniform float4 u_glow;
uniform float4 u_sec;
uniform float4 u_hi;

float ignDither(float2 p) {
    return fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));
}

half4 main(in float2 fragCoord) {
    float2 uv = fragCoord / max(u_resolution, float2(1.0, 1.0));
    float aspect = u_resolution.y / max(u_resolution.x, 1.0);
    float2 p = float2(uv.x, uv.y * aspect);

    // Double-domain warp for organic liquid silk folds
    float2 warp1 = float2(
        sin(p.y * 2.3 + u_time * 0.45) * 0.08 + cos(p.x * 1.9 - u_time * 0.35) * 0.05,
        cos(p.x * 2.1 + u_time * 0.40) * 0.08 + sin(p.y * 1.7 + u_time * 0.30) * 0.05
    );
    float2 wp = p + warp1;

    float w0 = exp(-3.2 * dot(wp - u_p0, wp - u_p0));
    float w1 = exp(-2.8 * dot(wp - u_p1, wp - u_p1));
    float w2 = exp(-2.6 * dot(wp - u_p2, wp - u_p2));
    float w3 = exp(-3.0 * dot(wp - u_p3, wp - u_p3));
    float w4 = exp(-3.6 * dot(wp - u_p4, wp - u_p4));

    float4 col = u_deep;
    col = mix(col, u_mid, clamp(w0 * 0.72 + w3 * 0.50, 0.0, 1.0));
    col = mix(col, u_sec, clamp(w1 * 0.65, 0.0, 1.0));
    col = mix(col, u_glow, clamp(w2 * 0.58, 0.0, 1.0));
    col = mix(col, u_hi, clamp(w4 * 0.24, 0.0, 1.0));

    // Diagonal silk ribbon sheen
    float diag = sin((uv.x * 1.2 + uv.y * 0.85) * 3.14159 - u_time * 0.28 + warp1.x * 4.0);
    float ribbon = smoothstep(0.35, 0.98, diag) * 0.16;
    col.rgb += u_glow.rgb * ribbon;

    // Soft radial vignette to anchor text contrast
    float vig = smoothstep(1.05, 0.22, length(uv - float2(0.5, 0.48)));
    col.rgb *= (0.68 + 0.32 * vig);

    // Zero-banding IGN film dither
    float d = (ignDither(fragCoord) - 0.5) / 255.0;
    return half4(clamp(col.rgb + d, 0.0, 1.0), 1.0);
}
"""

/**
 * 5-tone Liquid Silk AGSL backdrop with seamless Canvas fallback for API < 33 and software exports.
 * Reads [palette] and [seconds] strictly inside `onDrawBehind` for zero recompositions.
 */
@Composable
internal fun SpatialLiquidSilkBackdrop(
    palette: () -> SpatialFluidPalette,
    seconds: () -> Float,
    driftX: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_SILK_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(shader) { shader?.let { ShaderBrush(it) } }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
                shader.setFloatUniform("u_resolution", w, h)
            }
            onDrawBehind {
                val p = palette()
                val t = seconds() * 0.38f
                val dx = driftX()
                val aspect = (h / w).coerceIn(0.4f, 3.0f)

                val p0x = 0.18f + 0.22f * sin(t * 0.72f + dx * 0.4f)
                val p0y = aspect * (0.16f + 0.12f * cos(t * 0.58f))
                val p1x = 0.82f + 0.20f * cos(t * 0.64f + 1.4f - dx * 0.5f)
                val p1y = aspect * (0.32f + 0.16f * sin(t * 0.52f + 0.9f))
                val p2x = 0.50f + 0.28f * sin(t * 0.48f + 2.6f)
                val p2y = aspect * (0.48f + 0.16f * cos(t * 0.62f + 1.8f))
                val p3x = 0.22f + 0.24f * cos(t * 0.55f + 3.8f)
                val p3y = aspect * (0.76f + 0.12f * sin(t * 0.74f + 2.2f))
                val p4x = 0.80f + 0.18f * sin(t * 0.68f + 5.1f)
                val p4y = aspect * (0.86f + 0.10f * cos(t * 0.46f + 4.3f))

                val useAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    shader != null &&
                    shaderBrush != null &&
                    drawContext.canvas.nativeCanvas.isHardwareAccelerated

                if (useAgsl && shader != null && shaderBrush != null) {
                    applySilkUniforms(
                        shader = shader,
                        t = t,
                        pts = floatArrayOf(p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y),
                        p = p
                    )
                    drawRect(shaderBrush)
                } else {
                    drawSilkFallback(
                        p = p,
                        pts = floatArrayOf(p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y),
                        aspect = aspect
                    )
                }
            }
        }
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun applySilkUniforms(
    shader: RuntimeShader,
    t: Float,
    pts: FloatArray,
    p: SpatialFluidPalette
) {
    shader.setFloatUniform("u_time", t)
    shader.setFloatUniform("u_p0", pts[0], pts[1])
    shader.setFloatUniform("u_p1", pts[2], pts[3])
    shader.setFloatUniform("u_p2", pts[4], pts[5])
    shader.setFloatUniform("u_p3", pts[6], pts[7])
    shader.setFloatUniform("u_p4", pts[8], pts[9])
    shader.setFloatUniform("u_deep", p.deep.red, p.deep.green, p.deep.blue, 1f)
    shader.setFloatUniform("u_mid", p.mid.red, p.mid.green, p.mid.blue, 1f)
    shader.setFloatUniform("u_glow", p.glow.red, p.glow.green, p.glow.blue, 1f)
    shader.setFloatUniform("u_sec", p.secondary.red, p.secondary.green, p.secondary.blue, 1f)
    shader.setFloatUniform("u_hi", p.highlight.red, p.highlight.green, p.highlight.blue, 1f)
}

private fun DrawScope.drawSilkFallback(
    p: SpatialFluidPalette,
    pts: FloatArray,
    aspect: Float
) {
    drawRect(p.deep)
    val w = size.width
    val h = size.height
    val diag = hypot(w, h)
    val blobs = arrayOf(
        Triple(pts[0] * w, (pts[1] / aspect) * h, p.mid.copy(alpha = 0.72f)),
        Triple(pts[2] * w, (pts[3] / aspect) * h, p.secondary.copy(alpha = 0.65f)),
        Triple(pts[4] * w, (pts[5] / aspect) * h, p.glow.copy(alpha = 0.56f)),
        Triple(pts[6] * w, (pts[7] / aspect) * h, p.mid.copy(alpha = 0.48f)),
        Triple(pts[8] * w, (pts[9] / aspect) * h, p.highlight.copy(alpha = 0.24f))
    )
    blobs.forEach { (cx, cy, c) ->
        val center = Offset(cx, cy)
        val r = diag * 0.62f
        drawCircle(
            brush = Brush.radialGradient(colors = listOf(c, Color.Transparent), center = center, radius = r),
            center = center,
            radius = r
        )
    }
}

/**
 * Tactile repeating dot-grid overlay cached into a tiny [ImageBitmap] tile in `drawWithCache`.
 */
internal fun Modifier.recapDotGrid(
    color: () -> Color,
    alpha: () -> Float = { 0.16f }
): Modifier = this.drawWithCache {
    val stepPx = 14.dp.toPx().roundToInt().coerceAtLeast(8)
    val dotRadius = 1.15.dp.toPx()
    val tile = ImageBitmap(stepPx, stepPx)
    CanvasDrawScope().draw(
        density = Density(density, fontScale),
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(tile),
        size = Size(stepPx.toFloat(), stepPx.toFloat())
    ) {
        drawCircle(
            color = Color.White,
            radius = dotRadius,
            center = Offset(stepPx * 0.5f, stepPx * 0.5f)
        )
    }
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    var lastColor: Color? = null
    var filter: ColorFilter? = null

    onDrawBehind {
        val a = alpha().coerceIn(0f, 1f)
        if (a <= 0.004f) return@onDrawBehind
        val c = color()
        if (c != lastColor) {
            lastColor = c
            filter = ColorFilter.tint(c, BlendMode.SrcIn)
        }
        drawRect(brush = brush, alpha = a, colorFilter = filter)
    }
}

/**
 * Pre-baked half-resolution [ImageBitmap] cache for giant kinetic background words.
 */
internal class GiantWordCache(private val measurer: TextMeasurer) {
    class Word(val image: ImageBitmap, val tileWidth: Float, val drawSize: IntSize)

    private val cache = HashMap<String, Word>()

    fun get(word: String, fontPx: Float, density: Density): Word = cache.getOrPut(word) {
        val renderScale = 0.5f
        val sizePx = fontPx * renderScale
        val style = TextStyle(
            fontFamily = GoogleSansFlexRecapWide,
            fontWeight = FontWeight.Black,
            fontSize = (sizePx / density.density / density.fontScale).sp,
            letterSpacing = (-0.03).em,
            color = Color.White
        )
        val layout = measurer.measure(word, style, softWrap = false, maxLines = 1, overflow = TextOverflow.Visible)
        val w = layout.size.width.coerceAtLeast(1)
        val h = layout.size.height.coerceAtLeast(1)
        val img = ImageBitmap(w, h)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(img), Size(w.toFloat(), h.toFloat())) {
            drawText(layout)
        }
        Word(
            image = img,
            tileWidth = (w + sizePx * 0.24f) / renderScale,
            drawSize = IntSize((w / renderScale).roundToInt(), (h / renderScale).roundToInt())
        )
    }

    fun drawRow(
        scope: DrawScope,
        word: String,
        fontPx: Float,
        density: Density,
        yPx: Float,
        scrollPx: Float,
        color: Color,
        alpha: Float
    ) {
        if (alpha <= 0.005f) return
        val entry = get(word, fontPx, density)
        val tileW = entry.tileWidth
        if (tileW <= 1f) return
        val filter = ColorFilter.tint(color, BlendMode.SrcIn)
        val offset = ((scrollPx % tileW) + tileW) % tileW
        var x = -offset - tileW
        while (x < scope.size.width + tileW) {
            scope.drawImage(
                image = entry.image,
                dstOffset = IntOffset(x.roundToInt(), (yPx - entry.drawSize.height * 0.5f).roundToInt()),
                dstSize = entry.drawSize,
                alpha = alpha,
                colorFilter = filter
            )
            x += tileW
        }
    }
}

internal enum class BackdropArtworkMode {
    MOSAIC,
    HERO_ARTIST,
    HERO_TRACK
}

/**
 * Atmospheric listened-artwork layer rendered strictly in `graphicsLayer` + `drawWithCache`.
 * - [BackdropArtworkMode.MOSAIC]: Tilted, slow-drifting filmstrip mosaic of the user's top covers.
 * - [BackdropArtworkMode.HERO_ARTIST] / [BackdropArtworkMode.HERO_TRACK]: Full-bleed blurred hero cover.
 */
@Composable
internal fun SpatialArtworkMosaicBackdrop(
    collageArtworks: List<ImageBitmap>,
    heroArtistArt: ImageBitmap?,
    heroTrackArt: ImageBitmap?,
    mode: BackdropArtworkMode,
    sway: () -> Float,
    tintColor: () -> Color,
    modifier: Modifier = Modifier
) {
    val activeHero = when (mode) {
        BackdropArtworkMode.HERO_ARTIST -> heroArtistArt ?: heroTrackArt
        BackdropArtworkMode.HERO_TRACK -> heroTrackArt ?: heroArtistArt
        BackdropArtworkMode.MOSAIC -> null
    }

    Spacer(
        modifier = modifier
            .graphicsLayer {
                val t = sway()
                val blurPx = if (mode == BackdropArtworkMode.MOSAIC) 34f else 54f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    renderEffect = BlurEffect(blurPx, blurPx, TileMode.Mirror)
                }
                if (mode != BackdropArtworkMode.MOSAIC) {
                    val breath = 1.12f + 0.03f * sin(t * 0.45f)
                    scaleX = breath
                    scaleY = breath
                } else {
                    scaleX = 1.14f
                    scaleY = 1.14f
                }
            }
            .drawWithCache {
                val gap = 10.dp.toPx()
                val tileSize = (size.width * 0.44f).roundToInt().coerceAtLeast(120)
                val step = tileSize + gap
                val diag = hypot(size.width, size.height)
                onDrawBehind {
                    val tint = tintColor()
                    if (activeHero != null) {
                        val imgW = activeHero.width.toFloat().coerceAtLeast(1f)
                        val imgH = activeHero.height.toFloat().coerceAtLeast(1f)
                        val scale = maxOf(size.width / imgW, size.height / imgH)
                        val dstW = (imgW * scale).roundToInt()
                        val dstH = (imgH * scale).roundToInt()
                        val dx = ((size.width - dstW) * 0.5f).roundToInt()
                        val dy = ((size.height - dstH) * 0.5f).roundToInt()
                        drawImage(
                            image = activeHero,
                            dstOffset = IntOffset(dx, dy),
                            dstSize = IntSize(dstW, dstH),
                            alpha = 0.42f
                        )
                    } else if (collageArtworks.isNotEmpty()) {
                        val drift = sway() * 14f
                        rotate(degrees = -12f, pivot = Offset(size.width * 0.5f, size.height * 0.5f)) {
                            val cols = ((diag * 1.3f) / step).roundToInt().coerceAtLeast(3)
                            val rows = ((diag * 1.3f) / step).roundToInt().coerceAtLeast(4)
                            val startX = -diag * 0.18f
                            val startY = -diag * 0.18f
                            for (r in 0 until rows) {
                                val rowDrift = if (r % 2 == 0) drift else -drift
                                val wrappedDrift = ((rowDrift % step) + step) % step
                                for (c in 0 until cols) {
                                    val bmp = collageArtworks[(r * cols + c) % collageArtworks.size]
                                    val x = (startX + c * step - wrappedDrift).roundToInt()
                                    val y = (startY + r * step).roundToInt()
                                    drawImage(
                                        image = bmp,
                                        dstOffset = IntOffset(x, y),
                                        dstSize = IntSize(tileSize, tileSize),
                                        alpha = 0.34f
                                    )
                                }
                            }
                        }
                    }
                    // Atmospheric color glaze + dark vignette to preserve card contrast
                    drawRect(color = tint.copy(alpha = 0.24f))
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF0A0C12).copy(alpha = 0.42f),
                                Color(0xFF0A0C12).copy(alpha = 0.72f)
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.48f),
                            radius = diag * 0.65f
                        )
                    )
                }
            }
    )
}
