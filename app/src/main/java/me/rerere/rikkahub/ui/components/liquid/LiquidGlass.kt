/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.liquid

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.ColorSchemeMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.LiquidGlassSetting
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 液态玻璃 (宝宝 12-31 定稿, 演示「液态B」的着色器移植).
 *
 * 做法: 聊天页最底下画一张壁纸 (压暗 0.55), 每块玻璃 (气泡/思考链/睡觉卡/顶栏按钮/输入条)
 * 都从同一张壁纸、按自己在屏幕上的位置取图, 再用 AGSL 着色器做整块折射:
 * 圆角遮罩 + 越靠边折射越强 + 轻微向内放大 + 边缘一点色散 + 低频波动 + 左上/右下两道细高光, 不画整圈白边.
 * Android 13 以下没有 RuntimeShader, 退回简单的半透明深色玻璃 + 渐隐边光.
 */
object LiquidGlassDefaults {
    const val DEFAULT_MY_COLOR: Long = 0xFFFFB8CC

    /** 我的气泡底色预设 (名字, ARGB) */
    val presets: List<Pair<String, Long>> = listOf(
        "粉" to 0xFFFFB8CC,
        "杏" to 0xFFFFD6AA,
        "紫" to 0xFFC8BAFF,
        "蓝" to 0xFFAACDFF,
        "绿" to 0xFFB4E6C8,
    )

    /** 壁纸压暗: 背景整体乘 0.55, 着色器里取样乘 0.56 (演示同款) */
    const val WALL_DIM = 0.55f
    internal const val SHADER_DIM = 0.56f

    /** 文字白色 + 轻阴影 */
    val TextShadow = Shadow(color = Color.Black.copy(alpha = 0.35f), offset = Offset(0f, 1f), blurRadius = 3f)

    private const val WALLPAPER_PREFIX = "liquid_glass_wallpaper_"

    /** 把相册里选的图拷进 App 私有目录 (删掉旧的那张), 返回新路径; 失败返回 null */
    fun importWallpaper(context: Context, uri: Uri): String? = runCatching {
        val dir = context.filesDir
        val target = File(dir, "$WALLPAPER_PREFIX${System.currentTimeMillis()}.img")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: return null
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(WALLPAPER_PREFIX) && f.name != target.name) runCatching { f.delete() }
        }
        target.absolutePath
    }.getOrNull()

    /** 换回默认壁纸: 删掉拷贝 */
    fun clearWallpaper(context: Context) {
        context.filesDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(WALLPAPER_PREFIX)) runCatching { f.delete() }
        }
    }
}

/** 液态玻璃开启时聊天页用的显示设置: 去掉全部颜色自定义 / 深浅色方案 / 气泡贴图 / 磨砂, 文字固定白色 */
fun DisplaySetting.forLiquidGlass(): DisplaySetting = copy(
    colorSchemeMode = ColorSchemeMode.NONE,
    lightColorScheme = null,
    darkColorScheme = null,
    chatTextColor = 0xFFFFFFFF,
    globalTextColor = null,
    userBubbleColor = null,
    userMessageFontColor = 0xFFFFFFFF,
    assistantBubbleColor = null,
    thinkingBubbleColor = null,
    thinkingTextColor = null,
    thinkingHeartColor = null,
    chatBackgroundColor = null,
    primaryColor = null,
    inputFieldColor = null,
    voicePlayButtonColor = null,
    userBubbleImagePath = "",
    assistantBubbleImagePath = "",
    bubbleImageOverlayEnabled = false,
    inputBackgroundPath = "",
    enableBlurEffect = false,
    bubbleGlassEnabled = false,
    bubbleLiquidGlassEnabled = false,
    // 玻璃要有形状才看得见: AI 消息固定画气泡
    showAssistantBubble = true,
)

