package com.neveloopp.mochat.ui.theme

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.neveloopp.mochat.R

class Look(val name: String, val background: Long, val field: Long, val focused: Long, val cluster: Long, val sheet: Long, val accent: Long, val soft: Long,
    val folder: java.io.File? = null, val mine: Long? = null, val other: Long? = null, val corner: Int = 22,
    val wallpaper: java.io.File? = null, val dim: Float = 0.35f, val font: java.io.File? = null,
    val glass: org.json.JSONObject? = null, val shader: java.io.File? = null,
    val shaders: Map<String, java.io.File> = emptyMap(), val colored: Boolean = true)

val Builtin = listOf(
    Look("Clásico", 0xFF000000, 0xFF141416, 0xFF1E1E21, 0xFF282830, 0xFF0F0F11, 0xFFE0E0E0, 0xFF8E8E93),
    Look("Océano", 0xFF050B14, 0xFF101A28, 0xFF182436, 0xFF22304A, 0xFF0A131F, 0xFF8CC8FF, 0xFF93A4B8),
    Look("Sakura", 0xFF12070C, 0xFF221118, 0xFF2E1822, 0xFF40222F, 0xFF1A0C12, 0xFFFFB3CC, 0xFFB89AA5),
    Look("Bosque", 0xFF050D09, 0xFF101C15, 0xFF18281E, 0xFF213628, 0xFF0A150F, 0xFF9BE3B0, 0xFF94AB9C),
    Look("Lavanda", 0xFF0B0714, 0xFF181226, 0xFF221A34, 0xFF31274A, 0xFF110C1D, 0xFFC9B6FF, 0xFFA49BBA),
    Look("Atardecer", 0xFF120904, 0xFF21140C, 0xFF2D1C12, 0xFF40291A, 0xFF190F08, 0xFFFFC38A, 0xFFB5A195),
)

val Looks = androidx.compose.runtime.mutableStateListOf<Look>()

object Ink {
    var Effects by mutableStateOf<Map<String, Any>>(emptyMap())
    var Liquid by mutableStateOf<Any?>(null)
    var LiquidBlur by mutableStateOf(7f)
    var Mine by mutableStateOf(Color(0xFFE0E0E0))
    var Other by mutableStateOf(Color(0xFF1E1E21))
    var Corner by mutableIntStateOf(22)
    var Dim by mutableStateOf(0.35f)
    var Wallpaper by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var Face by mutableStateOf<androidx.compose.ui.text.font.FontFamily?>(null)

    fun on(color: Color) = if (androidx.core.graphics.ColorUtils.calculateLuminance(color.value.shr(32).toInt()) > 0.18) Color.Black else Color.White

    fun reload(context: android.content.Context) {
        Looks.clear()
        Looks.addAll(Builtin + Themes.installed(context))
    }
    var selected by mutableIntStateOf(0)
    var Black by mutableStateOf(Color.Black)
    var Field by mutableStateOf(Color(0xFF141416))
    var FieldFocused by mutableStateOf(Color(0xFF1E1E21))
    var Cluster by mutableStateOf(Color(0xFF282830))
    var Sheet by mutableStateOf(Color(0xFF0F0F11))
    var Primary by mutableStateOf(Color(0xFFE0E0E0))
    var Soft by mutableStateOf(Color(0xFF8E8E93))
    private var prefs: android.content.SharedPreferences? = null

    fun shadersOn() = prefs?.getBoolean("shaders2", true) != false
    var Problem by mutableStateOf("")
    fun setShaders(value: Boolean) {
        prefs?.edit()?.putBoolean("shaders2", value)?.commit()
        use(selected)
    }

    fun isLayer(name: String) = name in prefs?.getStringSet("layers", emptySet()).orEmpty()
    fun toggleLayer(name: String) {
        val now = prefs?.getStringSet("layers", emptySet()).orEmpty().toMutableSet()
        if (!now.remove(name)) now.add(name)
        prefs?.edit()?.putStringSet("layers", now)?.commit()
        use(selected)
    }

    fun arm() { prefs?.edit()?.putBoolean("pending", selected > 0)?.commit() }
    fun disarm() { prefs?.edit()?.putBoolean("pending", false)?.apply() }

