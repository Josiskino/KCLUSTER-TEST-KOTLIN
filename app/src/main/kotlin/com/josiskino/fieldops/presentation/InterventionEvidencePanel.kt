package com.josiskino.fieldops.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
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
    var observations by rememberSaveable { mutableStateOf(evidence.observations) }
    var stored by rememberSaveable { mutableStateOf(evidence.observations) }
    LaunchedEffect(evidence.observations) {
        // Adopt stored text only when the field has no unsaved edits, so typing during a save is kept.
        if (observations == stored) observations = evidence.observations
        stored = evidence.observations
    }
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
                    PhotoTile(
                        label = stringResource(labelId),
                        photoId = id,
                        editable = editable,
                        load = loadEvidenceFile,
                        modifier = Modifier.weight(1f),
                        onCapture = {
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
                    )
                }
            }
            if (permissionDenied) Text(stringResource(R.string.camera_permission_denied), color = MaterialTheme.colorScheme.error)
            if (editable) {
                val saveObservations by rememberUpdatedState(onSaveObservations)
                val saved by rememberUpdatedState(evidence.observations)
                LaunchedEffect(observations) {
                    if (observations == saved) return@LaunchedEffect
                    delay(800)
                    saveObservations(observations)
                }
                DisposableEffect(Unit) {
                    onDispose { if (observations != saved) saveObservations(observations) }
                }
                Text(stringResource(R.string.observations), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = observations,
                    onValueChange = { observations = it.take(1_000) },
                    placeholder = { Hint(stringResource(R.string.observations_placeholder)) },
                    supportingText = { Text(stringResource(R.string.observations_autosave)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    minLines = 3,
                )
            } else if (evidence.observations.isNotBlank()) {
                Text(stringResource(R.string.observations), style = MaterialTheme.typography.titleMedium)
                Text(evidence.observations)
            }
            val signatureId = evidence.signatureId
            val signer = evidence.signer
            if (signatureId != null && signer != null) {
                Text(stringResource(R.string.signed_by, signer))
                EvidenceImage(
                    signatureId,
                    stringResource(R.string.client_signature),
                    loadEvidenceFile,
                    Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
        }
    }
    val slot = cameraSlot
    if (slot != null && editable) {
        CameraEvidenceDialog(
            title = stringResource(if (slot == PhotoSlot.BEFORE) R.string.photo_title_before else R.string.photo_title_after),
            onDismiss = { cameraSlot = null },
            onPhoto = { bytes ->
                onPhoto(slot, bytes)
                cameraSlot = null
            },
        )
    }
}

@Composable
private fun PhotoTile(
    label: String,
    photoId: String?,
    editable: Boolean,
    load: suspend (String) -> ByteArray?,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(120.dp).clip(shape)
                .background(colors.surfaceContainer)
                .border(1.dp, colors.outlineVariant, shape)
                .clickable(enabled = editable, onClickLabel = label, onClick = onCapture),
            contentAlignment = Alignment.Center,
        ) {
            if (photoId != null) {
                EvidenceImage(photoId, label, load, Modifier.matchParentSize(), ContentScale.Crop)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_photo_camera),
                        contentDescription = null,
                        tint = if (editable) colors.primary else colors.onSurfaceVariant,
                    )
                    if (editable) Text(stringResource(R.string.add_photo), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (editable && photoId != null) {
                TextButton(onClick = onCapture, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.retake_photo))
                }
            }
        }
    }
}

@Composable
private fun EvidenceImage(
    id: String,
    label: String,
    load: suspend (String) -> ByteArray?,
    modifier: Modifier = Modifier,
    scale: ContentScale = ContentScale.Fit,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = id) {
        value = withContext(Dispatchers.IO) {
            load(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
    }
    bitmap?.let {
        Image(
            it,
            contentDescription = label,
            modifier = modifier,
            contentScale = scale,
        )
    }
}
