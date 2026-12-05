package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.domain.Technician
import com.josiskino.fieldops.sync.PushRegistrationWorker

@Suppress("DEPRECATION")
@Composable
internal fun WorkspaceSettings(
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
    var showTechnicians by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var optedIn by remember { mutableStateOf(configured && FirebaseMessaging.getInstance().isAutoInitEnabled) }
    fun enablePush() {
        if (!configured) return
        loadingToken = true
        tokenError = false
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = true
        optedIn = true
        messaging.token.addOnCompleteListener { task ->
            loadingToken = false
            if (task.isSuccessful) {
                token = task.result
                PushRegistrationWorker.schedule(context)
            } else tokenError = true
        }
    }
    var enableAfterPermission by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (enableAfterPermission && granted) enablePush()
        if (enableAfterPermission && !granted) tokenError = true
        enableAfterPermission = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
                Language.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = language == option,
                            role = Role.RadioButton,
                            onClick = { selectLanguage(option) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = language == option, onClick = null)
                        Text(stringResource(option.label()))
                    }
                }
                if (technician != null) {
                    Text(stringResource(R.string.demo_technician), style = MaterialTheme.typography.titleMedium)
                    Box {
                        OutlinedButton(onClick = { showTechnicians = true }) { Text(technician.name) }
                        DropdownMenu(showTechnicians, onDismissRequest = { showTechnicians = false }) {
                            technicians.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.name) },
                                    onClick = {
                                        selectTechnician(option.id)
                                        showTechnicians = false
                                    },
                                )
                            }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    OutlinedButton(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(stringResource(R.string.notification_permission))
                    }
                }
                if (!configured) Text(stringResource(R.string.push_unconfigured))
                if (configured) {
                    Button(
                        enabled = !loadingToken,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                enableAfterPermission = true
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else enablePush()
                        },
                    ) {
                        Text(stringResource(if (loadingToken) R.string.push_loading else R.string.enable_push))
                    }
                    if (optedIn && !loadingToken) {
                        TextButton(onClick = {
                            val messaging = FirebaseMessaging.getInstance()
                            messaging.isAutoInitEnabled = false
                            messaging.deleteToken()
                            optedIn = false
                            token = null
                            PushRegistrationWorker.schedule(context)
                        }) { Text(stringResource(R.string.disable_push)) }
                    }
                    if (tokenError) Text(stringResource(R.string.push_failed))
                    token?.let { value ->
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText("FCM", value))
                                copied = true
                            },
                        ) {
                            Text(stringResource(if (copied) R.string.token_copied else R.string.copy_token))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}

private fun Language.label(): Int = when (this) {
    Language.SYSTEM -> R.string.language_system
    Language.ENGLISH -> R.string.language_en
    Language.FRENCH -> R.string.language_fr
}