    fun load(context: android.content.Context) {
        prefs = context.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
        reload(context)
        Mode = prefs?.getInt("mode", 0) ?: 0
        systemDark = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK != android.content.res.Configuration.UI_MODE_NIGHT_NO
        Light = Mode == 2 || (Mode == 0 && !systemDark)
        val unsafe = prefs?.getBoolean("pending", false) == true || prefs?.getBoolean("safe3", false) != true
        prefs?.edit()?.putBoolean("safe3", true)?.putBoolean("pending", false)?.apply()
        val chosen = if (unsafe) null else prefs?.getString("name", null)
        use(Looks.indexOfFirst { (it.folder?.name ?: it.name) == chosen }.coerceAtLeast(0))
    }

    fun use(index: Int) {
        selected = index.coerceIn(Looks.indices)
        var look = Looks[selected]
        val active = prefs?.getStringSet("layers", emptySet()).orEmpty()
        Looks.filter { it.folder?.name in active }.forEach { top ->
            val paint = if (top.colored) top else look
            look = Look(look.name, paint.background, paint.field, paint.focused, paint.cluster, paint.sheet, paint.accent, paint.soft, look.folder,
                paint.mine, paint.other, if (top.corner != 22) top.corner else look.corner,
                top.wallpaper ?: look.wallpaper, if (top.wallpaper != null) top.dim else look.dim, top.font ?: look.font,
                top.glass ?: look.glass, top.shader ?: look.shader, look.shaders + top.shaders)
        }
        Black = Color(look.background)
        Field = Color(look.field)
        FieldFocused = Color(look.focused)
        Cluster = Color(look.cluster)
        Sheet = Color(look.sheet)
        Primary = Color(look.accent)
        Soft = Color(look.soft)
        Mine = look.mine?.let { Color(it) } ?: Primary
        Other = look.other?.let { Color(it) } ?: FieldFocused
        Corner = look.corner
        White = Color.White
        if (Light) {
            // Version clara de cualquier tema: mismos tonos de acento, oscurecidos hasta que se lean.
            var accent = look.accent.toInt()
            while (androidx.core.graphics.ColorUtils.calculateContrast(accent, -1) < 4.5) accent = androidx.core.graphics.ColorUtils.blendARGB(accent, android.graphics.Color.BLACK, 0.12f)
            White = Color(0xFF121216)
            Black = Color(0xFFFFFFFF)
            Field = Color(0xFFF0F0F4)
            FieldFocused = Color(0xFFE7E7ED)
            Cluster = Color(0xFFDEDEE6)
            Sheet = Color(0xFFF7F7FA)
            Soft = Color(0xFF5C5C66)
            Primary = Color(accent)
            Mine = Primary
            Other = Field
        }
        Dim = look.dim
        LiquidBlur = (look.glass?.optDouble("blur", 7.0) ?: 7.0).toFloat().coerceIn(0.1f, 40f)
        val problems = mutableListOf<String>()
        val has = look.shader != null || look.shaders.isNotEmpty()
        if (has && !shadersOn()) problems.add("Este tema trae shaders pero están apagados")
        if (has && android.os.Build.VERSION.SDK_INT < 33) problems.add("Los shaders necesitan Android 13")
        (look.shaders + listOfNotNull(look.shader?.let { "barra" to it })).forEach { (zone, file) ->
            runCatching { Shaders.compile(file.readText()) }.onFailure { problems.add("$zone: ${it.message?.take(200)}") }
        }
        if (look.folder != null && !has) problems.add("Este tema no declara ningún shader (glass o shaders en manifest.json)")
        Problem = problems.joinToString("\n")
        Effects = if (!shadersOn()) emptyMap() else look.shaders.mapNotNull { (key, file) -> runCatching { Shaders.compile(file.readText()) }.getOrNull()?.let { key to it } }.toMap()
        Liquid = look.shader?.takeIf { shadersOn() }?.let { runCatching { Shaders.load(it.readText(), look.glass, Field) }.getOrNull() }
        Wallpaper = look.wallpaper?.let { file ->
            runCatching {
                android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file)) { decoder, info, _ ->
                    if (info.size.width > 1440) decoder.setTargetSize(1440, info.size.height * 1440 / info.size.width)
                }.asImageBitmap()
            }.getOrNull()
        }
        Face = look.font?.let { file ->
            runCatching {
                requireNotNull(android.graphics.Typeface.Builder(file).build())
                androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(file))
            }.getOrNull()
        }
        prefs?.edit()?.putString("name", Looks[selected].folder?.name ?: Looks[selected].name)?.apply()
    }

    var White by mutableStateOf(Color.White)
    var Light by mutableStateOf(false)
    var Mode by mutableIntStateOf(0)
    private var systemDark = true

    fun refresh(dark: Boolean) {
        systemDark = dark
        val light = Mode == 2 || (Mode == 0 && !dark)
        if (light != Light) {
            Light = light
            use(selected)
        }
    }

    fun chooseMode(value: Int) {
        Mode = value
        prefs?.edit()?.putInt("mode", value)?.apply()
        refresh(systemDark)
    }
    val Highlight get() = White.copy(alpha = 0.1f)
    val Online = Color(0xFF7CE38B)
    val Amber = Color(0xFFF5D547)
    val Danger = Color(0xFFFF6B6B)

    val Tints = listOf(
        Color(0xFF5E8BB8), Color(0xFFB85C55), Color(0xFF5E9E7E), Color(0xFFC08A4A),
        Color(0xFF8A6BBE), Color(0xFFB86A94), Color(0xFF4E9EA8), Color(0xFF8E9455),
    )

    fun tint(index: Int) = Tints[Math.floorMod(index, Tints.size)]
}

