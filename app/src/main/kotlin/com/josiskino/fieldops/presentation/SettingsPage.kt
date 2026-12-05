package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import kotlinx.coroutines.launch
import java.text.Normalizer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.IconButton
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as AccessibilityRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.josiskino.fieldops.BuildConfig
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.InterventionMetrics
import com.josiskino.fieldops.domain.InterventionStatus
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.isOverdue
import com.josiskino.fieldops.sync.PushRegistrationWorker
import java.time.Instant

/** Pages inside the Settings tab. The app bar shows the title and a back arrow below MAIN. */
internal enum class SettingsRoute(@param:StringRes val title: Int) {
    MAIN(R.string.settings),
    LANGUAGE(R.string.language),
    PROFILE(R.string.my_profile),
    TEAM(R.string.team),
}

@Composable
internal fun SettingsPage(
    state: WorkspaceUiState,
    now: Instant,
    route: SettingsRoute,
    onNavigate: (SettingsRoute) -> Unit,
    selectRole: (Role) -> Unit,
    selectLanguage: (Language) -> Unit,
    selectTechnician: (String) -> Unit,
    onTechnicianDetails: (String) -> Unit,
    onLocateTechnician: (String) -> Unit,
) {
    when (route) {
        SettingsRoute.MAIN -> SettingsHome(state, now, onNavigate, selectRole)
        SettingsRoute.LANGUAGE -> ChoiceList(
            options = Language.entries,
            selected = state.language,
            label = { stringResource(it.label()) },
            leading = { language ->
                when (language) {
                    Language.SYSTEM -> IconBadge(painterResource(R.drawable.ic_language))
                    Language.ENGLISH -> CodeBadge("EN")
                    Language.FRENCH -> CodeBadge("FR")
                }
            },
            onSelect = {
                selectLanguage(it)
                onNavigate(SettingsRoute.MAIN)
            },
        )
        SettingsRoute.PROFILE -> ChoiceList(
            options = state.technicians,
            selected = state.technicians.firstOrNull { it.id == state.technicianId },
            label = { it.name },
            supporting = { it.zone },
            leading = { TechnicianInitials(it.name) },
            onSelect = {
                selectTechnician(it.id)
                onNavigate(SettingsRoute.MAIN)
            },
        )
        SettingsRoute.TEAM -> TeamList(state, now, onTechnicianDetails, onLocateTechnician)
    }
}

