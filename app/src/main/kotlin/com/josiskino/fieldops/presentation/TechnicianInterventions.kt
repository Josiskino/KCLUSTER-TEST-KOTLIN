package com.josiskino.fieldops.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Intervention
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.SyncState
import kotlinx.coroutines.launch

private enum class MissionFilter(val status: InterventionStatus?, @param:StringRes val label: Int) {
    ALL(null, R.string.filter_all),
    SCHEDULED(InterventionStatus.SCHEDULED, R.string.filter_scheduled),
    IN_PROGRESS(InterventionStatus.IN_PROGRESS, R.string.in_progress),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TechnicianInterventions(
    interventions: List<Intervention>,
    onSelect: (String) -> Unit,
    onStart: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(MissionFilter.ALL) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val search = query.trim()
    val matching = interventions.filter {
        search.isEmpty() || listOf(
            SeedText.localize(context, it.title), SeedText.localize(context, it.client), it.reference, it.address,
        ).any { field -> field.contains(search, ignoreCase = true) }
    }
    val visible = filter.status?.let { status -> matching.filter { it.status == status } } ?: matching
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SectionHeading(stringResource(R.string.my_interventions)) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Hint(stringResource(R.string.search_placeholder)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
            )
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MissionFilter.entries.forEach { option ->
                    val count = matching.count { option.status == null || it.status == option.status }
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(stringResource(R.string.filter_count, stringResource(option.label), count)) },
                    )
                }
            }
        }
        if (visible.isEmpty()) item { Text(stringResource(R.string.empty_interventions)) }
        items(visible, key = { it.id }) { intervention ->
            val open = { onSelect(intervention.id) }
            if (intervention.status == InterventionStatus.SCHEDULED && intervention.syncState != SyncState.ERROR) {
                SwipeToStart(onStart = { onStart(intervention.id) }) {
                    InterventionCard(intervention, open)
                }
            } else {
                InterventionCard(intervention, open)
            }
        }
    }
}

@Composable
private fun SwipeToStart(onStart: () -> Unit, content: @Composable () -> Unit) {
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromEndToStart = false,
        onDismiss = {
            if (it == SwipeToDismissBoxValue.StartToEnd) {
                onStart()
                scope.launch { swipe.reset() }
            }
        },
        backgroundContent = {
            Surface(
                Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
            ) {
                Box(contentAlignment = Alignment.CenterStart) {
                    Text(stringResource(R.string.start), Modifier.padding(horizontal = 16.dp))
                }
            }
        },
    ) {
        content()
    }
}
