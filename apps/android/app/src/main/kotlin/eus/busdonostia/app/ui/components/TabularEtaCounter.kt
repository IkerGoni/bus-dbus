package eus.busdonostia.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.CountdownRow
import eus.busdonostia.app.ui.theme.MonoFamily
import java.text.NumberFormat

object HapticTokens {
    val MinuteTick = HapticFeedbackType.TextHandleMove
}

@Composable
fun TabularEtaCounter(
    minutes: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = CountdownRow,
    color: Color = LocalContentColor.current,
    isDragging: Boolean = false,
    format: @Composable (Int) -> String = { stringResource(R.string.minutes_short, it) },
    unitStyle: TextStyle = style,
) {
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false } }
    val digits = numberFormat.format(minutes)
    val formatted = format(minutes)
    val start = formatted.indexOf(digits)
    if (start < 0) {
        Text(formatted, modifier = modifier, color = color, style = style, maxLines = 1, softWrap = false)
        return
    }

    val digitsStyle = style.copy(
        fontFamily = MonoFamily,
        fontFeatureSettings = "tnum, zero",
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    val prefix = formatted.substring(0, start)
    val suffix = formatted.substring(start + digits.length)
    val motion = rememberEffectiveMotionTokens()
    Row(modifier.clearAndSetSemantics { text = AnnotatedString(formatted) }) {
        if (prefix.isNotEmpty()) {
            Text(prefix, Modifier.alignByBaseline(), color, style = unitStyle, maxLines = 1, softWrap = false)
        }
        if (isDragging || LocalReducedMotion.current) {
            Text(digits, Modifier.alignByBaseline(), color, style = digitsStyle, maxLines = 1, softWrap = false)
        } else {
            AnimatedContent(
                targetState = minutes,
                modifier = Modifier.alignByBaseline(),
                transitionSpec = {
                    val decreasing = targetState < initialState
                    val enter = slideInVertically(tween(motion.minutesSlideInMs, easing = FastOutSlowInEasing)) {
                        if (decreasing) -it else it
                    } + fadeIn(tween(motion.minutesSlideInMs))
                    val exit = slideOutVertically(tween(motion.minutesSlideOutMs, easing = FastOutSlowInEasing)) {
                        if (decreasing) it else -it
                    } + fadeOut(tween(motion.minutesSlideOutMs))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "etaDigits",
            ) {
                Text(numberFormat.format(it), color = color, style = digitsStyle, maxLines = 1, softWrap = false)
            }
        }
        if (suffix.isNotEmpty()) {
            Text(suffix, Modifier.alignByBaseline(), color, style = unitStyle, maxLines = 1, softWrap = false)
        }
    }
}
