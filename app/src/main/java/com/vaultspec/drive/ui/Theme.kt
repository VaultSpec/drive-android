package com.vaultspec.drive.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.vaultspec.drive.R

// ─── Tokens ──────────────────────────────────────────────────────────────────
// Grounds, surfaces, text and type are the VaultSpec app tokens (Pass Android ui/Theme.kt, Pass web, Mail web).
// The accent is Drive's own: the teal of the Drive icon (#1FCFB0 → #0B7F8C), the same values as Drive web's styles.css.

@Immutable
data class DriveColors(
    val background: Color, val side: Color, val surface: Color, val raised: Color, val pressed: Color,
    val outline: Color, val strong: Color,
    val text: Color, val body: Color, val muted: Color, val faint: Color,
    /** [accent] fills selected and primary controls under [onAccent]; [accentText] is the brand colour for text and icons. */
    val accent: Color, val onAccent: Color, val accentText: Color,
    val success: Color, val danger: Color, val dark: Boolean,
)

// Contrast (WCAG): text on surface 15.8:1, muted on surface 6.2:1, white on accent 4.5:1, accentText 9.6:1 on dark
// surfaces and 5.9:1 on white. Faint is for placeholders only. Same values as Drive's web/src/styles.css.
internal val DarkColors = DriveColors(
    background = Color(0xFF0B0B0C), side = Color(0xFF111113), surface = Color(0xFF1B1B1E), raised = Color(0xFF26262A),
    pressed = Color(0xFF2E2E33), outline = Color(0xFF29292D), strong = Color(0xFF3A3A40),
    text = Color(0xFFF5F5F7), body = Color(0xFFD9D9DF), muted = Color(0xFF9A9AA3), faint = Color(0xFF6B6B73),
    accent = Color(0xFF0E8F86), onAccent = Color.White, accentText = Color(0xFF45D7BD),
    success = Color(0xFF34D399), danger = Color(0xFFFF5A5F), dark = true,
)
private val LightColors = DriveColors(
    background = Color.White, side = Color(0xFFF2F2F4), surface = Color(0xFFF2F2F4), raised = Color(0xFFE9E9ED),
    pressed = Color(0xFFE0E0E5), outline = Color(0xFFE4E4E8), strong = Color(0xFFD0D0D7),
    text = Color(0xFF131A2E), body = Color(0xFF2C3345), muted = Color(0xFF5B6478), faint = Color(0xFF8B92A3),
    accent = Color(0xFF0E8F86), onAccent = Color.White, accentText = Color(0xFF0A7366),
    success = Color(0xFF12855C), danger = Color(0xFFD93036), dark = false,
)

val LocalDriveColors = staticCompositionLocalOf { DarkColors }
val Palette: DriveColors @Composable get() = LocalDriveColors.current

/** The Drive icon's gradient. For artwork (the logo), not behind text. */
val LogoGradient = Brush.linearGradient(listOf(Color(0xFF1FCFB0), Color(0xFF0B7F8C)))

/** The one primary action (New, Upload): deep enough for white labels at both ends (web --gradient). */
val ActionGradient = Brush.horizontalGradient(listOf(Color(0xFF0B8579), Color(0xFF0A6E7C)))

/** Mail's share of the storage meter, as on the web. */
val MailInk = Color(0xFF8B7BFF)

val Favorite = Color(0xFFFFD23F)

fun parseHex(hex: String): Color? =
    hex.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

private val AvatarTones = listOf(0xFF5B4B8A, 0xFF2F6B55, 0xFF8A5A3C, 0xFF3C5F8A, 0xFF8A3C5F, 0xFF5F6B2F, 0xFF3C7A8A, 0xFF7A4B2F)

/** The same tone the web app picks for an address (web/src/ui/bits.tsx). */
fun avatarTone(email: String): Color {
    var h = 0L
    for (c in email) h = (h * 31 + c.code) and 0xFFFFFFFFL
    return Color(AvatarTones[(h % AvatarTones.size).toInt()])
}