/** 液态玻璃固定深色配色: 白字, 次要文字白 50% */
private val LiquidDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFB8CC),
    onPrimary = Color(0xFF3A2A33),
    primaryContainer = Color(0xFF4A3540),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFE8E8EE),
    onSecondary = Color(0xFF1A1A1C),
    secondaryContainer = Color(0x33FFFFFF),
    onSecondaryContainer = Color.White,
    tertiaryContainer = Color(0x33FFFFFF),
    onTertiaryContainer = Color.White,
    background = Color(0xFF0B0B0D),
    onBackground = Color.White,
    surface = Color(0xFF1C1C20),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2A2A30),
    onSurfaceVariant = Color.White.copy(alpha = 0.5f),
    surfaceContainerLowest = Color(0xFF101013),
    surfaceContainerLow = Color(0xFF18181C),
    surfaceContainer = Color(0xFF1E1E23),
    surfaceContainerHigh = Color(0xFF26262C),
    surfaceContainerHighest = Color(0xFF303036),
    inverseSurface = Color(0xFFF2F2F4),
    inverseOnSurface = Color(0xFF1A1A1C),
    outline = Color.White.copy(alpha = 0.25f),
    outlineVariant = Color.White.copy(alpha = 0.12f),
)

private fun Typography.withShadow(shadow: Shadow): Typography = copy(
    displayLarge = displayLarge.copy(shadow = shadow),
    displayMedium = displayMedium.copy(shadow = shadow),
    displaySmall = displaySmall.copy(shadow = shadow),
    headlineLarge = headlineLarge.copy(shadow = shadow),
    headlineMedium = headlineMedium.copy(shadow = shadow),
    headlineSmall = headlineSmall.copy(shadow = shadow),
    titleLarge = titleLarge.copy(shadow = shadow),
    titleMedium = titleMedium.copy(shadow = shadow),
    titleSmall = titleSmall.copy(shadow = shadow),
    bodyLarge = bodyLarge.copy(shadow = shadow),
    bodyMedium = bodyMedium.copy(shadow = shadow),
    bodySmall = bodySmall.copy(shadow = shadow),
    labelLarge = labelLarge.copy(shadow = shadow),
    labelMedium = labelMedium.copy(shadow = shadow),
    labelSmall = labelSmall.copy(shadow = shadow),
)

/**
 * 一个聊天页共用的玻璃状态: 壁纸、壁纸在屏幕上的位置、折射/底色参数.
 * 全部是 State, 只在绘制阶段读, 改动只触发重画不触发重组.
 */
@Stable
class LiquidGlassController {
    var refraction by mutableFloatStateOf(0.35f)
    var myColor by mutableStateOf<Color?>(Color(LiquidGlassDefaults.DEFAULT_MY_COLOR))
    var myAlpha by mutableFloatStateOf(0.14f)
    var wallpaper by mutableStateOf<ImageBitmap?>(null)

    /** 壁纸容器 (全屏背景) 在 root 坐标里的位置和大小 */
    var containerBounds by mutableStateOf(Rect.Zero)

    /** 壁纸按 cover 铺满容器后在 root 坐标里的矩形; 没有壁纸返回 null */
    fun coverRect(): Rect? {
        val img = wallpaper ?: return null
        val b = containerBounds
        if (b.width <= 0f || b.height <= 0f || img.width <= 0 || img.height <= 0) return null
        val s = max(b.width / img.width, b.height / img.height)
        val w = img.width * s
        val h = img.height * s
        val left = b.left + (b.width - w) / 2f
        val top = b.top + (b.height - h) / 2f
        return Rect(left, top, left + w, top + h)
    }

    // ---- 着色器缓存 (只在 API 33+ 用到, 用 Any 存避免低版本加载 RuntimeShader 类) ----
    internal var shaderCache: Any? = null
    internal var bitmapShaderFor: ImageBitmap? = null
    internal var bitmapShaderCache: BitmapShader? = null
    internal val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
}

/** null = 液态玻璃关闭 (各处照旧) */
val LocalLiquidGlass = staticCompositionLocalOf<LiquidGlassController?> { null }

/**
 * 液态玻璃聊天页外壳: 固定深色主题 + 去掉颜色自定义 + 提供玻璃状态 + 加载壁纸.
 * [assistantBackground] 是助手原来的聊天背景 (没在液态玻璃页选壁纸时作为默认壁纸).
 */
