package com.josiskino.fieldops.presentation

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.josiskino.fieldops.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CameraEvidenceDialog(onDismiss: () -> Unit, onPhoto: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    val capture = remember {
        val resolution = ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build()
        ImageCapture.Builder().setResolutionSelector(resolution).setJpegQuality(85).build()
    }
    var ready by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, previewView) {
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val future = ProcessCameraProvider.getInstance(context)
        var active = true
        var provider: ProcessCameraProvider? = null
        future.addListener({
            if (active) {
                try {
                    val camera = future.get()
                    val selector = if (camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else CameraSelector.DEFAULT_FRONT_CAMERA
                    camera.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    provider = camera
                    ready = true
                } catch (_: Exception) {
                    failed = true
                }
            }
        }, executor)
        onDispose {
            active = false
            provider?.unbind(preview, capture)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!capturing) onDismiss() },
        title = { Text(stringResource(R.string.capture_photo)) },
        text = {
            if (failed) Text(stringResource(R.string.camera_failed))
            else AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth().height(300.dp))
        },
        confirmButton = {
            Button(
                enabled = ready && !capturing && !failed,
                onClick = {
                    capturing = true
                    scope.launch {
                        val file = runCatching {
                            withContext(Dispatchers.IO) { File.createTempFile("fieldops-camera-", ".jpg", context.cacheDir) }
                        }.getOrNull()
                        if (file == null) {
                            capturing = false
                            failed = true
                            return@launch
                        }
                        capture.targetRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
                        capture.takePicture(
                            ImageCapture.OutputFileOptions.Builder(file).build(),
                            executor,
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                    scope.launch {
                                        val bytes = withContext(Dispatchers.IO) {
                                            try {
                                                file.takeIf { it.length() in 1..8_388_608 }?.readBytes()
                                            } finally {
                                                file.delete()
                                            }
                                        }
                                        capturing = false
                                        if (bytes == null) failed = true else onPhoto(bytes)
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    file.delete()
                                    capturing = false
                                    failed = true
                                }
                            },
                        )
                    }
                },
            ) { Text(stringResource(R.string.capture_photo)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !capturing) { Text(stringResource(R.string.dismiss)) }
        },
    )
}