fun initials(name: String, email: String): String {
    val words = name.filter { it.isLetterOrDigit() || it == ' ' }.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val s = ((words.firstOrNull()?.take(1) ?: "") + (if (words.size > 1) words.last().take(1) else "")).uppercase()
    return s.ifEmpty { email.take(1).uppercase() }
}

/** 4pt steps. */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Corner radii, as on the web: 14 (rows, chips' cards), 20 (cards, sheets), 28 (dialogs). Controls are pills. */
object Radius {
    val small = 14.dp
    val medium = 20.dp
    val large = 28.dp
}

val Pill: Shape = RoundedCornerShape(50)

private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold), Font(R.font.inter_bold, FontWeight.Bold),
)

private fun style(size: Double, weight: FontWeight, line: Double = size * 1.35, tracking: Double = 0.0, features: String? = null) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.sp,
              fontFeatureSettings = features)

private val DriveTypography = Typography(
    displaySmall = style(36.0, FontWeight.SemiBold, line = 44.0, tracking = -1.2),
    headlineLarge = style(30.0, FontWeight.Bold, tracking = -0.9), headlineMedium = style(26.0, FontWeight.Bold, tracking = -0.7),
    headlineSmall = style(22.0, FontWeight.Bold, tracking = -0.5),
    titleLarge = style(18.0, FontWeight.SemiBold, tracking = -0.2), titleMedium = style(16.0, FontWeight.SemiBold, tracking = -0.1),
    titleSmall = style(14.0, FontWeight.SemiBold), bodyLarge = style(16.0, FontWeight.Normal, line = 24.0),
    bodyMedium = style(14.0, FontWeight.Normal), bodySmall = style(13.0, FontWeight.Normal),
    labelLarge = style(15.0, FontWeight.SemiBold), labelMedium = style(13.0, FontWeight.Medium, features = "tnum"),
    labelSmall = style(12.0, FontWeight.Medium, features = "tnum"),
)

private val DriveShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.small), small = RoundedCornerShape(Radius.small),
    medium = RoundedCornerShape(Radius.medium), large = RoundedCornerShape(Radius.large), extraLarge = RoundedCornerShape(Radius.large),
)

/** Light, dark, or the same as Android, kept in the app's preferences. */
object Appearance {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    private var state: MutableState<String>? = null
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun mode(context: Context): MutableState<String> =
        state ?: mutableStateOf(prefs(context).getString("mode", SYSTEM) ?: SYSTEM).also { state = it }

    fun set(context: Context, mode: String) {
        mode(context).value = mode
        prefs(context).edit().putString("mode", mode).apply()
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
fun DriveTheme(content: @Composable () -> Unit) {
    val dark = when (Appearance.mode(LocalContext.current).value) {
        Appearance.DARK -> true
        Appearance.LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val p = if (dark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        view.context.activity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accentText, onPrimary = p.onAccent, primaryContainer = p.raised, onPrimaryContainer = p.text,
        secondary = p.muted, onSecondary = p.background, secondaryContainer = p.pressed, onSecondaryContainer = p.text,
        tertiary = p.muted, background = p.background, onBackground = p.text, surface = p.background, onSurface = p.text,
        surfaceVariant = p.raised, onSurfaceVariant = p.muted, outline = p.strong, outlineVariant = p.outline,
        surfaceContainerLowest = p.background, surfaceContainerLow = p.side, surfaceContainer = p.surface,
        surfaceContainerHigh = p.raised, surfaceContainerHighest = p.pressed, surfaceTint = Color.Transparent,
        inverseSurface = p.text, inverseOnSurface = p.background, error = p.danger, onError = Color.White,
    )
    CompositionLocalProvider(LocalDriveColors provides p) {
        MaterialTheme(colorScheme = scheme, typography = DriveTypography, shapes = DriveShapes) {
            CompositionLocalProvider(LocalContentColor provides p.text, content = content)
        }
    }
}