@Composable
fun LiquidGlassChatScope(
    setting: LiquidGlassSetting,
    assistantBackground: String?,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { LiquidGlassController() }
    SideEffect {
        controller.refraction = setting.refraction.coerceIn(0, 100) / 100f
        controller.myColor = if (setting.myColorTransparent) null else Color(setting.myColor).copy(alpha = 1f)
        controller.myAlpha = setting.myColorAlpha.coerceIn(0, 40) / 100f
    }

    // 壁纸: 液态玻璃页选的图 > 助手聊天背景 > 内置默认
    val custom = setting.wallpaperPath.takeIf { it.isNotBlank() && File(it).exists() }
    val model: Any? = custom?.let { File(it) } ?: assistantBackground?.takeIf { it.isNotBlank() }
    LaunchedEffect(model) {
        val bmp = withContext(Dispatchers.IO) {
            model?.let { loadWallpaperBitmap(context, it) } ?: buildDefaultWallpaper()
        }
        bmp.prepareToDraw()
        controller.wallpaper = bmp.asImageBitmap()
    }

    // 状态栏图标: 深色背景用浅色图标, 离开聊天页还原
    val outerDark = LocalDarkMode.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        DisposableEffect(outerDark) {
            onDispose {
                (view.context as? Activity)?.window?.let { window ->
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !outerDark
                        isAppearanceLightNavigationBars = !outerDark
                    }
                }
            }
        }
    }

    val baseTypography = MaterialTheme.typography
    val typography = remember(baseTypography) { baseTypography.withShadow(LiquidGlassDefaults.TextShadow) }
    val display = LocalDisplaySettings.current.forLiquidGlass()
    MaterialExpressiveTheme(
        colorScheme = LiquidDarkColorScheme,
        typography = typography,
        motionScheme = MotionScheme.expressive(),
    ) {
        CompositionLocalProvider(
            LocalDarkMode provides true,
            LocalDisplaySettings provides display,
            LocalLiquidGlass provides controller,
            content = content,
        )
    }
}

/** 聊天页最底层的壁纸 (cover 铺满, 压暗 0.55), 同时记下它在屏幕上的位置给玻璃取样 */
@Composable
fun LiquidGlassWallpaper(modifier: Modifier = Modifier) {
    val controller = LocalLiquidGlass.current ?: return
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { c ->
                val p = c.positionInRoot()
                val r = Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
                if (r != controller.containerBounds) controller.containerBounds = r
            }
            .drawBehind {
                drawRect(Color(0xFF0B0B0D))
                val img = controller.wallpaper ?: return@drawBehind
                val cover = controller.coverRect() ?: return@drawBehind
                val origin = controller.containerBounds.topLeft
                drawImage(
                    image = img,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset(
                        (cover.left - origin.x).roundToInt(),
                        (cover.top - origin.y).roundToInt()
                    ),
                    dstSize = IntSize(cover.width.roundToInt(), cover.height.roundToInt()),
                )
                drawRect(Color.Black.copy(alpha = 1f - LiquidGlassDefaults.WALL_DIM))
            }
    )
}

/** 记录玻璃元素自己的布局坐标: 绘制时用最新坐标算屏幕位置, pos 只用来在滚动后触发重画 */
private class GlassPositionHolder {
    var coords: LayoutCoordinates? = null
    val pos = mutableStateOf(Offset.Zero)
}

/**
 * 着色器用的圆角矩形 (SDF): 矩形 + 四角半径 (左上, 右上, 右下, 左下).
 * [tail] 是小尾巴所在的小方块 (局部像素), 没有尾巴为 null: 尾巴那块不画细高光,
 * 否则主体圆角的高光弧线会横穿尾巴和气泡的接口 (01-01 宝宝反馈: 我的气泡尾巴多一道白线).
 */
internal class GlassBody(
    val rect: Rect,
    val tl: Float,
    val tr: Float,
    val br: Float,
    val bl: Float,
    val tail: Rect? = null,
)

/**
 * 自定义形状 (如带尾巴的气泡) 可以告诉玻璃它的真实主体矩形和尾巴位置,
 * 不实现时退回「路径外接矩形 + 给定圆角」.
 */
internal interface LiquidGlassGeometry {
    fun glassBody(size: Size, density: Density): GlassBody
}

