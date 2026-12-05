package com.josiskino.fieldops.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as AccessibilityRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Role

internal enum class WorkspacePane { OPERATIONS, MAP, SYNC }

@Composable
internal fun WorkspaceTabs(selected: WorkspacePane, role: Role, onSelect: (WorkspacePane) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = colors.onSurface.copy(alpha = 0.10f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).selectableGroup()) {
                WorkspacePane.entries.forEach { pane ->
                    val active = pane == selected
                    val label = stringResource(when (pane) {
                        WorkspacePane.OPERATIONS -> if (role == Role.MANAGER) R.string.overview else R.string.list
                        WorkspacePane.MAP -> R.string.map
                        WorkspacePane.SYNC -> R.string.sync
                    })
                    val icon = when (pane) {
                        WorkspacePane.OPERATIONS -> Icons.AutoMirrored.Filled.List
                        WorkspacePane.MAP -> Icons.Default.LocationOn
                        WorkspacePane.SYNC -> Icons.Default.Refresh
                    }
                    val tint by animateColorAsState(if (active) colors.primary else colors.onSurfaceVariant)
                    val indicator by animateColorAsState(
                        if (active) colors.primary.copy(alpha = 0.10f) else Color.Transparent,
                    )
                    Box(
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(active, role = AccessibilityRole.Tab, onClick = { onSelect(pane) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier.background(indicator, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 20.dp, vertical = 4.dp).size(24.dp),
                                tint = tint,
                            )
                            Text(
                                label,
                                Modifier.padding(top = 2.dp),
                                color = tint,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RoleSelector(selected: Role, onSelect: (Role) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .background(colors.onSurface.copy(alpha = 0.07f), shape).padding(4.dp),
    ) {
        val segment = maxWidth / Role.entries.size
        val thumbOffset by animateDpAsState(segment * selected.ordinal)
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset(x = thumbOffset).width(segment).fillMaxHeight().background(colors.primary, RoundedCornerShape(7.dp)))
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Role.entries.forEach { role ->
                val active = role == selected
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                        .selectable(active, role = AccessibilityRole.Tab, onClick = { onSelect(role) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (role == Role.TECHNICIAN) R.string.technician else R.string.manager),
                        Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        color = if (active) colors.onPrimary else colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
