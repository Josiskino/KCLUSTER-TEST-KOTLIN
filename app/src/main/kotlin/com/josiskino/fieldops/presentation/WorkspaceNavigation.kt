package com.josiskino.fieldops.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as AccessibilityRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Role

internal enum class WorkspacePane { OPERATIONS, MAP, CALENDAR, SYNC, SETTINGS }

@Composable
internal fun WorkspaceTabs(selected: WorkspacePane, role: Role, onSelect: (WorkspacePane) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = colors.onSurface.copy(alpha = 0.10f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).selectableGroup()) {
                WorkspacePane.entries.forEach { pane ->
                    val active = pane == selected
                    val label = stringResource(when (pane) {
                        WorkspacePane.OPERATIONS -> if (role == Role.MANAGER) R.string.overview else R.string.list
                        WorkspacePane.MAP -> R.string.map
                        WorkspacePane.CALENDAR -> R.string.calendar
                        WorkspacePane.SYNC -> R.string.short_sync
                        WorkspacePane.SETTINGS -> R.string.settings
                    })
                    val icon = when (pane) {
                        WorkspacePane.OPERATIONS -> Icons.AutoMirrored.Filled.List
                        WorkspacePane.MAP -> Icons.Default.LocationOn
                        WorkspacePane.CALENDAR -> Icons.Default.DateRange
                        WorkspacePane.SYNC -> Icons.Default.Refresh
                        WorkspacePane.SETTINGS -> Icons.Default.Settings
                    }
                    val tint by animateColorAsState(if (active) colors.primary else colors.onSurfaceVariant)
                    val indicator by animateColorAsState(
                        if (active) colors.primary.copy(alpha = 0.10f) else Color.Transparent,
                    )
                    Box(
                        // No ripple: the animated pill already confirms the tap.
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            .selectable(
                                selected = active,
                                interactionSource = null,
                                indication = null,
                                role = AccessibilityRole.Tab,
                                onClick = { onSelect(pane) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier.background(indicator, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 16.dp, vertical = 4.dp).size(24.dp),
                                tint = tint,
                            )
                            Text(
                                label,
                                Modifier.padding(top = 2.dp),
                                color = tint,
                                fontSize = 10.sp,
                                maxLines = 1,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Compact workspace switch for the app bar. The full choice also lives in Settings. */
@Composable
internal fun RoleMenu(selected: Role, onSelect: (Role) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.padding(end = 12.dp).heightIn(min = 36.dp),
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(selected.label()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.role_menu))
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            Role.entries.forEach { role ->
                DropdownMenuItem(
                    text = { Text(stringResource(role.label())) },
                    leadingIcon = {
                        if (role == selected) Icon(Icons.Default.Check, contentDescription = null)
                        else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        open = false
                        if (role != selected) onSelect(role)
                    },
                )
            }
        }
    }
}

internal fun Role.label(): Int = if (this == Role.TECHNICIAN) R.string.technician else R.string.manager