@Suppress("DEPRECATION")
@Composable
private fun SettingsHome(
    state: WorkspaceUiState,
    now: Instant,
    onNavigate: (SettingsRoute) -> Unit,
    selectRole: (Role) -> Unit,
) {
    val context = LocalContext.current
    val manager = state.role == Role.MANAGER
    val technician = state.technicians.firstOrNull { it.id == state.technicianId }
    val configured = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    var token by remember { mutableStateOf<String?>(null) }
    var loadingToken by remember { mutableStateOf(false) }
    var tokenError by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var optedIn by remember { mutableStateOf(configured && FirebaseMessaging.getInstance().isAutoInitEnabled) }

    fun copyToken(value: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("FCM", value))
        copied = true
    }
    fun requestToken(thenCopy: Boolean) {
        loadingToken = true
        tokenError = false
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            loadingToken = false
            if (task.isSuccessful) {
                token = task.result
                // Debug builds print the token so a test push can target this device.
                if (BuildConfig.DEBUG) Log.d("FieldOpsPush", "FCM token: ${task.result}")
                if (thenCopy) copyToken(task.result)
            } else tokenError = true
        }
    }
    fun enablePush() {
        if (!configured) return
        FirebaseMessaging.getInstance().isAutoInitEnabled = true
        optedIn = true
        PushRegistrationWorker.schedule(context)
        requestToken(thenCopy = false)
    }
    fun disablePush() {
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = false
        messaging.deleteToken()
        optedIn = false
        token = null
        copied = false
        PushRegistrationWorker.schedule(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enablePush() else tokenError = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Who is using the app, so the active workspace is obvious.
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (manager) {
                        IconBadge(painterResource(R.drawable.ic_group), size = 48)
                    } else {
                        TechnicianInitials(technician?.name.orEmpty(), size = 48)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (manager) stringResource(R.string.manager) else technician?.name.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (manager) {
                                stringResource(R.string.supervision_subtitle)
                            } else {
                                "${stringResource(R.string.technician)} · ${technician?.zone.orEmpty()}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SegmentedTabs(
                    labels = Role.entries.map { stringResource(it.label()) },
                    selectedIndex = state.role.ordinal,
                    onSelected = { index -> Role.entries[index].takeIf { it != state.role }?.let(selectRole) },
                )
            }
        }

        SettingsGroup(stringResource(R.string.account)) {
            if (manager) {
                val overdue = state.interventions.count { it.isOverdue(now) }
                SettingsRow(
                    icon = painterResource(R.drawable.ic_group),
                    title = stringResource(R.string.team),
                    subtitle = stringResource(R.string.team_summary, state.technicians.size, overdue),
                    onClick = { onNavigate(SettingsRoute.TEAM) },
                )
            } else {
                SettingsRow(
                    icon = rememberVectorPainter(Icons.Default.Person),
                    title = stringResource(R.string.my_profile),
                    subtitle = technician?.let { "${it.name} · ${it.zone}" },
                    onClick = { onNavigate(SettingsRoute.PROFILE) },
                )
            }
        }

        SettingsGroup(stringResource(R.string.preferences)) {
            SettingsRow(
                icon = painterResource(R.drawable.ic_language),
                title = stringResource(R.string.language),
                subtitle = stringResource(state.language.label()),
                onClick = { onNavigate(SettingsRoute.LANGUAGE) },
            )
            if (!manager) {
                RowDivider()
                if (configured) {
                    SettingsRow(
                        icon = rememberVectorPainter(Icons.Default.Notifications),
                        title = stringResource(if (loadingToken) R.string.push_loading else R.string.enable_push),
                        subtitle = stringResource(if (tokenError) R.string.push_failed else R.string.push_subtitle),
                        onClick = if (loadingToken) null else {
                            {
                                when {
                                    optedIn -> disablePush()
                                    Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED ->
                                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    else -> enablePush()
                                }
                            }
                        },
                        role = AccessibilityRole.Switch,
                        trailing = { Switch(checked = optedIn, onCheckedChange = null, enabled = !loadingToken) },
                    )
                } else {
                    SettingsRow(
                        icon = rememberVectorPainter(Icons.Default.Notifications),
                        title = stringResource(R.string.enable_push),
                        subtitle = stringResource(R.string.push_unconfigured),
                    )
                }
            }
        }

        if (!manager && configured && optedIn) {
            SettingsGroup(stringResource(R.string.support)) {
                SettingsRow(
                    icon = rememberVectorPainter(Icons.Default.Build),
                    title = stringResource(R.string.copy_fcm_token),
                    subtitle = stringResource(if (copied) R.string.token_copied else R.string.diagnostics_hint),
                    onClick = if (loadingToken) null else { { token?.let(::copyToken) ?: requestToken(thenCopy = true) } },
                )
            }
        }

        SettingsGroup(stringResource(R.string.about)) {
            SettingsRow(
                icon = rememberVectorPainter(Icons.Default.Info),
                title = stringResource(R.string.app_version),
                subtitle = "FieldOps ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            )
        }
    }
}

