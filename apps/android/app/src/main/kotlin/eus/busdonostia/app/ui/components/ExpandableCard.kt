package eus.busdonostia.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens

/** Cabecera accionable y controles independientes, con un único cuerpo visible por acordeón. */
@Composable
fun ExpandableCard(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    header: @Composable () -> Unit,
    content: @Composable (footerModifier: Modifier) -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val motion = rememberEffectiveMotionTokens()
    val isExpanded by rememberUpdatedState(expanded)
    val footer = remember { BringIntoViewRequester() }
    val headerFocus = remember { FocusRequester() }
    var bodyHadFocus by remember { mutableStateOf(false) }
    val expandedByUser = remember { mutableStateOf(false) }
    val heightSpec = if (reducedMotion) snap<IntSize>() else spring(
        dampingRatio = motion.springNoBounceDamping,
        stiffness = motion.accordionSpringStiffness,
    )
    val chevronTarget = when {
        !expanded -> 0f
        reducedMotion -> MotionTokens.MicroInteractions.ACCORDION_CHEVRON_ROTATION_DEG
        else -> motion.accordionChevronRotationDeg
    }
    val chevronAngle by animateFloatAsState(
        targetValue = chevronTarget,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = motion.accordionChevronDamping,
            stiffness = motion.accordionSpringStiffness,
        ),
        label = "accordionChevron",
    )
    val stateLabel = stringResource(if (expanded) R.string.card_expanded else R.string.card_collapsed)
    val actionLabel = stringResource(if (expanded) R.string.card_collapse else R.string.card_expand)
    var revealFooter by remember { mutableStateOf(false) }

    LaunchedEffect(expanded, revealFooter) {
        if (expanded && expandedByUser.value && (revealFooter || reducedMotion)) {
            footer.bringIntoView()
            expandedByUser.value = false
            revealFooter = false
        }
        if (!expanded) {
            if (bodyHadFocus) headerFocus.requestFocus()
            bodyHadFocus = false
            revealFooter = false
        }
    }

    val cardContent: @Composable () -> Unit = {
        Column(
            Modifier.animateContentSize(heightSpec) { initial, target ->
                if (expanded && target.height > initial.height) revealFooter = true
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(headerFocus)
                        .semantics { stateDescription = stateLabel }
                        .clickable(onClickLabel = actionLabel, role = Role.Button) {
                            expandedByUser.value = !expanded
                            onToggle()
                        }
                        .heightIn(min = DesignTokens.touchTargetMin)
                        .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingMd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
                ) {
                    Box(Modifier.weight(1f)) { header() }
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { rotationZ = chevronAngle },
                    )
                }
                trailingAction?.invoke()
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .onFocusChanged { if (isExpanded) bodyHadFocus = it.hasFocus }
                        .focusGroup()
                        .padding(horizontal = DesignTokens.spacingLg)
                        .padding(bottom = DesignTokens.spacingMd),
                ) {
                    content(Modifier.bringIntoViewRequester(footer))
                }
            }
        }
    }
    if (accent == null) {
        BorderedCard(modifier = modifier, content = cardContent)
    } else {
        AccentRailCard(accentColor = accent, modifier = modifier, content = cardContent)
    }
}