private fun glassBodyOf(shape: Shape, outline: Outline, fallbackRadius: Float, size: Size, density: Density): GlassBody {
    if (shape is LiquidGlassGeometry) return shape.glassBody(size, density)
    return when (outline) {
        is Outline.Rectangle -> GlassBody(outline.rect, 0f, 0f, 0f, 0f)
        is Outline.Rounded -> {
            val rr = outline.roundRect
            val cap = min(rr.width, rr.height) / 2f
            GlassBody(
                Rect(rr.left, rr.top, rr.right, rr.bottom),
                rr.topLeftCornerRadius.x.coerceIn(0f, cap),
                rr.topRightCornerRadius.x.coerceIn(0f, cap),
                rr.bottomRightCornerRadius.x.coerceIn(0f, cap),
                rr.bottomLeftCornerRadius.x.coerceIn(0f, cap),
            )
        }
        is Outline.Generic -> {
            // 其他自定义形状: 用外接矩形 + 给定圆角做 SDF, 实际填充仍按真实路径裁剪
            val b = outline.path.getBounds()
            val r = fallbackRadius.coerceIn(0f, min(b.width, b.height) / 2f)
            GlassBody(b, r, r, r, r)
        }
    }
}

/**
 * 给元素换成液态玻璃材质 (只换填充, 形状沿用 [shape]). 液态玻璃关闭时原样返回, 不加任何东西.
 * 调用处一般先 clip(shape) 再接这个, 内容画在玻璃上面.
 *
 * @param isMine 我的气泡: 叠加「我的气泡底色」
 * @param cornerRadius 只在 [shape] 是自定义路径 (如带尾巴的气泡) 时用作 SDF 圆角
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape,
    isMine: Boolean = false,
    cornerRadius: Dp = 18.dp,
): Modifier {
    val controller = LocalLiquidGlass.current ?: return this
    val holder = remember { GlassPositionHolder() }
    return this
        .onGloballyPositioned { c ->
            holder.coords = c
            val p = c.positionInRoot()
            if (holder.pos.value != p) holder.pos.value = p
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            val body = glassBodyOf(shape, outline, cornerRadius.toPx(), size, this)
            val rimBrush = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.55f),
                0.3f to Color.White.copy(alpha = 0.05f),
                0.7f to Color.White.copy(alpha = 0.03f),
                1f to Color.White.copy(alpha = 0.35f),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            val rimStroke = Stroke(width = 1.dp.toPx())
            onDrawBehind {
                // 读一下 pos 订阅滚动; 实际位置用最新的布局坐标 (避免滚动时晚一帧)
                val statePos = holder.pos.value
                val origin = holder.coords?.takeIf { it.isAttached }?.positionInRoot() ?: statePos
                val drawn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    LiquidGlassShader33.draw(this, controller, path, body, origin, isMine)
                if (!drawn) {
                    // 低版本 / 壁纸还没加载好: 半透明深色玻璃 + 渐隐边光
                    drawPath(path, Color(0xFF15151A).copy(alpha = 0.45f))
                    val mc = if (isMine) controller.myColor else null
                    if (mc != null && controller.myAlpha > 0f) {
                        drawPath(path, mc.copy(alpha = controller.myAlpha))
                    }
                    drawPath(path, rimBrush, style = rimStroke)
                }
            }
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LiquidGlassShader33 {
    fun draw(
        scope: DrawScope,
        controller: LiquidGlassController,
        path: Path,
        body: GlassBody,
        origin: Offset,
        isMine: Boolean,
    ): Boolean {
        val img = controller.wallpaper ?: return false
        val cover = controller.coverRect() ?: return false
        val shader = runCatching { shaderOf(controller) }.getOrNull() ?: return false
        val bitmapShader = bitmapShaderOf(controller, img)
        return runCatching {
            shader.setInputShader("wall", bitmapShader)
            shader.setFloatUniform("wallSize", img.width.toFloat(), img.height.toFloat())
            shader.setFloatUniform("wallOrigin", cover.left - origin.x, cover.top - origin.y)
            shader.setFloatUniform("wallScale", cover.width / img.width)
            shader.setFloatUniform("origin", origin.x, origin.y)
            shader.setFloatUniform("rectMin", body.rect.left, body.rect.top)
            shader.setFloatUniform("rectMax", body.rect.right, body.rect.bottom)
            shader.setFloatUniform("radii", body.tl, body.tr, body.br, body.bl)
            val tail = body.tail
            if (tail != null) {
                shader.setFloatUniform("tailMin", tail.left, tail.top)
                shader.setFloatUniform("tailMax", tail.right, tail.bottom)
            } else {
                // 放到很远处 = 没有尾巴
                shader.setFloatUniform("tailMin", -1e6f, -1e6f)
                shader.setFloatUniform("tailMax", -1e6f + 1f, -1e6f + 1f)
            }
            shader.setFloatUniform("K", controller.refraction * 1.6f)
            shader.setFloatUniform("dpr", scope.density)
            shader.setFloatUniform("dim", LiquidGlassDefaults.SHADER_DIM)
            val mc = if (isMine) controller.myColor else null
            if (mc != null) {
                shader.setFloatUniform("myColor", mc.red, mc.green, mc.blue, controller.myAlpha)
            } else {
                shader.setFloatUniform("myColor", 0f, 0f, 0f, 0f)
            }
            val paint = controller.paint
            paint.shader = shader
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
            }
            true
        }.getOrDefault(false)
    }

    private fun shaderOf(controller: LiquidGlassController): RuntimeShader {
        (controller.shaderCache as? RuntimeShader)?.let { return it }
        val s = RuntimeShader(LIQUID_GLASS_AGSL)
        controller.shaderCache = s
        return s
    }

    private fun bitmapShaderOf(controller: LiquidGlassController, img: ImageBitmap): BitmapShader {
        val cached = controller.bitmapShaderCache
        if (cached != null && controller.bitmapShaderFor === img) return cached
        val bs = BitmapShader(
            img.asAndroidBitmap(),
            android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP,
        )
        bs.filterMode = BitmapShader.FILTER_MODE_LINEAR
        controller.bitmapShaderCache = bs
        controller.bitmapShaderFor = img
        return bs
    }
}

/**
 * 演示「液态B」片元着色器的 AGSL 版. 坐标是元素自己的局部像素 (y 向下).
 * wall 是整张壁纸, wallOrigin/wallScale 把局部坐标换算成壁纸像素.
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader wall;
uniform float2 wallSize;
uniform float2 wallOrigin;
uniform float wallScale;
uniform float2 origin;
uniform float2 rectMin;
uniform float2 rectMax;
uniform float4 radii;
uniform float2 tailMin;
uniform float2 tailMax;
uniform float K;
uniform float dpr;
uniform float dim;
uniform float4 myColor;

float sq(float x) { return x * x; }

float sdb(float2 p, float2 c, float2 h, float4 r) {
    float2 d0 = p - c;
    float rr = d0.x > 0.0 ? (d0.y > 0.0 ? r.z : r.y) : (d0.y > 0.0 ? r.w : r.x);
    float2 q = abs(d0) - h + rr;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rr;
}

float3 wallAt(float2 p) {
    float2 uv = (p - wallOrigin) / wallScale;
    uv = clamp(uv, float2(0.5), wallSize - float2(0.5));
    half4 cc = wall.eval(uv);
    return float3(cc.rgb);
}

half4 main(float2 p) {
    float2 c = (rectMin + rectMax) * 0.5;
    float2 h = max((rectMax - rectMin) * 0.5, float2(1.0));
    float d = sdb(p, c, h, radii);
    float e = 1.0;
    float2 g2 = float2(
        sdb(p + float2(e, 0.0), c, h, radii) - sdb(p - float2(e, 0.0), c, h, radii),
        sdb(p + float2(0.0, e), c, h, radii) - sdb(p - float2(0.0, e), c, h, radii)
    );
    float2 n = g2 / max(length(g2), 0.0001);
    float depth = max(-d, 0.0);
    // 折射只在边缘一圈做, 并且必须在「法线会突变」的地方之前归零:
    // 圆角矩形内部的 SDF 法线在中轴线上会翻面 (上半朝上、下半朝下; 角上沿对角线),
    // 以前中心还留 12% 的位移, 于是气泡中间出现一道横向断层、输入框里出现硬接缝.
    // 深度小于最小圆角半径的区域法线是连续的, 所以 band 不超过最小圆角, 也不超过半高/半宽.
    float rmin = min(min(radii.x, radii.y), min(radii.z, radii.w));
    float band = max(min(min(14.0 * dpr, max(rmin, 6.0 * dpr)), 0.92 * min(h.x, h.y)), 1.0);
    float t = clamp(1.0 - depth / band, 0.0, 1.0);
    float amt = K * 26.0 * dpr * t * t * t;
    float2 ps = (p + origin) * (2.0 / dpr);
    float2 w = float2(sin(ps.y * 0.018), cos(ps.x * 0.015)) * K * 1.5 * dpr * (0.3 + 0.7 * t);
    float2 s = c + (p - c) * (1.0 - 0.035 * K) - n * amt + w;
    float3 g = float3(
        wallAt(s - n * amt * 0.06).r,
        wallAt(s).g,
        wallAt(s + n * amt * 0.08).b
    );
    g = g * dim * 1.12 + float3(0.035) + float3(0.06) * t * t;
    g = mix(g, myColor.rgb, myColor.a);
    float bd = d / dpr;
    float hair = exp(-sq((bd + 0.55) / 0.62)) + 0.35 * exp(-sq((bd + 2.2) / 1.6));
    // 尾巴那块不画细高光 (主体圆角的弧线会穿过尾巴接口), 边上 2dp 渐变过去
    float2 tIn = min(p - tailMin, tailMax - p);
    float tailMask = smoothstep(0.0, 2.0 * dpr, min(tIn.x, tIn.y));
    hair *= 1.0 - tailMask;
    float ang = atan(n.y, n.x);
    float ul = exp(-sq((ang + 2.38) / 0.60));
    float lr = exp(-sq((ang - 0.76) / 0.62));
    float glint = hair * (ul * 0.66 + lr * 0.48);
    g = mix(g, float3(1.0), clamp(glint, 0.0, 0.76));
    g = mix(g, float3(1.0, 0.93, 0.85), clamp(hair * lr * 0.25, 0.0, 0.3));
    return half4(half3(g), 1.0);
}
"""

/** 用 Coil 解码壁纸 (最长边约 1280, 软件位图, 着色器才能取样) */
private suspend fun loadWallpaperBitmap(context: Context, model: Any): Bitmap? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(model)
        .size(1280)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val bmp = (result as? SuccessResult)?.image?.toBitmap() ?: return null
    if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
}.getOrNull()

