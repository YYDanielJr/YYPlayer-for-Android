package yy.daniel.yyplayerforandroid.ui

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@get:ChecksSdkIntAtLeast(api = 33)
internal val glassAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= 33 && Api33Glass.shaderSupported()

/** UI-facing capture handle. Only the API 33 implementation owns a graphics layer. */
internal open class HyperBackdrop(val capture: Modifier)
internal val FlatBackdrop = HyperBackdrop(Modifier)
internal val LocalHeaderBackdrop = staticCompositionLocalOf { FlatBackdrop }

@Composable
internal fun rememberHyperBackdrop(): HyperBackdrop =
    if (glassAvailable) Api33Glass.rememberBackdrop() else FlatBackdrop

internal fun Modifier.hyperCapture(backdrop: HyperBackdrop) = then(backdrop.capture)

@Composable
internal fun HyperToolbar(backdrop: HyperBackdrop, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    if (glassAvailable) Api33Glass.Toolbar(backdrop, modifier, content)
    else Surface(modifier, shape = CircleShape, color = MiuixTheme.colorScheme.surface) { Box { content(Modifier) } }
}
