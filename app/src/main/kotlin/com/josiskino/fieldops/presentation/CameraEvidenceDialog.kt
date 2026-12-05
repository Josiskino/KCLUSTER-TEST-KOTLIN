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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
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
internal fun CameraEvidenceDialog(title: String, onDismiss: () -> Unit, onPhoto: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            // Show the whole frame that will be captured rather than a cropped preview.
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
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

    val takePhoto: () -> Unit = {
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
    }

    Dialog(
        onDismissRequest = { if (!capturing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (failed) {
                Text(
                    stringResource(R.string.camera_failed),
                    Modifier.align(Alignment.Center).padding(32.dp),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            } else {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            }
            Box(
                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                IconButton(onClick = onDismiss, enabled = !capturing, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Default.Close, stringResource(R.string.dismiss), tint = Color.White)
                }
                Text(
                    title,
                    Modifier.align(Alignment.Center),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Box(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                    .navigationBarsPadding().padding(top = 24.dp, bottom = 40.dp),
                contentAlignment = Alignment.Center,
            ) {
                val enabled = ready && !capturing && !failed
                val label = stringResource(R.string.camera_capture)
                Box(
                    Modifier.size(78.dp).border(4.dp, Color.White, CircleShape).padding(8.dp)
                        .clip(CircleShape)
                        .background(if (enabled) Color.White else Color.White.copy(alpha = 0.4f))
                        .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = takePhoto)
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    if (capturing) CircularProgressIndicator(Modifier.size(28.dp), color = Color.Black, strokeWidth = 3.dp)
                }
            }
        }
    }
}