/** 内置默认壁纸: 演示里那张浅粉灰渐变 + 斜细线 + 几团柔光 */
private fun buildDefaultWallpaper(): Bitmap {
    val w = 822
    val h = 1600
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(
        0f, 0f, w.toFloat(), h.toFloat(),
        Color(0xFFEFE4E8).toArgb(), Color(0xFFD8D8E2).toArgb(),
        android.graphics.Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = null
    paint.style = android.graphics.Paint.Style.STROKE
    paint.strokeWidth = 4f
    paint.color = android.graphics.Color.argb(64, 120, 90, 110)
    var i = -h
    while (i < w + h) {
        canvas.drawLine(i.toFloat(), 0f, i - h * 0.47f, h.toFloat(), paint)
        i += 48
    }
    paint.style = android.graphics.Paint.Style.FILL
    val blobs = listOf(
        floatArrayOf(0.22f, 0.18f, 240f) to Color(0xFFE9B9C6),
        floatArrayOf(0.80f, 0.30f, 300f) to Color(0xFFB9C3DC),
        floatArrayOf(0.30f, 0.55f, 280f) to Color(0xFFF1D2B6),
        floatArrayOf(0.75f, 0.70f, 330f) to Color(0xFFE6B2C4),
        floatArrayOf(0.20f, 0.88f, 260f) to Color(0xFFBFD0E7),
    )
    blobs.forEach { (g, col) ->
        paint.shader = RadialGradient(
            g[0] * w, g[1] * h, g[2],
            col.toArgb(), col.copy(alpha = 0f).toArgb(),
            android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }
    paint.shader = null
    return bmp
}
