package com.josiskino.fieldops.presentation

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.client_signature)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.proof_ready, photoCount), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = signer,
                    onValueChange = { signer = it.take(120) },
                    label = { Text(stringResource(R.string.signer_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(areaLabel, style = MaterialTheme.typography.labelMedium)
                Canvas(
                    Modifier.fillMaxWidth().height(150.dp)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp))
                        .semantics { contentDescription = areaLabel }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { point -> strokes.add(listOf(point.normalized(size.width, size.height))) },
                            ) { change, _ ->
                                change.consume()
                                val index = strokes.lastIndex
                                if (index >= 0) {
                                    strokes[index] += change.position.normalized(size.width, size.height)
                                }
                            }
                        },
                ) {
                    strokes.forEach { stroke ->
                        stroke.zipWithNext().forEach { (start, end) ->
                            drawLine(
                                colors.onSurface,
                                Offset(start.x * size.width, start.y * size.height),
                                Offset(end.x * size.width, end.y * size.height),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
                TextButton(onClick = { strokes.clear() }, enabled = !submitting && strokes.isNotEmpty()) {
                    Text(stringResource(R.string.clear_signature))
                }
            }
        },
        confirmButton = {
            Surface(
                color = if (enabled) colors.primary else colors.surfaceVariant,
                contentColor = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
                    .semantics {
                        role = Role.Button
                        if (enabled) onClick { validate(); true } else disabled()
                    }
                    .pointerInput(enabled) {
                        if (enabled) detectTapGestures(onLongPress = { onValidate() })
                    },
            ) {
                Text(
                    stringResource(R.string.hold_to_validate),
                    Modifier.padding(14.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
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