object Motion {
    val Sheet = spring<Float>(dampingRatio = 0.92f, stiffness = 340f, visibilityThreshold = 0.0005f)
    val NavSlide = spring<IntOffset>(dampingRatio = 0.92f, stiffness = 420f)
    val NavFade = spring<Float>(dampingRatio = 1f, stiffness = 480f)
    val Morph = spring<Float>(dampingRatio = 0.88f, stiffness = 300f, visibilityThreshold = 0.0005f)
    val Snappy = spring<Float>(dampingRatio = 0.82f, stiffness = 460f, visibilityThreshold = 0.001f)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = (-0.035).em,
)

private val Type = Typography(
    displaySmall = style(36, 42, FontWeight.Bold),
    headlineLarge = style(32, 38, FontWeight.Bold),
    headlineMedium = style(28, 34, FontWeight.Bold),
    headlineSmall = style(22, 28, FontWeight.Bold),
    titleLarge = style(20, 26, FontWeight.Bold),
    titleMedium = style(16, 22),
    titleSmall = style(14, 20),
    bodyLarge = style(16, 22, FontWeight.Medium),
    bodyMedium = style(14, 20, FontWeight.Medium),
    bodySmall = style(12, 16, FontWeight.Medium),
    labelLarge = style(14, 20),
    labelMedium = style(12, 16),
    labelSmall = style(11, 14),
)

private fun scheme() = darkColorScheme(
    primary = Ink.Primary,
    onPrimary = Ink.Black,
    background = Ink.Black,
    onBackground = Ink.White,
    surface = Ink.Black,
    onSurface = Ink.White,
    surfaceVariant = Ink.Field,
    onSurfaceVariant = Ink.Soft,
    surfaceContainer = Ink.Sheet,
    surfaceContainerHigh = Ink.Sheet,
    surfaceContainerLow = Ink.Sheet,
    surfaceTint = Ink.Black,
    error = Ink.Danger,
)

@Composable
fun MochatTheme(content: @Composable () -> Unit) =
    run {
        val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
        androidx.compose.runtime.LaunchedEffect(systemDark) { Ink.refresh(systemDark) }
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = Ink.Light
                isAppearanceLightNavigationBars = Ink.Light
            }
        }
    }.let {
    MaterialTheme(colorScheme = scheme(), typography = Ink.Face?.let { face ->
        with(Type) {
            copy(displayLarge = displayLarge.copy(fontFamily = face), headlineMedium = headlineMedium.copy(fontFamily = face), titleLarge = titleLarge.copy(fontFamily = face),
                titleMedium = titleMedium.copy(fontFamily = face), titleSmall = titleSmall.copy(fontFamily = face), bodyLarge = bodyLarge.copy(fontFamily = face),
                bodyMedium = bodyMedium.copy(fontFamily = face), bodySmall = bodySmall.copy(fontFamily = face), labelLarge = labelLarge.copy(fontFamily = face),
                labelMedium = labelMedium.copy(fontFamily = face), labelSmall = labelSmall.copy(fontFamily = face))
        }
    } ?: Type) {
        CompositionLocalProvider(LocalContentColor provides Ink.White, content = content)
    }
    }