/** Contact-book style team list: search, alphabetical sections and an A to Z index. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TeamList(
    state: WorkspaceUiState,
    now: Instant,
    onDetails: (String) -> Unit,
    onLocate: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim()
    val sections = remember(state.technicians, search) {
        state.technicians
            .filter { search.isEmpty() || it.name.contains(search, ignoreCase = true) || it.zone.contains(search, ignoreCase = true) }
            .sortedBy { it.name.indexKey() }
            .groupBy { it.name.indexKey().firstOrNull()?.takeIf(Char::isLetter) ?: '#' }
            .toSortedMap()
    }
    // Position of each letter header in the lazy list, for the index.
    val headerIndex = remember(sections) {
        var position = 0
        sections.mapValues { (_, members) -> position.also { position += members.size + 1 } }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        SearchField(
            query, { query = it }, stringResource(R.string.search_team),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )
        if (sections.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        Row(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                sections.forEach { (letter, members) ->
                    stickyHeader(key = "header-$letter") {
                        Text(
                            letter.toString(),
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                                .padding(start = 20.dp, top = 10.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(members, key = { it.id }) { technician ->
                        val assigned = state.interventions.filter { it.technicianId == technician.id }
                        val metrics = InterventionMetrics.from(assigned)
                        val overdue = assigned.count { it.isOverdue(now) }
                        Row(
                            Modifier.fillMaxWidth().clickable { onDetails(technician.id) }
                                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TechnicianInitials(technician.name, size = 44)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                // The status badge sits on the name line, like a tag next to a contact.
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        technician.name,
                                        Modifier.weight(1f, fill = false),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (overdue > 0) StatusPill(stringResource(R.string.overdue_badge, overdue), overdueTone(), compact = true)
                                    else StatusPill(stringResource(R.string.on_track), InterventionStatus.COMPLETED.tone(), compact = true)
                                }
                                Text(
                                    stringResource(R.string.technician_stats, technician.zone, metrics.completed, metrics.eligible),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onLocate(technician.id) }) {
                                Icon(Icons.Default.LocationOn, stringResource(R.string.locate), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            AlphabetIndex(
                available = sections.keys,
                onLetter = { letter ->
                    // Jump to the letter, or the next one that has people.
                    val target = sections.keys.firstOrNull { it >= letter } ?: sections.keys.last()
                    headerIndex[target]?.let { scope.launch { listState.scrollToItem(it) } }
                },
            )
        }
    }
}

@Composable
private fun AlphabetIndex(available: Set<Char>, onLetter: (Char) -> Unit) {
    val letters = ('A'..'Z').toList()
    var active by remember { mutableStateOf<Char?>(null) }
    val colors = MaterialTheme.colorScheme
    fun pick(y: Float, height: Int) {
        val index = (y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val letter = letters[index]
        if (letter != active) {
            active = letter
            onLetter(letter)
        }
    }
    Column(
        Modifier.fillMaxHeight().width(28.dp).padding(vertical = 8.dp)
            .pointerInput(Unit) {
                detectTapGestures(onPress = { offset ->
                    pick(offset.y, size.height)
                    tryAwaitRelease()
                    active = null
                })
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { active = null },
                    onDragCancel = { active = null },
                ) { change, _ -> pick(change.position.y, size.height) }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { letter ->
            val enabled = letter in available
            Text(
                letter.toString(),
                fontSize = 11.sp,
                fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    letter == active -> colors.primary
                    enabled -> colors.onSurface
                    else -> colors.onSurfaceVariant.copy(alpha = 0.45f)
                },
            )
        }
    }
}

/** Sort and index key without accents, so "Émile" files under E. */
private fun String.indexKey(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").uppercase()

@Composable
private fun <T> ChoiceList(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    supporting: ((T) -> String)? = null,
    leading: (@Composable (T) -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
        ) {
            options.forEachIndexed { index, option ->
                if (index > 0) RowDivider()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable(role = AccessibilityRole.RadioButton) { onSelect(option) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    leading?.invoke(option)
                    Column(Modifier.weight(1f)) {
                        Text(label(option))
                        supporting?.let {
                            Text(
                                it(option),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (option == selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title.uppercase(),
            Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
        ) { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: Painter,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    role: AccessibilityRole = AccessibilityRole.Button,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = role, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IconBadge(icon: Painter, size: Int = 36) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size((size * 0.55f).dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CodeBadge(code: String) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(code, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TechnicianInitials(name: String, size: Int = 40) {
    val initials = name.split(' ', '.').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
    Box(
        Modifier.size(size.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@StringRes
private fun Language.label(): Int = when (this) {
    Language.SYSTEM -> R.string.language_system
    Language.ENGLISH -> R.string.language_en
    Language.FRENCH -> R.string.language_fr
}
