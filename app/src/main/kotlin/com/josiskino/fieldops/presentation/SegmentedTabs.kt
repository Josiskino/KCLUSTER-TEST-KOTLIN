package com.josiskino.fieldops.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The 01Supplies sliding tab control: a grey track with a primary thumb that slides to the
 * selected segment. Used for every switch between views or filters.
 */
@Composable
internal fun SegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val track = colors.onSurface.copy(alpha = if (isSystemInDarkTheme()) 0.12f else 0.07f)
    BoxWithConstraints(
        modifier.fillMaxWidth().background(track, RoundedCornerShape(10.dp)).padding(4.dp),
    ) {
        val segment = maxWidth / labels.size
        val thumbOffset by animateDpAsState(segment * selectedIndex, label = "thumb")
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier.offset { IntOffset(thumbOffset.roundToPx(), 0) }.width(segment).fillMaxHeight()
                    .background(colors.primary, RoundedCornerShape(7.dp)),
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            labels.forEachIndexed { index, label ->
                val active = index == selectedIndex
                val text by animateColorAsState(if (active) colors.onPrimary else colors.onSurface, label = "text")
                Box(
                    Modifier.weight(1f).heightIn(min = 36.dp)
                        .selectable(
                            selected = active,
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelected(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        color = text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
