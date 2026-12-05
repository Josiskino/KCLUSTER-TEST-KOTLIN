package com.josiskino.fieldops.presentation

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.ClientSignature
import java.io.ByteArrayOutputStream

@Composable
internal fun SignatureDialog(
    photoCount: Int,
    onDismiss: () -> Unit,
    onSign: (ClientSignature) -> Unit,
) {
    var signer by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val enabled = signer.isNotBlank() && strokes.any { it.size >= 2 } && !submitting
    val colors = MaterialTheme.colorScheme
    val areaLabel = stringResource(R.string.sign_here)
    val validate = {
        if (enabled) {
            submitting = true
            onSign(ClientSignature(signer, encodeSignature(strokes)))
        }
    }

    val onValidate by rememberUpdatedState(validate)

    val focusManager = LocalFocusManager.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss, enabled = !submitting) {
                        Icon(Icons.Default.Close, stringResource(R.string.dismiss))
                    }
                    Text(
                        stringResource(R.string.client_signature),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                HorizontalDivider(color = colors.outlineVariant)
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                        .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        Text(
                            stringResource(R.string.proof_ready, photoCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.signer_name), style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = signer,
                        onValueChange = { signer = it.take(120) },
                        placeholder = { Hint(stringResource(R.string.signer_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(areaLabel, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { strokes.clear() }, enabled = !submitting && strokes.isNotEmpty()) {
                            Text(stringResource(R.string.clear_signature))
                        }
                    }
                    SignaturePad(strokes, areaLabel)
                    Text(
                        stringResource(R.string.signature_caption),
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Surface(color = colors.surface, shadowElevation = 6.dp) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.hold_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        Surface(
                            color = if (enabled) colors.primary else colors.surfaceContainer,
                            contentColor = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .semantics {
                                    role = Role.Button
                                    if (enabled) onClick { validate(); true } else disabled()
                                }
                                .pointerInput(enabled) {
                                    if (enabled) detectTapGestures(onLongPress = { onValidate() })
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.hold_to_validate),
                                    Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A paper-like pad: always white with dark ink, matching the PNG that is stored. */
@Composable
private fun SignaturePad(strokes: SnapshotStateList<List<Offset>>, label: String) {
    val ink = Color(0xFF1A1A19)
    val guide = Color(0xFFBDBDB8)
    Canvas(
        Modifier.fillMaxWidth().height(220.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { point -> strokes.add(listOf(point.normalized(size.width, size.height))) },
                ) { change, _ ->
                    change.consume()
                    val index = strokes.lastIndex
                    if (index >= 0) strokes[index] += change.position.normalized(size.width, size.height)
                }
            },
    ) {
        val margin = 24.dp.toPx()
        val baseline = size.height * 0.74f
        drawLine(
            guide, Offset(margin, baseline), Offset(size.width - margin, baseline),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
        )
        val cross = 6.dp.toPx()
        val crossCenter = Offset(margin + cross, baseline - cross * 2)
        drawLine(guide, crossCenter + Offset(-cross, -cross), crossCenter + Offset(cross, cross), strokeWidth = 1.5.dp.toPx())
        drawLine(guide, crossCenter + Offset(-cross, cross), crossCenter + Offset(cross, -cross), strokeWidth = 1.5.dp.toPx())
        strokes.forEach { stroke ->
            stroke.zipWithNext().forEach { (start, end) ->
                drawLine(
                    ink,
                    Offset(start.x * size.width, start.y * size.height),
                    Offset(end.x * size.width, end.y * size.height),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun Offset.normalized(width: Int, height: Int) =
    Offset((x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f))

private fun encodeSignature(strokes: List<List<Offset>>): ByteArray {
    val width = 768
    val height = 432
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }
        strokes.forEach { stroke ->
            stroke.zipWithNext().forEach { (start, end) ->
                canvas.drawLine(start.x * width, start.y * height, end.x * width, end.y * height, ink)
            }
        }
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    } finally {
        bitmap.recycle()
    }
}
