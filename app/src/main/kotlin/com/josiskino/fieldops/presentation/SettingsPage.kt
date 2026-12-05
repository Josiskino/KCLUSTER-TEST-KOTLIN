package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as AccessibilityRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.Technician
import com.josiskino.fieldops.sync.PushRegistrationWorker

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
internal fun WorkspaceSettings(
    role: Role,
    selectRole: (Role) -> Unit,
    language: Language,
    selectLanguage: (Language) -> Unit,
    technician: Technician?,
    technicians: List<Technician>,
    selectTechnician: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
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

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)

            SettingsSection(stringResource(R.string.workspace)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Role.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = role == option,
                            onClick = { selectRole(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, Role.entries.size),
                        ) { Text(stringResource(option.label())) }
                    }
                }
            }

            SettingsSection(stringResource(R.string.language)) {
                Language.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = language == option,
                            role = AccessibilityRole.RadioButton,
                            onClick = { selectLanguage(option) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = language == option, onClick = null)
                        Text(stringResource(option.label()), Modifier.padding(start = 12.dp))
                    }
                }
            }

            if (technician != null) {
                SettingsSection(stringResource(R.string.demo_technician)) {
                    technicians.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = option.id == technician.id,
                                role = AccessibilityRole.RadioButton,
                                onClick = { selectTechnician(option.id) },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(option.name)
                                Text(
                                    option.zone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (option.id == technician.id) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            SettingsSection(stringResource(R.string.notifications)) {
                if (!configured) {
                    Text(stringResource(R.string.push_unconfigured), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = optedIn,
                            enabled = !loadingToken,
                            role = AccessibilityRole.Switch,
                        ) { enabled ->
                            when {
                                !enabled -> disablePush()
                                Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED ->
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else -> enablePush()
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(if (loadingToken) R.string.push_loading else R.string.enable_push),
                            Modifier.weight(1f),
                        )
                        Switch(checked = optedIn, onCheckedChange = null, enabled = !loadingToken)
                    }
                    if (tokenError) Text(stringResource(R.string.push_failed), color = MaterialTheme.colorScheme.error)
                }
            }

            if (configured && optedIn) {
                SettingsSection(stringResource(R.string.diagnostics)) {
                    Text(
                        stringResource(R.string.diagnostics_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        enabled = !loadingToken,
                        onClick = { token?.let(::copyToken) ?: requestToken(thenCopy = true) },
                    ) {
                        Text(stringResource(if (copied) R.string.token_copied else R.string.copy_token))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            title,
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

private fun Language.label(): Int = when (this) {
    Language.SYSTEM -> R.string.language_system
    Language.ENGLISH -> R.string.language_en
    Language.FRENCH -> R.string.language_fr
}
