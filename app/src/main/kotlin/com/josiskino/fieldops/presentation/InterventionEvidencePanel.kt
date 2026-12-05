package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.InterventionEvidence
import com.josiskino.fieldops.domain.PhotoSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun InterventionEvidencePanel(
    evidence: InterventionEvidence,
    editable: Boolean,
    onPhoto: (PhotoSlot, ByteArray) -> Unit,
    onSaveObservations: (String) -> Unit,
    loadEvidenceFile: suspend (String) -> ByteArray?,
) {
    val context = LocalContext.current
    var requestedSlot by rememberSaveable { mutableStateOf<PhotoSlot?>(null) }
    var cameraSlot by remember { mutableStateOf<PhotoSlot?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var observations by rememberSaveable(evidence.observations) { mutableStateOf(evidence.observations) }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraSlot = requestedSlot.takeIf { granted }
        permissionDenied = !granted
        requestedSlot = null
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.photos), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple(PhotoSlot.BEFORE, R.string.photo_before, evidence.beforePhotoId),
                    Triple(PhotoSlot.AFTER, R.string.photo_after, evidence.afterPhotoId),
                ).forEach { (slot, labelId, id) ->
                    val label = stringResource(labelId)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (id != null) EvidenceImage(id, label, loadEvidenceFile)
                        if (editable) {
                            OutlinedButton(
                                onClick = {
                                    permissionDenied = false
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                        PackageManager.PERMISSION_GRANTED
                                    ) {
                                        cameraSlot = slot
                                    } else {
                                        requestedSlot = slot
                                        requestCamera.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(label) }
                        }
                    }
                }
            }
            if (permissionDenied) Text(stringResource(R.string.camera_permission_denied), color = MaterialTheme.colorScheme.error)
            if (editable) {
                OutlinedTextField(
                    value = observations,
                    onValueChange = { observations = it.take(1_000) },
                    label = { Text(stringResource(R.string.observations)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                OutlinedButton(
                    onClick = { onSaveObservations(observations) },
                    enabled = evidence.observations != observations,
                ) { Text(stringResource(R.string.save_observations)) }
            } else if (evidence.observations.isNotBlank()) {
                Text(stringResource(R.string.observations), style = MaterialTheme.typography.titleMedium)
                Text(evidence.observations)
            }
            val signatureId = evidence.signatureId
            val signer = evidence.signer
            if (signatureId != null && signer != null) {
                Text(stringResource(R.string.signed_by, signer))
                EvidenceImage(signatureId, stringResource(R.string.client_signature), loadEvidenceFile)
            }
        }
    }
    val slot = cameraSlot
    if (slot != null && editable) {
        CameraEvidenceDialog(
            onDismiss = { cameraSlot = null },
            onPhoto = { bytes ->
                onPhoto(slot, bytes)
                cameraSlot = null
            },
        )
    }
}

@Composable
private fun EvidenceImage(id: String, label: String, load: suspend (String) -> ByteArray?) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = id) {
        value = withContext(Dispatchers.IO) {
            load(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
    }
    bitmap?.let {
        Image(
            it,
            contentDescription = label,
            modifier = Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Fit,
        )
    }
}
